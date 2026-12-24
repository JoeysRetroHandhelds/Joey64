// RetroAchievements in the native host (plan Phase 7). See achievements.h.
//
// rc_client owns the logic: sign-in, identifying the game by hash, evaluating achievements against
// RDRAM every frame, queueing unlocks it couldn't send and retrying them. Joey64 gives it three
// things: memory reads (the core's RDRAM, read as RetroArch and Mupen64Plus AE give it), server
// calls (RaBridge.serverCall in Kotlin, which answers through serverResponse), and an event handler
// (RaBridge.onEvent, as JSON). Hardcore is off: until RetroAchievements approves Joey64, the server
// keeps its unlocks as softcore anyway.
#include "achievements.h"

#include <jni.h>
#include <atomic>
#include <cctype>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <algorithm>
#include <string>
#include <unordered_map>
#include <unordered_set>

#include "joeylog.h"

extern "C" {
#include "rc_client.h"
#include "rc_api_request.h"
#include "rhash/md5.h"
#include "rc_api_runtime.h"
#include "rc_consoles.h"
#include "rc_runtime_types.h"
}
#include "utf16.h"

// Java strings from rcheevos text (titles, descriptions, JSON), as UTF-16 (utf16.h says why).
static jstring jstr(JNIEnv* env, const char* s) {
    std::u16string out = utf8To16(s);
    return env->NewString(reinterpret_cast<const jchar*>(out.data()), (jsize)out.size());
}

#define LOG_TAG "joey64ra"
#define RLOGI(...) joeyLog(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define RLOGE(...) joeyLog(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

JavaVM* g_vm = nullptr;
jclass g_bridge = nullptr;           // RaBridge, a global ref
jmethodID g_serverCall = nullptr;    // static void serverCall(String url, String post, long handle)
jmethodID g_onEvent = nullptr;       // static void onEvent(String json)

rc_client_t* g_client = nullptr;
std::mutex g_ramMutex;               // the RDRAM pointer changes only at game load / unload
uint8_t* g_ram = nullptr;
size_t g_ramSize = 0;
char g_hash[33] = "";
std::recursive_mutex g_hostMutex;  // recursive: a sign-in that fails at once calls back into Kotlin under loginWithPassword's lock
std::string g_host;                  // what setHost gave rc_client, for awardRequest
std::atomic<bool> g_gameWanted{false};
std::atomic<bool> g_enabled{true};     // Settings › RetroAchievements › Achievements
// The running game's set didn't load (signed out, or the kept sign-in was refused): a sign-in that
// works during the game loads it then (the in-game Sign-in expired pop-up's sign-in).
std::atomic<bool> localOnly{false};
std::atomic<bool> g_loadAgain{false};
// Held by whoever starts or drops an online load: a play is either rc_client's or the kept set's, never both.
std::mutex g_sourceMutex;
std::atomic<bool> localPending{false}; // a kept set is prepared, for the emulation thread to take
// The core had no RDRAM yet at retro_load_game (mupen64plus-next allocates it on the first retro_run):
// the set is loaded once ramReady gives it, else rc_client finds every address unreadable and disables
// every achievement ("Disabled achievement N. Invalid address ...", found on the Thor 2026-11-08).
std::atomic<bool> g_waitRam{false};
// RetroAchievements Hardcore for this play (RaHardcore). [g_resetAsked]: rc_client's reset event (Hardcore turned on
// with a game loaded): the host restarts the game at its next frame, then rc_client_reset.
std::atomic<bool> g_hardcore{false};
std::atomic<bool> g_resetAsked{false};
// A state's achievement progress loaded before the game's set came from the server (Continue loads
// the auto state at boot): given to rc_client once the set loads.
std::mutex g_progressMutex;
std::vector<uint8_t> g_pendingProgress;

struct Env {
    JNIEnv* env = nullptr;
    bool attached = false;
    Env() {
        if (g_vm && g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
            g_vm->AttachCurrentThread(&env, nullptr);
            attached = true;
        }
    }
    ~Env() { if (attached) g_vm->DetachCurrentThread(); }
};

// --- JSON for the events (small, flat; strings escaped) -------------------------------------------
struct Json {
    std::string s = "{";
    void sep() { if (s.size() > 1) s += ','; }
    Json& str(const char* k, const char* v) {
        sep(); s += '"'; s += k; s += "\":\"";
        for (const char* p = v ? v : ""; *p; p++) {
            unsigned char c = (unsigned char)*p;
            if (c == '"' || c == '\\') { s += '\\'; s += (char)c; }
            else if (c < 0x20) { char b[8]; snprintf(b, sizeof b, "\\u%04x", c); s += b; }
            else s += (char)c;
        }
        s += '"';
        return *this;
    }
    // Whole numbers go out exactly: %.6g sent unlock times (Unix seconds) as 1.7317e+09, up to half a day off.
    // NaN or infinity isn't JSON ("nan"): the whole event would fail to parse in Kotlin and its pop-up never show.
    Json& num(const char* k, double v) {
        sep(); char b[64];
        if (!std::isfinite(v)) v = 0;
        if (v == (double)(long long)v && v > -9e15 && v < 9e15) snprintf(b, sizeof b, "\"%s\":%lld", k, (long long)v);
        else snprintf(b, sizeof b, "\"%s\":%.6g", k, v);
        s += b; return *this;
    }
    Json& boolean(const char* k, bool v) { sep(); s += '"'; s += k; s += "\":"; s += v ? "true" : "false"; return *this; }
    Json& raw(const char* k, const std::string& v) { sep(); s += '"'; s += k; s += "\":"; s += v; return *this; }
    std::string done() { return s + "}"; }
};

std::string achievementJson(const rc_client_achievement_t* a) {
    Json j;
    j.num("id", a->id).str("title", a->title).str("description", a->description).num("points", a->points)
        .str("badge", a->badge_url).str("badgeLocked", a->badge_locked_url).str("progress", a->measured_progress)
        .num("percent", a->measured_percent).num("rarity", a->rarity).num("rarityHardcore", a->rarity_hardcore)
        .num("unlockTime", (double)a->unlock_time).num("state", a->state).num("category", a->category)
        .num("bucket", a->bucket).num("unlocked", a->unlocked).num("type", a->type);
    return j.done();
}

// The game's sets when it has more than one (main set first, then the subsets), each with the
// user's progress in it: the set tabs (mockup 2026-11-08, subsets_mock.png). "" for one set.
std::string setsJson() {
    rc_client_subset_list_t* list = rc_client_create_subset_list(g_client);
    std::string out;
    if (list && list->num_subsets > 1) {
        out = "[";
        for (uint32_t i = 0; i < list->num_subsets; i++) {
            const rc_client_subset_t* s = list->subsets[i];
            rc_client_user_game_summary_t sum{};
            rc_client_get_user_subset_summary(g_client, s->id, &sum);
            Json j;
            j.num("id", s->id).str("title", s->title)
                .num("achievements", sum.num_core_achievements).num("unlocked", sum.num_unlocked_achievements)
                .num("points", sum.points_core).num("pointsUnlocked", sum.points_unlocked);
            if (i) out += ',';
            out += j.done();
        }
        out += "]";
    }
    if (list) rc_client_destroy_subset_list(list);
    return out;
}

std::string gameJson() {
    Json j;
    const rc_client_game_t* g = g_client ? rc_client_get_game_info(g_client) : nullptr;
    if (!g) return "null";
    rc_client_user_game_summary_t sum{};
    rc_client_get_user_game_summary(g_client, &sum);
    j.num("id", g->id).str("title", g->title).str("hash", g->hash).str("badge", g->badge_url)
        .num("achievements", sum.num_core_achievements).num("unlocked", sum.num_unlocked_achievements)
        .num("points", sum.points_core).num("pointsUnlocked", sum.points_unlocked)
        .num("beaten", (double)sum.beaten_time).num("completed", (double)sum.completed_time);
    std::string sets = setsJson();
    if (!sets.empty()) j.raw("sets", sets);
    return j.done();
}

std::string userJson() {
    const rc_client_user_t* u = g_client ? rc_client_get_user_info(g_client) : nullptr;
    if (!u) return "null";
    Json j;
    // The token goes to Kotlin once, to be kept for the next sign-in; it's never logged.
    j.str("user", u->username).str("display", u->display_name).str("token", u->token)
        .num("score", u->score).num("softcore", u->score_softcore).str("avatar", u->avatar_url);
    return j.done();
}

void emit(const std::string& json) {
    if (!g_bridge || !g_onEvent) return;
    Env e;
    if (!e.env) return;
    jstring s = jstr(e.env, json.c_str());
    e.env->CallStaticVoidMethod(g_bridge, g_onEvent, s);
    if (e.env->ExceptionCheck()) { e.env->ExceptionDescribe(); e.env->ExceptionClear(); }
    e.env->DeleteLocalRef(s);
}

// --- rc_client callbacks ------------------------------------------------------------------------
uint32_t readMemory(uint32_t address, uint8_t* buffer, uint32_t n, rc_client_t*) {
    std::lock_guard<std::mutex> lk(g_ramMutex);
    if (!g_ram || address >= g_ramSize) return 0;
    uint32_t count = (uint32_t)std::min<size_t>(n, g_ramSize - address);
    memcpy(buffer, g_ram + address, count);
    return count;
}

struct Pending { rc_client_server_callback_t cb; void* data; };

void serverCall(const rc_api_request_t* req, rc_client_server_callback_t cb, void* data, rc_client_t*) {
    if (!g_bridge || !g_serverCall) {
        rc_api_server_response_t r{};
        r.http_status_code = RC_API_SERVER_RESPONSE_RETRYABLE_CLIENT_ERROR;
        cb(&r, data);
        return;
    }
    Env e;
    auto* p = new Pending{cb, data};
    jstring url = jstr(e.env, req->url);
    jstring post = req->post_data ? jstr(e.env, req->post_data) : nullptr;
    e.env->CallStaticVoidMethod(g_bridge, g_serverCall, url, post, (jlong)(intptr_t)p);
    if (e.env->ExceptionCheck()) { e.env->ExceptionDescribe(); e.env->ExceptionClear(); }
    e.env->DeleteLocalRef(url);
    if (post) e.env->DeleteLocalRef(post);
}

// rcheevos names the account in its login lines ("Attempting to log in <user>", "<user> logged in successfully"): logged
// without it, since session logs go out with reports (release audit 0.2.8; a failed sign-in's name is never masked).
void logMessage(const char* msg, const rc_client_t*) {
    if (!strncmp(msg, "Attempting to log in ", 21)) { RLOGI("Attempting to log in"); return; }
    if (const char* s = strstr(msg, " logged in successfully")) { RLOGI("%s", s + 1); return; }
    if (!strncmp(msg, "Logging ", 8) && strstr(msg, " out")) { RLOGI("Logging out"); return; }
    RLOGI("%s", msg);
}

const char* eventName(uint32_t t) {
    switch (t) {
        case RC_CLIENT_EVENT_ACHIEVEMENT_TRIGGERED: return "unlocked";
        case RC_CLIENT_EVENT_LEADERBOARD_STARTED: return "leaderboardStarted";
        case RC_CLIENT_EVENT_LEADERBOARD_FAILED: return "leaderboardFailed";
        case RC_CLIENT_EVENT_LEADERBOARD_SUBMITTED: return "leaderboardSubmitted";
        case RC_CLIENT_EVENT_ACHIEVEMENT_CHALLENGE_INDICATOR_SHOW: return "challengeShow";
        case RC_CLIENT_EVENT_ACHIEVEMENT_CHALLENGE_INDICATOR_HIDE: return "challengeHide";
        case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_SHOW: return "progressShow";
        case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_HIDE: return "progressHide";
        case RC_CLIENT_EVENT_ACHIEVEMENT_PROGRESS_INDICATOR_UPDATE: return "progressUpdate";
        case RC_CLIENT_EVENT_LEADERBOARD_TRACKER_SHOW: return "trackerShow";
        case RC_CLIENT_EVENT_LEADERBOARD_TRACKER_HIDE: return "trackerHide";
        case RC_CLIENT_EVENT_LEADERBOARD_TRACKER_UPDATE: return "trackerUpdate";
        case RC_CLIENT_EVENT_LEADERBOARD_SCOREBOARD: return "scoreboard";
        case RC_CLIENT_EVENT_RESET: return "reset";
        case RC_CLIENT_EVENT_GAME_COMPLETED: return "gameCompleted";
        case RC_CLIENT_EVENT_SERVER_ERROR: return "serverError";
        case RC_CLIENT_EVENT_DISCONNECTED: return "disconnected";
        case RC_CLIENT_EVENT_RECONNECTED: return "reconnected";
        case RC_CLIENT_EVENT_SUBSET_COMPLETED: return "subsetCompleted";
        default: return "other";
    }
}

void onEvent(const rc_client_event_t* ev, rc_client_t*) {
    Json j;
    j.str("event", eventName(ev->type));
    if (ev->achievement) j.raw("achievement", achievementJson(ev->achievement));
    if (ev->leaderboard) {
        Json l;
        l.num("id", ev->leaderboard->id).str("title", ev->leaderboard->title)
            .str("description", ev->leaderboard->description).str("value", ev->leaderboard->tracker_value);
        j.raw("leaderboard", l.done());
    }
    if (ev->leaderboard_tracker) {
        Json t;
        t.num("id", ev->leaderboard_tracker->id).str("display", ev->leaderboard_tracker->display);
        j.raw("tracker", t.done());
    }
    if (ev->leaderboard_scoreboard) {
        Json s;
        s.num("id", ev->leaderboard_scoreboard->leaderboard_id).str("submitted", ev->leaderboard_scoreboard->submitted_score).str("best", ev->leaderboard_scoreboard->best_score)
            .num("rank", ev->leaderboard_scoreboard->new_rank).num("entries", ev->leaderboard_scoreboard->num_entries);
        j.raw("scoreboard", s.done());
    }
    if (ev->server_error) j.str("api", ev->server_error->api).str("error", ev->server_error->error_message);
    if (ev->subset) j.str("subset", ev->subset->title);
    if (ev->type == RC_CLIENT_EVENT_ACHIEVEMENT_TRIGGERED || ev->type == RC_CLIENT_EVENT_GAME_COMPLETED)
        j.raw("game", gameJson());
    if (ev->type == RC_CLIENT_EVENT_RESET) {
        // Hardcore turned on mid-game: RetroAchievements requires the game to restart. rc_client processes
        // nothing until rc_client_reset, which the host calls (Cheevos::reset) after restarting the core.
        g_resetAsked = true;
        RLOGI("Hardcore on mid-game: the game restarts");
    }
    emit(j.done());
}

void gameDone(int result, const char* error, rc_client_t*, void*);

void loginDone(int result, const char* error, rc_client_t*, void*) {
    Json j;
    j.str("event", "login").num("result", result).str("error", result == RC_OK ? "" : (error ? error : rc_error_str(result)));
    if (result == RC_OK) j.raw("user", userJson());
    RLOGI("sign-in: %s", result == RC_OK ? "ok" : (error ? error : rc_error_str(result)));
    emit(j.done());
    std::lock_guard<std::mutex> source(g_sourceMutex);
    // A kept set that's ready goes first: the emulation thread takes it at its next frame (takeLocal).
    if (localOnly || localPending || result != RC_OK || !g_loadAgain || !g_enabled || !g_hash[0]) return;
    {
        std::lock_guard<std::mutex> lk(g_ramMutex);
        if (!g_ram) return; // no game running
    }
    g_loadAgain = false;
    RLOGI("signed in during the game: loading its set");
    rc_client_begin_load_game(g_client, g_hash, gameDone, nullptr);
}

void gameDone(int result, const char* error, rc_client_t*, void*) {
    Json j;
    j.str("event", "gameLoaded").num("result", result).str("hash", g_hash)
        .str("error", result == RC_OK ? "" : (error ? error : rc_error_str(result)));
    if (result == RC_OK) {
        std::vector<uint8_t> p;
        { std::lock_guard<std::mutex> lk(g_progressMutex); p.swap(g_pendingProgress); }
        if (!p.empty()) {
            int r = rc_client_deserialize_progress_sized(g_client, p.data(), p.size());
            RLOGI("state: achievement progress %s once the set loaded (%zu bytes)", r == RC_OK ? "restored" : "not taken", p.size());
        }
        j.raw("game", gameJson());
    }
    if (result != RC_OK) g_loadAgain = true;
    RLOGI("game %s: %s", g_hash, result == RC_OK ? "identified" : (error ? error : rc_error_str(result)));
    emit(j.done());
}

void ensureClient() {
    if (g_client) return;
    g_client = rc_client_create(readMemory, serverCall);
    rc_client_enable_logging(g_client, RC_CLIENT_LOG_LEVEL_INFO, logMessage);
    rc_client_set_event_handler(g_client, onEvent);
    rc_client_set_hardcore_enabled(g_client, 0); // each play sets its mode (RaHardcore, setHardcore)
    rc_client_set_unofficial_enabled(g_client, 0);
    rc_client_set_encore_mode_enabled(g_client, 0);
}

// The RetroAchievements N64 hash (rc_hash_n64): MD5 of the ROM in .z64 (big-endian) order, the first
// 64 MiB at most. .v64 swaps each 16-bit pair, .n64 each 32-bit word.
void hashRom(const uint8_t* rom, size_t size, char out[33]) {
    out[0] = 0;
    if (size < 4) return;
    size = std::min<size_t>(size, 64u * 1024 * 1024);
    md5_state_t md5;
    md5_init(&md5);
    const bool v64 = rom[0] == 0x37 && rom[1] == 0x80, n64 = rom[0] == 0x40 && rom[1] == 0x12;
    uint8_t buf[65536];
    for (size_t off = 0; off < size; off += sizeof buf) {
        size_t len = std::min(sizeof buf, size - off);
        memcpy(buf, rom + off, len);
        if (v64) for (size_t i = 0; i + 1 < len; i += 2) std::swap(buf[i], buf[i + 1]);
        else if (n64) for (size_t i = 0; i + 3 < len; i += 4) { std::swap(buf[i], buf[i + 3]); std::swap(buf[i + 1], buf[i + 2]); }
        md5_append(&md5, buf, (int)len);
    }
    md5_byte_t d[16];
    md5_finish(&md5, d);
    for (int i = 0; i < 16; i++) snprintf(out + i * 2, 3, "%02x", d[i]);
}

} // namespace

#include "rc_runtime.h"
#include <memory>

namespace {
// Prepared off the frame path. Only the emulation thread owns the active runtime.
struct LocalCasual {
    rc_runtime_t runtime;
    std::string hash;
    jint generation;
    std::vector<uint32_t> earned;
    LocalCasual() { rc_runtime_init(&runtime); }
    ~LocalCasual() { rc_runtime_destroy(&runtime); }
};
std::unique_ptr<LocalCasual> pendingCasual, activeCasual;
std::mutex prepareMutex;
std::atomic<jint> allowedGeneration{0};

uint32_t RC_CCONV localRead(uint32_t address, uint32_t n, void*) {
    uint8_t bytes[4] = {};
    if (!n || n>4 || readMemory(address,bytes,n,nullptr)!=n) return 0;
    uint32_t value=0;
    for (uint32_t i=0;i<n;++i) value |= static_cast<uint32_t>(bytes[i]) << (8*i);
    return value;
}

void RC_CCONV localEvent(const rc_runtime_event_t* event) {
    if (event->type==RC_RUNTIME_EVENT_ACHIEVEMENT_TRIGGERED)
        activeCasual->earned.push_back(event->id);
}

bool startCasual() {
    if (!localPending.load()) return false;
    std::lock_guard<std::mutex> guard(prepareMutex);
    auto prepared=std::move(pendingCasual);
    localPending=false;
    if (!prepared || prepared->hash!=g_hash || !g_enabled || g_hardcore) return false;
    activeCasual=std::move(prepared);
    g_loadAgain=false;
    // A state loaded while no set was there: its progress goes to this one, as gameDone does.
    std::vector<uint8_t> p;
    { std::lock_guard<std::mutex> lk(g_progressMutex); p.swap(g_pendingProgress); }
    if (!p.empty()) {
        const int r=rc_runtime_deserialize_progress_sized(&activeCasual->runtime,p.data(),(uint32_t)p.size(),nullptr);
        if (r!=RC_OK) rc_runtime_reset(&activeCasual->runtime);
        RLOGI("state: achievement progress %s once the kept set was in (%zu bytes)", r==RC_OK ? "restored" : "not taken", p.size());
    }
    return true;
}

// RetroAchievements gave no answer for this game, and RaBridge has its kept set ready: the rest of the play is that set's.
void takeLocal() {
    std::lock_guard<std::mutex> source(g_sourceMutex);
    if (!startCasual()) return;
    localOnly=true;
    if (g_client) rc_client_unload_game(g_client);
    RLOGI("the kept set takes over");
}

void localFrame() {
    if (g_hardcore || !g_enabled || activeCasual->generation!=allowedGeneration.load()) return;
    auto& play=*activeCasual;
    rc_runtime_do_frame(&play.runtime,localEvent,localRead,nullptr,nullptr);
    if (play.earned.empty()) return;
    Env e;
    if (!e.env || !g_bridge) return;
    auto fn=e.env->GetStaticMethodID(g_bridge,"localEarned","(II)V");
    if (!fn) { e.env->ExceptionClear(); return; }
    for (auto id:play.earned) {
        e.env->CallStaticVoidMethod(g_bridge,fn,play.generation,static_cast<jint>(id));
        if (e.env->ExceptionCheck()) { e.env->ExceptionClear(); return; }
    }
    play.earned.clear();
}
}

namespace Cheevos {

// Started without a connection: asks RaBridge for this game's kept set.
static bool prepareLocal() {
    if (!g_enabled || g_hardcore || !g_hash[0] || !g_bridge) return false;
    Env e;
    if (!e.env) return false;
    auto fn = e.env->GetStaticMethodID(g_bridge, "prepareLocalGame", "(Ljava/lang/String;)Z");
    jstring hash = fn ? e.env->NewStringUTF(g_hash) : nullptr;
    const bool prepared = hash && e.env->CallStaticBooleanMethod(g_bridge, fn, hash);
    if (hash) e.env->DeleteLocalRef(hash);
    if (e.env->ExceptionCheck()) { e.env->ExceptionClear(); return false; }
    return prepared;
}

// Identifies the game and loads its set, once the RDRAM is there.
static void startLoad() {
    if (localOnly) {
        if (prepareLocal() && startCasual()) { g_loadAgain = false; return; }
        localOnly = false; // no kept set: as with a connection, so the set loads once a sign-in works
    }
    if (!g_client || !g_hash[0]) return;
    if (!g_enabled) { RLOGI("achievements are off in Settings"); return; }
    const rc_client_user_t* u = rc_client_get_user_info(g_client);
    // Signed in, or a sign-in under way (rc_client waits for it before loading).
    if (!u && !g_gameWanted) { g_loadAgain = true; return; }
    g_loadAgain = false;
    rc_client_begin_load_game(g_client, g_hash, gameDone, nullptr);
}

void gameLoaded(const uint8_t* rom, size_t romSize, uint8_t* ram, size_t ramSize, const char* knownHash) {
    g_resetAsked = false; // the play's mode was set before it loaded: nothing to restart
    g_hash[0] = 0;
    if (knownHash) {
        // A 64DD disk: rc_hash_n64 hashes an .ndd as the whole file, unswapped, which is the library's disk MD5.
        size_t n = strlen(knownHash);
        bool hex = n == 32;
        for (size_t i = 0; hex && i < n; i++) hex = isxdigit((unsigned char)knownHash[i]) != 0;
        if (hex) { for (size_t i = 0; i < n; i++) g_hash[i] = (char)tolower((unsigned char)knownHash[i]); g_hash[32] = 0; }
    } else hashRom(rom, romSize, g_hash);
    if (!g_hash[0]) RLOGE("no game hash (%s): achievements can't load for this play", knownHash ? "a 64DD disk with no MD5" : "the ROM is empty");
    {
        std::lock_guard<std::mutex> lk(g_ramMutex);
        g_ram = ram; g_ramSize = ram ? ramSize : 0;
    }
    RLOGI("game hash %s, RDRAM %zu bytes%s", g_hash, ramSize, ram ? "" : " (not there yet: the set loads after the first frame)");
    g_waitRam = ram == nullptr;
    if (ram) startLoad();
}

bool waitingForRam() { return g_waitRam; }

void ramReady(uint8_t* ram, size_t ramSize) {
    if (!g_waitRam || !ram) return;
    {
        std::lock_guard<std::mutex> lk(g_ramMutex);
        g_ram = ram; g_ramSize = ramSize;
    }
    g_waitRam = false;
    RLOGI("RDRAM there after the first frame: loading the set");
    startLoad();
}

void gameUnloaded() {
    activeCasual.reset();
    { std::lock_guard<std::mutex> guard(prepareMutex); pendingCasual.reset(); localPending = false; }
    g_resetAsked = false;
    g_waitRam = false;
    g_loadAgain = false;
    { std::lock_guard<std::mutex> lk(g_progressMutex); g_pendingProgress.clear(); }
    if (g_client) rc_client_unload_game(g_client);
    std::lock_guard<std::mutex> lk(g_ramMutex);
    g_ram = nullptr; g_ramSize = 0;
}

void doFrame() {
    if (localPending && !activeCasual) takeLocal();
    if (activeCasual) localFrame();
    else if (!localOnly && g_client) rc_client_do_frame(g_client);
}
void idle() { if (!localOnly && g_client) rc_client_idle(g_client); }
void reset() {
    { std::lock_guard<std::mutex> lk(g_progressMutex); g_pendingProgress.clear(); }
    if (activeCasual) rc_runtime_reset(&activeCasual->runtime);
    else if (g_client) rc_client_reset(g_client);
}
bool hardcore() { return g_hardcore; }
bool takeReset() { return g_resetAsked.exchange(false); }
void captureProgress(std::vector<uint8_t>& out) {
    out.clear();
    {
        // A re-save before sign-in must not erase RetroArch's ACHV block.
        // Copy, don't take: the set-load callback still needs these bytes.
        std::lock_guard<std::mutex> lk(g_progressMutex);
        if (!g_pendingProgress.empty()) {
            out = g_pendingProgress;
            return;
        }
    }
    if (activeCasual) {
        // The same bytes rc_client writes, so the state works with a connection too.
        out.resize(rc_runtime_progress_size(&activeCasual->runtime, nullptr));
        if (rc_runtime_serialize_progress_sized(out.data(), (uint32_t)out.size(), &activeCasual->runtime, nullptr) != RC_OK) out.clear();
        return;
    }
    if (!g_client || !rc_client_is_game_loaded(g_client)) return;
    size_t n = rc_client_progress_size(g_client);
    if (n == 0) return;
    out.resize(n);
    if (rc_client_serialize_progress_sized(g_client, out.data(), n) != RC_OK) out.clear();
}

void stateLoaded(const uint8_t* progress, size_t size) {
    if (activeCasual) {
        // Without a state's own counts, or with ones that don't read, everything starts over: nothing unlocks by the jump.
        const int r = size ? rc_runtime_deserialize_progress_sized(&activeCasual->runtime, progress, (uint32_t)size, nullptr) : RC_INVALID_STATE;
        if (r != RC_OK) rc_runtime_reset(&activeCasual->runtime);
        RLOGI("state: achievement progress %s (%zu bytes, offline)", r == RC_OK ? "restored" : "started over", size);
        return;
    }
    {
        std::lock_guard<std::mutex> lk(g_progressMutex);
        g_pendingProgress.clear();
        if (size && (!g_client || !rc_client_is_game_loaded(g_client))) {
            g_pendingProgress.assign(progress, progress + size);
            RLOGI("state: achievement progress kept until the set loads (%zu bytes)", size);
            return;
        }
    }
    if (!g_client) return;
    int r = rc_client_deserialize_progress_sized(g_client, size ? progress : nullptr, size);
    if (size) RLOGI("state: achievement progress %s (%zu bytes)", r == RC_OK ? "restored" : "not taken, starting over", size);
}
const char* lastHash() { return g_hash; }

} // namespace Cheevos

// --- JNI: com.joeysretro.joey64.achievements.RaBridge -----------------------------------------------
#define RAJNI(name) Java_com_joeysretro_joey64_achievements_RaBridge_##name

extern "C" {

JNIEXPORT void JNICALL RAJNI(nativeInit)(JNIEnv* env, jclass cls) {
    if (g_bridge) return;
    env->GetJavaVM(&g_vm);
    g_bridge = static_cast<jclass>(env->NewGlobalRef(cls));
    g_serverCall = env->GetStaticMethodID(cls, "serverCall", "(Ljava/lang/String;Ljava/lang/String;J)V");
    g_onEvent = env->GetStaticMethodID(cls, "onEvent", "(Ljava/lang/String;)V");
    ensureClient();
}

// The User-Agent clause rcheevos asks clients to send ("rcheevos/12.5.0").
JNIEXPORT jstring JNICALL RAJNI(userAgentClause)(JNIEnv* env, jclass) {
    ensureClient();
    char buf[64] = "";
    rc_client_get_user_agent_clause(g_client, buf, sizeof buf);
    return jstr(env, buf);
}

// Parse a standalone scan response. Do not change the active client or its session.
JNIEXPORT void JNICALL RAJNI(cancelLocalPlay)(JNIEnv*, jclass) {
    // The emulator owns the active runtime. Only invalidate its generation on the caller's thread.
    std::lock_guard<std::mutex> guard(prepareMutex);
    allowedGeneration=0;
    localPending=false;
    pendingCasual.reset();
}
JNIEXPORT void JNICALL RAJNI(localStartOnly)(JNIEnv*, jclass, jboolean on) {
    localOnly=on;
}
JNIEXPORT jboolean JNICALL RAJNI(stageCasual)(JNIEnv* env, jclass, jstring hash, jbyteArray bytes, jintArray ids, jint generation) {
    std::lock_guard<std::mutex> guard(prepareMutex);
    pendingCasual.reset();
    localPending=false;
    if (!hash || !bytes || !ids || g_hardcore || !g_enabled || env->GetStringLength(hash)!=32) return JNI_FALSE;
    const jsize n=env->GetArrayLength(bytes);
    if (n<=0 || n>16*1024*1024) return JNI_FALSE;
    std::vector<jbyte> data(n+1);
    env->GetByteArrayRegion(bytes,0,n,data.data());
    std::vector<jint> active(env->GetArrayLength(ids));
    if (!active.empty()) env->GetIntArrayRegion(ids,0,active.size(),active.data());
    if (env->ExceptionCheck()) return JNI_FALSE;
    auto play=std::make_unique<LocalCasual>();
    auto name=env->GetStringUTFChars(hash,nullptr);
    if (!name) return JNI_FALSE;
    play->hash=name;
    env->ReleaseStringUTFChars(hash,name);
    play->generation=generation;
    rc_api_server_response_t r{};
    r.http_status_code=200;
    r.body=reinterpret_cast<const char*>(data.data());
    r.body_length=n;
    rc_api_fetch_game_sets_response_t parsed{};
    bool valid=rc_api_process_fetch_game_sets_server_response(&parsed,&r)==RC_OK &&
        parsed.response.succeeded && parsed.console_id==RC_CONSOLE_NINTENDO_64;
    std::sort(active.begin(),active.end());
    size_t count=0;
    for (uint32_t i=0;valid && i<parsed.num_sets;i++) {
        const auto& set=parsed.sets[i];
        if (set.type!=RC_ACHIEVEMENT_SET_TYPE_CORE) continue;
        for (uint32_t j=0;j<set.num_achievements;j++) {
            const auto& a=set.achievements[j];
            if (a.category!=RC_ACHIEVEMENT_CATEGORY_CORE || a.id==101000001 ||
                !std::binary_search(active.begin(),active.end(),static_cast<jint>(a.id))) continue;
            if (!a.definition || rc_runtime_activate_achievement(&play->runtime,a.id,a.definition,nullptr,0)!=RC_OK) {
                valid=false;
                break;
            }
            ++count;
        }
    }
    rc_api_destroy_fetch_game_sets_response(&parsed);
    if (!valid || count!=active.size()) return JNI_FALSE;
    allowedGeneration=generation;
    pendingCasual=std::move(play);
    localPending=true;
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL RAJNI(validOfflineSet)(JNIEnv* env, jclass, jbyteArray bytes, jint gameId) {
    if (!bytes || gameId <= 0) return JNI_FALSE;
    const auto n = env->GetArrayLength(bytes);
    if (n <= 0 || n > 16 * 1024 * 1024) return JNI_FALSE;
    std::vector<jbyte> data(static_cast<size_t>(n) + 1);
    env->GetByteArrayRegion(bytes, 0, n, data.data());
    if (env->ExceptionCheck()) return JNI_FALSE;
    rc_api_server_response_t r{};
    r.http_status_code = 200;
    r.body = reinterpret_cast<const char*>(data.data());
    r.body_length = n;
    rc_api_fetch_game_sets_response_t sets{};
    const auto status = rc_api_process_fetch_game_sets_server_response(&sets, &r);
    bool ok = false;
    if (status == RC_OK && sets.response.succeeded && sets.id == static_cast<uint32_t>(gameId)
        && sets.console_id == RC_CONSOLE_NINTENDO_64) {
        for (uint32_t i = 0; i < sets.num_sets; ++i) {
            const auto& s = sets.sets[i];
            if (s.type != RC_ACHIEVEMENT_SET_TYPE_CORE) continue;
            for (uint32_t j = 0; j < s.num_achievements; ++j) {
                const auto& a = s.achievements[j];
                // Exclude the emulator warning, which isn't an earnable achievement.
                if (a.category != RC_ACHIEVEMENT_CATEGORY_CORE || a.id == 101000001) continue;
                if (!a.id || !a.definition || !*a.definition || rc_trigger_size(a.definition) <= 0) {
                    rc_api_destroy_fetch_game_sets_response(&sets);
                    return JNI_FALSE;
                }
                ok = true;
            }
        }
    }
    rc_api_destroy_fetch_game_sets_response(&sets);
    return ok;
}

JNIEXPORT void JNICALL RAJNI(serverResponse)(JNIEnv* env, jclass, jlong handle, jint status, jbyteArray body) {
    auto* p = reinterpret_cast<Pending*>((intptr_t)handle);
    if (!p) return;
    rc_api_server_response_t r{};
    r.http_status_code = status;
    jbyte* bytes = nullptr;
    jsize len = 0;
    if (body) { len = env->GetArrayLength(body); bytes = env->GetByteArrayElements(body, nullptr); }
    r.body = reinterpret_cast<const char*>(bytes);
    r.body_length = (size_t)len;
    p->cb(&r, p->data);
    if (bytes) env->ReleaseByteArrayElements(body, bytes, JNI_ABORT);
    delete p;
}

JNIEXPORT void JNICALL RAJNI(loginWithPassword)(JNIEnv* env, jclass, jstring user, jstring password) {
    ensureClient();
    const char* u = env->GetStringUTFChars(user, nullptr);
    const char* pw = env->GetStringUTFChars(password, nullptr);
    g_gameWanted = true;
    // A password goes to RetroAchievements itself, never to a local server (RAOfflineProxy's route): only the token
    // goes there. rc_client builds the request's URL inside begin_login, so the real server is set for that call only,
    // under the host lock (no other thread can move it meanwhile), then put back to the route's host as it is then.
    {
        std::lock_guard<std::recursive_mutex> l(g_hostMutex);
        if (!g_host.empty()) rc_client_set_host(g_client, "");
        rc_client_begin_login_with_password(g_client, u, pw, loginDone, nullptr);
        if (!g_host.empty()) rc_client_set_host(g_client, g_host.c_str());
    }
    env->ReleaseStringUTFChars(password, pw);
    env->ReleaseStringUTFChars(user, u);
}

JNIEXPORT void JNICALL RAJNI(loginWithToken)(JNIEnv* env, jclass, jstring user, jstring token) {
    ensureClient();
    const char* u = env->GetStringUTFChars(user, nullptr);
    const char* t = env->GetStringUTFChars(token, nullptr);
    g_gameWanted = true;
    rc_client_begin_login_with_token(g_client, u, t, loginDone, nullptr);
    env->ReleaseStringUTFChars(token, t);
    env->ReleaseStringUTFChars(user, u);
}

JNIEXPORT void JNICALL RAJNI(logout)(JNIEnv*, jclass) {
    g_gameWanted = false;
    if (g_client) rc_client_logout(g_client);
}

// Settings › RetroAchievements. Encore and Unofficial apply from the next game load, Spectator
// at once (rc_client's own rules); Achievements Off skips identifying the next game.
JNIEXPORT void JNICALL RAJNI(setOptions)(JNIEnv*, jclass, jboolean enabled, jboolean encore, jboolean spectator, jboolean unofficial) {
    ensureClient();
    g_enabled = enabled;
    rc_client_set_encore_mode_enabled(g_client, encore);
    rc_client_set_spectator_mode_enabled(g_client, spectator);
    rc_client_set_unofficial_enabled(g_client, unofficial);
}

// The RetroAchievements server, or (RAOfflineProxy) a local one; null or empty = the real server.
// RaBridge checks the address; this only applies it (rc_client uses it from the next request).
JNIEXPORT void JNICALL RAJNI(setHost)(JNIEnv* env, jclass, jstring host) {
    ensureClient();
    const char* h = host ? env->GetStringUTFChars(host, nullptr) : nullptr;
    // rcheevos wants "" for its own server: a null host crashes in rc_buffer_strcpy (seen on the Thor 2026-11-08).
    {
        std::lock_guard<std::recursive_mutex> l(g_hostMutex); // with loginWithPassword's swap to the real server
        rc_client_set_host(g_client, h && *h ? h : "");
        g_host = h ? h : "";
    }
    if (h) env->ReleaseStringUTFChars(host, h);
}

JNIEXPORT jstring JNICALL RAJNI(gameInfo)(JNIEnv* env, jclass) {
    return jstr(env, gameJson().c_str());
}

// Every achievement of the loaded game, grouped as RetroArch shows them (RC_CLIENT_ACHIEVEMENT_LIST_GROUPING_PROGRESS).
JNIEXPORT jstring JNICALL RAJNI(achievementList)(JNIEnv* env, jclass) {
    std::string out = "[";
    if (g_client && rc_client_is_game_loaded(g_client)) {
        // Each achievement's set (0 with one set): the lock-state grouping splits every bucket by set,
        // the progress grouping's shared ones (challenges, recent unlocks, almost there) don't.
        std::unordered_map<uint32_t, uint32_t> setOf;
        if (rc_client_achievement_list_t* bySet = rc_client_create_achievement_list(g_client,
                RC_CLIENT_ACHIEVEMENT_CATEGORY_CORE_AND_UNOFFICIAL, RC_CLIENT_ACHIEVEMENT_LIST_GROUPING_LOCK_STATE)) {
            for (uint32_t b = 0; b < bySet->num_buckets; b++)
                for (uint32_t i = 0; i < bySet->buckets[b].num_achievements; i++)
                    setOf[bySet->buckets[b].achievements[i]->id] = bySet->buckets[b].subset_id;
            rc_client_destroy_achievement_list(bySet);
        }
        rc_client_achievement_list_t* list = rc_client_create_achievement_list(g_client,
            RC_CLIENT_ACHIEVEMENT_CATEGORY_CORE_AND_UNOFFICIAL, RC_CLIENT_ACHIEVEMENT_LIST_GROUPING_PROGRESS);
        // Each id once: every set has its own Unknown Emulator warning (RC_CLIENT_ACHIEVEMENT_WARNING_ID), the same id
        // in each, and the Achievements page keys its rows by id (player report 176, 2026-11-30: a crash).
        std::unordered_set<uint32_t> seen;
        for (uint32_t b = 0; list && b < list->num_buckets; b++) {
            const auto& bucket = list->buckets[b];
            for (uint32_t i = 0; i < bucket.num_achievements; i++) {
                if (!seen.insert(bucket.achievements[i]->id).second) continue;
                if (out.size() > 1) out += ',';
                std::string a = achievementJson(bucket.achievements[i]);
                a.pop_back();
                Json extra; extra.str("section", bucket.label).num("sectionType", bucket.bucket_type);
                auto s = setOf.find(bucket.achievements[i]->id);
                if (s != setOf.end() && s->second) extra.num("set", s->second);
                out += a + "," + extra.done().substr(1);
            }
        }
        if (list) rc_client_destroy_achievement_list(list);
    }
    out += "]";
    return jstr(env, out.c_str());
}

// The offline queue (RaUnlockQueue): an unlock rc_client couldn't send before its game was left,
// rebuilt for the signed-in account with how long ago it happened (rcheevos' delayed unlock, the
// "o" field). {"url":..,"post":..}, or "" when nobody is signed in. The queue keeps no sign-in key.
JNIEXPORT void JNICALL RAJNI(setHardcore)(JNIEnv*, jclass, jboolean on) {
    ensureClient();
    // Off to on restarts a running game, signed in or not (rcheevos' reset event asks the same when its set is
    // loaded); before a game loads, gameLoaded clears the request.
    const bool was = g_hardcore.exchange(on);
    g_resetAsked = on && !was;
    rc_client_set_hardcore_enabled(g_client, on ? 1 : 0);
    RLOGI("Hardcore %s", on ? "on" : "off");
}

// RetroAchievements' pause limit (hardcore compliance): 0 when the game may pause now, else the frames to run first.
JNIEXPORT jint JNICALL RAJNI(pauseWait)(JNIEnv*, jclass) {
    if (!g_client || !g_hardcore.load()) return 0;
    uint32_t frames = 0;
    return rc_client_can_pause(g_client, &frames) ? 0 : (jint)std::max<uint32_t>(frames, 1);
}

JNIEXPORT jstring JNICALL RAJNI(awardRequest)(JNIEnv* env, jclass, jint id, jstring hash, jint secondsSince, jboolean hardcore) {
    std::string out;
    const rc_client_user_t* user = g_client ? rc_client_get_user_info(g_client) : nullptr;
    if (user && user->username && user->token && id > 0) {
        const char* h = hash ? env->GetStringUTFChars(hash, nullptr) : nullptr;
        rc_api_award_achievement_request_t params{};
        params.username = user->username;
        params.api_token = user->token;
        params.achievement_id = (uint32_t)id;
        params.hardcore = hardcore ? 1 : 0; // the play's mode, kept with the unlock
        params.game_hash = h;
        params.seconds_since_unlock = (uint32_t)std::max(secondsSince, 1);
        std::string hostName;
        { std::lock_guard<std::recursive_mutex> l(g_hostMutex); hostName = g_host; }
        rc_api_host_t apiHost{hostName.empty() ? nullptr : hostName.c_str(), nullptr};
        rc_api_request_t req{};
        if (rc_api_init_award_achievement_request_hosted(&req, &params, &apiHost) == RC_OK) {
            Json j; j.str("url", req.url).str("post", req.post_data ? req.post_data : "");
            out = j.done();
        }
        rc_api_destroy_request(&req);
        if (h) env->ReleaseStringUTFChars(hash, h);
    }
    return jstr(env, out.c_str());
}

// The loaded game's leaderboards (Leaderboards tab, 2026-11-04): id, title, description, the live value while
// it's tracking, state (rc_client's: 0 inactive, 1 active, 2 tracking, 3 disabled), format and lowerIsBetter.
JNIEXPORT jstring JNICALL RAJNI(leaderboardList)(JNIEnv* env, jclass) {
    std::string out = "[";
    if (g_client && rc_client_is_game_loaded(g_client)) {
        if (rc_client_leaderboard_list_t* list = rc_client_create_leaderboard_list(g_client, RC_CLIENT_LEADERBOARD_LIST_GROUPING_NONE)) {
            for (uint32_t b = 0; b < list->num_buckets; b++) {
                const auto& bucket = list->buckets[b];
                for (uint32_t i = 0; i < bucket.num_leaderboards; i++) {
                    const rc_client_leaderboard_t* l = bucket.leaderboards[i];
                    if (out.size() > 1) out += ',';
                    Json j;
                    j.num("id", l->id).str("title", l->title).str("description", l->description).str("value", l->tracker_value)
                        .num("state", l->state).num("format", l->format).boolean("lowerIsBetter", l->lower_is_better != 0)
                        .num("set", bucket.subset_id);
                    out += j.done();
                }
            }
            rc_client_destroy_leaderboard_list(list);
        }
    }
    out += "]";
    return jstr(env, out.c_str());
}

namespace {
void entriesDone(int result, const char* error, rc_client_leaderboard_entry_list_t* list, rc_client_t*, void* data) {
    Json j;
    j.str("event", "lbEntries").num("req", (double)(intptr_t)data).num("result", result)
        .str("error", result == RC_OK ? "" : (error ? error : rc_error_str(result)));
    if (list) {
        std::string arr = "[";
        for (uint32_t i = 0; i < list->num_entries; i++) {
            const rc_client_leaderboard_entry_t& e = list->entries[i];
            char url[256] = {0};
            rc_client_leaderboard_entry_get_user_image_url(&e, url, sizeof url);
            Json x;
            x.str("user", e.user).str("display", e.display).num("submitted", (double)e.submitted).num("rank", e.rank)
                .num("index", e.index).str("avatar", url);
            if (arr.size() > 1) arr += ',';
            arr += x.done();
        }
        arr += "]";
        j.num("total", list->total_entries).num("userIndex", list->user_index).raw("entries", arr);
        rc_client_destroy_leaderboard_entry_list(list);
    }
    emit(j.done());
}
} // namespace

// A leaderboard's entries from the server: [around] the signed-in user's place, else [count] from [first] (1 = the top).
// The answer comes as an "lbEntries" event with [req].
JNIEXPORT void JNICALL RAJNI(fetchEntries)(JNIEnv*, jclass, jint id, jboolean around, jint first, jint count, jint req) {
    void* data = (void*)(intptr_t)req;
    if (!g_client || !rc_client_is_game_loaded(g_client)) { entriesDone(RC_NO_GAME_LOADED, "no game", nullptr, g_client, data); return; }
    if (around) rc_client_begin_fetch_leaderboard_entries_around_user(g_client, (uint32_t)id, (uint32_t)count, entriesDone, data);
    else rc_client_begin_fetch_leaderboard_entries(g_client, (uint32_t)id, (uint32_t)first, (uint32_t)count, entriesDone, data);
}

// The running game's hash while its set couldn't load online and no kept set plays; "" otherwise.
JNIEXPORT jstring JNICALL RAJNI(gameWithoutSet)(JNIEnv* env, jclass) {
    bool running;
    { std::lock_guard<std::mutex> lk(g_ramMutex); running = g_ram != nullptr; }
    const bool without = running && g_loadAgain && !localOnly && g_enabled && !g_hardcore && g_client && !rc_client_is_game_loaded(g_client);
    return jstr(env, without ? g_hash : "");
}

// Whether rc_client has a game loaded (it then retries its own unlocks).
JNIEXPORT jboolean JNICALL RAJNI(gameLoaded)(JNIEnv*, jclass) {
    return g_client && rc_client_is_game_loaded(g_client);
}

JNIEXPORT jstring JNICALL RAJNI(lastHash)(JNIEnv* env, jclass) {
    return jstr(env, g_hash);
}

} // extern "C"
