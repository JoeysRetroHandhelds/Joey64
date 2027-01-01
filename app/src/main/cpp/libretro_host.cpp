// Minimal libretro frontend: dlopen the core, answer environment calls,
// provide a GLES3 or Vulkan HW render context, and run retro_run on a dedicated thread.
#include "joeylog.h"
#include "host_events.h"
#include <adrenotools/driver.h>
#include "perf_hint.h"
#include "late_stop.h"
#include "paused_redraw.h"
#include "gpu_clock_pin.h"
#include "gpu_clock_boost.h"
#include "present_later_rule.h"
#include "present_later_memory.h"
#include "gpu_counters.h"
#include "rumble_ahead.h"
#include "run_ahead_gate.h"
#include "rumble_hold.h"
#include "thermal.h"
#include "thermal_rule.h"
#include "framegen_clock.h"
#include "display_opts.h"
#include "ff_upscale.h"
#include "libra.h"
#include "rewind_test.h"
#include "rewind.h"
#include "pre_taps.h"
#include "state_ring.h"
#include "start_run.h"
#include "utf16.h"
#include "save_writer.h"
#include <jni.h>
#include <dlfcn.h>
#include <android/log.h>
#include <cstdlib>
#include <android/native_window_jni.h>
#include <android/bitmap.h>
#include <algorithm>
#include <cmath>
#include <atomic>
#include <condition_variable>
#include <cstdio>
#include <cstdarg>
#include <cstring>
#include <cctype>
#include <unistd.h>
#include <netdb.h>
#include <sys/socket.h>
#include <sched.h>
#include <sys/resource.h>
#include <dirent.h>
#include <csignal>
#include <sys/prctl.h>
#include <sys/uio.h>
#include <ucontext.h>
#include <fcntl.h>
#include <GLES3/gl3.h>
#include <mutex>
#include <deque>
#include <map>
#include <memory>
#include <new>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

#include "libretro.h"   // from libretro-common, see README
#include "egl_context.h"
#include "dev_env.h"
#include "vk_context.h"
#include "screen_call.h"
#include "audio_out.h"
#include "achievements.h"
#include "netplay_server.h"
#include "upnp.h"
#include <sys/system_properties.h>
#include "hitch_monitor.h"
#include "sound_join.h"
#include "speed_hold.h"
#include "tap_hold.h"
#include "replay_frames.h"
#include "quiet_run.h"
#include "wide_words.h"

// In a netplay room every player's game must take the same inputs at the same input count, so anything that
// runs, skips or repeats frames on one side only is refused while one is on: loading a state, Reset, rewind,
// fast-forward, slow motion, frame advance, cheat changes and the GameShark button (2026-11-10).
static std::atomic<bool> g_netplay{false};
// Netplay pause notices (2026-11-10): while in a room, a thread sends the room [5, player, paused] every 0.5 s and at
// once on a change, so the others can say who paused (their games wait for this player's input meanwhile).
static std::thread g_npPauseThread;
static std::atomic<bool> g_npPauseRun{false};
static std::atomic<bool> g_npPausedNow{false};
static std::mutex g_npPauseMutex;
static std::condition_variable g_npPauseCv;
// The paused player (1-4) the core last heard from the room, 0 = none.
static std::atomic<int> g_netplayPausedBy{0};
// This game's player (1-4, 0 = not in a room), and the room's list of players: "1|name|ping ms;2|..." (netplayPlayers).
static std::atomic<int> g_npPlayer{0};
// The room's input delay in frames, from its list of players (a joiner; the host asks its room), 0 = not known.
static std::atomic<int> g_npDelay{0};
static std::mutex g_npRosterMutex;
static std::string g_npRoster;
// The name the others see: N64_NETPLAY_NAME, else the device model (Build.MODEL's ro.product.model).
static std::string npName() {
    if (const char* n = getenv("N64_NETPLAY_NAME")) if (*n) return cutUtf8(n, 40);
    char m[PROP_VALUE_MAX] = "";
    __system_property_get("ro.product.model", m);
    return *m ? cutUtf8(m, 40) : "Player";
}
// A Java string from bytes that should be UTF-8 but may not be (a room's player names, a preset's text, librashader's
// errors, a driver's name): through UTF-16 (utf16.h), since NewStringUTF takes only modified UTF-8 (code audit 3, M14).
static jstring toJava(JNIEnv* env, const std::string& s) {
    std::u16string out = utf8To16(s.c_str());
    return env->NewString(reinterpret_cast<const jchar*>(out.data()), (jsize)out.size());
}
static void npPauseStop();
static void npPauseStart(const char* np) {
    // One a process: a thread still running (a start that failed before this guard was there) would end the app when
    // assigned over (code audit 3, M11).
    npPauseStop();
    std::string s(np);
    size_t c2 = s.rfind(':'), c1 = c2 == std::string::npos ? c2 : s.rfind(':', c2 - 1);
    if (c1 == std::string::npos) return;
    std::string host = s.substr(0, c1), port = s.substr(c1 + 1, c2 - c1 - 1);
    int player = atoi(s.c_str() + c2 + 1) - 1;
    if (player < 0 || player > 3) return;
    addrinfo hints{}, *res = nullptr;
    hints.ai_socktype = SOCK_DGRAM;
    if (getaddrinfo(host.c_str(), port.c_str(), &hints, &res) != 0 || !res) { joeyLog(ANDROID_LOG_ERROR, "joey64host", "netplay: pause notices: can't resolve %s", host.c_str()); return; }
    int fd = socket(res->ai_family, SOCK_DGRAM, 0);
    if (fd < 0 || connect(fd, res->ai_addr, res->ai_addrlen) != 0) { if (fd >= 0) close(fd); freeaddrinfo(res); return; }
    freeaddrinfo(res);
    g_npPauseRun = true;
    g_npPlayer = player + 1;
    { std::lock_guard<std::mutex> rl(g_npRosterMutex); g_npRoster.clear(); }
    const std::string name = npName();
    g_npPauseThread = std::thread([fd, player, name] {
        // Each notice carries a sequence number and the room sends it straight back: a ping of the network alone (the
        // core's own replies wait for its next frame). Logged every 10 s: average, worst, and pings with no answer.
        using clk = std::chrono::steady_clock;
        uint32_t seq = 0, sent = 0, answered = 0;
        double sum = 0, worst = 0, smooth = -1; // smooth: the ping the others see (each answer moves it 1/4 of the way)
        clk::time_point sentAt[16], logAt = clk::now(), answeredAt{};
        std::unique_lock<std::mutex> lk(g_npPauseMutex);
        while (g_npPauseRun) {
            uint8_t b[64] = {5, (uint8_t)player, (uint8_t)(g_npPausedNow ? 1 : 0)};
            b[3] = seq >> 24; b[4] = seq >> 16; b[5] = seq >> 8; b[6] = (uint8_t)seq;
            // 0 (not known) once no answer came for 3 s (2026-11-15): over the internet a joiner's ping stayed at its
            // last figure for whole games, and the room counted it in the input delay; with 0 it uses its own TCP figure
            // Dev N64_NETPLAY_PING_OFF=1: always 0, as a joiner whose pings go unanswered (tests the room's list fallback)
            static const bool pingOff = getenv("N64_NETPLAY_PING_OFF") && atoi(getenv("N64_NETPLAY_PING_OFF")) != 0;
            const bool fresh = !pingOff && smooth >= 0 && clk::now() - answeredAt < std::chrono::seconds(3);
            const int pms = fresh ? std::min(65535, (int)(smooth + 0.5)) : 0;
            b[7] = (uint8_t)(pms >> 8); b[8] = (uint8_t)pms;
            b[9] = (uint8_t)name.size(); memcpy(b + 10, name.data(), name.size());
            sentAt[seq % 16] = clk::now();
            (void)!send(fd, b, 10 + name.size(), 0);
            ++seq; ++sent;
            // the next notice in 0.5 s, or at once when the pause changes; echoes are read every 5 ms meanwhile, so
            // a ping is timed to within 5 ms (reading only after the 0.5 s wait timed the wait itself)
            const bool was = g_npPausedNow;
            const auto next = clk::now() + std::chrono::milliseconds(500);
            while (g_npPauseRun && clk::now() < next && g_npPausedNow == was) {
                g_npPauseCv.wait_for(lk, std::chrono::milliseconds(5));
                uint8_t r[512];
                ssize_t n;
                while ((n = recv(fd, r, sizeof r, MSG_DONTWAIT)) >= 2) {
                    if (r[0] == 7) { // the room's list of players
                        std::string out; size_t k = 2;
                        for (int i = 0; i < r[1] && k + 4 <= (size_t)n; i++) {
                            int p = r[k], ping = r[k + 1] << 8 | r[k + 2]; size_t l = r[k + 3];
                            if (k + 4 + l > (size_t)n) break;
                            if (!out.empty()) out += ';';
                            // The name as the room sent it, with the list's own separators and control bytes made spaces
                            // (code audit 3, M14: "x;3|Name|5" would read as another player).
                            std::string name((const char*)r + k + 4, l);
                            for (char& ch : name) if (ch == ';' || ch == '|' || (unsigned char)ch < 0x20) ch = ' ';
                            out += std::to_string(p + 1) + "|" + name + "|" + std::to_string(ping);
                            k += 4 + l;
                        }
                        if (k < (size_t)n) { // after the players: the room's input delay (rooms from 2026-11-10 on)
                            int dl = r[k];
                            if (dl != g_npDelay.exchange(dl)) joeyLog(ANDROID_LOG_INFO, "joey64host", "netplay: input delay %d", dl);
                        }
                        std::lock_guard<std::mutex> rl(g_npRosterMutex);
                        // the names only: pings change every second
                        auto names = [](const std::string& s) { std::string o; size_t a = 0;
                            while (a < s.size()) { size_t e = s.find(';', a); if (e == std::string::npos) e = s.size();
                                std::string x = s.substr(a, e - a); o += x.substr(0, x.rfind('|')) + ";"; a = e + 1; }
                            return o; };
                        if (names(out) != names(g_npRoster)) joeyLog(ANDROID_LOG_INFO, "joey64host", "netplay: players %s", out.c_str());
                        g_npRoster = out;
                        continue;
                    }
                    if (r[0] != 5 || n < 7) continue;
                    uint32_t s = (uint32_t)r[3] << 24 | (uint32_t)r[4] << 16 | (uint32_t)r[5] << 8 | r[6];
                    if (seq - s > 16) continue; // too old to time
                    double ms = std::chrono::duration<double, std::milli>(clk::now() - sentAt[s % 16]).count();
                    sum += ms; if (ms > worst) worst = ms; ++answered;
                    smooth = smooth < 0 ? ms : smooth + (ms - smooth) / 4;
                    answeredAt = clk::now();
                }
            }
            if (clk::now() - logAt >= std::chrono::seconds(10)) {
                joeyLog(ANDROID_LOG_INFO, "joey64host", "netplay: ping %.1f ms (worst %.1f), %u of %u pings unanswered",
                        answered ? sum / answered : 0.0, worst, sent > answered ? sent - answered : 0, sent);
                sum = worst = 0; sent = answered = 0; logAt = clk::now();
            }
        }
        uint8_t b[3] = {5, (uint8_t)player, 0};
        (void)!send(fd, b, 3, 0);
        close(fd);
    });
}
static void npPauseStop() {
    if (!g_npPauseThread.joinable()) return;
    { std::lock_guard<std::mutex> lk(g_npPauseMutex); g_npPauseRun = false; }
    g_npPauseCv.notify_all();
    g_npPauseThread.join();
    g_npPlayer = 0; g_npDelay = 0;
    std::lock_guard<std::mutex> rl(g_npRosterMutex); g_npRoster.clear();
}

// Dev env N64_LOG_ERR=1 logs info at error level, for devices whose logd drops everything
// below error (Retroid Pocket Duo).
#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64host", __VA_ARGS__)
#define LOGE(...) joeyLog(ANDROID_LOG_ERROR, "joey64host", __VA_ARGS__)
#include "companion.h"

// vru.cpp: the Voice Recognition Unit (Hey You, Pikachu!)
void vruAttach(void* coreHandle, const char* systemDir);
void vruDetach();
int vruMicAsks();
void vruGameLoading();
std::string vruStateWords();
void vruStateLoaded(const uint8_t* data, size_t size);

namespace {

struct Core {
    void* handle = nullptr;
    void (*init)();
    void (*deinit)();
    void (*get_system_av_info)(retro_system_av_info*);
    void (*set_environment)(retro_environment_t);
    void (*set_video_refresh)(retro_video_refresh_t);
    void (*set_audio_sample)(retro_audio_sample_t);
    void (*set_audio_sample_batch)(retro_audio_sample_batch_t);
    void (*set_input_poll)(retro_input_poll_t);
    void (*set_input_state)(retro_input_state_t);
    void (*set_controller_port_device)(unsigned, unsigned);
    bool (*load_game)(const retro_game_info*);
    bool (*load_game_special)(unsigned, const retro_game_info*, size_t); // 64DD disks; optional
    void (*unload_game)();
    void (*run)();
    void* (*get_memory_data)(unsigned);
    size_t (*get_memory_size)(unsigned);
    void (*cheat_reset)();
    void (*cheat_set)(unsigned, bool, const char*);
    bool (*unserialize)(const void*, size_t);
    size_t (*serialize_size)();
    bool (*serialize)(void*, size_t);
    void (*reset)();
} core;

std::string g_systemDir, g_saveDir;
uint64_t g_romHash = 0; // FNV-1a of the ROM as the user has it, set before the emulation thread starts
std::string g_ddCart; // a 64DD disk's cartridge (NativeBridge.setDdCart), "" = the disk alone
std::string g_diskHash; // a 64DD disk's RetroAchievements hash (NativeBridge.setDiskHash), "" for a cartridge
// The core's smart-sync CPU waits on the GPU so far (joey64_rdp_waits; null on an older core).
static unsigned (*g_rdpWaits)() = nullptr;
// Whether the core has pictures the GPU is still drawing (joey64_rdp_drawing; null on an older core).
static int (*g_rdpDrawing)() = nullptr;
// Nanoseconds the core has waited for the GPU so far (joey64_rdp_wait_ns; null on an older core), for the stats line.
static uint64_t (*g_rdpWaitNs)() = nullptr;
// Nanoseconds the game has waited for code and shaders to be prepared so far (joey64_prepare_ns; null on an older core).
static void (*g_prepareNs)(uint64_t out[3]) = nullptr;
// The part of g_rdpWaitNs spent waiting for a free render pass slot (joey64_rdp_slot_wait_ns; null on an older core).
static uint64_t (*g_slotWaitNs)() = nullptr;
// The GPU's own time on the RDP's render passes so far (joey64_rdp_gpu_ns, counted while N64_GPU_TIME=1, which the
// host sets where the driver has hostQueryReset unless the env says otherwise, audit 0.2.13 S4; null on an older core). Low-end work 2026-12-05: the stats line says
// how long the GPU took to draw a frame, so a player's log tells a GPU-bound device (Mali-G52, Adreno 610: one 24 ms
// read-back wait a frame) from a CPU-bound one. 0 where the driver lacks hostQueryReset (Vulkan 1.1 Malis, PowerVR).
static uint64_t (*g_rdpGpuNs)() = nullptr;
// The core's pipeline compiles: running now (low 16 bits) and finished so far (joey64_rdp_compiling; null on an older
// core), for the GPU trial: no picture while the driver still compiles isn't a failed driver (2026-12-01).
static uint64_t (*g_rdpCompiling)() = nullptr;
static int64_t coreCompiles() { return g_rdpCompiling ? (int64_t)g_rdpCompiling() : -1; }
// Renderers the core has made so far (null on an older core): up by one, new threads wait to be moved (splitBigCores).
static uint32_t (*g_rdpRenderers)() = nullptr;
// 1: the core plays on at the resolution it has until a new one's shaders are built. 0: it changes at once, for
// fast-forward's steps down, which measure the speed right after. Null on an older core, which always changes at once.
static void (*g_rdpSwitchWait)(int) = nullptr;
// Changes of resolution made so far, and the scale of the picture being handed over, across | down << 4 (null on an older core).
static int (*g_rdpSwitchPending)() = nullptr;
static uint32_t (*g_rdpSwitches)() = nullptr;
static uint32_t (*g_rdpPictureScale)() = nullptr;
// The texture pack while the game runs: another one, on or off, and how it stands (null on an older
// core, where a pack changes only when a game starts). Each ask has a number; g_packAsked is the last one's.
static uint32_t (*g_packSet)(const char*, const char*, unsigned) = nullptr;
static uint32_t (*g_packShow)(int) = nullptr;
static void (*g_packState)(uint32_t*) = nullptr;
static std::atomic<uint32_t> g_packAsked{0};
static std::atomic<bool> g_packRedraw{false}; // asked for while paused: the picture on screen is drawn again with it
// The same for a video setting changed while paused: a new resolution, or a filter (redrawPaused).
static std::atomic<bool> g_lookRedraw{false};
// How the last ask went: 0 none yet, 1 waits or is being drawn, 2 on screen, 3 it can't be done here (the game shows it when it goes on).
enum LookRedraw { LookNone = 0, LookWaits = 1, LookShown = 2, LookCant = 3 };
static std::atomic<int> g_lookDrawn{LookNone};
// The picture the game was paused on, while the one on screen is a few frames past it (redrawPaused): a save's picture until
// the game draws its next. Empty when the one on screen is it. [gone]: another state was loaded or the game was reset since, so
// neither fits, and a save goes without a picture. Emulation thread only.
static struct PausedShot {
    std::vector<uint8_t> data; unsigned w = 0, h = 0; bool gone = false;
    bool aside() const { return gone || !data.empty(); }
    void drop() { if (aside()) { *this = {}; gone = true; } }
} g_pausedShot;
// The paused picture was drawn again (redrawPaused) and is still on screen. The first frame after Resume is from the state of
// before: its picture is the old pack's or resolution's once more, so it isn't shown (stands, in the run loop). A copy of the
// one on screen stays the host's until the game's next. Emulation thread. N64_RESUME_FIRST=1 (dev): shown as before.
bool g_redrawnStands = false;
// Counts the times the game went on: a paused picture still being drawn then answers for a pause that is over (redrawPaused).
static std::atomic<uint32_t> g_pausesOver{0};
// The core's Preparing graphics wait (joey64_rdp_prepare: done, total, state; joey64_rdp_prepare_skip; null on an older
// core), for the window over the game's first start after a shader-changing update (prepgfx mockup 2026-12-07).
static uint64_t (*g_rdpPrepare)() = nullptr;
static void (*g_rdpPrepareSkip)() = nullptr;
// Thread item 1 (2026-12-11): the core's GPU-wait spin, set while running (N64_SPIN_SHORT); null in an older core.
static void (*g_rdpSetSpin)(unsigned) = nullptr;
// Whether the core gave up on the GPU: 0 no, 1 a submit was refused, 2 a wait ran out (joey64_rdp_gpu_lost; null in an
// older core, whose wait then has no end).
static int (*g_rdpGpuLost)() = nullptr;
// The record of the last GPU work for the log when the GPU is lost (joey64_gpu_note_*; null in an older core): the frame
// about to run, and the text (length written; the last argument: Vulkan itself said the device was lost).
static void (*g_gpuNoteFrame)(uint32_t) = nullptr;
static int (*g_gpuNoteWrite)(char*, int, int) = nullptr;
// Dev: the core's joey64_rdp_settle (waits until RDRAM holds everything the RDP drew), for N64_HASH_RAM.
static void (*g_rdpSettle)() = nullptr;
// One border for the whole play, the same in every scene (2026-12-08): a game we measured gets its border from
// assets/gametrim.tsv (NativeBridge.setTrimFixed); any
// other gets no crop: every crop is a measured and checked row, never worked out at run time. The core's area follows
// the game's VI: Pokemon Stadium 2 blanks the screen (VI area H 0..0) at every screen change and the core waits 20
// pictures before it reports the area again, so the picture showed uncut and then zoomed in each time (player video,
// 2026-12-08).
static std::atomic<bool> g_trimFixed{false};
static std::atomic<int> g_trimFix[4] = {};
static void readViTrim() {
    static const bool off = getenv("N64_VI_TRIM") && *getenv("N64_VI_TRIM") == '0';
    int t[4] = {0, 0, 0, 0};
    if (!off && g_trimFixed.load(std::memory_order_acquire))
        for (int i = 0; i < 4; ++i) t[i] = g_trimFix[i].load(std::memory_order_relaxed);
    std::atomic<int>* v = Display::viTrim();
    for (int i = 0; i < 4; ++i) if (v[i].load() != t[i]) v[i].store(t[i]);
}
bool g_coreInited = false; // retro_init ran and retro_deinit hasn't (loadCore, the emulation thread's end)
std::string g_tpakRom, g_tpakSave; // the Transfer Pak subsystem's Game Boy game and save: the first player's that has one, "" = none
std::string g_tpakRoms[4], g_tpakSaves[4]; // each port's (NativeBridge.setTransferPak), "" = none

// A 64DD disk image by its extension (MainActivity unpacks disks under their own name for this).
static bool isDiskPath(const char* p) {
    std::string s(p);
    size_t dot = s.rfind('.');
    if (dot == std::string::npos) return false;
    std::string ext = s.substr(dot + 1);
    for (auto& c : ext) c = (char)tolower((unsigned char)c);
    return ext == "ndd" || ext == "d64";
}
retro_hw_render_callback g_hw{};
bool g_hwRequested = false;
// Renderer chosen before loadGame: Vulkan = parallel-RDP/RSP, otherwise GLES3 = GLideN64.
bool g_vulkan = false;
const retro_hw_render_context_negotiation_interface_vulkan* g_negotiation = nullptr;
retro_system_av_info g_av{};

// Core options. Defaults from the core, overrides here.
// M3's profile DB will fill g_optionOverrides per ROM hash + GPU.
std::unordered_map<std::string, std::string> g_options;
std::unordered_map<std::string, std::string> g_optionOverrides = {
    // The core defaults this to True on GLES; standalone GLideN64 defaults to off. Legacy blending
    // drops blend modes the shader blender handles, e.g. Mario Tennis's player select disappears.
    {"mupen64plus-EnableLegacyBlending", "False"},
};
std::atomic<bool> g_optionsDirty{true};

EglContext g_egl;
VkContext g_vk;
#ifdef JOEY64_LS_PILOT
using InterpPair = unsigned (*)(unsigned, void (*)(const retro_vulkan_image*, unsigned));
static InterpPair configureInterp = nullptr;
static int (*interpGpuFull)() = nullptr;
static void (*nextPicture)(void (*)(const retro_vulkan_image*, unsigned)) = nullptr;
#endif
AudioOut g_audio;
// The core's RETRO_ENVIRONMENT_SET_AUDIO_BUFFER_STATUS_CALLBACK (its automatic frame skip, N64_FRAMESKIP=2): told the
// audio ring's fill each frame after the audio wait; not called while fast-forwarding, benchmarking, paused or rewinding,
// and told inactive in slow motion.
retro_audio_buffer_status_callback_t g_audioStatusCb = nullptr;
std::mutex g_surfaceMutex;
ANativeWindow* g_pendingWindow = nullptr;
// The window the game is leaving gets a black picture first. Asked for ahead of the next window (surfaceBlack), and due once
// that window is published, so the two are always taken together. Under g_surfaceMutex.
bool g_blackAsked = false, g_blackDue = false;
std::atomic<bool> g_surfaceChanged{false};
std::atomic<bool> g_surfaceResized{false};
// setSurface(null) waits (bounded) until the emulation thread has let go of the old window (code audit 3, p5 L2):
// asked counts setSurface calls, done is the last one applySurfaceIfChanged attached; both under g_surfaceMutex.
uint64_t g_surfaceAsked = 0, g_surfaceDone = 0;
std::condition_variable g_surfaceCv;

std::thread g_thread;
std::atomic<bool> g_running{false}, g_paused{false};

// A core stuck in one frame (Thor 2026-11-13, Cruis'n USA from a RetroArch state: 2 min in parallel-RSP, never back to
// this loop) can't be stopped, so stop() waits for it only so long, then leaves it and turns its thread down.
std::atomic<int64_t> g_runSince{0};     // steady ms when the current retro_run began, 0 outside one
std::atomic<pid_t> g_emuTid{0};         // the emulation thread, for turning a stuck one down
std::atomic<bool> g_coreStuck{false};   // stop() gave up on it: this process can't run a game again
std::mutex g_threadEndMutex;
std::condition_variable g_threadEndCv;
bool g_threadEnded = true;              // under g_threadEndMutex
LateStop g_lateStop;                    // under g_threadEndMutex: the last stop(), then stopLeft()
static int64_t steadyMs() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
}
static void (*rg353pLaunch)(unsigned) = nullptr;
static std::atomic<bool> rg353pPending{false};
static bool rg353pExact();
// The core asked to shut down (RETRO_ENVIRONMENT_SHUTDOWN): it could not start the game; MainActivity polls it.
std::atomic<bool> g_coreShutDown{false};
// Emulation thread, reset at load. Frame counters can include a previous game. A refused
// start returns from retro_run with shutdown set and no CPU frame to inspect.
bool g_coreRan = false;
namespace freeze { extern int (*cpuProbe)(uint32_t*, int); } // the core's joey64_cpu_probe, below
// Automatic widescreen's changes to the game's memory (setWideCamera, before the game starts): all of them, and only while
// the memory holds the value each is changed from. Put back word by word (wide_words.h, WideSet).
static WideSet g_wideCamera;
static uint32_t g_wideBase = 0x80000000u; // where the game runs the memory's first byte from (loadGame)
static ChangeWait g_wideWait;             // a change in play that waits for the game to leave the code it changes
static WideAside g_wideAside;             // a cheat writes one of the words: they are the game's own (applyCheats)
static void (*g_codeChanged)(uint32_t, unsigned) = nullptr; // the core's joey64_code_changed: instructions among them
// The memory as words in the host's order, when there are words to change in it.
static uint32_t* wideRam() {
    if (g_wideCamera.words.empty() || !g_codeChanged || g_wideAside.aside) return nullptr;
    auto* ram = static_cast<uint32_t*>(core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM));
    return ram && g_wideCamera.fits(core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM)) ? ram : nullptr;
}
// The words are about to change ([own]: ours back to the game's) and the game stands between two that belong together
// (wide_words.h): the change waits. [live]: the CPU itself stands there.
static bool wideWait(bool own, bool* live = nullptr) {
    if (!g_coreRan || g_coreShutDown || g_wideCamera.spans.empty()) return false;
    const uint32_t* ram = wideRam();
    if (!ram || !(own ? g_wideCamera.anyOurs(ram) : g_wideCamera.allOwn(ram))) return false;
    uint32_t v[6] = {}; // PC, Status, two of the MI's, return address, exception address (an older core gives four)
    const int n = freeze::cpuProbe ? freeze::cpuProbe(v, 6) : 0;
    const uint32_t regs[3] = {v[0], n >= 6 ? v[4] : 0, n >= 6 ? v[5] : 0};
    if (live) *live = n >= 1 && wideLive(g_wideCamera.spans, v[0], regs[2], n >= 2 ? v[1] : 0, g_wideBase);
    return wideBetween(ram, core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM) / 4, g_wideCamera.spans, regs, 3, g_wideBase);
}
// The words changed; none when there was nothing to change. [quiet]: the game doesn't run before they are changed back, so
// compiled code stays.
static std::vector<size_t> wideWords(bool own, bool quiet = false) {
    uint32_t* ram = wideRam();
    if (!ram) return {};
    const std::vector<size_t> which = g_wideCamera.pick(ram, own);
    g_wideCamera.write(ram, which, own);
    if (!quiet) for (size_t i : which) g_codeChanged(g_wideCamera.words[i].addr, 4);
    return which;
}
static int (*g_wideDown)() = nullptr; // the core's joey64_wide_down: the game draws a wide picture itself (an option of its own)
static bool runCoreFrame() {
    g_runSince = steadyMs();
    static bool said = false;
    // While the game's own widescreen camera is on, nothing is widened, so the game has its own words back.
    // They go back for a cheat that writes one of them too, before the core gets it.
    const bool own = g_wideWait.towards(g_wideDown && g_wideDown(), g_wideAside.back);
    bool live = false;
    const bool between = wideWait(own, &live);
    if (!g_wideWait.hold(live, between)) {
        const size_t changed = wideWords(own).size();
        if (changed) {
            if (g_wideWait.frames) LOGI("automatic widescreen: the change waited %d frames, the game was in the code it changes", g_wideWait.frames);
            if (own) LOGI("automatic widescreen: %s, the game's own words are back", g_wideAside.back ? "a cheat changes the same memory" : "the game's own camera is wide");
            else if (!said) { said = true; LOGI("automatic widescreen: the game's sides are widened, %zu words", changed); }
        }
        g_wideWait.done();
    }
    // Dev: N64_HANG_TEST=<frames> spins in the frame once that many have run, as a stuck core does (the stop time limit's
    // check). Read through DevEnv, so the debug ENV broadcast can start it mid-game in a play that is recorded (an --es env
    // start is a dev start, which records no session): N64_HANG_TEST=1 hangs the next frame.
    static DevEnv eHang("N64_HANG_TEST");
    static long frames = 0;
    ++frames;
    if (const char* h = eHang.get()) {
        const long hangAt = atol(h);
        if (hangAt > 0 && frames >= hangAt) { LOGE("hang test: the core stops in this frame for good"); for (volatile unsigned x = 0;; x++) {} }
    }
    // ad57eebf opens parallelRomOpen on the first retro_run coroutine switch.
    const bool rg353p = rg353pPending.load() && rg353pPending.exchange(false) && rg353pLaunch && rg353pExact();
    if (rg353p) rg353pLaunch(1);
    if (g_gpuNoteFrame) g_gpuNoteFrame((uint32_t)frames);
    core.run();
    if (rg353p) rg353pLaunch(0);
    g_runSince = 0;
    if (!g_coreRan) {
        if (g_coreShutDown) return false;
        g_coreRan = true;
    }
    // Dev (2026-12-06, texture pack check layer 2): N64_PAUSE_AT=<frame> pauses after that many frames from boot, the
    // picture left on screen, so GLideN64 and parallel-RDP can be screenshotted at the same emulated frame (with
    // N64_PRESS_SCRIPT for presses on fixed frames).
    static const long pauseAt = getenv("N64_PAUSE_AT") ? atol(getenv("N64_PAUSE_AT")) : 0;
    static long runs = 0;
    if (pauseAt > 0 && !g_paused && ++runs >= pauseAt) {
        static bool done = false;
        if (!done) { done = true; g_paused = true; LOGI("pause at frame %ld (N64_PAUSE_AT)", pauseAt); }
    }
    return true;
}
// Frame advance (the hotkey): frames still to run while paused, one per press.
std::atomic<int> g_stepFrames{0};
std::mutex g_pauseMutex;
std::condition_variable g_pauseCv;
// Fast-forward: vsync off, audio dropped, emulation capped at the chosen speed (lower while the
// N64_THERMAL_GOV=1 governor says so: thermal.h).
std::atomic<bool> g_fastForward{false};
// The user's fast-forward speed (Controls > Hotkeys > Fast-forward), or Adaptive's from the trigger, in
// percent of normal; the thermal cap still applies on top. 0: no limit.
std::atomic<int> g_ffSpeedPct{400};
constexpr double kFfNoLimit = 1000; // the speed No limit aims at: never reached, so the resolution steps down while that helps
// Settings › Audio's Fast-forward sound: 0 mute (as before), 1 quieter (half the loudness), 2 full.
std::atomic<int> g_ffSound{0};
std::atomic<bool> g_keepPitch{false}; // Settings › Audio › Keep pitch: that sound keeps its pitch
// The speed fast-forward runs at now (speed setting under the thermal cap), for its sound.
std::atomic<double> g_ffSpeedNow{1.0};
// Slow motion (Slow motion and Rewind mockup, 2026-11-08): percent of full speed, 0 = off. Its sound
// goes through writeFast at that speed (slower and lower), as Settings › Audio's Fast-forward sound says.
std::atomic<int> g_slowPct{0};
// The speed slow motion runs at this frame (0: not slowed), for the audio callbacks.
std::atomic<double> g_slowNow{0.0};
// Netplay catch-up: the core asks (RETRO_ENVIRONMENT_SET_FASTFORWARDING_OVERRIDE, every input poll) to run fast while
// this player is behind the lead and holds more input than the room's buffer target. It is a full fast-forward in
// RetroArch; here it is a gentle trim (kCatchUpSpeed, like RMG-K's netplay), so the game and its sound only speed up
// a little: the sound is resampled at that speed (pitch a little higher), so the audio wait (kept: without it the
// ring ran dry, RG 476H 8-23 underruns per 5 s against 0-4) lets frames come that much sooner; the speed cap runs at
// that speed and the panel is unthrottled so vsync doesn't hold it at 60. Only in a netplay room; the host ignored
// the request before.
std::atomic<bool> g_catchUpAsked{false};
std::atomic<double> g_catchUpNow{0.0}; // the speed catch-up runs at this frame (0: not catching up), for the audio callbacks
static const double kCatchUpSpeed = getenv("N64_CATCHUP_PCT") ? std::clamp(atoi(getenv("N64_CATCHUP_PCT")), 100, 400) / 100.0 : 1.05;
// Rewind (same mockup; rewind.h). Settings come from any thread and are applied on the emulation thread.
Rewind g_rewind;
// The state-request ring (state_ring.h): on when the game screen sets N64_STATE_RING=<dir> before the game starts.
StateRing g_stateRing;
std::atomic<bool> g_rewindCfgChanged{false}, g_rewindOnCfg{false};
std::atomic<int> g_rewindEveryCfg{2}, g_rewindMaxCfg{1800};
// The rewind hotkey is held; g_rewindActive: going back this frame (sound dropped, no achievements).
std::atomic<bool> g_rewindHeld{false}, g_rewindActive{false}, g_rewindAtOldest{false};
// Frames gone back since the rewind hotkey went down.
std::atomic<int> g_rewindBackFrames{0};
// Stats windows in which audio underruns don't grow the latency target: rewind (no sound) and slow motion
// (resampled) empty the ring, so the window after them starts from nothing (Thor: 8 underruns, target 20 -> 30 ms).
std::atomic<int> g_audioRefillWindows{0};
// Run-ahead (dev switch N64_RUNAHEAD=<frames> 1-4, measuring its cost first, on strong devices:
// 2026-11-09). Each frame: the real frame runs with its sound but not shown, its state is taken,
// the next frames run with the same buttons (the last one shown, no sound), and the state goes
// back. The game then answers a press that many frames sooner. g_raReplay: the extra frames read
// the buttons the real frame sampled (no new sample, so taps, turbo and macros count only real
// frames); g_raMute drops their sound; g_raHide: the real frame's picture isn't shown.
bool g_raReplay = false, g_raMute = false, g_raHide = false;
// The unseen, silent frames a Continue runs before it starts for real (runUnseen): not shown, not heard, no rumble, no
// press taken. The core is told only that nobody hears them (soundDropped), so it draws all a shown frame does.
bool g_unseen = false;
// This frame's sound goes nowhere: a frame advance step while paused, going back, run-ahead's extra frames, a Continue's
// unseen ones, and muted fast-forward or slow motion. The core reads it with GET_AUDIO_VIDEO_ENABLE. Not a benchmark's
// dropped sound: there the core does all its work.
bool soundDropped() {
    return g_paused || g_rewindActive || g_raMute || g_unseen || ((g_fastForward || g_slowNow.load() > 0) && g_ffSound.load() == 0);
}
// A frame of this run-ahead step that wasn't shown drew a new picture. If the shown one is then a repeat of it
// (repeat frames are skipped), that picture is the one to show: else games that draw 20-30 a second froze
// (Pokemon Snap showed nothing new, Mario Kart 64 7 frames a second; Thor 2026-11-09).
bool g_raFresh = false;
// The last run-ahead step's shown frame was presented (a new picture). The hidden real frame then runs the same
// emulated frame that one showed, so its new picture is the one on screen already: a repeat of it isn't presented
// again. Before (core runahead-state 27aa4c9, Thor 2026-11-10), Snap at 30 a second presented 60, every picture
// twice: the core skipped half the refreshes as repeats, and each skipped shown frame got the hidden one's picture.
bool g_raPrevShown = false;
// g_raState: run-ahead is taking or putting back its state (GET_SAVESTATE_CONTEXT answers RUNAHEAD_SAME_INSTANCE).
bool g_raState = false;
// g_rbState: netplay rollback is taking or putting back one of its states (GET_SAVESTATE_CONTEXT answers ROLLBACK_NETPLAY).
bool g_rbState = false;
// Preemptive frames (run-ahead's other method, N64_RA_METHOD=1): g_keptState: one of its kept states is taken or put back,
// the number of it (0-7), else -1. g_preSampled: the buttons and sticks of this step were read at its start and hold for all of it.
int g_keptState = -1;
constexpr int kKeptContext = 0x6400; // the core's KEPT_CONTEXT (libretro.c)
bool g_preSampled = false, g_preRan = false;
// g_rewindSave: the rewind recording is taking a moment. The core asks at each save (a call of our own with it): that one
// doesn't wait for the GPU, being taken every few frames and never written to a file. Every other save does.
bool g_rewindSave = false;
constexpr unsigned JOEY64_ENVIRONMENT_GET_REWIND_SAVE = RETRO_ENVIRONMENT_PRIVATE | 0x64;
// Dev lag probe (N64_LAG_PROBE=<frame>[/0]): presses N64 A for 20 frames from that many frames after N64_STATE
// loads (/0: no press, the baseline) and logs a hash of each shown frame around it, to count frames to a response.
int g_probeMask = 0;
// Benchmark (dev env N64_BENCH=1): no speed cap, vsync off, audio dropped, settings unchanged and every frame
// presented, so the counter shows how fast the game could run: the headroom a full-speed game has.
bool g_bench = false;
// parallel-RDP synchronous mode outside fast-forward. Async by default (sync makes the CPU wait for
// the GPU at every RDP sync: ~10 ms/frame in Snap on the Thor vs 2-4 ms); per game in loadGame.
bool g_rdpSync = false;
// Games whose CPU reads what the RDP drew and that break with async parallel-RDP: they stay synchronous
// in fast-forward too (async there gave black screens or the New Tetris halt). Set in loadGame.
bool g_ffKeepSync = false;
// GameShark codes, one cheat per string (its codes joined by any separator): applied after
// load_game, and again between frames when the Cheats page changes them (setCheats).
std::vector<std::string> g_cheats;
// The codes Hardcore keeps: the widescreen code (2026-11-16, option A; setHardcoreCodes). Under g_cheatsMutex.
std::vector<std::string> g_hcCheats;
std::mutex g_cheatsMutex;
std::atomic<bool> g_cheatsChanged{false};
// Core options changed while the game runs (Game settings from the pause menu): the UI thread queues
// them here and the emulation thread moves them into g_optionOverrides between frames, since it reads
// and writes that map itself (fast-forward) without a lock.
std::vector<std::pair<std::string, std::string>> g_liveOptions;
std::mutex g_liveOptionsMutex;
std::atomic<bool> g_liveOptionsChanged{false};
// Upscaling costs the GPU most of the fast-forward headroom (Odin 3 at 4x: Peach's Fury 1.5x, GoldenEye 1.03x).
constexpr const char* kUpscaleKey = FfUpscale::kUpscale;
// Picture rows for each N64 line, and how far Supersampling averages them: it only halves a factor that is even both ways.
static std::atomic<int> g_superSteps{0};
static void noteUpscale(UpscaleStep s) { Display::notePicture(s.across, s.down, g_superSteps); }
// The scale goes with each picture, not with the setting: while a new resolution waits for its shaders the pictures are still
// the old one's, and Integer scaling's Fill and Smart cut and sized them for the new one already.
static StartScale g_startScale; // the first picture's (resolutionAtStart)
static void noteImage() {
    static uint32_t said = 0;
    const uint32_t scale = g_rdpPictureScale();
    g_startScale.picture(scale);
    if (scale != said) { said = scale; LOGI("picture: drawn at %ux%u", scale & 15u, scale >> 4); }
    noteUpscale({(int)(scale & 15u), (int)(scale >> 4)});
}
static bool rg353pRead, rg353pInvalid;
static bool rg353pExact() {
    const auto it = g_optionOverrides.find(kUpscaleKey);
    return g_vulkan && !g_netplay && it != g_optionOverrides.end() && it->second == "1x";
}
// Fast-forward's steps down and the way back (ff_upscale.h).
static FfUpscale g_ffUpscale{g_optionOverrides};
static SettledScale g_settledScale; // for what goes with a resolution chosen in play (resolutionSettled)
static UpscaleStep drawnStep() {
    if (g_rdpPictureScale) { const uint32_t s = g_rdpPictureScale(); return {(int)(s & 15u), (int)(s >> 4)}; }
    const auto it = g_optionOverrides.find(kUpscaleKey);
    return upscaleStep(it != g_optionOverrides.end() ? it->second.c_str() : "1x");
}
// After each change of g_ffUpscale's: how the core may take the resolution, and the blit's part of the look.
static void ffUpscaleChanged() {
    if (g_rdpSwitchWait) g_rdpSwitchWait(g_ffUpscale.atOnce() ? 0 : 1);
    g_vk.setFfSharp(g_ffUpscale.sharp());
    g_optionsDirty = true;
}
// The core hasn't read the options yet, or the game is still drawn at the resolution before.
static bool resolutionPending() { return g_optionsDirty || (g_rdpSwitchPending && g_rdpSwitchPending()); }
// Before a frame: the look changes together with the resolution, which may have waited for its shaders since.
static void settleResolution() {
    const bool pending = resolutionPending();
    if (g_ffUpscale.settle(pending)) {
        ffUpscaleChanged();
        LOGI("fast-forward: %s", g_ffUpscale.sharp() ? "the sharp look is on with the lower resolution" : "the look is back with the resolution");
    }
    g_settledScale.tell(pending || g_ffUpscale.stepped(), drawnStep());
}
static void applyLiveOptions() {
    std::vector<std::pair<std::string, std::string>> next;
    {
        std::lock_guard<std::mutex> lk(g_liveOptionsMutex);
        next.swap(g_liveOptions);
        g_settledScale.take();
    }
    for (auto& [k, v] : next) {
        if (k == kUpscaleKey) g_startScale.changed();
        // During a fast-forward that stepped down: the new value is the one it restores. The same for the VI filters its
        // Sharp look holds off (settings audit 2026-12-10): set now they'd be lost when the look comes back.
        if (g_ffUpscale.live(k, v)) {
            ffUpscaleChanged();
            LOGI("option override (live, after fast-forward): %s = %s", k.c_str(), v.c_str());
            continue;
        }
        g_optionOverrides[k] = v;
        LOGI("option override (live): %s = %s", k.c_str(), v.c_str());
    }
    if (!next.empty()) g_optionsDirty = true;
}

// One parallel-RDP resolution level down for this fast-forward. False at 1x, with N64_FF_KEEP_UPSCALE=1, or off parallel-RDP.
static bool ffStepDown(bool drop = false) {
    static const bool keep = getenv("N64_FF_KEEP_UPSCALE") && atoi(getenv("N64_FF_KEEP_UPSCALE"));
    static const bool hurry = getenv("N64_FF_STEP_WAIT") && *getenv("N64_FF_STEP_WAIT") == '0';
    const UpscaleStep shown = drawnStep();
    if ((keep && !drop) || !g_vulkan || !g_ffUpscale.stepDown(shown, drop, hurry)) return false;
    g_startScale.changed();
    ffUpscaleChanged();
    if (!drop) LOGI("fast-forward: can't hold the speed at %s, stepping down to %s", upscaleName(shown).c_str(), g_optionOverrides[kUpscaleKey].c_str());
    return true;
}
// One level back up, after a step down that didn't make fast-forward faster.
static void ffStepUp() {
    const std::string now = upscaleName(drawnStep());
    const bool up = g_ffUpscale.stepUp();
    ffUpscaleChanged();
    if (up) LOGI("fast-forward: %s was no faster, back to %s; no more steps down this time", now.c_str(),
                 g_optionOverrides.count(kUpscaleKey) ? g_optionOverrides[kUpscaleKey].c_str() : "1x");
}
// Debug: RDRAM dump requested from the UI thread, written by the emulation thread between frames.
std::mutex g_dumpMutex;
std::string g_dumpPath;

// Per N64 port (Controls, Phase 4: up to four players).
constexpr int kPorts = 4;
std::atomic<int> g_buttons[kPorts] = {};
TapEdges g_tapEdges[kPorts]; // presses not yet seen by a poll, so sub-frame taps still register
int g_polledButtons[kPorts] = {};       // emulation thread only
std::atomic<int> g_analog[kPorts][2][2] = {};
int16_t g_preAnalog[kPorts][2][2] = {};  // the sticks as g_preSampled read them (emulation thread only)
// Controls extras' macros (mockup 2026-11-08): a run of presses per port, one step held for
// its frames, counted in polls (sampleButtons). Its buttons are added to the player's; a step with a
// stick direction takes over the N64 stick for its frames. Started and stopped from the UI thread.
struct MacroStepN { int mask; int sx, sy; int frames; };
struct MacroPlay {
    std::vector<MacroStepN> steps;
    bool repeat = false, stopping = false, active = false;
    size_t idx = 0;
    int left = 0;
};
std::mutex g_macroMutex;
MacroPlay g_macro[kPorts];
std::atomic<bool> g_macroAny{false};
bool g_macroStickOn[kPorts] = {};        // emulation thread only
int g_macroStick[kPorts][2] = {};
bool g_macroStickAny = false;
// Turbo (mockup 2026-11-08): per port, these bits repeat while held, so many presses a second
// (counted in polls, 60 a second); the Turbo hotkey turns it off for every port. Set from the UI thread.
std::atomic<int> g_turboMask[kPorts] = {};
std::atomic<int> g_turboSpeed[kPorts] = {};
std::atomic<bool> g_turboOn{true};
int g_turboPolls[kPorts] = {};           // emulation thread only: polls since a turbo button went down
// Ports with a controller plugged in (bit per port), applied after load_game. Default: player 1 only.
std::atomic<int> g_portsPresent{1};
std::atomic<bool> g_portsChanged{false}; // set while a game runs: applied between frames

// The GameShark cartridge's button (hotkey, or the pause menu's Cheats). The core only exports libretro's
// functions, so its own event_set_gameshark can't be called; it runs a button code (88/89/A8/A9 writes,
// D8-DB tests) exactly like the plain code (80/81/A0/A1, D0-D3) while the button is down and skips it while
// up. So while it's held the core is given the plain codes instead (gameSharkHeld), between frames.
std::atomic<bool> g_gsButton{false};

// [line] with every button code's address made the plain one: "88123456 0001" -> "80123456 0001".
// Codes are 8 + 4 hex digits with any separators; only addresses (every other hex run) change.
std::string gameSharkHeld(const std::string& line) {
    std::string out = line;
    size_t i = 0;
    int run = 0;
    auto hex = [](char ch) { return (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F'); };
    while (i < out.size()) {
        if (!hex(out[i])) { ++i; continue; }
        size_t start = i;
        while (i < out.size() && hex(out[i])) ++i;
        if (run++ % 2 == 0 && i - start == 8) {
            char a = (char)toupper(out[start]), b = (char)toupper(out[start + 1]);
            const char* to = nullptr;
            if (a == '8' && b == '8') to = "80"; else if (a == '8' && b == '9') to = "81";
            else if (a == 'A' && b == '8') to = "A0"; else if (a == 'A' && b == '9') to = "A1";
            else if (a == 'D' && b == '8') to = "D0"; else if (a == 'D' && b == '9') to = "D1";
            else if (a == 'D' && b == 'A') to = "D3"; else if (a == 'D' && b == 'B') to = "D2";
            if (to) { out[start] = to[0]; out[start + 1] = to[1]; }
        }
    }
    return out;
}

uint32_t g_cheatLists = 0; // lists the core was given
// Gives the core the cheats in g_cheats, replacing what it had. On the emulation thread (or before it starts). False: not
// yet, one of them writes memory automatic widescreen has changed, which goes back first (WideAside); [now]: whatever is there.
// The list before it stays meanwhile, its button codes following the GameShark button.
bool applyCheats(bool now) {
    static std::vector<std::string> had; // the last list the core took, as the player has it, and the button then
    static bool hadHeld = false;
    std::lock_guard<std::mutex> lk(g_cheatsMutex);
    const bool held = g_gsButton.load(); // once: the whole list goes by one state of the button
    // A netplay room (settings audit 2026-12-10, N1/P1): no cheats, codes or GameShark button for any player, so every
    // player runs the same game. N64_ROOM_CHEATS=1 gives the old way (each player's own).
    const bool room = g_netplay && !(getenv("N64_ROOM_CHEATS") && atoi(getenv("N64_ROOM_CHEATS")) == 1);
    // RetroAchievements Hardcore: no cheats (and no GameShark button), whatever the list holds; only the widescreen code.
    const bool hardcore = !room && Cheevos::hardcore();
    std::vector<std::string> give;
    if (hardcore) give = g_hcCheats;
    else if (!room) give = g_cheats;
    const bool coded = wideCoded(g_wideCamera.words, give), was = g_wideAside.aside;
    const uint32_t* ram = coded ? wideRam() : nullptr;
    const bool take = g_wideAside.take(coded, ram && g_wideCamera.anyOurs(ram), now);
    if (!take) {
        if (had.empty() || held == hadHeld || hardcore) return false;
        give = had;
    }
    if (take && coded && !was) {
        g_rewind.clear(); // its moments have the wide words in
        LOGI("automatic widescreen: a cheat changes the same memory, the game's sides stay as they are");
    }
#ifdef JOEY64_LS_PILOT
    g_vk.invalidateGeneration();
#endif
    core.cheat_reset();
    ++g_cheatLists;
    had = hardcore ? std::vector<std::string>() : give;
    hadHeld = held;
    if (room) {
        LOGI("cheats: %zu not used in a netplay room", g_cheats.size());
        return true;
    }
    for (size_t i = 0; i < give.size(); ++i) {
        const std::string line = held && !hardcore ? gameSharkHeld(give[i]) : give[i];
        core.cheat_set((unsigned)i, true, line.c_str());
        if (hardcore) LOGI("Hardcore keeps widescreen code: %s", line.c_str());
        else LOGI("cheat %zu: %s", i, line.c_str());
    }
    if (hardcore) LOGI("cheats: %zu not used in Hardcore", g_cheats.size() > g_hcCheats.size() ? g_cheats.size() - g_hcCheats.size() : 0);
    else if (give.empty()) LOGI("cheats: none");
    return take;
}

void applyPorts() {
    int m = g_portsPresent.load();
    for (unsigned p = 0; p < (unsigned)kPorts; ++p)
        core.set_controller_port_device(p, (m >> p) & 1 ? RETRO_DEVICE_JOYPAD : RETRO_DEVICE_NONE);
    LOGI("controller ports present: 0x%x", m);
}
unsigned g_lastW = 0, g_lastH = 0;
int g_statRuns = 0, g_statPresents = 0, g_statDupes = 0; // emulation thread only
double g_statRunMs = 0, g_statWaitMs = 0;                 // time in retro_run / beginFrame
// run split (report idea 2, 2026-11-16): retro_run (emulation), endFrame (present), and the core's GPU waits inside it
double g_statEmuMs = 0, g_statPresentMs = 0, g_statFenceMs = 0; // fence: our frame-fence waits inside retro_run
double g_statAudioWaitMs = 0;                             // audio sync before each frame
// Hitches: the slowest frame (beginFrame + retro_run + endFrame; no speed cap, audio wait or pause) and the
// frames over 33 ms, which skip a frame even at normal speed: what averages hide, such as a shader compile.
double g_statSlowestMs = 0; int g_statSlowFrames = 0;
// Settings › On screen's frame times graph: each frame's work (noteFrameTime: acquire, emulation and
// present, without the speed cap's or audio's waits; GLideN64's includes its vsync wait), the last
// kFrameRing of them. Written by the emulation thread, read by the UI (a torn read bends one bar).
// The time between frames was tried first: on the Thor's 120 Hz screen audio sync spreads it 8-37 ms
// at full speed, so half the bars looked slow while no frame was.
constexpr uint32_t kFrameRing = 128;
float g_frameRing[kFrameRing];
std::atomic<uint32_t> g_frameRingCount{0};

// Send reports (reports/ in the app): the whole run's numbers, read by sessionStats when the session ends.
// Frame times as a histogram of 1 ms buckets (the last holds 99 ms and more) for the 95th and 99th
// percentiles; the stats window's underruns, poll->display latency and thermal readings added up.
// Written by the emulation thread; a read from the UI thread that tears is off by a frame.
constexpr int kSessBuckets = 100;
std::atomic<uint32_t> g_sessFrameHist[kSessBuckets];
std::atomic<uint32_t> g_sessSlowFrames{0};
// Single frame producer. Only the session reporter consumes the interval peak.
std::atomic<uint32_t> g_intervalHitchUs{0};
static std::atomic<int> g_sessionGpuUs{-1};
std::atomic<int> g_sessUnderruns{0}, g_sessLatWindows{0}, g_sessThermalMax{-1}, g_sessGovernorDrops{0};
std::atomic<double> g_sessLatSum{0}, g_sessLatMax{0};
std::atomic<float> g_sessHeadroomMax{-1};
std::chrono::steady_clock::time_point g_loadStart;   // loadGame's start, for the time to the first frame
std::atomic<double> g_firstFrameMs{-1};
std::atomic<int> g_sessInterpreter{-1};             // the CPU core loadGame chose: 1 interpreter, 0 dynarec
int g_sessStatWindows = 0;                          // stats windows since the load (the first two aren't counted)
std::mutex g_sessSoundMutex;                         // written once per stats window, read by sessionStats
soundstats::Session g_sessSound;

// Every game starts its numbers at nothing. A quit to the library keeps the process (only a switch, a restart or a stuck
// core starts a fresh one), and these were never reset: each later game in the process reported the totals of every game
// before it (report 1326, RP5, Pokemon Stadium 2: 22072, 22074, 22078, 22148 underruns in four sessions of 112-950 s,
// the one bad play's 22 thousand carried along; its plays from a restart had 0).
void resetSessionStats() {
    for (auto& b : g_sessFrameHist) b.store(0, std::memory_order_relaxed);
    g_sessSlowFrames = 0; g_intervalHitchUs = 0;
    g_sessionGpuUs = -1;
    g_sessUnderruns = 0; g_sessLatWindows = 0; g_sessThermalMax = -1; g_sessGovernorDrops = 0;
    g_sessLatSum = 0; g_sessLatMax = 0; g_sessHeadroomMax = -1;
    g_firstFrameMs = -1;
    g_sessStatWindows = 0;
    { std::lock_guard<std::mutex> lk(g_sessSoundMutex); g_sessSound = {}; }
    hitch::sessionReset();
}

// Tester logs (2026-11-14): the stats window's frames over 33 ms with when they came (seconds since the game
// started loading) and how long they took, the first kSlowList of them, so a dip in a session log can be put next to
// what the player saw. Emulation thread only.
constexpr int kSlowList = 8;
struct SlowFrame { float at, ms; };
SlowFrame g_slowList[kSlowList];
int g_slowListCount = 0;

// Auto's speed check (drvspeed mockup 2026-11-15): every frame's work in this process, fast-forward left out
// (it runs at another resolution), read as totals by workTotals; the app takes the differences over stretches of play.
std::atomic<double> g_workSum{0};
std::atomic<uint32_t> g_workFrames{0};
static double g_lastFrameWorkMs = 0; // the emu thread's last noteFrameTime (DEV N64_PERF_HINT_WALL)
void noteFrameTime(double ms) {
    g_lastFrameWorkMs = ms;
    hitch::worked(ms);
    uint32_t n = g_frameRingCount.load(std::memory_order_relaxed);
    if (!g_fastForward.load(std::memory_order_relaxed)) {
        g_workSum.store(g_workSum.load(std::memory_order_relaxed) + ms, std::memory_order_relaxed);
        g_workFrames.fetch_add(1, std::memory_order_relaxed);
    }
    g_frameRing[n % kFrameRing] = (float)ms;
    g_frameRingCount.store(n + 1, std::memory_order_release);
    if (ms > g_statSlowestMs) g_statSlowestMs = ms;
    if (ms > 33.0) {
        if (g_statSlowFrames < kSlowList)
            g_slowList[g_statSlowFrames] = {std::chrono::duration<float>(std::chrono::steady_clock::now() - g_loadStart).count(), (float)ms};
        const auto us = static_cast<uint32_t>(std::min(ms, 60000.0) * 1000.0);
        auto prior = g_intervalHitchUs.load(std::memory_order_relaxed);
        while (prior < us && !g_intervalHitchUs.compare_exchange_weak(prior, us, std::memory_order_relaxed)) {}
        ++g_statSlowFrames; g_sessSlowFrames.fetch_add(1, std::memory_order_relaxed);
    }
    g_sessFrameHist[std::min(std::max((int)ms, 0), kSessBuckets - 1)].fetch_add(1, std::memory_order_relaxed);
}
// For the counter ("60 FPS | 20 DL/s | 100%"): emulated frames (retro_run calls, the game's speed) and new
// frames presented (what the game drew: OoT 20 a second once repeats are skipped).
std::atomic<uint32_t> g_framesRun{0}, g_framesDrawn{0};
// A new frame drawn; the first one notes the time since loadGame started (reports: how long a boot takes).
void noteDrawn() {
    if (g_framesDrawn.fetch_add(1) == 0)
        g_firstFrameMs = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - g_loadStart).count();
}
// The core said it could not load the 64DD IPL (its region's file, else IPL.n64, is missing): why a disk didn't start,
// as against a disk or disk save it could not read.
std::atomic<bool> g_ddIplMissing{false};
// The disk the IPL was missing for is a development one (the core's error line says so since core paintbios-1208): coreShutDown 9.
std::atomic<bool> g_ddIplDev{false};
// Netplay as the core reports it (a joining player has no room server here): the connection was lost (the core then
// stops), and the room's status byte as last heard (bit 0 de-synced, bits 1-4 player 1-4 left).
std::atomic<bool> g_netplayLost{false};
// The GPU stopped answering mid-game (VkContext::lost; code audit 3, M12): coreShutDown says 7 and the game screen closes.
std::atomic<bool> g_gpuLost{false};
std::atomic<uint8_t> g_netplayStatus{0};
// When player 1 (the host) last left the room, in steady-clock ms (0 = not in this game): a connection lost soon after
// is the host closing the room, coreShutDown 8 (2026-11-12).
std::atomic<int64_t> g_netplayHostLeftMs{0};
// steadyMs() is defined with g_runSince above.
// The player this game has waited for over 1 s (the core's "waiting for player N" / "player N is back"), 0 = none.
std::atomic<int> g_netplayWaitingFor{0};
std::atomic<int> g_netplayJoinFailed{0}; // the core's "Netplay: can't join (N)": 4 no room, 5 turned down, 6 another ROM
// Rumble Pak, players 1-4 (players 2-4 since 2026-11-07; before, the core's calls for ports 1-3 were
// refused): the core switches each motor on/off; a UI-side thread waits in waitRumble for any player's
// motor to change and drives that player's controller (or the device's) vibrator. Polling it from a
// per-vsync callback instead cost ~60 ms of CPU per second on the Duo (120 Hz, debug build).
std::atomic<uint16_t> g_rumbleWeak[4], g_rumbleStrong[4];   // static storage: start at 0
std::mutex g_rumbleMutex;
std::condition_variable g_rumbleChanged;
// What waitRumble tells: no pulse lost, however short (rumble_hold.h). Under g_rumbleMutex.
RumbleHold g_rumbleHold;
// What run-ahead's frames that are taken back or run again do to the motors (rumble_ahead.h). The game's thread only.
RumbleAhead g_rumbleAhead;
// Bit p set: player p+1's motor is on.
int rumbleMask() {
    int m = 0;
    for (int p = 0; p < 4; ++p) if (std::max(g_rumbleWeak[p].load(), g_rumbleStrong[p].load()) > 0) m |= 1 << p;
    return m;
}
bool setRumble(unsigned port, retro_rumble_effect effect, uint16_t strength) {
    if (port > 3) return false;
    if (g_unseen) return true;
    if (g_rumbleAhead.waits()) { g_rumbleAhead.set((int)port, effect == RETRO_RUMBLE_STRONG, strength); return true; }
    int was = rumbleMask();
    (effect == RETRO_RUMBLE_STRONG ? g_rumbleStrong[port] : g_rumbleWeak[port]) = strength;
    int now = rumbleMask();
    if (now != was) {
        if (now & ~was) g_rumbleAhead.wentOn((int)port);
        LOGI("rumble player %u %s", port + 1, (now >> port) & 1 ? "on" : "off");
        { std::lock_guard<std::mutex> lock(g_rumbleMutex); g_rumbleHold.set((int)port, (now >> port) & 1,
              std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now().time_since_epoch()).count()); }
        g_rumbleChanged.notify_all();
    }
    return true;
}
void rumbleWaits() {
    uint16_t now[4][2];
    for (int p = 0; p < 4; ++p) { now[p][0] = g_rumbleWeak[p]; now[p][1] = g_rumbleStrong[p]; }
    g_rumbleAhead.begin(now);
}
void giveRumble(int port, int motor, uint16_t s) { setRumble((unsigned)port, motor ? RETRO_RUMBLE_STRONG : RETRO_RUMBLE_WEAK, s); }

template <typename T> bool sym(T& fn, const char* name) {
    fn = reinterpret_cast<T>(dlsym(core.handle, name));
    if (!fn) LOGE("missing symbol %s", name);
    return fn != nullptr;
}

// ---- libretro callbacks ----------------------------------------------------

uintptr_t hw_get_current_framebuffer() { return g_egl.fbo(); }
retro_proc_address_t hw_get_proc_address(const char* name) {
    return reinterpret_cast<retro_proc_address_t>(eglGetProcAddress(name));
}

// The core's netplay lines name the room's address: another player's public one when joined by code. Session logs go
// out with Share logs, so public IPv4 addresses are left out; this Wi-Fi's stay (code audit 3, p1 L4; as LogMask.kt).
static std::string maskPublicAddresses(const char* line) {
    std::string out;
    for (const char* p = line; *p;) {
        unsigned b[4]; int len = 0;
        const bool starts = isdigit((unsigned char)*p) &&
            (p == line || (!isdigit((unsigned char)p[-1]) && !(p[-1] == '.' && p - 1 > line && isdigit((unsigned char)p[-2]))));
        if (starts && sscanf(p, "%3u.%3u.%3u.%3u%n", &b[0], &b[1], &b[2], &b[3], &len) == 4 && len > 0 &&
            !isdigit((unsigned char)p[len]) && !(p[len] == '.' && isdigit((unsigned char)p[len + 1])) &&
            b[0] < 256 && b[1] < 256 && b[2] < 256 && b[3] < 256) {
            const bool notPublic = b[0] == 0 || b[0] == 10 || b[0] == 127 || (b[0] == 172 && b[1] >= 16 && b[1] <= 31) ||
                (b[0] == 192 && b[1] == 168) || (b[0] == 169 && b[1] == 254) || (b[0] == 100 && b[1] >= 64 && b[1] <= 127);
            out.append(notPublic ? std::string(p, len) : std::string("<public address>"));
            p += len;
        } else out.push_back(*p++);
    }
    return out;
}

void log_cb(enum retro_log_level level, const char* fmt, ...) {
    va_list ap; va_start(ap, fmt);
    const int prio = level >= RETRO_LOG_ERROR ? ANDROID_LOG_ERROR : level == RETRO_LOG_WARN ? ANDROID_LOG_WARN : ANDROID_LOG_INFO;
    {   // any level: the core sends its errors at a lower one than RETRO_LOG_ERROR
        char line[512];
        va_list cp; va_copy(cp, ap);
        vsnprintf(line, sizeof line, fmt, cp);
        va_end(cp);
        if (strstr(line, "Failed to load DD IPL ROM")) { g_ddIplMissing = true; if (strstr(line, "(development disk)")) g_ddIplDev = true; }
        // The game jumped where no code can be (Featherlight v1.1, the 64DD modem cart; README Full-run fixes (b)/(e)):
        // the core (bogus-stop) carries on with an exception instead of closing the app, and the game stops here
        // (coreShutDown 1: the library's "won't start" Problem screen).
        if (strstr(line, "Compile at bogus memory address") && !g_coreShutDown.exchange(true)) LOGE("the game jumped to a bogus address: it stops");
        if (strstr(line, "Netplay: lost connection")) g_netplayLost = true;
        int jf;
        if (sscanf(line, "Netplay: can't join (%d)", &jf) == 1 && jf >= 4 && jf <= 6) g_netplayJoinFailed = jf;
        if (strstr(line, "Netplay: players have de-synced")) g_netplayStatus |= 1;
        // %n: sscanf returns 1 once %u is read even when the words after it differ, so without it
        // "Netplay: player 1 paused" counted as player 1 leaving (the pause showed "left the game", 2026-11-11).
        unsigned left; int leftEnd = 0;
        if (sscanf(line, "Netplay: player %u has disconnected%n", &left, &leftEnd) == 1 && leftEnd > 0 && left >= 1 && left <= 4) {
            g_netplayStatus |= (uint8_t)(1 << left);
            if (left == 1) g_netplayHostLeftMs = steadyMs();
        }
        unsigned pp; int ppEnd = 0;
        if (sscanf(line, "Netplay: player %u paused%n", &pp, &ppEnd) == 1 && ppEnd > 0 && pp >= 1 && pp <= 4) {
            g_netplayPausedBy = (int)pp;
            // The core says so from inside the frame that waits for that player: the wait isn't a hang.
            hitch::unmeasured();
        }
        if (strstr(line, "Netplay: nobody is paused")) {
            g_netplayPausedBy = 0;
            if (g_runSince) g_runSince = steadyMs(); // the frame that waited is judged from here on
            hitch::resumed();
        }
        unsigned wp;
        if (sscanf(line, "Netplay: waiting for player %u", &wp) == 1 && wp >= 1 && wp <= 4) g_netplayWaitingFor = (int)wp;
        if (strstr(line, "Netplay: player ") && strstr(line, " is back after ")) g_netplayWaitingFor = 0;
        if (strncmp(line, "Netplay:", 8) == 0) {
            const std::string masked = maskPublicAddresses(line);
            if (masked != line) { joeyLog(prio, "core", "%s", masked.c_str()); va_end(ap); return; }
        }
    }
    joeyLogV(prio, "core", fmt, ap);
    va_end(ap);
}

bool environment(unsigned cmd, void* data) {
    switch (cmd) {
    case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
        static_cast<retro_log_callback*>(data)->log = log_cb; return true;
    case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
        *static_cast<const char**>(data) = g_systemDir.c_str(); return true;
    case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
        *static_cast<const char**>(data) = g_saveDir.c_str(); return true;
    case RETRO_ENVIRONMENT_SHUTDOWN:
        // The core could not start the game (e.g. a 64DD disk whose region has no IPL BIOS); it then runs no frames.
        LOGE("core: shut down, the game did not start");
        g_coreShutDown = true;
        return true;
    case RETRO_ENVIRONMENT_GET_CAN_DUPE:
        *static_cast<bool*>(data) = true; return true;
    case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
        return *static_cast<retro_pixel_format*>(data) == RETRO_PIXEL_FORMAT_XRGB8888;
    case RETRO_ENVIRONMENT_GET_PREFERRED_HW_RENDER:
        *static_cast<unsigned*>(data) = g_vulkan ? RETRO_HW_CONTEXT_VULKAN : RETRO_HW_CONTEXT_OPENGLES3;
        return true;
    case RETRO_ENVIRONMENT_SET_HW_RENDER: {
        auto* hw = static_cast<retro_hw_render_callback*>(data);
        if (hw->context_type == RETRO_HW_CONTEXT_VULKAN) {
            if (!g_vulkan) return false;
            g_hw = *hw; g_hwRequested = true;
            return true;
        }
        if (g_vulkan) return false;
        if (hw->context_type != RETRO_HW_CONTEXT_OPENGLES3 &&
            hw->context_type != RETRO_HW_CONTEXT_OPENGLES2 &&
            hw->context_type != RETRO_HW_CONTEXT_OPENGLES_VERSION) {
            LOGI("core requested unsupported HW context %d", hw->context_type);
            return false;
        }
        hw->get_current_framebuffer = hw_get_current_framebuffer;
        hw->get_proc_address = hw_get_proc_address;
        g_hw = *hw; g_hwRequested = true;
        return true;
    }
    case RETRO_ENVIRONMENT_GET_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_SUPPORT: {
        // v1 only: the core creates the device via create_device; we create the instance.
        auto* n = static_cast<retro_hw_render_context_negotiation_interface*>(data);
        if (n->interface_type != RETRO_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_VULKAN) return false;
        n->interface_version = 1;
        return true;
    }
    case RETRO_ENVIRONMENT_SET_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE: {
        auto* n = static_cast<const retro_hw_render_context_negotiation_interface*>(data);
        if (n->interface_type != RETRO_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_VULKAN) return false;
        g_negotiation = reinterpret_cast<const retro_hw_render_context_negotiation_interface_vulkan*>(n);
        return true;
    }
    case RETRO_ENVIRONMENT_GET_HW_RENDER_INTERFACE:
        if (!g_vulkan) return false;
        *static_cast<const retro_hw_render_interface**>(data) =
            reinterpret_cast<const retro_hw_render_interface*>(g_vk.iface());
        return true;
    case RETRO_ENVIRONMENT_GET_VARIABLE: {
        auto* v = static_cast<retro_variable*>(data);
        if (v->key && !strcmp(v->key, kUpscaleKey)) {
            rg353pRead = true;
            if (!rg353pExact()) rg353pInvalid = true;
        }
        // Netplay rooms run at 1x on both renderers (2026-11-10, like run-ahead): in lockstep one device that
        // can't hold 60 fps at its upscale slows every player, and the room would read it as late inputs.
        if (g_netplay && v->key && (!strcmp(v->key, kUpscaleKey) || !strcmp(v->key, "mupen64plus-EnableNativeResFactor"))) {
            static bool said = false;
            if (!said) { said = true; LOGI("netplay: rendering at 1x in a room"); }
            v->value = !strcmp(v->key, kUpscaleKey) ? "1x" : "1";
            Display::opts().upscale = g_vulkan ? 1 : 0;
            return true;
        }
        auto it = g_optionOverrides.find(v->key);
        auto d = it == g_optionOverrides.end() ? g_options.find(v->key) : g_options.end();
        v->value = it != g_optionOverrides.end() ? it->second.c_str() : d != g_options.end() ? d->second.c_str() : nullptr;
        // Integer scaling's Fill and Smart count in the N64's lines (Display::lineScale).
        if (v->value && !strcmp(v->key, kUpscaleKey))
        {
            if (g_vulkan) { if (!g_vk.onImage) noteUpscale(upscaleStep(v->value)); } // else noteImage
            else Display::opts().upscale = 0;
        }
        else if (v->value && !strcmp(v->key, "mupen64plus-parallel-rdp-downscaling"))
        {
            const int of = !strncmp(v->value, "1/", 2) ? atoi(v->value + 2) : 1;
            g_superSteps = of >= 8 ? 3 : of >= 4 ? 2 : of >= 2 ? 1 : 0;
            auto up = g_optionOverrides.find(kUpscaleKey);
            if (g_vulkan && !g_vk.onImage) noteUpscale(g_netplay ? UpscaleStep{} : upscaleStep(up != g_optionOverrides.end() ? up->second.c_str() : "1x"));
        }
        return v->value != nullptr;
    }
    case RETRO_ENVIRONMENT_GET_RUMBLE_INTERFACE:
        static_cast<retro_rumble_interface*>(data)->set_rumble_state = setRumble; return true;
    case RETRO_ENVIRONMENT_GET_SAVESTATE_CONTEXT:
        // run-ahead's state goes back into this same core within the frame (the core may keep part of it itself)
        // (netplay rollback's states: many kept, any of them put back, so the core keeps none of them itself)
        if (data) *static_cast<int*>(data) = g_keptState >= 0 ? kKeptContext + g_keptState
                                           : g_rbState ? RETRO_SAVESTATE_CONTEXT_ROLLBACK_NETPLAY
                                           : g_raState ? RETRO_SAVESTATE_CONTEXT_RUNAHEAD_SAME_INSTANCE : RETRO_SAVESTATE_CONTEXT_NORMAL;
        return true;
    case JOEY64_ENVIRONMENT_GET_REWIND_SAVE:
        if (data) *static_cast<int*>(data) = g_rewindSave;
        return true;
    case RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE:
        // bit 0 video, bit 1 audio (clear: the core knows nobody heard this frame), bit 3 (hard disable audio):
        // run-ahead's extra frames, which are rolled back
        if (data) *static_cast<int*>(data) = (g_raHide ? 0 : 1) | (soundDropped() ? 0 : 2) | (g_raReplay ? 8 : 0);
        return true;
    case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:
        *static_cast<bool*>(data) = g_optionsDirty.exchange(false); return true;
    case RETRO_ENVIRONMENT_SET_VARIABLES: {
        // Legacy format: "Description; default|opt2|opt3" — first option is default.
        for (auto* v = static_cast<const retro_variable*>(data); v->key; ++v) {
            std::string s = v->value ? v->value : "";
            auto semi = s.find("; ");
            std::string opts = semi == std::string::npos ? s : s.substr(semi + 2);
            g_options[v->key] = opts.substr(0, opts.find('|'));
        }
        return true;
    }
    case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION:
        *static_cast<unsigned*>(data) = 0; return true; // forces SET_VARIABLES path
    case RETRO_ENVIRONMENT_SET_GEOMETRY:
        g_av.geometry = *static_cast<const retro_game_geometry*>(data); return true;
    case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO:
        g_av = *static_cast<const retro_system_av_info*>(data); return true;
    case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        for (auto* d = static_cast<const retro_input_descriptor*>(data); d->description; ++d)
            if (d->port == 0) LOGI("input: dev %u idx %u id %u = %s", d->device, d->index, d->id, d->description);
        return true;
    case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS:
        return true;
    case RETRO_ENVIRONMENT_SET_FASTFORWARDING_OVERRIDE: { // netplay catch-up (g_catchUpAsked)
        auto* o = static_cast<const retro_fastforwarding_override*>(data);
        if (!o) return true; // a query: supported
        if (!g_netplay) return false;
        g_catchUpAsked = o->fastforward;
        return true;
    }
    case RETRO_ENVIRONMENT_SET_AUDIO_BUFFER_STATUS_CALLBACK: {
        auto* c = static_cast<const retro_audio_buffer_status_callback*>(data);
        g_audioStatusCb = c ? c->callback : nullptr;
        return true;
    }
    default:
        return false;
    }
}

// Automatic widescreen (N64_WIDE): 0 off, 1 the picture shown is a 4:3 one, 2 a wide one (null on a core without it).
int (*g_wideShape)() = nullptr;
// The 64DD's drive (core main.c): change the disk while the game runs, and the disk a state was made with.
int (*g_ddChange)(const char*, const char*) = nullptr;
int (*g_ddStatus)() = nullptr;
int (*g_ddPutNow)(const char*, const char*) = nullptr;
int (*g_ddDiskId)(char*) = nullptr;
int (*g_ddStateId)(const void*, size_t, char*) = nullptr;
std::atomic<bool> g_ddChanging{false}; // a change was asked for: rewind starts over once it's through
void (*g_wideShapeSet)(int) = nullptr; // after a state load: the shape saved with it
// The words of game memory that cheats changed and what the game had there (core cheat.c), so a cheat turned off is
// undone. The core's state doesn't hold that table: it goes with each state and comes back at the load, or a cheat
// turned off after the load would put back what another moment had there.
size_t (*g_cheatOriginals)(void*, size_t) = nullptr;
void (*g_cheatOriginalsSet)(const void*, size_t, int) = nullptr;
// Emulation thread, between frames, right after a state was taken.
void takeCheatOriginals(std::vector<uint8_t>& out) {
    out.resize(g_cheatOriginals ? g_cheatOriginals(nullptr, 0) : 0);
    if (!out.empty() && g_cheatOriginals(out.data(), out.size()) != out.size()) out.clear();
}
// ... and right after one was loaded. What cheats that are off now had changed goes back then, except back from a
// run-ahead frame, where everything is to be as it was.
enum CheatLoad { RunAheadLoad = 0, PlayerLoad = 1, RewindLoad = 2 /* not logged: 30 a second */ };
void giveCheatOriginals(const std::vector<uint8_t>& d, CheatLoad how) {
    if (g_cheatOriginalsSet) g_cheatOriginalsSet(d.empty() ? nullptr : d.data(), d.size(), how);
}

void video_refresh(const void* data, unsigned w, unsigned h, size_t) {
    if (g_raHide || g_unseen) { // run-ahead, or a Continue's unseen frames: submitted, not shown
        if (data) { g_raFresh = true; g_lastW = w; g_lastH = h; }
        if (g_vulkan) g_vk.videoRefresh(data, w, h);
        return;
    }
    static const bool raPrevCheck = !(getenv("N64_RA_PRESENT_TWICE") && *getenv("N64_RA_PRESENT_TWICE") == '1');
    if (!data && g_raFresh && !(raPrevCheck && g_raReplay && g_raPrevShown))
        data = RETRO_HW_FRAME_BUFFER_VALID; // the hidden frame's new picture, not on screen yet
    g_raPrevShown = g_raReplay && data != nullptr;
    g_raFresh = false;
    if (data) readViTrim();
    if (data) Display::opts().flat43 = g_wideShape && g_wideShape() == 1;
    if (g_vulkan) {
        if (!data) ++g_statDupes;
        else { g_lastW = w; g_lastH = h; ++g_statPresents; noteDrawn(); if (g_pausedShot.aside()) g_pausedShot = {}; }
        g_vk.videoRefresh(data, w, h);
        return;
    }
    if (!data) { ++g_statDupes; return; }     // dupe frame: keep previous
    g_lastW = w; g_lastH = h;
    if (data == RETRO_HW_FRAME_BUFFER_VALID) {
        g_egl.present(w, h, g_hw.bottom_left_origin);
        ++g_statPresents;
        noteDrawn();
    }
    // Software frames are not expected from mupen64plus-next with a HW context.
}

void audio_sample(int16_t l, int16_t r) {
    if (g_bench || g_paused) return; // paused: a frame advance step, whose sound would pile up in the paused stream
    if (g_rewindActive || g_raMute || g_unseen) return; // going back, run-ahead's extra frames or a Continue's unseen ones: no sound
    int16_t s[2] = {l, r};
    if (double sl = g_slowNow.load(); sl > 0) { if (int m = g_ffSound.load()) g_audio.writeFast(s, 1, sl, m == 1 ? 0.25f : 1.0f, g_keepPitch); return; }
    if (g_fastForward) { if (int m = g_ffSound.load()) g_audio.writeFast(s, 1, g_ffSpeedNow.load(), m == 1 ? 0.25f : 1.0f, g_keepPitch); return; }
    if (double cu = g_catchUpNow.load(); cu > 0) { g_audio.writeFast(s, 1, cu, 1.0f); return; }
    g_audio.write(s, 1);
}
size_t g_frameAudio = 0; // audio frames the core gave during this retro_run (N64_FRAME_TRACE)
// rb25: a rollback room's last shown frame's sound (interleaved stereo), played again for a time-sync hold
std::vector<int16_t> g_rbAudioNow, g_rbLastAudio;
bool g_rbKeepAudio = false;
namespace freeze { extern std::atomic<uint32_t> audioFrames; void reset(); }
static SoundJoin g_soundJoin;
size_t audio_batch(const int16_t* d, size_t frames) {
    freeze::audioFrames.fetch_add((uint32_t)frames, std::memory_order_relaxed);
    if (g_bench || g_paused) return frames; // paused: a frame advance step (the stream is paused, nothing drains)
    if (g_rewindActive || g_raMute || g_unseen) return frames; // as audio_sample
    if (g_soundJoin.armed()) {
        static std::vector<int16_t> joined;
        joined.assign(d, d + frames * 2);
        g_soundJoin.apply(joined.data(), frames);
        d = joined.data();
    }
    g_soundJoin.heard(d, frames);
    // A blocking write would throttle fast-forward: its sound (if any) goes through writeFast; slow motion's too.
    if (double sl = g_slowNow.load(); sl > 0) { if (int m = g_ffSound.load()) g_audio.writeFast(d, frames, sl, m == 1 ? 0.25f : 1.0f, g_keepPitch); }
    else if (g_fastForward) { if (int m = g_ffSound.load()) g_audio.writeFast(d, frames, g_ffSpeedNow.load(), m == 1 ? 0.25f : 1.0f, g_keepPitch); }
    else if (double cu = g_catchUpNow.load(); cu > 0) g_audio.writeFast(d, frames, cu, 1.0f);
    else {
        g_audio.write(d, frames);
        if (g_rbKeepAudio) g_rbAudioNow.insert(g_rbAudioNow.end(), d, d + frames * 2);
    }
    g_frameAudio += frames;
    return frames;
}
// Dev: N64_FRAME_TRACE=1 logs 600 frames from frame 900 on (after the state load; N64_FRAME_TRACE_FROM moves it), 30 per line: audio frames the
// core gave in each retro_run, ms waited for audio room before it, ms between frame starts. Finds bursty pacing.
void traceFrame(double audioWaitMs) {
    static const bool on = getenv("N64_FRAME_TRACE") && *getenv("N64_FRAME_TRACE") == '1';
    static std::chrono::steady_clock::time_point last;
    static std::string a, w, s, u;
    static int lastUr = 0;
    static int n = 0;
    auto now = std::chrono::steady_clock::now();
    double since = std::chrono::duration<double, std::milli>(now - last).count();
    last = now;
    size_t audio = g_frameAudio;
    g_frameAudio = 0;
    uint32_t f = g_framesRun.load();
    static const uint32_t from = getenv("N64_FRAME_TRACE_FROM") ? (uint32_t)atoi(getenv("N64_FRAME_TRACE_FROM")) : 900;
    if (!on || f < from || f >= from + 600) return;
    char b[32];
    snprintf(b, sizeof b, "%zu ", audio); a += b;
    snprintf(b, sizeof b, "%.1f ", audioWaitMs); w += b;
    snprintf(b, sizeof b, "%.1f ", since); s += b;
    int ur = g_audio.underrunsNow();
    snprintf(b, sizeof b, "%d ", ur >= lastUr ? ur - lastUr : ur); u += b;
    lastUr = ur;
    if (++n == 30) {
        LOGI("trace: audio frames %s| audio wait ms %s| frame start gap ms %s| underruns %s", a.c_str(), w.c_str(), s.c_str(), u.c_str());
        a.clear(); w.clear(); s.clear(); u.clear(); n = 0;
    }
}
// What each poll shows of the presses since the last one (tap_hold.h): short taps held a few polls, fast double taps
// told apart. N64_MIN_PRESS=<polls> sets g_minPressPolls (dev, 1-4); N64_TAP_AGAIN=0: a second press inside the first
// one's hold merges with it, as before 2026-12-24. Both read at game start, readPressScript.
int g_minPressPolls = 2;
bool g_tapAgain = true;
TapHold g_tapHold[kPorts];
// Presses taken back (a closing lid's touch, LidTouch): bits whose tap hold ends at the next poll.
std::atomic<int> g_tapForget[kPorts] = {};
// Late input: the core polls at vertical blank, at the end of retro_run, but the game reads the
// controller during the next retro_run, after the audio and vsync waits. So the buttons are sampled
// at the game's first read after each poll instead (sticks are always read live). Retroid Flip,
// input sample to display: menus ~54 -> ~44 ms, Mario Tennis match ~47 -> ~42 ms. Dev: env
// N64_LATE_INPUT=0 samples at the poll again; poll->display then reads a frame short, since that
// sample is used by the next frame, not the one presented after it.
bool g_lateInput = true;
bool g_pollPending = false;
void sampleButtons();
void input_poll() {
    if (g_raReplay || g_preSampled || g_unseen) return; // run-ahead's extra frames keep the real frame's buttons; unseen ones take none
    if (g_lateInput) { g_pollPending = true; return; }
    sampleButtons();
}

// Dev (2026-11-10, the Spider-Man 4x strip): N64_LOG_PRESSES=1 logs "press <frame> <hex>" whenever player 1's polled
// buttons change; N64_PRESS_SCRIPT="<frame>:<hex>/<frame>:<hex>/..." (frames from boot, '/' between, env can't hold a
// comma) replaces player 1's buttons with the last entry at or before each frame, so a run's presses replay on the same frames.
static bool g_logPresses = false;
static int g_lastPressLogged = -1;
static std::vector<std::pair<uint32_t, int>> g_pressScript;
static void readPressScript() {
    if (const char* m = getenv("N64_MIN_PRESS")) { const int n = atoi(m); if (n >= 1 && n <= 4) g_minPressPolls = n; }
    if (const char* m = getenv("N64_TAP_AGAIN")) g_tapAgain = m[0] != '0';
    LOGI("input: presses held at least %d polls, taps let go before a poll %d%s", g_minPressPolls, TapHold::kMinTapPolls,
         g_tapAgain ? "" : ", fast double taps merged");
    g_logPresses = getenv("N64_LOG_PRESSES") && getenv("N64_LOG_PRESSES")[0] == '1';
    g_pressScript.clear();
    if (const char* s = getenv("N64_PRESS_SCRIPT")) {
        for (const char* q = s; *q;) {
            unsigned f = 0; int m = 0, used = 0;
            if (sscanf(q, "%u:%x%n", &f, &m, &used) != 2) break;
            g_pressScript.emplace_back(f, m);
            q += used; if (*q == '/') ++q;
        }
        LOGI("press script: %zu entries", g_pressScript.size());
    }
}

// ---- freeze check (crash capture audit 2026-12-09, gap 1) ----------------------------------------------
// What the app's FreezeCheck (reports/FreezeCheck.kt) decides from, counted here per frame on the emulation thread and
// taken by NativeBridge.freezeProbe (the counts since its last call): frames at normal speed and at any other speed,
// new pictures, frames in which the game read a controller (the core asks input_state only when the game reads the
// PIF), the player's presses, state changes (load, reset, cheats), and once a frame the CPU's PC from the core
// (joey64_cpu_probe, core capture-1209: where the frame's VI event found the CPU), kept as counts per 64-byte line.
namespace freeze {
constexpr int kLines = 16;
std::atomic<uint32_t> frames{0}, skipped{0}, pictures{0}, readFrames{0}, presses{0}, disturbed{0}, viIgnored{0}, audioFrames{0};
std::atomic<uint32_t> changes{0}; // as disturbed, never taken: preemptive frames drop their kept states at one
std::atomic<bool> readThisFrame{false};
std::mutex mu;                  // pcLine/pcCount/pcN/pcOther/pcSamples: the emulation thread once a frame, the probe once a second
uint32_t pcLine[kLines], pcCount[kLines];
int pcN = 0;
uint32_t pcOther = 0, pcSamples = 0;
uint32_t drawnSeen = 0;
bool lastRead = false;          // the game read a controller in the frame before this one (the emulation thread only)
int (*cpuProbe)(uint32_t*, int) = nullptr;

// After each frame (the run loop, before logStats). skip: not normal speed (fast-forward, slow motion, rewind, a frame
// advance step, a benchmark, netplay). Pausing isn't a skip: paused, no frame runs (nothing counted, nothing broken).
void frame(bool skip) {
    const uint32_t drawn = g_framesDrawn.load(std::memory_order_relaxed);
    const bool read = lastRead = readThisFrame.exchange(false, std::memory_order_relaxed);
    const uint32_t newPics = drawn - drawnSeen;
    drawnSeen = drawn;
    if (skip) { skipped.fetch_add(1, std::memory_order_relaxed); return; }
    frames.fetch_add(1, std::memory_order_relaxed);
    if (newPics) pictures.fetch_add(newPics, std::memory_order_relaxed);
    if (read) readFrames.fetch_add(1, std::memory_order_relaxed);
    if (!cpuProbe) return;
    uint32_t v[4] = {};
    if (cpuProbe(v, 4) < 4) return;
    // A VI interrupt raised and unmasked, while the CPU takes none (Status IE off, or EXL/ERL set): it stays unanswered.
    if ((v[2] & v[3] & 0x08) && (!(v[1] & 1) || (v[1] & 6))) viIgnored.fetch_add(1, std::memory_order_relaxed);
    const uint32_t line = v[0] & ~63u;
    std::lock_guard<std::mutex> lk(mu);
    ++pcSamples;
    for (int i = 0; i < pcN; ++i) if (pcLine[i] == line) { ++pcCount[i]; return; }
    if (pcN < kLines) { pcLine[pcN] = line; pcCount[pcN] = 1; ++pcN; }
    else ++pcOther;
}

// The game screen's start: counts from this game only.
void reset() {
    frames = 0; skipped = 0; pictures = 0; readFrames = 0; presses = 0; disturbed = 0; viIgnored = 0; audioFrames = 0;
    readThisFrame = false; lastRead = false;
    drawnSeen = g_framesDrawn.load();
    std::lock_guard<std::mutex> lk(mu);
    pcN = 0; pcOther = 0; pcSamples = 0;
}

// Is the N64's processor at work between these two frames? No before the game's first frame and right after a reset: the core has no PC then and gives none.
// Not when it is in the idle loop every libultra game rests in while
// it waits (for a time, a button, the cartridge): "b to itself". An address outside plain RAM can't be told: no.
bool cpuBusy() {
    uint32_t pc = 0;
    if (!cpuProbe || cpuProbe(&pc, 1) < 1 || (pc >> 30) != 2) return false;
    const uint32_t at = pc & 0x1ffffffc;
    const auto* ram = static_cast<const uint8_t*>(core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM));
    if (!ram || at + 4 > core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM)) return false;
    uint32_t op;
    memcpy(&op, ram + at, 4); // the core keeps RAM in words of the host's order
    return op != 0x1000ffff && op != (0x08000000 | (at >> 2 & 0x03ffffff));
}
} // namespace freeze

void sampleButtons() {
    for (int p = 0; p < kPorts; ++p) {
        const int taps = g_tapEdges[p].taps.exchange(0), bounced = g_tapEdges[p].bounced.exchange(0);
        const int forget = g_tapForget[p].exchange(0);
        const int down = g_buttons[p].load();
        const int shown = g_tapHold[p].poll(taps, forget, down, bounced, g_minPressPolls, g_tapAgain);
        g_polledButtons[p] = shown | (p == 0 ? g_probeMask : 0);
        // Turbo: pressed for the first half of each beat, let go for the second (10 a second: 3 polls each).
        const int t = g_turboOn.load() ? g_turboMask[p].load() : 0;
        if (t & g_polledButtons[p]) {
            const int n = g_turboPolls[p]++, speed = std::max(1, g_turboSpeed[p].load());
            if ((n * speed * 2 / 60) % 2) g_polledButtons[p] &= ~t;
        } else g_turboPolls[p] = 0;
        if (p == 0 && !g_pressScript.empty()) {
            const uint32_t f = g_framesRun.load();
            int m = 0;
            for (auto& e : g_pressScript) { if (e.first > f) break; m = e.second; }
            g_polledButtons[0] = m;
        }
        if (p == 0 && g_logPresses && g_polledButtons[0] != g_lastPressLogged) {
            g_lastPressLogged = g_polledButtons[0];
            LOGI("press %u %x", g_framesRun.load(), (unsigned)g_lastPressLogged);
        }
    }
    if (g_macroAny.load() || g_macroStickAny) {
        std::lock_guard<std::mutex> lk(g_macroMutex);
        bool any = false, stick = false;
        for (int p = 0; p < kPorts; ++p) {
            MacroPlay& m = g_macro[p];
            g_macroStickOn[p] = false;
            if (!m.active || m.steps.empty()) { m.active = false; continue; }
            const MacroStepN& s = m.steps[m.idx];
            g_polledButtons[p] |= s.mask;
            if (s.sx || s.sy) { g_macroStickOn[p] = true; g_macroStick[p][0] = s.sx; g_macroStick[p][1] = s.sy; stick = true; }
            if (--m.left <= 0) {
                if (++m.idx >= m.steps.size()) {
                    m.idx = 0;
                    if (!m.repeat || m.stopping) m.active = false;
                }
                m.left = m.steps[m.idx].frames;
            }
            any = any || m.active;
        }
        g_macroStickAny = stick;
        if (!any) g_macroAny = false;
    }
    if (g_vulkan) {
        timespec ts; clock_gettime(CLOCK_MONOTONIC, &ts); // the clock display timing reports in
        g_vk.notePoll(ts.tv_sec * 1000000000LL + ts.tv_nsec);
    }
}

int16_t input_state(unsigned port, unsigned device, unsigned index, unsigned id) {
    if (port >= (unsigned)kPorts || g_unseen) return 0; // a Continue's unseen frames: nothing pressed
    if (device == RETRO_DEVICE_JOYPAD) {
        freeze::readThisFrame.store(true, std::memory_order_relaxed); // the game read its controller (the PIF)
        if (g_pollPending && !g_raReplay && !g_preSampled) { g_pollPending = false; sampleButtons(); }
        int mask = g_polledButtons[port];
        if (id == RETRO_DEVICE_ID_JOYPAD_MASK) return (int16_t)mask;
        return (mask >> id) & 1;
    }
    if (device == RETRO_DEVICE_ANALOG && index < 2 && id < 2) {
        if (index == 0 && g_macroStickOn[port]) return (int16_t)g_macroStick[port][id];
        return g_preSampled ? g_preAnalog[port][index][id] : (int16_t)g_analog[port][index][id].load();
    }
    return 0;
}

// ---- run loop --------------------------------------------------------------

// Attaching waits for the GPU and the present thread, seconds with a stuck one, so g_surfaceMutex isn't held through it: the
// main thread takes it in setSurface, and again after its 500 ms. The window keeps a reference until it is attached; the
// surface made from it has its own.
void attachPending() {
    ANativeWindow* win;
    uint64_t asked;
    bool black;
    {
        std::lock_guard<std::mutex> lk(g_surfaceMutex);
        g_surfaceChanged = false;
        win = g_pendingWindow;
        if (win) ANativeWindow_acquire(win);
        asked = g_surfaceAsked;
        black = g_blackDue;
        g_blackDue = false;
    }
    // The game moves to another screen: the last picture would stay up on the one it leaves.
    if (black) { if (g_vulkan) g_vk.showBlack(); else g_egl.showBlack(); }
    if (g_vulkan) g_vk.attachWindow(win);
    else g_egl.attachWindow(win);
    if (win) ANativeWindow_release(win);
    { std::lock_guard<std::mutex> lk(g_surfaceMutex); g_surfaceDone = asked; }
    g_surfaceCv.notify_all();
}

void applySurfaceIfChanged() {
    bool resized = g_surfaceResized.exchange(false);
    if (g_surfaceChanged) attachPending(); // builds the swapchain at the current size
    else if (resized && g_vulkan) {
        // Android doesn't report OUT_OF_DATE for a resized window (only SUBOPTIMAL, which we
        // ignore), so a swapchain built before the system bars were hidden kept their size and
        // was stretched to the screen (Retroid Pocket Duo: 1920x969 on 1920x1080). EGL follows the
        // window size by itself.
        g_vk.resizeSwapchain();
    } else if (g_vulkan && g_vk.sizeOff()) {
        // Built at a size that isn't the window's (a stale currentExtent after a turn): build again, at most every 100 ms.
        static std::chrono::steady_clock::time_point next{};
        const auto now = std::chrono::steady_clock::now();
        if (now >= next) { next = now + std::chrono::milliseconds(100); g_vk.resizeSwapchain(); }
    }
}

// A window whose swapchain couldn't be made, or whose surface was lost, gets another try every 250 ms (code audit 3,
// p5 L1: the screen stayed black until the next surface change). A lost surface is made again from the window held
// here. Emulation thread only.
void retrySwapchainIfDue() {
    static std::chrono::steady_clock::time_point next{};
    if (!g_vulkan || !g_vk.needsSwapchain()) return;
    const auto now = std::chrono::steady_clock::now();
    if (now < next) return;
    next = now + std::chrono::milliseconds(250);
    if (g_vk.surfaceLost()) attachPending();
    else g_vk.retrySwapchain();
}

// The GPU was lost: one short block in the log, before the save is written (a few ms: counters already gathered, one read of
// /proc/meminfo, and the driver's own report where it offers one). No file names: a switch whose value is a path is left out.
void logLostGpu(int runAhead) {
    const auto option = [](const char* key) -> std::string {
        auto it = g_optionOverrides.find(key);
        if (it != g_optionOverrides.end()) return it->second;
        auto d = g_options.find(key);
        return d == g_options.end() ? "?" : d->second;
    };
    LOGE("lost GPU: %s (%d) on %s", g_vk.lostWhat(), g_vk.lostResult(), g_vk.driverText().c_str());
    std::string switches;
    for (char** e = environ; e && *e; ++e) {
        if (strncmp(*e, "N64_", 4) || strchr(*e, '/') || !strncmp(*e, "N64_RDP_TEXPACK", 15)) continue;
        if (switches.size() + strlen(*e) > 700) { switches += " ..."; break; }
        switches += ' '; switches += *e + 4;
    }
    LOGE("lost GPU: resolution %s, widescreen %s, run-ahead %d, black frames %s, texture pack %s; switches:%s", option(kUpscaleKey).c_str(),
         (g_wideShape && g_wideShape()) || !g_wideCamera.words.empty() ? "automatic" : "off", runAhead, Display::opts().bfi ? "on" : "off", getenv("N64_RDP_TEXPACK") ? "yes" : "no",
         switches.empty() ? " none" : switches.c_str());
    long freeMb = -1;
    if (FILE* f = fopen("/proc/meminfo", "re")) {
        char line[128]; long kb;
        while (fgets(line, sizeof line, f)) if (sscanf(line, "MemAvailable: %ld", &kb) == 1) { freeMb = kb / 1024; break; }
        fclose(f);
    }
    const int us = g_sessionGpuUs.load();
    char drew[48] = "unknown";
    if (us >= 0) snprintf(drew, sizeof drew, "%.2f ms a frame", us / 1000.0);
    LOGE("lost GPU: the GPU drew %s, free memory %ld MB%s", drew, freeMb, Thermal::text().c_str());
    if (!g_gpuNoteWrite) return;
    static char text[6000];
    const int n = g_gpuNoteWrite(text, sizeof text, g_vk.lostResult() == VK_ERROR_DEVICE_LOST);
    text[std::clamp(n, 0, (int)sizeof text - 1)] = 0;
    for (char *save = nullptr, *line = strtok_r(text, "\n", &save); line; line = strtok_r(nullptr, "\n", &save)) LOGE("lost GPU: %s", line);
}

std::string gpuClockText();
std::string clocksText();
std::string threadsText();
// Logs emulated frames/s (retro_run calls), presented and duped frames every 5 s.
void logStats() {
    using clock = std::chrono::steady_clock;
    static clock::time_point start = clock::now();
    ++g_statRuns;
    ++g_framesRun;
    HostEvents::bump(HostEvents::Frame);
    double secs = std::chrono::duration<double>(clock::now() - start).count();
    if (secs < 5.0) return;
    char lat[256] = "";
    double latMean, latMax; int uneven;
    if (g_vulkan && g_vk.takeLatency(latMean, latMax, uneven))
        snprintf(lat, sizeof lat, ", poll->display %.1f ms (max %.1f), %d uneven%s", latMean, latMax, uneven,
                 g_vk.takeCadence().c_str());
    double fillMs, targetMs; int underruns;
    const int refill = g_audioRefillWindows.load();
    if (refill > 0) g_audioRefillWindows = refill - 1;
    // Full speed is 97.5% of the game's own rate (2026-11-11: it was a fixed 58.5 fps, so a PAL game at 50 never
    // counted as keeping up and its underruns never raised the target).
    const bool normalPlay = !g_fastForward && !g_bench && refill == 0, fullSpeed = g_statRuns / secs >= 0.975 * g_av.timing.fps;
    g_audio.takeStats(normalPlay && fullSpeed, fillMs, targetMs, underruns,
                     g_av.timing.fps > 0 ? g_statRuns / g_av.timing.fps : -1.0, normalPlay && !fullSpeed);
    const int silent = std::min(g_audio.takeSilentUnderruns(), underruns);
    Thermal::update();
    // Reports: underruns and lag from the third window on. The first 10 s are the boot and the audio buffer
    // settling (Super Mario 64 on the Thor 2026-11-08: 89 + 40 underruns and a 486 ms lag max, then none).
    // Only windows at the game's own speed: fast-forward drops sound by design, and rewind / slow motion empty the ring
    // (refill), so their underruns aren't the player's crackle (player reports 161 + 176, 2026-11-30, Star Fox 64:
    // 1331 underruns in one fast-forward window, 0 in every normal one; the session read as crackling at full speed).
    const bool normalSpeed = !g_fastForward && refill == 0 && g_statRuns / secs <= 1.05 * g_av.timing.fps;
    const bool settled = ++g_sessStatWindows > 2 && normalSpeed;
    // Without those of a silence: a game that starts no sound for 25 s read as 1,500 gaps in a play with none.
    if (settled) g_sessUnderruns += underruns - silent;
    if (settled && lat[0]) {
        g_sessLatSum = g_sessLatSum.load() + latMean; ++g_sessLatWindows;
        if (latMax > g_sessLatMax.load()) g_sessLatMax = latMax;
    }
    {
        int st = Thermal::status(); float hr = Thermal::headroom();
        if (st > g_sessThermalMax.load()) g_sessThermalMax = st;
        if (!std::isnan(hr) && hr > g_sessHeadroomMax.load()) g_sessHeadroomMax = hr;
        g_sessGovernorDrops = Thermal::governorDrops();
    }
    double audioIn, audioOut; g_audio.takeRates(secs, audioIn, audioOut);
    const double deviceMs = g_audio.outputLatencyMs();
    {
        const soundstats::Path path = g_audio.path();
        std::lock_guard<std::mutex> lk(g_sessSoundMutex);
        g_sessSound.window(targetMs, g_av.timing.fps > 0 ? 100 * g_statRuns / secs / g_av.timing.fps : 100, settled, deviceMs, path);
    }
    char split[96] = "";
    char drew[48] = "";
    {
        static uint64_t drawNsBefore = 0;
        if (g_vulkan && g_rdpGpuNs && g_statRuns > 0) {
            const uint64_t n = g_rdpGpuNs();
            const uint64_t d = n >= drawNsBefore ? n - drawNsBefore : n;
            drawNsBefore = n;
            g_sessionGpuUs = d && g_statRuns ? (int)std::min<uint64_t>(d / g_statRuns / 1000, 10000000) : -1;
            if (d > 0) snprintf(drew, sizeof drew, ", GPU drew %.2f ms a frame", d / 1e6 / g_statRuns);
        }
    }
    {
        static uint64_t gpuNsBefore = 0;
        if (g_vulkan && g_statRuns > 0) {
            double gpuMs = -1;
            // A count lower than the last one (the core loaded again in this process starts its total at 0) is all new.
            if (g_rdpWaitNs) { const uint64_t n = g_rdpWaitNs(); gpuMs = (n >= gpuNsBefore ? n - gpuNsBefore : n) / 1e6 / g_statRuns; gpuNsBefore = n; }
            // Our own frame-fence waits are GPU time too (the RG 55G1's GoldenEye waits there, read 0.01 without them).
            // A core without joey64_rdp_wait_ns has only our fence waits: said so, not read as all the GPU time (audit
            // 0.2.10 Low 5: the old "(emulation X, present Y)" branch could no longer be reached).
            if (gpuMs >= 0) snprintf(split, sizeof split, " (emulation %.2f of it GPU %.2f, present %.2f)", g_statEmuMs / g_statRuns,
                                     gpuMs + g_statFenceMs / g_statRuns, g_statPresentMs / g_statRuns);
            else snprintf(split, sizeof split, " (emulation %.2f of it frame fence %.2f, present %.2f)", g_statEmuMs / g_statRuns,
                          g_statFenceMs / g_statRuns, g_statPresentMs / g_statRuns);
        }
    }
    // Dev N64_FRAMES_IN_FLIGHT: the frame starts its cap held this window and how long, part of "wait" (beginFrame).
    char cap[96] = "";
    if (g_vulkan) {
        uint32_t capBlocks; double capMs;
        if (const int c = g_vk.takeFlightCap(capBlocks, capMs); c > 0 && g_statRuns > 0)
            snprintf(cap, sizeof cap, " (in-flight cap %d: %u blocks, %.0f ms, %.2f ms a frame)", c, capBlocks, capMs,
                     capMs / g_statRuns);
    }
    LOGI("stats: %.1f emu fps, %.1f presented, %.1f dupes (%ux%u), run %.2f ms%s%s, wait %.2f ms%s, "
         "audio wait %.2f ms, fill %.0f/%.0f ms, %d underruns, device %.0f ms%s, slowest frame %.1f ms, %d over 33 ms%s%s, "
         "audio in %.0f Hz, out %.0f Hz",
         g_statRuns / secs, g_statPresents / secs, g_statDupes / secs, g_lastW, g_lastH,
         g_statRunMs / g_statRuns, split, drew, g_statWaitMs / g_statRuns, cap, g_statAudioWaitMs / g_statRuns, fillMs,
         targetMs, underruns, deviceMs, lat, g_statSlowestMs, g_statSlowFrames,
         gpuClockText().c_str(), Thermal::text().c_str(), audioIn, audioOut);
    if (silent) LOGI("audio: %d of the %d underruns with no sound handed over (the game's own silence, before its first sound, or a speed with its sound off)", silent, underruns);
    hitch::logStatus();
    hitch::statsWindowEnd();
    if (g_statSlowFrames > 0) {
        std::string list;
        char one[40];
        for (int i = 0; i < std::min(g_statSlowFrames, kSlowList); ++i) {
            snprintf(one, sizeof one, "%s%.1f s %.1f ms", i ? ", " : "", g_slowList[i].at, g_slowList[i].ms);
            list += one;
        }
        LOGI("slow frames: %s%s", list.c_str(), g_statSlowFrames > kSlowList ? ", ..." : "");
    }
    {
        std::string c = clocksText();
        if (!c.empty()) LOGI("clocks: %s", c.c_str());
    }
    {
        static const bool threadStats = getenv("N64_THREAD_STATS") && *getenv("N64_THREAD_STATS") == '1';
        if (threadStats) { std::string t = threadsText(); if (!t.empty()) LOGI("threads: %s", t.c_str()); }
    }
    g_statRuns = g_statPresents = g_statDupes = 0;
    g_statRunMs = g_statWaitMs = g_statAudioWaitMs = g_statSlowestMs = 0;
    g_statEmuMs = g_statPresentMs = g_statFenceMs = 0;
    g_statSlowFrames = 0;
    start = clock::now();
}

// GPU clock for the stats line, where the app may read it (Adreno kgsl sysfs; "" elsewhere or when SELinux denies it)
std::string gpuClockText() {
    static bool readable = true;
    if (!readable) return "";
    FILE* f = fopen("/sys/class/kgsl/kgsl-3d0/gpuclk", "r");
    long hz = 0;
    if (!f || fscanf(f, "%ld", &hz) != 1 || hz <= 0) { if (f) fclose(f); readable = false; LOGI("GPU clock: not readable here"); return ""; }
    fclose(f);
    return ", gpu " + std::to_string(hz / 1000000) + " MHz";
}

// Tester logs (2026-11-14): every 5 s, each CPU cluster's clock and the most it may run at now (a lowered
// most is the kernel's thermal or power limit), the GPU's clock against its own limit and how busy it is, so a dip
// in a session log shows whether the device slowed down. Files that can't be read are left out for the session.
static long readLong(const char* path) {
    FILE* f = fopen(path, "r");
    if (!f) return -1;
    long v = -1;
    if (fscanf(f, "%ld", &v) != 1) v = -1;
    fclose(f);
    return v;
}
// Thread item 2, DEV N64_THREAD_STATS=1 (2026-12-11; ARMSX2's ThreadObserver, cut down): every 5 s, each thread busy
// 0.5% of a core or more: name (the core's are "j64-..." with N64_THREAD_NAMES=1; ours "emu"), CPU %, run-queue wait %
// (both from /proc/<tid>/schedstat, % of wall time) and the core it last ran on; then each cluster's mean clock over the
// window from time_in_state, where the app may read it (a cur_freq read only shows the clock while we run).
std::string threadsText() {
    struct Prev { uint64_t run, wait; };
    static std::unordered_map<int, Prev> prev;
    static std::chrono::steady_clock::time_point at;
    static std::vector<std::vector<std::pair<long, long long>>> tisPrev(16);
    static int tisOk = -1;
    const auto now = std::chrono::steady_clock::now();
    const double wallNs = at.time_since_epoch().count() ? std::chrono::duration<double, std::nano>(now - at).count() : 0;
    at = now;
    struct Row { double run, wait; std::string name; int cpu; };
    std::vector<Row> rows;
    std::unordered_map<int, Prev> cur;
    const pid_t me = gettid();
    if (DIR* d = opendir("/proc/self/task")) {
        while (dirent* e = readdir(d)) {
            const int tid = atoi(e->d_name);
            if (tid <= 0) continue;
            char path[64], buf[512];
            snprintf(path, sizeof path, "/proc/self/task/%d/schedstat", tid);
            unsigned long long run = 0, wait = 0;
            FILE* f = fopen(path, "r");
            if (!f) continue;
            const bool ok = fscanf(f, "%llu %llu", &run, &wait) == 2;
            fclose(f);
            if (!ok) continue;
            cur[tid] = {run, wait};
            auto it = prev.find(tid);
            if (wallNs <= 0 || it == prev.end()) continue;
            const double runPct = (run - it->second.run) * 100.0 / wallNs, waitPct = (wait - it->second.wait) * 100.0 / wallNs;
            if (runPct < 0.5) continue;
            std::string name = "?";
            snprintf(path, sizeof path, "/proc/self/task/%d/comm", tid);
            if ((f = fopen(path, "r"))) { if (fgets(buf, sizeof buf, f)) { name = buf; while (!name.empty() && name.back() == '\n') name.pop_back(); } fclose(f); }
            if (tid == me) name = "emu";
            int cpu = -1;
            snprintf(path, sizeof path, "/proc/self/task/%d/stat", tid);
            if ((f = fopen(path, "r"))) {
                if (fgets(buf, sizeof buf, f)) {
                    // field 39 (processor), counted after the ')' that ends the name
                    if (const char* q = strrchr(buf, ')')) { int field = 2; for (const char* c = q + 1; *c; ++c) if (*c == ' ' && ++field == 39) { cpu = atoi(c + 1); break; } }
                }
                fclose(f);
            }
            rows.push_back({runPct, waitPct, name, cpu});
        }
        closedir(d);
    }
    prev.swap(cur);
    std::sort(rows.begin(), rows.end(), [](const Row& a, const Row& b) { return a.run > b.run; });
    std::string out;
    char one[96];
    for (size_t i = 0; i < rows.size() && i < 10; ++i) {
        snprintf(one, sizeof one, "%s%s %.1f%% (wait %.1f%%) cpu%d", i ? ", " : "", rows[i].name.c_str(), rows[i].run, rows[i].wait, rows[i].cpu);
        out += one;
    }
    // Cluster mean clocks from time_in_state (freq kHz, time in 10 ms units)
    std::string means;
    for (int pol = 0; pol < 16 && tisOk != 0; ++pol) {
        char path[96];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpufreq/policy%d/stats/time_in_state", pol);
        FILE* f = fopen(path, "r");
        if (!f) continue;
        std::vector<std::pair<long, long long>> now2;
        long fr; long long t;
        while (fscanf(f, "%ld %lld", &fr, &t) == 2) now2.emplace_back(fr, t);
        fclose(f);
        if (now2.empty()) continue;
        tisOk = 1;
        auto& old = tisPrev[pol];
        if (old.size() == now2.size()) {
            double sum = 0, tot = 0;
            for (size_t k = 0; k < now2.size(); ++k) { const double dt = now2[k].second - old[k].second; sum += dt * now2[k].first; tot += dt; }
            if (tot > 0) { snprintf(one, sizeof one, "%spolicy%d %.0f", means.empty() ? "" : ", ", pol, sum / tot / 1000); means += one; }
        }
        old.swap(now2);
    }
    if (tisOk < 0) { tisOk = 0; LOGI("threads: time_in_state not readable here"); }
    if (!means.empty()) out += "; mean clocks " + means + " MHz";
    return out;
}

std::string clocksText() {
    static int policies = -1;            // policy numbers found, as a bit set
    if (policies < 0) {
        policies = 0;
        char path[96];
        for (int i = 0; i < 16; ++i) {
            snprintf(path, sizeof path, "/sys/devices/system/cpu/cpufreq/policy%d/scaling_cur_freq", i);
            if (readLong(path) > 0) policies |= 1 << i;
        }
        if (!policies) LOGI("clocks: CPU clocks not readable here");
    }
    std::string out;
    char path[96], one[64];
    for (int i = 0; i < 16; ++i) {
        if (!(policies & (1 << i))) continue;
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpufreq/policy%d/scaling_cur_freq", i);
        long cur = readLong(path);
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpufreq/policy%d/scaling_max_freq", i);
        long max = readLong(path);
        if (cur <= 0) continue;
        if (max > 0) snprintf(one, sizeof one, "%scpu%d %ld/%ld", out.empty() ? "" : ", ", i, cur / 1000, max / 1000);
        else snprintf(one, sizeof one, "%scpu%d %ld", out.empty() ? "" : ", ", i, cur / 1000);
        out += one;
    }
    if (!out.empty()) out += " MHz";
    long gcur = readLong("/sys/class/kgsl/kgsl-3d0/gpuclk");
    if (gcur > 0) {
        long gmax = readLong("/sys/class/kgsl/kgsl-3d0/max_gpuclk");
        if (gmax > 0) snprintf(one, sizeof one, "%sgpu %ld/%ld MHz", out.empty() ? "" : ", ", gcur / 1000000, gmax / 1000000);
        else snprintf(one, sizeof one, "%sgpu %ld MHz", out.empty() ? "" : ", ", gcur / 1000000);
        out += one;
        long busy = readLong("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage");
        if (busy >= 0) { snprintf(one, sizeof one, ", %ld%% busy", busy); out += one; }
    }
    return out;
}

// ---- save RAM ---------------------------------------------------------------
// The core keeps EEPROM/SRAM/FlashRAM/Controller Pak in RETRO_MEMORY_SAVE_RAM; persisting it is
// the frontend's job. One .srm per ROM, named like RetroArch's (the ROM file name without its
// extension), so its Mupen64Plus-Next saves work as they are; written atomically when it changes:
// checked every ~2 s, on pause (Android may kill us after onPause) and on exit. ROMs without a
// name (the dev path) and saves from before names use the ROM's content hash instead.
std::string g_savePath, g_saveFallbackPath;
// What the .srm on disk holds, as a fingerprint (FNV-1a 64 over the bytes, then the size): loadSave sets it, and the
// writer publishes it inside its rename window (save_writer.h writeDurable). The crash flush compares the live save RAM
// against it and reads nothing else the writer keeps (it compared a copy the writer updated by memcpy after the rename:
// a crash between the two, or during the copy, read a stale or torn copy and could skip the newest save). A false
// match is 1 in 2^64. Async-signal-safe.
static std::atomic<uint64_t> g_diskPrint{0};
static uint64_t savePrint(const uint8_t* p, size_t n) {
    uint64_t h = 1469598103934665603ull;
    for (size_t i = 0; i < n; ++i) h = (h ^ p[i]) * 1099511628211ull;
    return (h ^ (uint64_t)n) * 1099511628211ull;
}
// The size of the save RAM the last write couldn't put on disk, 0 once one is written (MainActivity polls it: Not enough
// space to save, problem screens 2026-11-08). A failed write is tried again at the next check, as before.
std::atomic<int64_t> g_saveFailedBytes{0};
// A netplay joiner plays on the room's save (audit 4 H1): the core's open_*_file calls netplay_read_storage, which on
// every player but player 1 fills save RAM with the save player 1 sends. Writing that back would replace this
// device's own save with player 1's, so while a joiner is in a room its save RAM is never written; its own .srm
// stays as it was before the room. Player 1 (the device whose save the room plays on) saves as usual.
static std::atomic<bool> g_npRoomSave{false};
// The save is there and couldn't be read at the game's start: this play runs without it and never writes that file, so the
// progress in it stays (MainActivity says so: NativeBridge.saveHeld).
static std::atomic<bool> g_saveHeld{false};

// The 2 s check hands changed save RAM to a writer thread (save_writer.h); pause, exit and the GPU-lost stop write
// before returning. g_diskPrint says what is on disk (the crash flush compares against it). g_queuedSave (emulation
// thread) is the last copy handed over or written, what the check compares against. N64_SAVE_ASYNC=0: every write on
// the emulation thread, as before.
static std::vector<uint8_t> g_queuedSave;
static std::atomic<pid_t> g_saveEmuTid{0};   // the thread flushSave runs on (for the log line only)
static bool writeSaveFile(const std::string& path, const uint8_t* mem, size_t size) {
    SAVE_TEST_HOOK(0);
    const uint64_t print = savePrint(mem, size);
    if (!savewriter::writeDurable(path, path + ".tmp", mem, size, [&] { SAVE_TEST_HOOK(1); g_diskPrint.store(print); })) {
        LOGE("save: write failed (%s)", path.c_str()); g_saveFailedBytes = (int64_t)size; return false;
    }
    g_saveFailedBytes = 0;
    SAVE_TEST_HOOK(2);
    return true;
}
static savewriter::Writer& saveWriter() {
    static auto* w = new savewriter::Writer([](const std::string& path, const uint8_t* mem, size_t size) {
        const auto t0 = std::chrono::steady_clock::now();
        const bool ok = writeSaveFile(path, mem, size);
        if (ok) LOGI("save: file written, %zu bytes in %.1f ms (%s)", size,
                     std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count(),
                     gettid() == g_saveEmuTid ? "emulation thread" : "writer thread");
        return ok;
    }); // never deleted: the thread may still be writing when the process ends
    return *w;
}

void loadSave() {
    saveWriter().drain();
    g_saveHeld = false;
    auto* mem = static_cast<uint8_t*>(core.get_memory_data(RETRO_MEMORY_SAVE_RAM));
    size_t size = core.get_memory_size(RETRO_MEMORY_SAVE_RAM);
    if (!mem || !size) { LOGI("save: core exposes no save RAM"); return; }
    std::vector<uint8_t> data;
    const std::string* from = &g_savePath;
    auto got = savewriter::readSaveAgain(g_savePath, size, data);
    if (got == savewriter::SaveRead::None && !g_saveFallbackPath.empty()) {
        from = &g_saveFallbackPath;
        got = savewriter::readSaveAgain(g_saveFallbackPath, size, data);
    }
    if (got == savewriter::SaveRead::Whole) {
        std::copy(data.begin(), data.end(), mem);
        LOGI("save: loaded %zu/%zu bytes from %s", data.size(), size, from->c_str());
    } else if (got == savewriter::SaveRead::None) {
        LOGI("save: none yet (%s, %zu bytes)", g_savePath.c_str(), size);
    } else {
        g_saveHeld = true;
        LOGE("save: can't read %s (%s): this play runs without it and won't write it", from->c_str(), strerror(errno));
    }
    g_diskPrint.store(savePrint(mem, size));
    g_queuedSave.assign(mem, mem + size);
    saveWriter().takeFailed();
}

// async: the 2 s check (a copy to the writer thread); otherwise written before returning (pause, exit, GPU lost).
void flushSave(bool async = false) {
    hitch::Span span(hitch::SAVE);
    auto* mem = static_cast<uint8_t*>(core.get_memory_data(RETRO_MEMORY_SAVE_RAM));
    size_t size = core.get_memory_size(RETRO_MEMORY_SAVE_RAM);
    if (!mem || !size || g_savePath.empty() || g_saveHeld) return;
    g_saveEmuTid = gettid();
    // Pause, exit, GPU lost: a write under way ends (written or failed) before deciding what is on disk. Taking the
    // failure first let a write that failed during the drain leave the old file while this returned as if current.
    if (!async) saveWriter().drain();
    if (saveWriter().takeFailed()) g_queuedSave.clear(); // the writer's last write failed: hand it over (or write) again
    if (g_queuedSave.size() == size && !memcmp(g_queuedSave.data(), mem, size)) return;
    if (g_npRoomSave) {
        static bool said = false;
        if (!said) { said = true; LOGI("save: the room's save (player 1's) is in use: this device's own save is left as it was"); }
        return;
    }
    static const bool asyncOn = !(getenv("N64_SAVE_ASYNC") && *getenv("N64_SAVE_ASYNC") == '0');
    const auto t0 = std::chrono::steady_clock::now();
    auto heldMs = [&] { return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count(); };
    if (async && asyncOn) {
        saveWriter().submit(g_savePath, mem, size);
        g_queuedSave.assign(mem, mem + size);
        LOGI("save: %zu bytes handed to the writer, emulation thread held %.2f ms", size, heldMs());
        return;
    }
    if (saveWriter().writeNow(g_savePath, mem, size)) {
        g_queuedSave.assign(mem, mem + size);
        LOGI("save: wrote %zu bytes, emulation thread held %.2f ms", size, heldMs());
    }
}

// ---- crash flush --------------------------------------------------------------
// The core runs in the app's process, so a native crash ends the app. Save RAM is written every ~2 s, so a game's
// own save made just before a crash could be lost: a fatal signal (and an uncaught Java exception, through
// NativeBridge.crashFlush) writes it first, then hands the signal on so Android still writes its tombstone and the
// launcher still sees the native crash (2026-11-13, option B). Only async-signal-safe calls: the paths are
// made when the game loads, the save RAM's place and size are kept then, the file goes out with open/write/fsync/
// rename. Written over the .srm like any save (the per-start save backups hold the one before). The handlers go in
// at loadCore, before the core's: parallel-RDP's smart sync installs its own SIGSEGV handler at its first game and
// hands faults that aren't its own to the one before it (ours), so its page faults never reach this.
static char g_crashSrm[1024], g_crashTmp[1032], g_crashWriterTmp[1032]; // g_crashWriterTmp: writeSaveFile's temp file
static uint8_t* g_crashMem = nullptr;
static size_t g_crashSize = 0;
static std::atomic<bool> g_crashArmed{false};
// Netplay rollback and preemptive run-ahead put a few frames old state back, its save RAM too, and run those frames again. Until
// that's done the memory is older than what may be on disk already, so a crash then writes the save RAM from before it.
// Standard run-ahead's extra frames are the other way round, ahead of the game: what they save isn't the player's yet. Nor
// is what the frames nobody sees save (runUnseen, redrawPaused).
static std::vector<uint8_t> g_beforeBack;
static std::atomic<const uint8_t*> g_crashKept{nullptr};
// A crash on another thread (or the main thread's stuck driver) reads while the game goes on, so what it chose may stop
// counting half way: the live save RAM once extra frames change it, the kept copy once the next one is taken. It works on
// a copy of its own (g_crashCopy, made with the game) and takes it again when g_crashTurn moved meanwhile. The game's side
// never waits: it only counts, after each change of what counts and before touching either again.
static std::vector<uint8_t> g_crashCopy;
static std::atomic<uint32_t> g_crashTurn{0};
static void crashKeeps(const uint8_t* kept) {
    g_crashKept.store(kept, std::memory_order_release);
    g_crashTurn.fetch_add(1, std::memory_order_release);
    std::atomic_thread_fence(std::memory_order_seq_cst);
}
static void saveGoesBack() {
    if (!g_crashMem || !g_crashSize) return;
    g_beforeBack.assign(g_crashMem, g_crashMem + g_crashSize);
    crashKeeps(g_beforeBack.data());
}
// The frames ran. [ran] false: they don't count (they couldn't run again, the GPU was lost and the game stops; or they were
// extra ones), so the save RAM from before them goes back, and only then counts again. True when it had changed.
static bool saveIsBack(bool ran) {
    const uint8_t* kept = g_crashKept.load(std::memory_order_relaxed);
    const bool put = kept && !ran && memcmp(g_crashMem, kept, g_crashSize) != 0;
    if (put) memcpy(g_crashMem, kept, g_crashSize);
    if (kept) crashKeeps(nullptr);
    return put;
}
// The save RAM that counts now, copied whole; null when there is none, or it changed hands at every try (then the last
// save on disk stays). Safe in a signal handler: on the game's own thread nothing moves, so the first try holds.
static const uint8_t* crashTakeCopy() {
    if (!g_crashMem || !g_crashSize || g_crashCopy.size() != g_crashSize) return nullptr;
    for (int i = 0; i < 1000; ++i) {
        const uint32_t turn = g_crashTurn.load(std::memory_order_acquire);
        const uint8_t* mem = g_crashKept.load(std::memory_order_acquire);
        if (!mem) mem = g_crashMem;
        SAVE_TEST_HOOK(10);
        memcpy(g_crashCopy.data(), mem, g_crashSize);
        std::atomic_thread_fence(std::memory_order_acquire);
        if (g_crashTurn.load(std::memory_order_relaxed) == turn) return g_crashCopy.data();
    }
    return nullptr;
}
static std::atomic_flag g_crashOnce = ATOMIC_FLAG_INIT;
static const int kCrashSignals[] = {SIGSEGV, SIGBUS, SIGILL, SIGFPE, SIGABRT, SIGTRAP};
static struct sigaction g_crashOld[NSIG];

static void crashLine(const char* a, long n, const char* b) {
    char buf[160]; size_t o = 0;
    auto put = [&](const char* s) { while (*s && o < sizeof buf - 2) buf[o++] = *s++; };
    put(a);
    if (n >= 0) { char d[24]; int k = 0; do { d[k++] = char('0' + n % 10); n /= 10; } while (n && k < 23); while (k) { if (o < sizeof buf - 2) buf[o++] = d[--k]; } }
    put(b); buf[o++] = '\n'; buf[o] = 0;
    joeyLogRaw(buf);
}

// Writes the save RAM if it changed since the last write. Safe in a signal handler; once per process.
// The first flush's thread and whether it is done: a second crash on another thread (a SIGABRT while the Java crash's
// flush writes) waits for it, up to 1.5 s, so the process doesn't end mid-write; one nested on the same thread (a
// signal inside the flush) returns at once.
static std::atomic<pid_t> g_crashTid{0};
static std::atomic<bool> g_crashDone{false};
static void crashWriteSave(int sig) {
    if (!g_crashArmed.load(std::memory_order_acquire)) return;
    if (g_crashOnce.test_and_set()) {
        if (g_crashTid.load() == gettid()) return;
        for (int i = 0; i < 1500 && !g_crashDone.load(); ++i) { timespec ts{0, 1000000}; nanosleep(&ts, nullptr); }
        return;
    }
    g_crashTid.store(gettid());
    struct Done { ~Done() { g_crashDone.store(true); } } done;
    if (sig < 0) crashLine("crash flush: the GPU driver never came back", -1, "");
    else crashLine("crash flush: signal ", sig, sig ? "" : " (an uncaught Java exception)");
    const size_t size = g_crashSize;
    if (!g_crashMem || !size || !g_crashSrm[0]) return;
    // The writer renames nothing after this, so this copy is the last one renamed. Settled: no write was between its
    // rename and publishing it, so g_diskPrint is what is on disk; else write without comparing.
    const bool settled = savewriter::crashEnter();
    if (g_npRoomSave.load()) { crashLine("crash flush: the room's save is in use, this device's own is left as it was", -1, ""); return; }
    // Copied after that: no ordinary save newer than this copy can be on disk already.
    const uint8_t* mem = crashTakeCopy();
    if (!mem) { crashLine("crash flush: no whole copy of the save RAM, the last save stays", -1, ""); return; }
    if (!settled) crashLine("crash flush: a save write was under way, writing without comparing", -1, "");
    else if (g_diskPrint.load() == savePrint(mem, size)) { crashLine("crash flush: save RAM unchanged since the last write", -1, ""); return; }
    int fd = open(g_crashTmp, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600);
    if (fd < 0) { crashLine("crash flush: cannot open the save", -1, ""); return; }
    const uint8_t* p = mem; size_t left = size; bool ok = true;
    while (left > 0) { ssize_t w = write(fd, p, left); if (w <= 0) { ok = false; break; } p += w; left -= (size_t)w; }
    ok = fsync(fd) == 0 && ok;
    close(fd);
    // A window still open may yet rename the writer's older copy (a thread descheduled between the gate and rename(),
    // past the wait): its source goes first, so that rename fails. Never conclude from the wait that it won't come.
    if (ok && !settled) unlink(g_crashWriterTmp);
    if (!ok || rename(g_crashTmp, g_crashSrm) != 0) { unlink(g_crashTmp); crashLine("crash flush: save write failed", -1, ""); return; }
    crashLine("crash flush: save RAM written, ", (long)size, " bytes");
}

// Where a crash was: the thread, and the code with its callers (library and offset), from the frame pointers. Android's own
// trace often stops at the first line, as in a Vulkan loader a custom driver brought (a copy without a file). Only system
// calls: the stack is read with process_vm_readv, which fails where a plain read would crash again.
static void crashWhere(const char* what, uint64_t pc) {
    // "start-end perms offset dev inode  path"
    char line[320], buf[4096]; size_t n = 0; uint64_t start = 0, off = 0; bool hit = false;
    const int fd = open("/proc/self/maps", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return;
    for (ssize_t got; !hit && (got = read(fd, buf, sizeof buf)) > 0;)
        for (ssize_t i = 0; i < got && !hit; ++i) {
            if (buf[i] != '\n') { if (n < sizeof line - 1) line[n++] = buf[i]; continue; }
            line[n] = 0; n = 0;
            const char* c = line;
            auto hex = [&] { uint64_t v = 0; for (;; ++c) { if (*c >= '0' && *c <= '9') v = v * 16 + (*c - '0'); else if (*c >= 'a' && *c <= 'f') v = v * 16 + (*c - 'a' + 10); else return v; } };
            start = hex(); if (*c == '-') ++c;
            const uint64_t end = hex();
            hit = pc >= start && pc < end;
            if (hit) { c += 6; off = hex(); }
        }
    close(fd);
    const char* name = "no map";
    if (hit) { name = line; for (const char* c = line; *c; ++c) if (*c == '/' || *c == '[') name = *c == '/' ? c + 1 : c; }
    char out[420]; size_t o = 0;
    auto put = [&](const char* s) { while (*s && o < sizeof out - 24) out[o++] = *s++; };
    put("crash flush: "); put(what); put(name); put(hit ? "+0x" : " 0x");
    { const uint64_t v = hit ? pc - start + off : pc; char d[17]; int k = 0; uint64_t x = v; do { d[k++] = "0123456789abcdef"[x & 15]; x >>= 4; } while (x); while (k) out[o++] = d[--k]; }
    out[o++] = '\n'; out[o] = 0;
    joeyLogRaw(out);
}
static void crashTrace(void* uc) {
#if defined(__aarch64__)
    static std::atomic_flag once = ATOMIC_FLAG_INIT;
    if (!uc || once.test_and_set()) return;
    char name[17] = {}; prctl(PR_GET_NAME, name);
    crashLine("crash flush: thread ", (long)gettid(), "");
    crashLine("crash flush: named ", -1, name);
    const auto& m = static_cast<ucontext_t*>(uc)->uc_mcontext;
    crashWhere("at ", m.pc);
    if (const uint64_t lr = m.regs[30] & 0x0000ffffffffffffull) crashWhere("returns to ", lr - 4);
    uint64_t fp = m.regs[29];
    for (int i = 0; i < 12 && fp && !(fp & 7); ++i) {
        uint64_t f[2] = {};
        iovec to{f, sizeof f}, from{reinterpret_cast<void*>(fp), sizeof f};
        if (process_vm_readv(getpid(), &to, 1, &from, 1, 0) != (ssize_t)sizeof f || !f[1]) break;
        crashWhere("called from ", (f[1] & 0x0000ffffffffffffull) - 4);
        if (f[0] <= fp) break;
        fp = f[0];
    }
#else
    (void)uc;
#endif
}

static void crashHandler(int sig, siginfo_t* info, void* uc) {
    joeyLogFlush(500);
    crashWriteSave(sig);
    crashTrace(uc);
    const struct sigaction& o = g_crashOld[sig];
    if (o.sa_flags & SA_SIGINFO) { if (o.sa_sigaction) { o.sa_sigaction(sig, info, uc); return; } }
    else if (o.sa_handler != SIG_DFL && o.sa_handler != SIG_IGN) { o.sa_handler(sig); return; }
    // Nothing before ours: the default action. Returning re-runs the faulting instruction (or abort() raises again).
    signal(sig, SIG_DFL);
    if (sig == SIGABRT || (info && info->si_code <= 0)) raise(sig); // sent, not a fault: re-running wouldn't bring it back
}

static void crashInstall() {
    static bool done = false;
    if (done) return;
    done = true;
    for (int sig : kCrashSignals) {
        struct sigaction sa = {};
        sa.sa_sigaction = crashHandler;
        sa.sa_flags = SA_SIGINFO | SA_ONSTACK;
        sigemptyset(&sa.sa_mask);
        if (sigaction(sig, &sa, &g_crashOld[sig]) != 0) LOGE("crash flush: no handler for signal %d", sig);
    }
    LOGI("crash flush: handlers in");
}

// After loadSave: what a crash would write, and where.
static void crashArm() {
    g_crashArmed.store(false);
    g_crashKept.store(nullptr);
    g_crashMem = static_cast<uint8_t*>(core.get_memory_data(RETRO_MEMORY_SAVE_RAM));
    g_crashSize = core.get_memory_size(RETRO_MEMORY_SAVE_RAM);
    // Never in a room played on the host's save: that memory outlives the game, and a flush held up past the game's end
    // would find the room's mark gone and write it over this device's own save.
    if (g_saveHeld || g_npRoomSave || !g_crashMem || !g_crashSize || g_savePath.empty() || g_savePath.size() + 5 >= sizeof g_crashSrm) return;
    snprintf(g_crashSrm, sizeof g_crashSrm, "%s", g_savePath.c_str());
    snprintf(g_crashTmp, sizeof g_crashTmp, "%s.crash", g_savePath.c_str());
    snprintf(g_crashWriterTmp, sizeof g_crashWriterTmp, "%s.tmp", g_savePath.c_str()); // as writeSaveFile names it
    g_crashCopy.assign(g_crashSize, 0); // now: a signal handler can't make room
    g_crashArmed.store(true, std::memory_order_release);
}


// ---- save states --------------------------------------------------------------
// The core's state (retro_serialize: the M64+SAVE data) is taken and put back on the emulation
// thread between frames, the only place the core can do it. The UI side (StateFiles.kt) wraps it in
// RetroArch's state format and writes the file, so this side never touches the data folder.
// One request at a time: the JNI call waits for the emulation thread to serve it, also while the
// game is paused (a pause menu saves with the game paused).
struct StateRequest {
    bool save = true;
    // A picture instead of a state: the last frame the core drew, top-down RGBA8 in [data], [w] x [h]
    // (screenshots, the picture beside a state slot).
    bool capture = false;
    // The pause menu's Reset: the core's retro_reset, between frames like the rest.
    bool reset = false;
    // The load a start asks for (Continue, a slot, the recovery state): the state may be run unseen first (runUnseen).
    bool start = false;
    unsigned w = 0, h = 0;
    std::vector<uint8_t> data;   // filled by a save, read by a load
    std::vector<uint8_t> achv;   // the achievements' progress with it (RetroArch's ACHV block)
    std::vector<uint8_t> wide;   // automatic widescreen: the shape of the picture on screen with it (Joey64's "WIDE" block, one byte: g_wideShape's 1 or 2; empty with it off)
    std::vector<uint8_t> vru;    // the VRU game's word list with it (Joey64's "VRU " block; empty for other games)
    std::vector<uint8_t> cheats; // what the game had where cheats changed its memory (Joey64's "CHTO" block; empty when they changed nothing)
    bool putDisk = false;        // a 64DD state made with another disk in: [disk] goes in first ("": none), [diskWas] back when it doesn't load
    std::string disk, diskWas;
    SaveWait wait;               // a save between two words that belong together (wide_words.h)
    std::chrono::steady_clock::time_point asked = std::chrono::steady_clock::now();
    bool done = false, ok = false;
    bool seen = false;           // the core was ready and looked at it; false with ok false: it may work a moment later
};
std::mutex g_stateMutex;
std::atomic<bool> g_loadUnseen{false}; // the last load wasn't [seen]: not ready, another request in the way, or out of time
std::condition_variable g_stateCv;
StateRequest* g_stateReq = nullptr;
std::atomic<bool> g_statePending{false};
// The waiting request is a save. Not with g_pauseMutex held: an asker takes that one inside this one.
bool saveAsked() { std::lock_guard<std::mutex> lk(g_stateMutex); return g_stateReq && g_stateReq->save; }
std::atomic<int> g_stateAsking{0}; // requests other than a picture waiting for the one being served: they end an unseen run
// An unseen run is frames of the core, and one can hang: it runs without g_stateMutex, on its own copy of the state, so stop()
// and an asker out of time can still leave. [g_stateRunning]: one is going on (under the mutex). [g_stateTicket] changes with
// every request taken in and every asker that left: a run whose ticket is old answers nobody, whatever g_stateReq points at.
bool g_stateRunning = false;
std::atomic<uint64_t> g_stateTicket{0};
// Paused: draw the last picture again (NativeBridge.showAgain, the in-game Picture panel).
std::atomic<bool> g_showAgain{false};
// mupen64plus-next can't serialize before its emulation has started, so a request waits for the first
// frame. 1 frame (2026-11-06, was 30 like the dev N64_STATE load, which keeps 30): the Thor's
// 14-game test loaded all 56 Continues either way, done ~400 ms sooner. Dev env N64_STATE_READY=<frames>.
bool stateReady() {
    static const int n = getenv("N64_STATE_READY") && *getenv("N64_STATE_READY") ? atoi(getenv("N64_STATE_READY")) : 1;
    return g_coreRan && g_framesRun >= (uint32_t)n;
}

// A save state gets the game's own values where automatic widescreen changed them, so it loads the same with widescreen
// off (the wide ones are back before the next frame), also when the game changed some of them since. Not for rewind, which stays in the same play.
bool serializeOwn(void* d, size_t n) {
    const std::vector<size_t> wide = wideWords(true, true);
    const bool ok = core.serialize(d, n);
    if (!wide.empty()) g_wideCamera.write(wideRam(), wide, false); // these alone: the game may have changed others itself
    return ok;
}

// The game reads and writes files of its own while it runs, which no state holds: a 64DD disk, a Transfer Pak's Game Boy
// save. Set in loadGame, from what the core has (joey64_own_files).
bool g_ownFiles = false;
bool g_vruGame = false; // the core gives it the Voice Recognition Unit (port 4), which asks for the microphone. Set in loadGame.
EnvList g_withoutRunAhead; // what the app sets if this game turns run-ahead off (run_ahead_gate.h). Given before loadGame.
bool g_startLoaded = false; // a start's state is in: N64_HASH_RAM counts its frames from here
#ifdef JOEY64_LS_PILOT
// Interpolation is set for each frame before it runs.
static void armInterpolation(bool showIt) {
    if (configureInterp) {
        const unsigned hz = g_vk.beginInterpolation(showIt);
        if (interpGpuFull && interpGpuFull()) g_vk.interpolationGpuFull();
        g_vk.interpolationRate(hz, configureInterp(hz, [](const retro_vulkan_image* extra, unsigned mask) {
            g_vk.stageInterpolation(extra, mask);
        }));
    }
    if (nextPicture)
        nextPicture(g_vk.wantsNextPicture() ? +[](const retro_vulkan_image* next, unsigned state) {
            g_vk.offerNextPicture(next, state);
        } : nullptr);
}
#endif

// N64_START_RUN: 0 turns the unseen run off, another number is its limit in ms (StartRun::kMs unset; above it the run goes on
// that long whatever its frames take, to test what happens inside it).
double unseenMostMs() {
    static const double ms = getenv("N64_START_RUN") && *getenv("N64_START_RUN") ? std::clamp(atof(getenv("N64_START_RUN")), 0.0, 5000.0) : StartRun::kMs;
    return ms;
}
bool unseenAllowed(const StateRequest& r) {
    return r.start && unseenMostMs() > 0 && g_vulkan && g_vk.hasWindow() && !g_netplay && !g_bench && !g_fastForward && !g_paused &&
           !g_ownFiles && !g_vruGame && !Cheevos::hardcore();
}
// The GPU is gone: the host saw it, or only the core did, whose word is passed on here.
bool gpuLost() {
    if (!g_vulkan) return false;
    if (g_rdpGpuLost && !g_vk.lost())
        if (const int why = g_rdpGpuLost()) g_vk.coreLost(why);
    return g_vk.lost();
}
// A start's state was loaded: run it for a moment unseen and silent, so its code is compiled when it is loaded again and play
// starts. The caller then loads it again; false: the game stops, or the GPU or the core is gone, so there's nothing to load it
// into. It runs inside the serving of the request [ticket], so nothing of the frame loop sees these frames: no save written,
// no state, no rewind moment, no achievement, no count. The cartridge's save memory isn't in the state: put back here.
bool runUnseen(uint64_t ticket) {
    const auto from = std::chrono::steady_clock::now();
    StartRun run(1e3 / g_av.timing.fps, unseenMostMs());
    saveGoesBack(); // a crash in here writes the player's, not what these frames save
    g_unseen = true;
    const char* why = nullptr;
    while (!why) {
        if (!g_running) why = "the game stops";
        else if (g_paused) why = "paused";
        else if (g_surfaceChanged) why = "the window changed";
        else if (g_stateAsking > 0) why = "a save or load was asked for";
        else if (g_stateTicket != ticket) why = "nobody waits for it any more";
        else if (g_coreShutDown) why = "the core shut down";
        if (why) break;
        const auto t0 = std::chrono::steady_clock::now();
        if (!g_vk.beginFrame(false)) { why = "no swapchain"; break; }
#ifdef JOEY64_LS_PILOT
        armInterpolation(false);
#endif
        runCoreFrame();
        g_vk.endFrame();
        g_audio.frameRan();
        if (gpuLost()) { why = "the GPU is lost"; break; }
        switch (run.frame(std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count())) {
        case StartRun::End::InTime: why = "in time"; break;
        case StartRun::End::Frames: why = "frame limit"; break;
        case StartRun::End::Time: why = "time limit"; break;
        case StartRun::End::None: break;
        }
    }
    g_unseen = false;
    g_raFresh = false; // no unseen picture is the one to show for a repeat
    const bool wrote = saveIsBack(false);
    LOGI("state: %d frames run unseen before the start, %.0f ms (%s), slowest %.0f ms%s", run.frames(),
         std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - from).count(), why, run.slowest(),
         wrote ? ", save memory put back" : "");
    return g_running && !gpuLost() && !g_coreShutDown;
}

// Paused, with the texture pack changed: the game's next picture is drawn with it, unseen and silent as runUnseen's frames,
// shown, and the state from before goes back, so nothing of the game moved. Again until the pack's textures are in, a big
// pack's index takes a few seconds. What it can't be done for (a room, a disk, a state the core won't give now) gets its
// pack's textures when the game goes on. False: the GPU or the core went, or the state didn't go back, so the game can't go on.
// The cartridge's save memory is put back whatever ended it: it is what the next save writes.
//
// [look]: a resolution or a filter was changed too. What the state's moment had drawn already is in it at 1x, so the picture shown is the second new
// one from that moment, begun at the new resolution.
// [pause]: the pause it was asked in (g_pausesOver, read as the request was taken): not for the next one.
struct PausedHost {
    const uint32_t pause;
    std::vector<uint8_t> state, cheats;
    std::chrono::steady_clock::time_point from = std::chrono::steady_clock::now(), idled = from;
    uint32_t st[5] = {};
    unsigned w = g_lastW, h = g_lastH; int up = Display::opts().upscale, down = Display::opts().downscale; // the kept picture's
    bool same() const { return g_paused && g_pausesOver == pause; }
    bool goOn() { return g_running && same() && !g_statePending && !g_surfaceChanged && g_stepFrames == 0 && !g_coreShutDown && !gpuLost(); }
    bool inTime() { return std::chrono::steady_clock::now() - from < std::chrono::seconds(20); }
    bool taken() { if (!g_packState) return true; g_packState(st); return st[1] == g_packAsked.load(); }
    void begin() { saveGoesBack(); g_unseen = true; } // as in runUnseen
    // False: no swapchain. Its sound goes nowhere, so the audio isn't told of it: it isn't the game being silent.
    bool frame(bool& picture) {
        g_raFresh = false;
        if (!g_vk.beginFrame(false)) return false;
#ifdef JOEY64_LS_PILOT
        armInterpolation(false);
#endif
        runCoreFrame();
        g_vk.endFrame();
        picture = g_raFresh;
        return true;
    }
    void end() { g_unseen = false; g_raFresh = false; if (g_packState) g_packState(st); }
    // The cartridge's save memory goes back whether or not the state does: the game's end writes what is there.
    bool back() {
        const bool ok = !gpuLost() && !g_coreShutDown && core.unserialize(state.data(), state.size());
        saveIsBack(false);
        if (ok) giveCheatOriginals(cheats, RunAheadLoad);
        return ok;
    }
    // A widescreen change that waits for the game: every round starts with it as the pause left it, and so does the game.
    ChangeWait beside() { return g_wideWait.kept(g_wideDown && g_wideDown()); }
    void besideBack(const ChangeWait& was) { g_wideWait = was; }
    bool show() { return g_vk.showAgain(true); }
    // 1: the index is being read. Else as long as a draw of the last frame still waits for its texture.
    bool waiting() { return g_packState && (st[1] != g_packAsked.load() || st[0] == 1 || st[4] > 0); }
    void rest() {
        // What the pause does once a second goes on.
        if (std::chrono::steady_clock::now() - idled >= std::chrono::seconds(1)) { idled = std::chrono::steady_clock::now(); Cheevos::idle(); g_audio.whilePaused(); }
        std::unique_lock<std::mutex> lk(g_pauseMutex);
        g_pauseCv.wait_for(lk, std::chrono::milliseconds(st[0] == 1 ? 200 : 50), [] { return !g_paused || !g_running || g_statePending || g_stepFrames > 0 || g_surfaceChanged; });
    }
    bool keep() {
        if (!g_vk.keepPicture()) return false;
        w = g_lastW; h = g_lastH; up = Display::opts().upscale; down = Display::opts().downscale;
        return true;
    }
    void putBack() {
        if (!g_vk.keptPictureBack()) { LOGI("paused picture: no copy of the picture on screen to go back to"); return; }
        g_lastW = w; g_lastH = h; Display::opts().upscale = up; Display::opts().downscale = down;
        LOGI("paused picture: the last round's picture wasn't shown: the one on screen is kept");
    }
};

// The rounds for a changed resolution or filter, and a pack changed with it. [shown]: its picture is on screen.
static PausedRounds lookRounds(PausedHost& host, bool& shown) {
    PausedRounds r;
    bool seen = true; // the host's picture is the one on screen
    auto scaleWaits = [] { return g_optionsDirty || (g_rdpSwitchPending && g_rdpSwitchPending()); };
    // No play to keep smooth: the core changes its resolution at once, building the shaders it needs as it draws.
    if (g_rdpSwitchWait) g_rdpSwitchWait(0);
    const ChangeWait beside = host.beside();
    r.copied = host.keep();
    while (r.copied && r.shown && r.waiting && host.goOn() && host.inTime()) {
        bool ok = true, picture = false;
        auto run = [&] { ok = host.frame(picture); seen = false; ++r.frames; };
        host.begin();
        settleResolution();
        if (g_liveOptionsChanged.exchange(false)) applyLiveOptions();
        // Until the change is taken in: it waits for a new picture, which a slow game draws every third or fourth frame.
        for (int i = 0; ok && i < 12 && host.goOn() && !host.taken(); ++i) run();
        // The core reads a new resolution as a frame begins and changes over as one ends.
        for (int i = 0; ok && i < 3 && host.goOn() && scaleWaits(); ++i) run();
        const bool settled = !scaleWaits();
        // From the state's moment again, now that the resolution is in: the frames that took the change in had begun pictures
        // at the old one. The first frame after a load counts as a new picture whatever it shows, so it isn't one of the two.
        if (settled && ok && host.goOn()) {
            r.back = host.back();
            host.besideBack(beside);
            if (!r.back) { host.end(); break; }
            host.begin();
            run();
        }
        bool drew = false;
        for (int n = 0; n < (settled ? 2 : 1); ++n) {
            picture = false;
            for (int i = 0; ok && i < 12 && host.goOn() && !picture; ++i) run();
            drew = ok && picture;
        }
        host.end();
        r.back = host.back();
        host.besideBack(beside);
        if (!r.back) break;
        // Not once the game goes on or its window goes: something asked for meanwhile comes first.
        if (drew && host.goOn()) {
            r.shown = host.show();
            seen = true;
            r.pictures += r.shown;
            if (r.shown && settled) shown = true;
        }
        r.waiting = ok && (!settled || host.waiting());
        if (r.waiting && r.shown) {
            if (seen) r.copied = host.keep();
            if (r.copied) host.rest();
        }
    }
    if (!seen) host.putBack();
    if (g_rdpSwitchWait) g_rdpSwitchWait(g_ffUpscale.atOnce() ? 0 : 1);
    settleResolution(); // the UI thread is told which resolution it became
    return r;
}

bool redrawPaused(bool look, uint32_t pause) {
    PausedHost host{pause};
    struct Told { // however this ends, unless another ask came meanwhile or the game went on
        bool look; PausedHost& host; int how = LookCant;
        ~Told() { std::lock_guard<std::mutex> lk(g_pauseMutex); if (look && !g_lookRedraw && host.same()) g_lookDrawn = how; }
    } told{look, host};
    if (!host.same()) return true;
    if (gpuLost() || g_coreShutDown) return false;
    if (!(g_packState || look) || !g_vulkan || !g_vk.hasWindow() || g_netplay || g_ownFiles || g_vruGame || g_bench ||
        !stateReady() || (g_rewindHeld && g_rewindActive)) return true;
    host.state.resize(core.serialize_size());
    if (host.state.empty() || !core.serialize(host.state.data(), host.state.size())) { LOGI("paused picture: no state to draw it again from"); return true; }
    takeCheatOriginals(host.cheats);
    // Without it a save would get a picture from after the pause: this one isn't drawn then.
    if (!g_pausedShot.aside() && (!g_vk.capture(g_pausedShot.data, g_pausedShot.w, g_pausedShot.h) || g_pausedShot.data.empty())) {
        g_pausedShot = {};
        LOGI("paused picture: the one on screen couldn't be kept, not drawn again");
        return true;
    }
    PausedRedraw round; // which frame's picture after a pack alone (paused_redraw.h)
    bool lookShown = false;
    const PausedRounds r = look ? lookRounds(host, lookShown) : pausedRounds(round, host);
    if (lookShown) told.how = LookShown;
    static const bool resumeFirst = getenv("N64_RESUME_FIRST") && *getenv("N64_RESUME_FIRST") == '1';
    g_redrawnStands = !resumeFirst && r.back && r.shown && (look ? lookShown : round.shown()) && g_vk.keepPicture();
    if (!g_redrawnStands) g_vk.dropKeptPicture();
    if (r.frames) g_soundJoin.arm();
    // A new window or a state request came between: they go first, then this again.
    if (r.back && g_running && g_paused && !host.goOn()) {
        std::lock_guard<std::mutex> lk(g_pauseMutex);
        if (look && host.same() && !lookShown) g_lookRedraw = true;
        else if (!look && host.same() && !r.pictures) g_packRedraw = true;
    }
#ifdef JOEY64_LS_PILOT
    g_vk.invalidateGeneration();
#endif
    freeze::disturbed.fetch_add(1, std::memory_order_relaxed); freeze::changes.fetch_add(1, std::memory_order_relaxed);
    const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - host.from).count();
    if (look) LOGI("paused picture: drawn again %d times, %d frames, %.0f ms", r.pictures, r.frames, ms);
    else LOGI("texture pack: the paused picture drawn again %d times, %d frames, %.0f ms, from frame %d%s", r.pictures, r.frames, ms, round.at(),
              !round.shown() ? "; none with this pack: the old one stays" : !round.lastRound() || r.waiting ? "; some textures may be missing" : "");
    if (!r.copied) LOGE("paused picture: no copy of it could be made: no more frames were run for it");
    if (!r.shown) LOGI("paused picture: it didn't get on screen: it is there the next time it is drawn");
    if (!r.back && !gpuLost() && !g_coreShutDown.exchange(true)) LOGE("paused picture: the game's state didn't go back after it: it stops");
    return !gpuLost() && !g_coreShutDown;
}

// Serves a waiting request. [ready]: the core has run long enough. Too early, a request waits for a
// later frame, unless [failEarly] (paused: no frame is coming), when it fails. True: a start's state was run unseen, so the
// frame loop's own checks (stop, pause, a core or GPU that's gone) come before the next frame.
bool serveStateRequest(bool ready, bool failEarly) {
    hitch::Span span(hitch::STATE);
    if (!g_statePending) return false;
    std::unique_lock<std::mutex> lk(g_stateMutex);
    StateRequest* r = g_stateReq;
    if (!r) { g_statePending = false; return false; }
    if (!ready && !failEarly) return false;
    const uint64_t ticket = g_stateTicket;
    StateRequest own; // the load's own copy once it runs unseen: [r] is the asker's, who may leave meanwhile
    bool ran = false;
    auto t0 = std::chrono::steady_clock::now();
    const char* what = r->reset ? "reset" : r->capture ? "capture" : r->save ? "save" : "load";
    r->seen = ready;
    if (!ready) {
        r->ok = false;
        LOGE("state: %s asked for before the core was ready", what);
    } else if (r->reset) {
        companion::jumped();
        core.reset();
        g_pausedShot.drop();
#ifdef JOEY64_LS_PILOT
        g_vk.invalidateGeneration();
#endif
        g_audio.discard();
        Cheevos::reset();
        freeze::disturbed.fetch_add(1, std::memory_order_relaxed); freeze::changes.fetch_add(1, std::memory_order_relaxed);
        r->ok = true;
        g_rewind.clear(); // rewind starts over from here
    } else if (r->capture) {
        if (g_pausedShot.gone) r->ok = false;
        else if (!g_pausedShot.data.empty()) { r->data = g_pausedShot.data; r->w = g_pausedShot.w; r->h = g_pausedShot.h; r->ok = true; }
        else r->ok = g_vulkan ? g_vk.capture(r->data, r->w, r->h)
                         : g_egl.capture((int)g_lastW, (int)g_lastH, g_hw.bottom_left_origin, r->data);
        if (!g_vulkan) { r->w = g_lastW; r->h = g_lastH; }
        if (!r->ok) r->data.clear();
    } else if (r->save) {
        // Between two words that belong together (wide_words.h) the state would hold half of each: the next frame's instead,
        // 10 at most (SaveWait). With no next frame coming it goes at once; the worst then is one wall in one picture (Doom 64).
        const bool still = failEarly || (g_rewindHeld && g_rewindActive && g_rewindAtOldest) || !(g_vulkan ? g_vk.hasWindow() : g_egl.hasWindow());
        const long long ms = std::chrono::duration_cast<std::chrono::milliseconds>(t0 - r->asked).count();
        if (r->wait.hold(!still && wideWait(true), still, g_framesRun.load(), ms)) return false;
        if (r->wait.looked) LOGI("state: the save waited %d frames (%lld ms), the game was in code widescreen changes", r->wait.frames, ms);
        size_t n = core.serialize_size();
        r->data.resize(n);
        r->ok = n > 0 && serializeOwn(r->data.data(), n);
        if (!r->ok) r->data.clear();
        else {
            Cheevos::captureProgress(r->achv);
            const std::string w = vruStateWords();
            r->vru.assign(w.begin(), w.end());
            if (const int shape = g_wideShape ? g_wideShape() : 0) r->wide.assign(1, (uint8_t)shape);
            takeCheatOriginals(r->cheats);
        }
    } else if (Cheevos::hardcore()) {
        // RetroAchievements Hardcore: no state loads (the app turns them away first; a start from a state plays Casual).
        r->ok = false;
        LOGE("state: load refused, Hardcore is on");
    } else if (r->data.size() < 44 || memcmp(r->data.data(), "M64+SAVE", 8) != 0) {
        // Not the core's data. mupen64plus-next must never see it: its libretro load returns on a wrong
        // magic without unlocking savestates_lock, and the emulation thread then hangs (found on the Thor
        // 2026-11-06 with a damaged file); it also reads the 44-byte header from shorter data.
        r->ok = false;
        LOGE("state: not mupen64plus-next state data (%zu bytes), not loaded", r->data.size());
    } else {
        // retro_unserialize gives the load's own result: false for another ROM's state, another major version or
        // data cut short (core libretro.c); the core logs why.
        auto load = [&] {
            companion::jumped();
            if (r->putDisk && !(g_ddPutNow && g_ddPutNow(r->diskWas.c_str(), r->disk.c_str()))) return false;
            if (!core.unserialize(r->data.data(), r->data.size())) {
                if (r->putDisk) g_ddPutNow(r->disk.c_str(), r->diskWas.c_str());
                return false;
            }
            r->putDisk = false;
            if (r->wide.size() == 1 && g_wideShapeSet) g_wideShapeSet(r->wide[0]);
            if (!r->vru.empty()) vruStateLoaded(r->vru.data(), r->vru.size());
            giveCheatOriginals(r->cheats, PlayerLoad);
            return true;
        };
        r->ok = load();
        if (r->ok && !failEarly && unseenAllowed(*r)) {
            ran = true;
            own.start = true;
            own.data.swap(r->data); own.achv.swap(r->achv); own.vru.swap(r->vru); own.wide.swap(r->wide); own.cheats.swap(r->cheats);
            r->ok = false; // until the second load is done: only that one counts
            r = &own;
            g_stateRunning = true;
            lk.unlock();
            const bool ok = runUnseen(ticket) && load() && !gpuLost() && !g_coreShutDown;
            lk.lock();
            g_stateRunning = false;
            r->ok = ok && g_running; // stopped while it loaded: nothing starts from it
        }
        if (r->ok && r->start) g_startLoaded = true;
        if (r->ok) g_wideWait = {}; // another moment of the game: a wait starts over
        freeze::disturbed.fetch_add(1, std::memory_order_relaxed); freeze::changes.fetch_add(1, std::memory_order_relaxed);
#ifdef JOEY64_LS_PILOT
        g_vk.invalidateGeneration();
#endif
        // Achievements carry on from the progress saved with the state, or start over without one.
        if (r->ok) Cheevos::stateLoaded(r->achv.data(), r->achv.size());
        if (r->ok) { g_audio.stateLoaded(); g_pausedShot.drop(); g_redrawnStands = false; }
        if (r->ok && ran) g_audio.fillFirst();
        if (r->ok) g_rewind.clear(); // rewind starts over from the loaded moment
    }
    if (ready)
        joeyLog(r->ok ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR, "joey64host", "state: %s %s, %zu bytes, %.1f ms", what, r->ok ? "done" : "FAILED", r->data.size(),
             std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count());
    if (g_stateTicket == ticket) { // else the asker left during the unseen run, and g_stateReq is the next one's or null
        if (ran) g_stateReq->ok = r->ok;
        g_stateReq->done = true;
        g_stateReq = nullptr;
        g_statePending = false;
    }
    g_stateCv.notify_all();
    return ran;
}

// Hands [req] to the emulation thread and waits for it, at most [timeoutMs]. False if it wasn't served.
bool runStateRequest(StateRequest& req, int timeoutMs) {
    const auto until = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeoutMs);
    if (!req.capture) ++g_stateAsking; // a picture can wait, a quit's save can't
    std::unique_lock<std::mutex> lk(g_stateMutex);
    if (g_stateRunning) g_stateCv.wait_until(lk, until, [] { return !g_stateRunning || !g_running; });
    if (!req.capture) --g_stateAsking;
    if (!g_running || g_stateReq || g_stateRunning) return false;
    // In netplay the emulation thread can be stuck in the core, waiting for the room (players to register, before
    // the first frame) or for a player's input: no request is served then, so fail at once rather than at the
    // timeout (2026-11-10: quitting a room nobody had joined waited ~20 s for the quit save).
    if (g_netplay && (g_framesRun == 0 || g_netplayWaitingFor != 0)) return false;
    g_stateReq = &req;
    ++g_stateTicket;
    g_statePending = true;
    { std::lock_guard<std::mutex> pl(g_pauseMutex); }   // so a paused emulation thread can't miss the wake-up
    g_pauseCv.notify_all();
    bool served = g_stateCv.wait_until(lk, until, [&] { return req.done || !g_running; });
    if (!req.done) {
        if (g_stateReq == &req) { g_stateReq = nullptr; g_statePending = false; ++g_stateTicket; }
        LOGE("state: %s not served (%s)", req.reset ? "reset" : req.capture ? "capture" : req.save ? "save" : "load", served ? "game stopped" : "timed out");
        return false;
    }
    return true;
}

// The big cores pinToBigCores chose, and the fastest of them (the highest capacity, the last on a tie): read from
// cpu_capacity, not from the thread's affinity, which leaves out cores the phone has parked (see splitBigCores).
static cpu_set_t g_bigCpus;
static int g_primeCpu = -1;
static int g_cpuCount = 0; // cores with a cpu_capacity file (pinToBigCores)
static int g_cap[CPU_SETSIZE] = {}; // each core's cpu_capacity (pinToBigCores)

// Keep the emulation thread on the big cores (capacity within 80% of the fastest): left to the
// scheduler it starts on little cores and only migrates as load builds. M4 adds thermal fallback.
void pinToBigCores() {
    int cap[CPU_SETSIZE] = {}, maxCap = 0, n = 0;
    for (; n < CPU_SETSIZE; ++n) {
        char path[96];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE* f = fopen(path, "r");
        if (!f) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > maxCap) maxCap = cap[n];
    }
    g_cpuCount = n;
    for (int i = 0; i < n; ++i) g_cap[i] = cap[i];
    if (!maxCap) return;
    cpu_set_t set; CPU_ZERO(&set);
    std::string cores;
    for (int i = 0; i < n; ++i)
        if (cap[i] * 10 >= maxCap * 8) { CPU_SET(i, &set); cores += std::to_string(i) + " "; }
    int r = sched_setaffinity(0, sizeof set, &set);
    g_bigCpus = set;
    for (int i = 0; i < n; ++i) if (CPU_ISSET(i, &set) && (g_primeCpu < 0 || cap[i] >= cap[g_primeCpu])) g_primeCpu = i;
    LOGI("emu thread pinned to cpus %s(%s)", cores.c_str(), r == 0 ? "ok" : strerror(errno));
}

// Then the emulation thread gets the fastest big core to itself and the threads that inherited its
// big-core mask (parallel-RDP's worker, threads created later) the other big cores. Mario Tennis on
// the Flip (2 big cores): 59.7 vs 57.2 fps in a match. Rescanned now and then for new threads.
// N64_PIN_SPLIT=0 in the environment turns it off.
// The fastest core comes from pinToBigCores (cpu_capacity), not from the thread's affinity (2026-11-21, Gauntlet
// Legends capped): the affinity the kernel reports leaves out a core the phone has parked, and a capped game's light
// load at the split often has the prime core parked (Odin 2 Portal: cpu 7, 3187 MHz), so the emulation thread went
// to cpu 6 alone (a 2.8 GHz core, held at 2477 MHz) for the whole play: 13.6 ms a frame against 9.7 on cpu 7,
// 58-59 fps. A parked core can't be the only one in a mask (EINVAL): the split then returns false and runLoop tries
// again every 30 frames until the core is up (Odin 2 Portal: on cpu 7 after 3 tries, 11.4 ms a frame, 60.1 fps).
// Dev: N64_PIN_PRIME=0 gives the old pick (the last core the affinity shows).
static bool g_splitInit = false; // the emulation thread is on its core alone (splitBigCores)
static int g_splitCpu = -1;       // that core
bool splitBigCores() {
    static cpu_set_t big, rest, one;
    bool& init = g_splitInit;
    static int tries = 0;
    if (!init) {
        // Thread item 3, DEV N64_PRIME_RULE=1 (2026-12-11; ARMSX2 Placement.h kPrimeCoreRatio): the emulation thread gets a
        // core of its own only where that core is a prime, 10% or more above the next big core; elsewhere (Dimensity 8300:
        // 1024 vs 996) it keeps every big core, shared with the helpers, and one cluster can sleep.
        static const bool primeRule = getenv("N64_PRIME_RULE") && *getenv("N64_PRIME_RULE") == '1';
        if (primeRule && g_primeCpu >= 0) {
            int next = 0;
            for (int i = 0; i < g_cpuCount; ++i) if (i != g_primeCpu && CPU_ISSET(i, &g_bigCpus) && g_cap[i] > next) next = g_cap[i];
            if (next > 0 && g_cap[g_primeCpu] * 100 < next * 110) {
                LOGI("emu thread not split: no prime core (cpu %d %d vs %d, under 10%% faster) (N64_PRIME_RULE=1)", g_primeCpu, g_cap[g_primeCpu], next);
                init = true;
                return true;
            }
            LOGI("emu thread split: cpu %d is a prime (%d vs %d) (N64_PRIME_RULE=1)", g_primeCpu, g_cap[g_primeCpu], next);
        }
        static const bool oldPick = getenv("N64_PIN_PRIME") && *getenv("N64_PIN_PRIME") == '0';
        int last = -1;
        if (!oldPick && g_primeCpu >= 0 && CPU_COUNT(&g_bigCpus) >= 2) {
            big = g_bigCpus; last = g_primeCpu;
        } else {
            CPU_ZERO(&big);
            if (sched_getaffinity(0, sizeof big, &big) || CPU_COUNT(&big) < 2) return true;
            for (int i = 0; i < CPU_SETSIZE; ++i) if (CPU_ISSET(i, &big)) last = i;
        }
        rest = big; CPU_CLR(last, &rest);
        // Dev N64_PIN_REST=nonemu (ten ideas #5, 2026-12-05): the helpers (parallel-RDP's ring, timeline and pipeline
        // threads, the DRC compile thread, the watchdog, the GPU clock keep-alive) get every core but the emulation
        // thread's, little ones too. On a 2+6 SoC (Helio G85, RG 55G1) "the other big cores" is one core for all of them.
        static const bool nonEmu = getenv("N64_PIN_REST") && strcmp(getenv("N64_PIN_REST"), "nonemu") == 0;
        if (nonEmu && g_cpuCount > 1) {
            CPU_ZERO(&rest);
            for (int i = 0; i < g_cpuCount; ++i) if (i != last) CPU_SET(i, &rest);
            LOGI("emu thread split: helpers on every core but cpu %d (N64_PIN_REST=nonemu)", last);
        }
        CPU_ZERO(&one); CPU_SET(last, &one);
        if (sched_setaffinity(0, sizeof one, &one) != 0) {
            if (tries++ < 3 || tries % 60 == 0) LOGI("emu thread: cpu %d is parked (%s), trying again in 0.5 s", last, strerror(errno));
            return false;
        }
        LOGI("emu thread on cpu %d alone", last);
        init = true;
        g_splitCpu = last;
    }
    pid_t self = gettid();
    std::string moved;
    // A mask of big cores only, shown without the parked ones, but not already the rest
    auto inBigOnly = [&](const cpu_set_t& s) {
        cpu_set_t a; CPU_AND(&a, &s, &big);
        return CPU_EQUAL(&a, &s) && !CPU_EQUAL(&s, &rest) && CPU_COUNT(&s) >= CPU_COUNT(&rest);
    };
    if (DIR* d = opendir("/proc/self/task")) {
        while (dirent* e = readdir(d)) {
            pid_t tid = atoi(e->d_name);
            if (tid <= 0 || tid == self) continue;
            cpu_set_t s; CPU_ZERO(&s);
            if (sched_getaffinity(tid, sizeof s, &s) == 0 && (CPU_EQUAL(&s, &big) || CPU_EQUAL(&s, &one) || inBigOnly(s)) &&
                sched_setaffinity(tid, sizeof rest, &rest) == 0) {
                moved += std::to_string(tid) + " ";
                // Dev N64_HELPER_NICE=<n> (ten ideas #5, 2026-12-05): the moved threads inherited the emulation thread's
                // nice -19; at <n> (e.g. -4 or 0) the emulation thread wins any core it shares with them (RG 55G1:
                // "waits on other threads"; AIR X: preempted 338 times in a window).
                static const char* niceEnv = getenv("N64_HELPER_NICE");
                if (niceEnv && *niceEnv) setpriority(PRIO_PROCESS, tid, std::clamp(atoi(niceEnv), -20, 19));
            }
        }
        closedir(d);
    }
    if (!moved.empty()) LOGI("threads moved off the emu thread's core: %s", moved.c_str());
    return true;
}

// The core parked under the thread (a Thor, 2026-11-22, Smash's VS screen): a thread whose one allowed core is parked
// runs on any core, little ones too: cpu 0-4 at 1.2-2.2 GHz, frames of 30-38 ms, with "on cpu 7 alone" logged before. Found
// off its core, it gets every big core again at once (never a little one) and the split is tried again later. True: moved.
bool checkSplitCore() {
    if (!g_splitInit || g_splitCpu < 0) return false;
    const int c = sched_getcpu();
    if (c < 0 || c == g_splitCpu) return false;
    sched_setaffinity(0, sizeof g_bigCpus, &g_bigCpus);
    g_splitInit = false;
    static int n = 0;
    if (++n <= 5 || n % 100 == 0) LOGI("emu thread: found on cpu %d (cpu %d parked): on the big cores again, %d times", c, g_splitCpu, n);
    return true;
}

// The core's worker threads (parallel-RDP's command worker, fence and pipeline threads, ...): they are not named,
// so they carry the process name like the emulation thread; the Java main thread (tid == pid) is left out.
std::vector<int32_t> coreWorkerThreads() {
    std::vector<int32_t> out;
    char self[32] = {0}, name[32];
    if (FILE* f = fopen("/proc/self/comm", "r")) { if (!fgets(self, sizeof self, f)) self[0] = 0; fclose(f); }
    const pid_t me = gettid(), pid = getpid();
    if (DIR* d = opendir("/proc/self/task")) {
        while (dirent* e = readdir(d)) {
            pid_t tid = atoi(e->d_name);
            if (tid <= 0 || tid == me || tid == pid) continue;
            std::string p = "/proc/self/task/" + std::to_string(tid) + "/comm";
            FILE* f = fopen(p.c_str(), "r");
            if (!f) continue;
            if (fgets(name, sizeof name, f) && (strcmp(name, self) == 0 || strncmp(name, "j64-", 4) == 0)) out.push_back(tid);
            fclose(f);
        }
        closedir(d);
    }
    return out;
}

// Emulation thread priority: nice -19 (Android's THREAD_PRIORITY_URGENT_AUDIO, mupen64plus-ae's "high priority
// thread"), the default since 2026-11-06 (chosen once the Odin 3 compat run with it, odin3-priocompat2, was
// 82/82; uncapped speed measured the same as nice 0 on all four devices).
// Dev: N64_THREAD_PRIO=<nice> sets another value (0 = Android's normal, the old default; -10 urgent display).
// N64_THREAD_PRIO_ALL=1 also gives the other threads already running in the process (parallel-RDP workers,
// audio) the same value.
void setEmuThreadPriority() {
    const char* env = getenv("N64_THREAD_PRIO");
    int nice = env && *env ? atoi(env) : -19;
    if (nice == 0) return;
    int r = setpriority(PRIO_PROCESS, 0, nice);
    LOGI("emu thread priority %d (%s), now %d", nice, r == 0 ? "ok" : strerror(errno), getpriority(PRIO_PROCESS, 0));
    const char* all = getenv("N64_THREAD_PRIO_ALL");
    if (!all || *all != '1') return;
    std::string done;
    if (DIR* d = opendir("/proc/self/task")) {
        while (dirent* e = readdir(d)) {
            pid_t tid = atoi(e->d_name);
            if (tid > 0 && tid != gettid() && setpriority(PRIO_PROCESS, tid, nice) == 0) done += std::to_string(tid) + " ";
        }
        closedir(d);
    }
    LOGI("threads given priority %d: %s", nice, done.c_str());
}

void runLoop() {
    g_emuTid = gettid();
    // EXPERIMENT (Performance mode's Battery saver, 2026-11-08): N64_PIN=0 leaves the threads where the
    // scheduler puts them: no big-core pinning and no split.
    const char* pinEnv = getenv("N64_PIN");
    const bool pin = !(pinEnv && *pinEnv == '0');
    if (pin) pinToBigCores(); else LOGI("emu thread not pinned (N64_PIN=0)");
    // Dev N64_PIN_MASK=<hex>, with N64_PIN=0: the emulation thread on these cores only, to try a slower CPU's frame split.
    if (const char* e = getenv("N64_PIN_MASK"); e && *e && !pin) {
        const unsigned long m = strtoul(e, nullptr, 16);
        cpu_set_t s;
        CPU_ZERO(&s);
        for (int i = 0; i < 16; ++i) if (m >> i & 1) CPU_SET(i, &s);
        LOGI("emu thread on cores %lx (N64_PIN_MASK): %s", m, sched_setaffinity(0, sizeof s, &s) == 0 ? "set" : strerror(errno));
    }
    setEmuThreadPriority();
    // Stutter and hang monitor (hitch_monitor.h, hakuX's): on unless N64_HITCH=0.
    hitch::emuThread(g_rdpWaitNs, g_rdpWaits);
    hitch::longFrames({g_prepareNs, g_slotWaitNs, [] { return g_audio.totalHeardUnderruns(); },
                       [] { return (unsigned)std::max(0.0, std::chrono::duration<double>(std::chrono::steady_clock::now() - g_loadStart).count()); }});
    // DEV (N64_GPU_TURBO=2): Adreno GPU clock pinned by a KGSL power constraint held by a keep-alive context
    // (DroidDeck's way, gpu_clock_pin.cpp); kept for the Portal slow-mode check (GPU stuck at 220 MHz). Mode 1
    // (adrenotools max clocks) was removed 2026-11-05 : no fps gain on the Odin 3 or Duo, more heat.
    const char* turboEnv = getenv("N64_GPU_TURBO");
    GpuClockPin clockPin;
    const bool pinAlways = turboEnv && *turboEnv == '2';
    if (pinAlways) LOGI("GPU clock pin %s", clockPin.start() ? "on" : "failed");
    // N64_GPU_TURBO=3 (Paper Mario 2026-11-14; the default on Adreno since 2026-11-17, GpuRules.settings): the pin only while the game makes the CPU wait on the GPU (10+
    // smart-sync waits a second), off after 5 quiet seconds. A wait is short GPU work then idle, so Standard mode's
    // governor keeps the GPU low (Portal: 401 MHz, 12.8 ms a frame; pinned 8.05 ms).
    const bool pinOnWaits = turboEnv && *turboEnv == '3';
    bool pinOn = false; int64_t pinCheckAt = 0; unsigned pinWaitsBefore = 0; int pinQuiet = 0;
    // N64_PIN_SHORT (with mode 3; azahar-rf deep dive idea 9, power; on by default since 2026-12-11, =0 for the pin on waits
    // alone): the pin only while frames run short of
    // time, not on waits alone (10+ waits a second is most of play in OoT and Smash, so the clock was held nearly
    // always). On: 10+ waits AND 3+ frames a second whose run took over 85% of the frame. Held, it's let go every
    // pinHoldS seconds for a test: the first second is left out (the governor takes some hundreds of ms to bring the
    // clock down, so it would read short frames that the low clock hasn't caused yet), and 3+ long frames in the second
    // take it back and double the hold (10 s to 120 s). In fast-forward frames are always long, so there it pins on waits
    // alone, as mode 3 does, and is never let go for a test. A pin that ends after 5 quiet seconds starts over at 10 s.
    const bool pinShort = pinOnWaits && !(getenv("N64_PIN_SHORT") && *getenv("N64_PIN_SHORT") == '0');
    int pinLong = 0, pinHoldS = 10, pinTesting = 0; int64_t pinSince = 0;
    // DEV N64_PIN_CHECK=1 (with N64_PIN_SHORT): a test ends at its second long frame that waited on the GPU, not after two
    // seconds of them, and one failed test puts the next off by 60 s, then 120 s. Every test cost late pictures in the games
    // that need the clock (Adreno 650 at 2x, 2026-12-21).
    // DEV N64_PIN_LATE=1 (with N64_PIN_SHORT): pictures ready late with little emulation in their frames also hold the
    // clock, for 60 s, longer when they come back soon after: a game that never waits on the GPU isn't seen by the rule
    // above, and the governor leaves the GPU at its lowest clock there. A picture late while the clock is held already
    // doesn't count: the clock isn't its cause, and holding longer only costs power.
    const bool pinCheck = pinShort && getenv("N64_PIN_CHECK") && *getenv("N64_PIN_CHECK") == '1';
    const bool pinLate = pinShort && getenv("N64_PIN_LATE") && *getenv("N64_PIN_LATE") == '1';
    // Both only while the GPU has real work: its share of the last second, doubled while the clock is held (the lowest clock
    // is under half the highest), at N64_PIN_GPU_PCT or more (22 by default, 0 = always). Below it the clock isn't why a
    // picture was late, and one stray late picture a minute would hold the clock for most of a play at 1x.
    const int pinGpuMin = getenv("N64_PIN_GPU_PCT") && *getenv("N64_PIN_GPU_PCT") ? atoi(getenv("N64_PIN_GPU_PCT")) : 22;
    int pinGpuPct = 0; uint64_t pinGpuNsBefore = 0; bool pinHeavy = pinGpuMin <= 0;
    int pinTestLong = 0; int64_t pinTestAt = 0;
    bool lateHold = false; unsigned lateSeen = 0; int64_t lateUntil = 0, lateEnded = 0; int lateHoldS = 60;
    // Frame generation: held too while a game falls behind with it (framegen_clock.h). Dev N64_INTERP_CLOCK=0: not.
    FramegenClock fgClock;
    bool fgClockOn = pinOnWaits && g_vulkan && !(getenv("N64_INTERP_CLOCK") && *getenv("N64_INTERP_CLOCK") == '0');
    int64_t fgClockAt = 0; int fgFrames = 0;
    auto pinStart = [&] { return lateHold || fgClock.held || clockPin.start(); };
    auto pinStop = [&] { if (!lateHold && !fgClock.held) clockPin.stop(); };
    auto fgLetGo = [&](const char* why) {
        if (!pinOn && !lateHold) clockPin.stop();
        LOGI("framegen: GPU clock let go, %s (held %u of %u s with it on, %u times)", why, fgClock.heldS, fgClock.onS, fgClock.holds);
    };
    // The clock goes up inside the frame that needs it, half a second at a time (gpu_clock_boost.h), in place of the rules
    // above, whose tests let it go for a second or two in games that need it; fast-forward and benchmarks keep those rules.
    // N64_PIN_BOOST=1 (GpuRules: the Adreno 710): all of that. Unset: only the speed hold (below), beside the rules above. 0: the
    // rules above alone.
    GpuClockBoost clockBoost;
    double betweenMs = 0; // what runs between two frames (a rewind moment, the state ring), smoothed over the frames
    uint64_t boostWaitSeen = 0, boostGpuSeen = 0;
    const char* boostEnv = getenv("N64_PIN_BOOST");
    bool boostOn = pinShort && g_vulkan && !(boostEnv && *boostEnv == '0');
    const bool boostFrames = boostEnv && *boostEnv == '1';
    if (boostOn) {
        const char* prio = getenv("N64_KGSL_PRIO");
        boostOn = clockBoost.start(pthread_self(), hitch::readyLate, boostFrames, prio && *prio && VkContext::customDriver() ? std::clamp(atoi(prio), 0, 15) : 0);
        LOGI("GPU clock boost %s", !boostOn ? "failed: the pin's rules stay" : boostFrames ? "on" : "on, for the speed hold only");
    }
    int64_t boostLogAt = 0;
    // No frames run (a pause, no window, the GPU lost, the core shut down): no clock is held through it. Both threads would go
    // on by themselves, the pin's for good; fast-forward uses the pin on every Adreno. The pin comes back with the next frame.
    bool clocksRest = false;
    auto restClocks = [&] {
        clockBoost.enable(false);
        if (fgClock.drop() == FramegenClock::LetGo) fgLetGo("no frames run"); // it starts over by itself
        fgClockAt = 0;
        if (!clocksRest && (pinAlways || pinOn || lateHold)) LOGI("GPU clock pin let go: no frames run");
        clocksRest = true;
        clockPin.stop(); // every time: a frame advance step can start it in the middle of a pause
    };
    auto wakeClocks = [&] {
        if (!clocksRest) return;
        clocksRest = false;
        if ((pinAlways || pinOn || lateHold) && !clockPin.start()) { pinOn = lateHold = false; LOGI("GPU clock pin failed after the pause"); }
    };
    if (pinCheck || pinLate) LOGI("GPU clock pin: early test end %s, hold on late pictures %s, from %d%% GPU", pinCheck ? "on" : "off", pinLate ? "on" : "off", pinGpuMin);
    // Thread item 1, DEV N64_SPIN_SHORT=<us> (2026-12-11; research/thread-placement-2026-12-11.md, ARMSX2 WaitPolicy): the
    // core's GPU waits spin up to <us> before sleeping only while frames run short of time (uncapped, fast-forward, or 3+
    // frames a second whose run took over 85% of the frame), so the CPU governor doesn't read the waits as idle and drop
    // the emulation core's clock (Odin 2 Portal Conker under arMLEt: cpu7 3187 -> 2480 MHz); at a comfortable 60 they sleep.
    // A fixed spin set for a test (N64_RDP_WAIT_SPIN_US, read by the core) wins: switching it here would set it to 0 at
    // every comfortable second.
    const char* eFixedSpin = getenv("N64_RDP_WAIT_SPIN_US");
    const bool fixedSpin = eFixedSpin && *eFixedSpin;
    const int spinShortEnv = getenv("N64_SPIN_SHORT") ? atoi(getenv("N64_SPIN_SHORT")) : 0;
    const unsigned spinShortUs = fixedSpin || spinShortEnv <= 0 ? 0 : (unsigned)spinShortEnv;
    bool spinOn = false; int spinLong = 0, spinChanges = 0; int64_t spinCheckAt = 0;
    // A1 (2026-12-14): long frames the GPU's own drawing fills (GPU drew >= N64_SPIN_GPU_PCT % of the frame, 80 by
    // default) don't turn the spin on: there the wait is the GPU's, spinning can't shorten it and only burns power (RG 476H
    // / Flip PD 1x +6.3% W, spinpw7). Needs the core's GPU time (N64_GPU_TIME); without it, or with =0, as before.
    const int spinGpuPct = getenv("N64_SPIN_GPU_PCT") ? atoi(getenv("N64_SPIN_GPU_PCT")) : 80;
    int spinFrames = 0; uint64_t spinGpuNsBefore = 0; bool spinGpuBound = false;
    // And only while the game falls behind (2026-12-14): long frames that still keep full speed don't need the clock
    // held up (Flip PD capped 1x: 30.3 shown a second with and without the spin, +0.10 W with it). A second under 97% of
    // the game's rate with 3+ long frames turns it on for 10 s, then it is tried off again. N64_SPIN_BEHIND=0: as before.
    const bool spinBehindRule = !(getenv("N64_SPIN_BEHIND") && *getenv("N64_SPIN_BEHIND") == '0');
    int64_t spinHoldUntil = 0;
    if (spinShortUs) LOGI("GPU wait spin %u us while short of time %s (N64_SPIN_SHORT)", spinShortUs, g_rdpSetSpin ? "ready" : "not in this core");
    else if (fixedSpin && spinShortEnv > 0) LOGI("GPU wait spin: N64_RDP_WAIT_SPIN_US=%s set, so N64_SPIN_SHORT is off", eFixedSpin);
    // The speed hold (speed_hold.h): the game runs under 97% of its speed while the core waits on the GPU, whatever makes its
    // frames long. The rules above only see a long retro_run, and a rewind moment and a picture's shader are outside it: Super
    // Mario 64 with both ran at 49 fps for 45 s with the big cores at 890 of 2400 MHz, pin and spin off (Adreno 642L). It keeps
    // the GPU's clock up through clockBoost and turns the wait spin on, which keeps the CPU's up, except where the GPU's own
    // drawing fills the frames. While it holds or tests, the pin's rule rests; it doesn't start while the pin holds, nor on a
    // hot device. N64_SPEED_HOLD=0: off.
    // Every wait of the core counts, not only smart sync's (N64_HOLD_WAITS=0: only those, as before): run-ahead waits while it
    // takes and puts back its state.
    const char* eSpeedHold = getenv("N64_SPEED_HOLD");
    const bool speedHoldOn = boostOn && !(eSpeedHold && *eSpeedHold == '0');
    speedhold::Rule speedHold;
    speedhold::Window speedWindow;
    const bool holdWaits = g_rdpWaitNs && !(getenv("N64_HOLD_WAITS") && *getenv("N64_HOLD_WAITS") == '0');
    // The same hold, without the spin, for a game at full speed that misses pictures because a frame waited on the GPU (MissHold).
    // N64_MISS_HOLD=0: off.
    const bool missHoldOn = speedHoldOn && g_rdpWaitNs && !(getenv("N64_MISS_HOLD") && *getenv("N64_MISS_HOLD") == '0');
    speedhold::MissHold missHold;
    hitch::GpuFrames missSeen = hitch::gpuFrames();
    int missSkip = 0; // frames that took a state: they wait whatever the clock
    double heldMs = 0, heldOfMs = 0; int64_t heldAt = 0, heldLogAt = 0; unsigned heldMissed = 0, heldNear = 0; // for the log
    bool spinBase = false; // what the spin's own rule says
    auto speedApply = [&] {
        clockBoost.speedHold(speedHold.on() || missHold.on());
        if (!spinShortUs || !g_rdpSetSpin) return;
        const bool want = spinBase || (speedHold.on() && !spinGpuBound);
        if (want != spinOn) { g_rdpSetSpin(want ? spinShortUs : 0); spinOn = want; ++spinChanges; }
    };
    auto speedDrop = [&](const char* why) {
        speedWindow.stop();
        const bool miss = missHold.stop(), speed = speedHold.stop();
        if (!miss && !speed) return;
        speedApply();
        LOGI("%s hold off: %s", speed ? "speed" : "missed pictures", why);
    };
    // DEV (N64_GPU_COUNTERS=1): Adreno GPU clock and busy % every 5 s, read through a KGSL context of our own
    GpuCounters gpuCounters;
    // Dev (item 31 heat runs): N64_FF_START=1 starts in fast-forward, as if R3 had been pressed
    if (getenv("N64_FF_START") && *getenv("N64_FF_START") == '1') g_fastForward = true;
    if (getenv("N64_GPU_COUNTERS") && *getenv("N64_GPU_COUNTERS") == '1') LOGI("GPU counters %s", gpuCounters.start() ? "on" : "failed");
    // EXPERIMENT: ADPF performance hint session for this thread (Android 13+)
    const char* hintEnv = getenv("N64_PERF_HINT");
    // N64_PERF_HINT=2 also adds the core's worker threads at the first thread split (WatermelonDS), and
    // N64_PERF_HINT_FF_US=<us> sets the target while uncapped (bench/fast-forward; default 1000 us, 0 = keep 8333).
    const int hintMode = hintEnv ? atoi(hintEnv) : 0;
    const bool useHint = hintMode >= 1;
    const char* hintFfEnv = getenv("N64_PERF_HINT_FF_US");
    const int64_t hintFfNs = (hintFfEnv && *hintFfEnv ? atoll(hintFfEnv) : 1000) * 1000;
    bool hintThreadsAdded = false;
    PerfHint perfHint;
    // DEV, azahar-rf deep dive ideas 3-4 (power): N64_PERF_HINT_WALL=1 reports each frame's wall work (acquire,
    // emulation, present; no pacing sleep) instead of the thread's CPU time; N64_PERF_HINT_TARGET=<percent> sets the
    // capped target to that share of the game's frame (default 50 = half a 60 Hz frame, as before; the emu thread is
    // already pinned to the fastest core, so a higher share only lets its clock run lower); N64_PERF_HINT_POWER=1
    // asks for power efficiency (Android 15+).
    const bool hintWall = getenv("N64_PERF_HINT_WALL") && *getenv("N64_PERF_HINT_WALL") == '1';
    const int hintPct = getenv("N64_PERF_HINT_TARGET") ? atoi(getenv("N64_PERF_HINT_TARGET")) : 0;
    bool hintPowerAsked = !(getenv("N64_PERF_HINT_POWER") && *getenv("N64_PERF_HINT_POWER") == '1');
    // DEV N64_PERF_HINT_GPU=1 (deep dive idea 2): each frame's wall work with its CPU and GPU parts; the GPU part is
    // the core's joey64_rdp_gpu_ns (render passes, read 2-3 frames late), which counts only with N64_GPU_TIME=1.
    const bool hintGpu = getenv("N64_PERF_HINT_GPU") && *getenv("N64_PERF_HINT_GPU") == '1';
    uint64_t (*rdpGpuNs)() = hintGpu && core.handle ? reinterpret_cast<uint64_t (*)()>(dlsym(core.handle, "joey64_rdp_gpu_ns")) : nullptr;
    if (hintGpu) LOGI("performance hint: GPU time %s", !rdpGpuNs ? "missing (older core)"
                      : getenv("N64_GPU_TIME") && *getenv("N64_GPU_TIME") == '1' ? "from the core"
                      : "0: the core counts it only with N64_GPU_TIME=1");
    uint64_t hintGpuBefore = rdpGpuNs ? rdpGpuNs() : 0;
    // EXPERIMENT (rewind_test.h): N64_REWIND_TEST=<frames between snapshots>.
    const int rewindEvery = getenv("N64_REWIND_TEST") ? atoi(getenv("N64_REWIND_TEST")) : 0;
    // Dev: N64_CRASH_TEST=<frames> crashes the game that many frames in, to check the crash flush: the kept copy of
    // the last write is changed first, so the flush writes the save RAM (the same bytes as the .srm), then a SIGSEGV.
    // Never set by the app. (The Java path: the debug PROBLEM broadcast's crash-java.)
    const char* crashTestEnv = getenv("N64_CRASH_TEST");
    const long crashTestAt = crashTestEnv ? atol(crashTestEnv) : 0;
    RewindTest rewindTest;
    {
        const char* ring = getenv("N64_STATE_RING");
        const int ringEvery = getenv("N64_STATE_RING_EVERY") ? atoi(getenv("N64_STATE_RING_EVERY")) : 60;
        g_stateRing.configure(ring && *ring ? ring : "", ringEvery, 5);
    }
    const char* noSplit = getenv("N64_PIN_SPLIT");
    const bool split = pin && !(noSplit && *noSplit == '0');
    const char* late = getenv("N64_LATE_INPUT");
    g_lateInput = !(late && *late == '0');
    LOGI("late input %s", g_lateInput ? "on" : "off");
    int splitIn = 300; // frames: the core's threads exist by then
    uint32_t renderersSeen = g_rdpRenderers ? g_rdpRenderers() : 0;
    if (g_rdpSwitchWait) g_rdpSwitchWait(1);
    int framesSinceSaveCheck = 0;
    bool ffApplied = false, benchApplied = false, catchUpApplied = false;
    int catchUps = 0, catchUpFrames = 0, catchUpLeft = 0, catchUpSinceLeft = 0; // netplay catch-up, logged every 5 s while it happens
    auto catchUpLogAt = std::chrono::steady_clock::now();
    // Dev (env N64_STATE=<raw save state file>): load it once the core has run a little (mupen64plus-next
    // can't load before), for repeatable benchmark scenes. RetroArch's RZIP states must be unpacked first.
    const char* statePath = getenv("N64_STATE");
    // N64_STATE_AT (dev): after how many frames, 30 without it; 1 is where a Continue loads.
    const char* stateAt = getenv("N64_STATE_AT");
    int stateWait = statePath && *statePath ? (stateAt && *stateAt ? atoi(stateAt) : 30) : -1;
    g_bench = getenv("N64_BENCH") && atoi(getenv("N64_BENCH")) == 1;
    // Never in a netplay room (N64_NETPLAY joins one, N64_NETPLAY_SERVE hosts one): every player has to run the same
    // frames, and run-ahead's extra frames and put back would send inputs out of step.
    const bool netplay = (getenv("N64_NETPLAY") && *getenv("N64_NETPLAY")) || (getenv("N64_NETPLAY_SERVE") && *getenv("N64_NETPLAY_SERVE"));
    const int runAheadAsked = getenv("N64_RUNAHEAD") ? std::clamp(atoi(getenv("N64_RUNAHEAD")), 0, 4) : 0;
    const int runAhead = netplay ? 0 : runAheadAsked;
    // N64_PRESENT_LATER: pictures presented by a thread of their own once drawn (VkContext::laterLoop). 2 while the game runs
    // behind (present_later_rule.h; GpuRules has the GPUs), 3 the same and from a load on, 1 always (dev). This mode stays off while pictures are drawn in between: two can go
    // out in one frame then, each with its own time. Interpolation turns itself off and on again in a play, so 2 asks each frame.
    const auto envOne = [](const char* key) { const char* v = getenv(key); return v && !strcmp(v, "1"); };
    // The second P2 picture can use the same thread with its own timestamp.
    // Only for a 60 fps code targeting 120, on a driver measured to block in present.
    const bool pairThread = envOne("N64_P2_THREAD") && envOne("N64_INTERP") && envOne("N64_INTERP_ONLY120");
    const bool laterPairs = envOne("N64_INTERP") || envOne("N64_LS_ACTIVE");
    const int laterAsked = g_vulkan && getenv("N64_PRESENT_LATER") ? atoi(getenv("N64_PRESENT_LATER")) : 0;
    const int laterMode = laterPairs && laterAsked == 1 ? 0 : laterAsked == 3 ? 2 : laterAsked;
    const bool laterEarly = laterAsked == 3; // as 2, and from a load on (Rule::early), sooner in a game it helped before
    // Never in a room or with run-ahead: a picture more of delay is what those are there to avoid.
    const bool laterNever = netplay || runAhead > 0;
    uint32_t laterChanges = freeze::changes.load(std::memory_order_relaxed), laterBuilds = g_vk.swapBuilds(), laterSwitches = g_rdpSwitches ? g_rdpSwitches() : 0;
    presentlater::Rule laterRule;
    presentlater::Memory laterMemory(laterEarly ? g_systemDir + "/present-thread.txt" : std::string());
    std::string laterKey;
    const auto laterLearn = [&] { // the game and the Resolution it is drawn at now
        if (!laterEarly) return;
        char hash[24];
        snprintf(hash, sizeof hash, "%016llx ", (unsigned long long)g_romHash);
        const std::string key = hash + upscaleName(drawnStep());
        if (key == laterKey) return;
        laterKey = key;
        // Dev N64_PRESENT_LATER_FORGET=1: as in a game never played before.
        static const char* forget = getenv("N64_PRESENT_LATER_FORGET");
        laterRule.early(!(forget && forget[0] == '1') && laterMemory.has(key));
    };
    laterLearn();
    uint64_t laterHeld = g_vk.presentNs(), laterWork = g_vk.laterWorkNs();
    g_vk.setPresentLater(laterMode == 1);
    if (laterAsked) LOGI("present thread: %s (N64_PRESENT_LATER=%d)", laterNever ? "never: a room or run-ahead" : laterPairs && !laterMode ? "never: pictures drawn in between" : laterMode == 1 ? "always"
                         : laterPairs ? "while the game runs behind and no pictures are drawn in between" : "while the game runs behind", laterAsked);
    // Before the frame it isn't for, and the seconds start over.
    const auto laterStop = [&](const char* why) {
        if (laterMode != 2 || !laterRule.stop()) return;
        g_vk.setPresentLater(false);
        LOGI("present thread off: %s", why);
    };
    if (runAhead) LOGI("run-ahead: %d frame%s", runAhead, runAhead > 1 ? "s" : "");
    else if (runAheadAsked) LOGI("run-ahead: off in a netplay room");
    std::vector<uint8_t> raState;
    double raSaveMs = 0, raLoadMs = 0, raExtraMs = 0; int raFrames = 0, raRefused = 0, raSaveRamPutBack = 0; std::vector<uint8_t> raCheats;
    // Preemptive frames (N64_RA_METHOD=1): a state is kept before every frame and each frame runs once, with its sound. When
    // what the game reads from the controllers changes, the state from [runAhead] frames back goes back and the frames
    // since run again with the new buttons, hidden and silent, then this one. The press then shows as early as with
    // the standard method, and a frame without a change costs one state. N64_RA_FORCE=<n> (dev): as if every nth changed.
    const bool raPreempt = runAhead > 0 && getenv("N64_RA_METHOD") && atoi(getenv("N64_RA_METHOD")) == 1;
    const int raForce = getenv("N64_RA_FORCE") ? atoi(getenv("N64_RA_FORCE")) : 0;
    auto padWords = reinterpret_cast<void (*)(uint32_t*)>(dlsym(core.handle, "joey64_pad_words"));
    struct PreSlot { uint32_t frame = 0; bool ok = false; std::vector<uint8_t> st, sram, cheats; };
    std::vector<PreSlot> preRing(raPreempt ? runAhead : 0);
    uint32_t preFrame = 0, prePad[4] = {}, preSeen = 0, preSwitches = 0;
    PreTaps preTaps; // a press the game was shown stays in at least one frame
    bool prePadKnown = false;
    struct { int frames = 0, back = 0, again = 0, refused = 0, noState = 0; double keepMs = 0, loadMs = 0, againMs = 0, worstMs = 0, worstKeepMs = 0; } prs;
    auto preTake = [&](uint32_t frame) {
        PreSlot& s = preRing[frame % preRing.size()];
        auto k0 = std::chrono::steady_clock::now();
        s.frame = frame;
        const size_t n = core.serialize_size();
        sizeState(s.st, n);
        g_keptState = (int)(frame % preRing.size());
        s.ok = n > 0 && core.serialize(s.st.data(), n);
        g_keptState = -1;
        if (s.ok) {
            takeCheatOriginals(s.cheats);
            auto* sram = static_cast<uint8_t*>(core.get_memory_data(RETRO_MEMORY_SAVE_RAM));
            const size_t sramSize = core.get_memory_size(RETRO_MEMORY_SAVE_RAM);
            if (sram && sramSize) s.sram.assign(sram, sram + sramSize); else s.sram.clear();
        } else ++prs.refused;
        const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - k0).count();
        prs.keepMs += ms; prs.worstKeepMs = std::max(prs.worstKeepMs, ms);
    };
    if (raPreempt) LOGI("run-ahead: preemptive frames, %d kept states%s", runAhead, padWords ? "" : ", but the core can't say what the game reads");
    // Netplay rollback prototype (dev N64_NETPLAY_ROLLBACK=<inputs> in a room, 2026-11-24): the
    // core guesses inputs not here yet (its l_hist). Each frame's state is kept here with the core's input counts; when
    // the core says a guess was wrong, the newest state from before that input goes back and the frames since run
    // again, hidden and silent, with what was heard. Off unless the core was started with it.
    auto rbWindowFn = reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_netplay_rb_window"));
    auto rbMarkFn = reinterpret_cast<void (*)(uint32_t*)>(dlsym(core.handle, "joey64_netplay_rb_mark"));
    auto rbRestoreFn = reinterpret_cast<void (*)(const uint32_t*)>(dlsym(core.handle, "joey64_netplay_rb_restore"));
    auto rbBadFn = reinterpret_cast<unsigned (*)(uint32_t*)>(dlsym(core.handle, "joey64_netplay_rb_bad"));
    auto rbReplayingFn = reinterpret_cast<void (*)(int)>(dlsym(core.handle, "joey64_netplay_rb_replaying"));
    auto rbFloorFn = reinterpret_cast<void (*)(const uint32_t*)>(dlsym(core.handle, "joey64_netplay_rb_floor"));
    auto rbNeedFn = reinterpret_cast<void (*)(uint32_t*)>(dlsym(core.handle, "joey64_netplay_rb_need"));
    auto rbPumpFn = reinterpret_cast<int (*)(int)>(dlsym(core.handle, "joey64_netplay_rb_pump"));
    // rb25: time sync's holds (a core without it sleeps 16 ms itself, which the audio pacing made up straight after)
    auto rbHoldFn = netplay ? reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_netplay_rb_hold")) : nullptr;
    if (const char* h = getenv("N64_NETPLAY_HOLD"); h && !strcmp(h, "sleep")) rbHoldFn = nullptr;
    const bool rbHave = netplay && rbWindowFn && rbMarkFn && rbRestoreFn && rbBadFn && rbReplayingFn && rbFloorFn && rbNeedFn && rbPumpFn;
    struct RbSlot { uint32_t frame = 0; bool ok = false; uint32_t np[5] = {}; std::vector<uint8_t> st, sram; };
    std::vector<RbSlot> rbRing;
    uint32_t rbFrame = 0;
    struct { int rollbacks = 0, replayed = 0, deepest = 0, tooDeep = 0, refused = 0, frames = 0, holds = 0, holdMs = 0, syncHolds = 0; double takeMs = 0, replayMs = 0, loadMs = 0, worstMs = 0; } rbs;
    auto rbTake = [&](uint32_t frame) {
        RbSlot& s = rbRing[frame % rbRing.size()];
        s.frame = frame;
        rbMarkFn(s.np);
        size_t n = core.serialize_size();
        sizeState(s.st, n);
        g_rbState = true;
        s.ok = n > 0 && core.serialize(s.st.data(), n);
        g_rbState = false;
        auto* sram = static_cast<uint8_t*>(core.get_memory_data(RETRO_MEMORY_SAVE_RAM));
        size_t sramSize = core.get_memory_size(RETRO_MEMORY_SAVE_RAM);
        if (s.ok && sram && sramSize) s.sram.assign(sram, sram + sramSize); else s.sram.clear();
        if (!s.ok) ++rbs.refused;
    };
    readPressScript();
    const char* probeEnv = getenv("N64_LAG_PROBE");
    const int probeAt = probeEnv && *probeEnv ? atoi(probeEnv) : -1;
    const bool probePress = !(probeEnv && strchr(probeEnv, '/')); // "<frame>/0": no press (env values can't hold a comma)
    int probeFrame = -1; // real frames since N64_STATE loaded
    // Without N64_STATE the probe counts from boot (a game's intro runs the same every time); N64_LAG_PROBE_LEN=<n>
    // hashes n frames from <frame> instead of 24 from <frame> - 3.
    if (probeAt >= 0 && stateWait < 0) probeFrame = 0;
    const int probeLen = getenv("N64_LAG_PROBE_LEN") ? atoi(getenv("N64_LAG_PROBE_LEN")) : 0;
    auto ffNext = std::chrono::steady_clock::now(), ffLastShown = ffNext, ffFrameAt = ffNext, capNext = ffNext, rewindNext = ffNext;
    QuietRun quietRun; // off with N64_QUIET_RUN=0
    uint32_t quietDrawn = 0;
    bool quietOn = false; // the frame about to run starts without a wait
    bool quietPaceOff = false; // its timed pacing is off: for that one frame, back on before anything else in the loop
    bool quietFresh = false; // a pause came in between: the frame before it doesn't count
    uint32_t quietChanges = freeze::changes.load(std::memory_order_relaxed);
    int64_t quietAt = 0;
    int quietFrom = 0;
    bool logResume = false; // set at a resume, logged by the first frame's pacing
    // Fast-forward's shown frames (2026-11-10: it stuttered and looked choppy): emulated frames since the
    // last one shown, and per 5 s how many were shown, how many frames each moved on, and how evenly they were spaced.
    int ffSinceShown = 0, ffShown = 0, ffPerMin = 99, ffPerMax = 0;
    // A shown slot whose frame turned out a repeat (the game drew nothing new) stays due for the next frames until
    // one brings a new picture (2026-11-10, Duo Conker: a 20 fps game repeats 2 refreshes in 3, so most shown slots
    // were repeats and only 20 pictures a second reached the screen; the new ones fell in frames not shown).
    bool ffDue = false;
    static const bool ffDueOn = !(getenv("N64_FF_DUE") && *getenv("N64_FF_DUE") == '0');
    double ffGapSum = 0, ffGapSq = 0;
    auto ffLastWake = ffNext, ffStepAt = ffNext, ffLogAt = ffNext; // fast-forward's even pacing
    double ffWorkEma = 0, ffPace = 0;
    int ffShort = 0, ffWinFrames = 0;
    // A step down is judged once its settling second is over: [ffHoldsBefore] what the level before held.
    double ffHoldsBefore = 0; bool ffJudgeStep = false, ffStepsOff = false;
    // The step's resolution isn't on yet: it is judged from when it is (its shaders are built while the game goes on).
    bool ffStepWaits = false; auto ffStepAsked = ffNext;
    // ... and [ffReachedBefore] the speed it really reached. A GPU-bound level is held back by the GPU, not the frame
    // work, so a step judged by the work alone looked "no faster" and went back up (Odin 2 Portal SM64 4x, 2026-12-06:
    // 4x reached 1.7x, 2x reached 4.00x when kept, but was sent back to 4x in 3 of 4 tries).
    double ffReachedBefore = 0;
    // Windows the judging waited because the lower level reached less than the level before: it is still compiling
    // pipelines after the rebuild (a first 2x: reached 1.03x against 4x's 1.74x, then 4.00x once settled).
    int ffJudgeWaits = 0;
    // ... and windows it waited while the core's pipelines were compiling (a compile running, or one finished since
    // the last window): with an empty cache the lower level keeps climbing while they finish (Odin 3 Portal 2026-12-07,
    // ql25c-o3p: 2x reached 1.00, 1.10, 1.21, 1.33x and was judged "no faster" against 4x's 1.30x, then 4x ran with 222
    // of 889 frames late). Up to 12 (6 s); [ffCompSeen] the counter at the last window.
    int ffCompileWaits = 0; uint64_t ffCompSeen = 0;
    int ffLate = 0, ffFrames = 0;
    // Late frames in the 0.5 s window, and a level kept by "no faster": [ffKeptAt] when, [ffKeptLate]/[ffKeptFrames]
    // the counts then, [ffRetries] how often it tried again this fast-forward (2 at most). A judgment made while a cold
    // cache was still building kept 4x for the rest of a long press with 19-25% of frames late, where 2x ran with none
    // (Odin 3 Portal 2026-12-07, ql25d-o3p); now a window with over 10% late counts as one that can't hold, and a kept
    // level still that late 5 s on tries the step down again.
    int ffWinLate = 0, ffKeptLate = 0, ffKeptFrames = 0, ffRetries = 0;
    std::chrono::steady_clock::time_point ffKeptAt{};
    int rewindTick = 0;
    bool rewindStepped = false;
    PauseSteps wideSteps;  // of this pause, or since the last frame advance in it (wide_words.h)
    bool widePaused = false; // this pause has settled
    if (!g_vulkan) g_egl.makeCurrent();
    // A frame without a wait has run (or something came in between): pacing is as it was before a pause, a state, a lost GPU
    // or the end of the game is looked at. Only this sets it: such frames never run in a room, whose catch-up owns it there.
    const auto quietPaceBack = [&] { if (quietPaceOff) { quietPaceOff = false; g_vk.setPaceOff(false); } };
    while (g_running) {
        quietPaceBack();
        // The GPU stopped answering: the save RAM is written, the game screen is told (coreShutDown 7) and closes, and this
        // thread fails any state request at once and waits for the stop instead of running frames.
        if (gpuLost()) {
            restClocks();
            if (!g_gpuLost.exchange(true)) { logLostGpu(runAhead); flushSave(); g_coreShutDown = true; LOGE("the GPU stopped answering: save RAM written, the game stops"); }
            serveStateRequest(false, true);
            // Waiting isn't a frame (audit 0.2.13 M5: the start-up window stayed open here and logged a false "HANG
            // while starting" every 5 s); the same in the two waits below.
            hitch::unmeasured();
            std::this_thread::sleep_for(std::chrono::milliseconds(50));
            continue;
        }
        // The core shut down (RETRO_ENVIRONMENT_SHUTDOWN: the game didn't start, or stopped): it runs no more frames,
        // so neither does this loop; it waits for the stop the game screen sends once it has polled coreShutDown
        // (release audit 2026-11-22: a core that never started left stop() waiting its whole 3 s, then the process was
        // ended as stuck). N64_SHUTDOWN_RUN=1 can continue only a game that actually started.
        static const bool shutRun = getenv("N64_SHUTDOWN_RUN") && *getenv("N64_SHUTDOWN_RUN") == '1';
        if (g_coreShutDown && (!g_coreRan || !shutRun)) {
            companion::clear();
            restClocks();
            // The window is still let go of at once (stopt-rp5 2026-11-22: without this, surfaceDestroyed waited its
            // whole 500 ms for a thread that no longer passed the frame loop's surface step).
            applySurfaceIfChanged();
            serveStateRequest(false, true);
            hitch::unmeasured();
            std::unique_lock<std::mutex> lk(g_pauseMutex);
            g_pauseCv.wait_for(lk, std::chrono::milliseconds(50), [] { return !g_running || g_surfaceChanged || g_statePending; });
            continue;
        }
        // Paused: the monitor's open window isn't a frame (release audit 2026-11-17: a pause over 0.5 s logged a HANG).
        const bool wasPaused = g_paused;
        // This frame is a frame advance step (the freeze check counts it as play at another speed, as before).
        bool stepped = false;
        bool gone = false; // the paused picture's redraw lost the game: the checks above end it
        if (wasPaused) {
            companion::clear();
            quietFresh = true;
            restClocks(); // first: the save can take a while
            flushSave(); hitch::unmeasured();
            // Black frame insertion: the last frame before the pause ends on a black repeat (audit 0.2.9).
            if (g_vulkan) g_vk.showPaused();
        }
        {
            std::unique_lock<std::mutex> lk(g_pauseMutex);
            for (;;) {
                // Paused only since the check above: not waited out here, or the clock stays held and the save unwritten
                // through it. The next round sees it.
                if (!wasPaused) break;
                // Paused between two words that belong together: a frame more, as frame advance runs one (PauseSteps).
                if (!widePaused && g_paused && g_running) {
                    if (wideSteps.step(wideWait(true))) { stepped = true; break; }
                    widePaused = true;
                }
                // Wakes once a second while paused so rc_client can keep the session alive (pings, retries).
                if (!g_pauseCv.wait_for(lk, std::chrono::seconds(1), [] { return !g_paused || !g_running || g_statePending || g_stepFrames > 0 || g_showAgain || g_surfaceChanged || g_packRedraw || g_lookRedraw; })) {
                    lk.unlock(); Cheevos::idle(); g_audio.whilePaused(); lk.lock();
                    continue;
                }
                if (!g_paused || !g_running) break;
                // Frame advance: one frame while staying paused (its sound is dropped, see audio_batch).
                if (g_stepFrames > 0) { --g_stepFrames; stepped = true; wideSteps = {}; break; }
                if (g_showAgain.exchange(false)) {
                    lk.unlock();
                    applySurfaceIfChanged();
                    retrySwapchainIfDue();
                    if (g_vulkan) g_vk.showAgain(true);
                    else if (g_egl.hasWindow() && g_lastW && g_lastH) g_egl.present((int)g_lastW, (int)g_lastH, g_hw.bottom_left_origin);
                    lk.lock();
                    continue;
                }
                // The window went (the app went to the background) or came back: taken at once, so the old one is let
                // go of before surfaceDestroyed returns (code audit 3, p5 L2).
                if (g_surfaceChanged) {
                    lk.unlock();
                    applySurfaceIfChanged();
                    lk.lock();
                    continue;
                }
                if (!g_statePending && (g_packRedraw || g_lookRedraw)) {
                    g_packRedraw = false;
                    const bool look = g_lookRedraw.exchange(false);
                    const uint32_t pause = g_pausesOver;
                    lk.unlock();
                    gone = !redrawPaused(look, pause);
                    lk.lock();
                    if (gone) break;
                    continue;
                }
                // Paused with a state request (the pause menu): served without running a frame, but for a save after a frame
                // advance that ended between two words that belong together.
                lk.unlock();
                if (wideSteps.left && saveAsked() && wideSteps.step(wideWait(true))) { lk.lock(); stepped = true; break; }
                serveStateRequest(stateReady(), true);
                lk.lock();
            }
        }
        if (!g_running) break;
        if (gone) continue;
        if (!stepped) { wideSteps = {}; widePaused = false; } // the game plays on: the next pause settles for itself, one in this very frame too
        if (wasPaused && !g_paused) { hitch::resumed(); logResume = true; }
        if (wasPaused) speedDrop("a pause");
        if (g_statePending || g_surfaceChanged) { speedDrop("a state or another window size"); missSkip = 3; }
        if (serveStateRequest(stateReady(), false)) {
            hitch::unmeasured(); // a start's unseen run is up to 0.7 s of loading, not the longest freeze
            continue;
        }
        // A controller given to a player mid-game. In a netplay room the change is dropped: plugging or unplugging a
        // port on one device only changes that device's controller set and the room desyncs; loadGame applies the
        // start's ports either way.
        if (g_portsChanged.exchange(false) && !g_netplay) applyPorts();
        if (g_cheatsChanged.exchange(false)) { // the Cheats page, from the pause menu
            const uint32_t lists = g_cheatLists;
            if (!applyCheats(false)) g_cheatsChanged = true; // looked at again after the next frame
            if (g_cheatLists != lists) { freeze::disturbed.fetch_add(1, std::memory_order_relaxed); freeze::changes.fetch_add(1, std::memory_order_relaxed); }
        }
        settleResolution();
        if (g_liveOptionsChanged.exchange(false)) applyLiveOptions(); // Game settings, from the pause menu
        if (devenv::queued()) devenv::applyQueued(); // debug ENV broadcast
        applySurfaceIfChanged();
        // A state loaded or the game reset (also from the pause menu), the codes changed, another swapchain, another resolution.
        if (const uint32_t c = freeze::changes.load(std::memory_order_relaxed), b = g_vk.swapBuilds(), w = g_rdpSwitches ? g_rdpSwitches() : 0;
            c != laterChanges || b != laterBuilds || w != laterSwitches) {
            companion::clear();
            laterStop(c != laterChanges ? "a state, a reset or codes" : b != laterBuilds ? "a new swapchain" : "another resolution");
            laterChanges = c; laterBuilds = b; laterSwitches = w;
            laterLearn();
        }
        bool hasWindow = g_vulkan ? g_vk.hasWindow() : g_egl.hasWindow();
        if (!hasWindow) { companion::clear(); speedDrop("no window"); laterStop("no window"); restClocks(); hitch::unmeasured(); retrySwapchainIfDue(); std::this_thread::sleep_for(std::chrono::milliseconds(16)); continue; }
        if (!g_paused) wakeClocks();
        if (g_bench && !benchApplied) {
            benchApplied = true;
            if (g_vulkan) g_vk.setUnthrottled(true);
            else g_egl.setSwapInterval(0);
            LOGI("benchmark mode: uncapped, vsync off, audio dropped");
        }
        // Rewind (rewind.h): settings from the UI, and the hotkey held. Going back runs at about normal speed:
        // one moment every [every] frames, each shown by running one frame from it, the picture held between.
        if (g_rewindCfgChanged.exchange(false)) g_rewind.configure(g_rewindOnCfg, g_rewindEveryCfg, g_rewindMaxCfg);
        companion::take(); // a page asked for or given up since the last frame
        const unsigned pageEpoch = companion::active() ? companion::timeline.load() : 0;
        const bool rewinding = g_rewindHeld && g_rewind.on() && !g_paused && !g_bench && !Cheevos::hardcore();
        if (rewinding) speedDrop("going back"); // may continue without running a frame
        if (rewinding) laterStop("not normal play");
        if (rewinding != g_rewindActive) {
            g_rewindActive = rewinding;
            if (rewinding) { g_audio.dontFill(); rewindTick = g_rewind.every(); rewindStepped = false; g_rewindBackFrames = 0; g_rewindAtOldest = false; rewindNext = std::chrono::steady_clock::now(); }
            else if (rewindStepped) {
                // Achievements carry on from the progress kept with the moment rewind stopped at.
                const auto& p = g_rewind.baseProgress();
                Cheevos::stateLoaded(p.data(), p.size());
                g_audio.discard();
                LOGI("rewind: went back %d frames", g_rewindBackFrames.load());
            }
        }
        if (rewinding) {
            rewindNext += std::chrono::microseconds((long long)(1e6 / g_av.timing.fps));
            auto now = std::chrono::steady_clock::now();
            if (rewindNext > now) std::this_thread::sleep_until(rewindNext);
            else if (now - rewindNext > std::chrono::milliseconds(100)) rewindNext = now;
            bool step = ++rewindTick >= g_rewind.every();
            if (step) {
                rewindTick = 0;
                step = g_rewind.stepBack([](const uint8_t* d, size_t n, const std::vector<uint8_t>& cheats) {
                    if (core.unserialize(d, n)) giveCheatOriginals(cheats, RewindLoad);
                });
                if (step) { rewindStepped = true; g_rewindBackFrames += g_rewind.every(); g_rewindAtOldest = false; }
                else g_rewindAtOldest = true;
            }
            if (!step) continue; // the picture holds until the next moment
        }
        // Slow motion: the speed cap below runs at its speed, with no audio wait (its sound is resampled).
        const int slowPct = Cheevos::hardcore() ? 0 : g_slowPct.load();
        // pacing comes from vsync + blocking audio writes (M4 refines); fast-forward swaps
        // both for a sleep that caps the speed
        bool ff = g_fastForward && !rewinding;
        const bool slow = slowPct > 0 && !ff && !rewinding && !g_bench;
        g_slowNow = slow ? slowPct / 100.0 : 0.0;
        // Black frame insertion's black refresh stays up until the next frame, so below full speed it would cover most
        // refreshes (5j, Odin 3 Portal 2026-11-28, SM64 at 50%: each frame shown 1 refresh, then 1-3 black): off then.
        // Rewind too (BFI and run-ahead audit 2026-12-08, B-rewind): between its moments the loop runs no frame, so the
        // black refresh stayed up (a picture 1 refresh in 4 at the default Steps 2), and at Can't go further for good.
        // N64_BFI_REWIND=0 (dev, changes mid-game): as before.
        static DevEnv eDevSlow("N64_SLOW_PCT");
        static DevEnv eBfiRewind("N64_BFI_REWIND");
        const bool devSlow = eDevSlow.get() && atoi(eDevSlow.get()) < 100;
        if (boostOn && (slow || devSlow)) clockBoost.enable(false); // before the longer pacing wait
        if (g_vulkan) g_vk.setSlowed(slow || devSlow || (rewinding && !eBfiRewind.is('0')));
        const bool catchUp = g_netplay && g_catchUpAsked && !ff && !slow && !rewinding && !g_bench && !g_paused;
        // Count real play only. A rewind snapshot between frames is normal
        // work, but actually moving backwards isn't.
        // Not in a netplay room: a frame that waits for the others, or that a rollback holds, takes its time whatever the clock.
        const bool speedSample = speedHoldOn && !pinOn && !pinTesting && !fgClock.held && Thermal::status() < 2 && g_rdpWaits && !ff && !g_bench && !slow && !devSlow &&
                                 !rewinding && !stepped && !catchUp && stateWait <= 0 && !g_paused && !g_netplay;
        if (!speedSample) speedDrop("fast-forward, another speed, a room, heat, or the clock is held for something else");
        const bool normalPresent = !laterNever && !g_netplay && !ff && !g_bench && !slow && !devSlow && !rewinding && !stepped &&
                                   !catchUp && stateWait <= 0 && !Display::opts().bfi;
        g_vk.setPairLater(pairThread && normalPresent);
        const bool laterPlay = laterMode == 2 && normalPresent;
        if (!laterPlay) laterStop("not normal play");
        g_catchUpNow = catchUp ? kCatchUpSpeed : 0.0;
        static const int catchUpKeep = getenv("N64_CATCHUP_KEEPSWAP") ? atoi(getenv("N64_CATCHUP_KEEPSWAP")) : 1;
        if (catchUp != catchUpApplied) {
            catchUpApplied = catchUp;
            // Catches up on the speed cap alone and keeps the swapchain (default since 2026-12-25). Unthrottling rebuilt it
            // at the start and end of every catch-up: about 1000 times in a two-minute room for a joiner near its GPU's
            // limit, 7.7 s of waiting and 1600 pictures dropped; kept, none of either and no longer behind. Dev
            // N64_CATCHUP_KEEPSWAP: 0 = rebuild as before; 2 = kept, and where the screen is no faster than the game every
            // 16th picture stays off it (below).
            if (g_vulkan && catchUpKeep) g_vk.setPaceOff(catchUp);
            else if (g_vulkan) g_vk.setUnthrottled(catchUp);
            else g_egl.setSwapInterval(catchUp ? 0 : 1);
            if (catchUp) ++catchUps;
        }
        if (catchUp) ++catchUpFrames;
        if (g_netplay && catchUps && std::chrono::steady_clock::now() - catchUpLogAt > std::chrono::seconds(5)) {
            catchUpLogAt = std::chrono::steady_clock::now();
            double rebuildMs = 0;
            const int rebuilds = g_vulkan ? g_vk.takeModeRebuilds(&rebuildMs) : 0;
            LOGI("netplay: caught up %d times, %d frames at %d%% in the last 5 s; %d pictures left out, %d swapchain rebuilds took %.1f ms",
                 catchUps, catchUpFrames, (int)(kCatchUpSpeed * 100 + 0.5), catchUpLeft, rebuilds, rebuildMs);
            catchUps = catchUpFrames = catchUpLeft = 0;
        }
        if (slow || rewinding || ff) g_audioRefillWindows = 2; // and fast-forward: its end refills the emptied ring (Duo 2026-11-10: 257 underruns, target 20 -> 30 ms)
        if (ff != ffApplied) {
            ffApplied = ff;
            if (g_vulkan) g_vk.setUnthrottled(ff || g_bench);
            else g_egl.setSwapInterval(ff || g_bench ? 0 : 1);
            // Synchronous parallel-RDP caps fast-forward near 1.7x on the Thor; async reaches 4x. Sync
            // (smart sync, by default on Adreno) comes back when fast-forward ends; games that break with
            // async (g_ffKeepSync) keep it throughout.
            if (g_vulkan) {
                g_optionOverrides["mupen64plus-parallel-rdp-synchronous"] = (g_rdpSync && (!ff || g_ffKeepSync)) ? "True" : "False";
                static const bool dropAtOnce = getenv("N64_FF_UPSCALE") && !strcmp(getenv("N64_FF_UPSCALE"), "drop");
                if (ff && dropAtOnce) ffStepDown(true);
                else if (!ff) { g_ffUpscale.release(); ffUpscaleChanged(); }
                g_optionsDirty = true;
            }
            ffNext = std::chrono::steady_clock::now();
            // each fast-forward starts again from the chosen speed (even pacing, below)
            ffWorkEma = 0; ffPace = 0; ffLate = 0; ffFrames = 0; ffShort = 0; ffWinFrames = 0;
            ffHoldsBefore = 0; ffJudgeStep = false; ffStepsOff = false; ffStepWaits = false; ffReachedBefore = 0; ffJudgeWaits = 0; ffCompileWaits = 0;
            ffWinLate = 0; ffRetries = 0;
            ffLastWake = ffStepAt = ffLogAt = ffNext;
        }
        if (ff) {
            // No limit: no sleep at all, until the heat limit lowers its speed; then that is the cap, as for a set speed.
            const int pct = g_ffSpeedPct.load();
            const double heat = Thermal::fastForwardSpeed();
            const bool noLimit = pct == 0 && heat >= thermalrule::kMaxSpeed;
            const double want = noLimit ? kFfNoLimit : pct == 0 ? heat : std::min(std::max(pct, 100) / 100.0, heat);
            // Even pacing (2026-11-10, fast-forward stutter item): a heavy game that can't hold the chosen speed
            // used to run flat out with 100 ms catch-up sprints (Conker, Odin 3: 110-240 fps). Each frame's work
            // (the loop without this sleep) is averaged, and every 0.5 s the pace is set to ~90% of the speed that
            // holds when that is below the chosen one (up again by at most 10% a step), with no sprints; so the
            // game runs steadily a little slower instead of lurching. N64_FF_EVEN=0 keeps the old way.
            static const bool even = !(getenv("N64_FF_EVEN") && *getenv("N64_FF_EVEN") == '0');
            double& workEma = ffWorkEma; double& pace = ffPace; int& late = ffLate; int& frames = ffFrames;
            auto& lastWake = ffLastWake; auto& stepAt = ffStepAt; auto& logAt = ffLogAt;
            auto now = std::chrono::steady_clock::now();
            if (pace <= 0) pace = want;
            const double work = std::chrono::duration<double, std::milli>(now - lastWake).count();
            const double slotMs = 1e3 / (g_av.timing.fps * pace);
            if (frames > 0 && work < 250) workEma = workEma > 0 ? workEma * 0.9 + work * 0.1 : work;
            if (frames > 0 && work > slotMs * 1.5) { late++; ffWinLate++; }
            frames++; ffWinFrames++;
            if (ffStepWaits && !resolutionPending()) {
                ffStepWaits = false;
                LOGI("fast-forward: %s is on, %.0f ms after the step", g_optionOverrides[kUpscaleKey].c_str(),
                     std::chrono::duration<double, std::milli>(now - ffStepAsked).count());
                ffShort = -2; // give the new level 1 s before judging it
                workEma = 0; pace = want; // not 0: this frame's sleep divides by it (review 2026-11-15)
                ffWinFrames = 0; ffWinLate = 0; stepAt = now;
            }
            if (!even) pace = want;
            else if (now - stepAt >= std::chrono::milliseconds(500) && workEma > 0) {
                // The speed really reached in this 0.5 s: the average work can look fine while a few long frames
                // (Perfect Dark at 2x on the Odin 2 Portal, 2026-11-14: work 3.1 ms, paced 2.9x of 4x) hold it back.
                const double winS = std::chrono::duration<double>(now - stepAt).count();
                const double reached = ffWinFrames / (winS * g_av.timing.fps);
                const bool winLate = ffWinFrames >= 8 && ffWinLate * 10 > ffWinFrames;
                ffWinFrames = 0; ffWinLate = 0;
                stepAt = now;
                const double holds = 1e3 / (g_av.timing.fps * workEma);
                pace = std::max(1.0, std::min({want, holds * 0.9, pace * 1.1}));
                // Step the resolution down one level after 1 s that can't hold, or doesn't reach, 90% of the chosen
                // speed; it goes on down to 1x while that lasts.
                ffShort = ffStepWaits ? 0 : (holds < want * 0.9 || reached < want * 0.9 || winLate) ? ffShort + 1 : 0;
                if (!noLimit && ffStepsOff && ffRetries < 2 && now - ffKeptAt >= std::chrono::seconds(5)) {
                    const int lt = late - ffKeptLate, fr = frames - ffKeptFrames;
                    if (fr >= 30 && lt * 10 > fr) {
                        ffStepsOff = false; ffRetries++; ffShort = 0;
                        LOGI("fast-forward: %s still late (%d of %d frames in 5 s): trying the step down again", g_optionOverrides[kUpscaleKey].c_str(), lt, fr);
                    } else { ffKeptAt = now; ffKeptLate = late; ffKeptFrames = frames; }
                }
                // The last step down, once settled: less than 10% more speed held means the GPU wasn't what held it
                // back, so it goes back up and stays there for this fast-forward.
                const uint64_t comp = g_rdpCompiling ? g_rdpCompiling() : 0;
                const bool compiling = g_rdpCompiling && ((comp & 0xffff) != 0 || (comp >> 16) != (ffCompSeen >> 16));
                ffCompSeen = comp;
                if (ffStepWaits) {
                    // still at the level before, evenly at the speed that holds
                } else if (ffJudgeStep && ffShort >= 0 && compiling && ffCompileWaits < 12) {
                    ffCompileWaits++; ffShort = -1; workEma = 0;
                    LOGI("fast-forward: %s reached %.2fx while pipelines compile: judged in 0.5 s", g_optionOverrides[kUpscaleKey].c_str(), reached);
                } else if (ffJudgeStep && ffShort >= 0 && reached < ffReachedBefore && ffJudgeWaits < 4) {
                    ffJudgeWaits++; ffShort = -1; workEma = 0;
                    LOGI("fast-forward: %s reached %.2fx, less than %.2fx before: still settling, judged in 0.5 s", g_optionOverrides[kUpscaleKey].c_str(), reached, ffReachedBefore);
                } else if (ffJudgeStep && ffShort >= 0) {
                    ffJudgeStep = false; ffJudgeWaits = 0; ffCompileWaits = 0;
                    LOGI("fast-forward: step judged: work holds %.2fx -> %.2fx, reached %.2fx -> %.2fx", ffHoldsBefore, holds, ffReachedBefore, reached);
                    // Back up only when neither the work nor the speed reached got 10% better.
                    if (holds < ffHoldsBefore * 1.1 && reached < ffReachedBefore * 1.1) {
                        ffStepUp(); ffStepsOff = true; ffShort = -2; workEma = 0; pace = want;
                        ffKeptAt = now; ffKeptLate = late; ffKeptFrames = frames;
                    }
                }
                if (!ffStepsOff && ffShort >= 2 && ffStepDown()) {
                    ffHoldsBefore = holds; ffReachedBefore = reached; ffJudgeStep = true; ffCompileWaits = 0;
                    ffStepWaits = true; ffStepAsked = now;
                }
            }
            // No limit: the speed it runs at (its frames' own time), for the sound and for the frames shown.
            if (noLimit) pace = workEma > 0 ? std::max(1.0, 1e3 / (g_av.timing.fps * workEma)) : g_ffSpeedNow.load();
            pace = std::min(pace, want);
            const double speed = pace;
            g_ffSpeedNow = speed;
            if (noLimit) ffNext = now;
            else ffNext += std::chrono::microseconds((long long)(1e6 / (g_av.timing.fps * speed)));
            if (ffNext > now) std::this_thread::sleep_until(ffNext);
            else if (even ? now - ffNext > std::chrono::microseconds((long long)(1e6 / (g_av.timing.fps * speed))) : now - ffNext > std::chrono::milliseconds(100))
                ffNext = now; // don't sprint to catch up
            lastWake = std::chrono::steady_clock::now();
            if (lastWake - logAt >= std::chrono::seconds(5)) {
                const int gaps = std::max(1, ffShown - 1);
                const double gapMean = ffGapSum / gaps, gapSd = std::sqrt(std::max(0.0, ffGapSq / gaps - gapMean * gapMean));
                char chosen[16]; snprintf(chosen, sizeof chosen, noLimit ? "no limit" : "%.2fx", want);
                LOGI("fast-forward: chosen %s, paced %.2fx, frame work %.1f ms, %d of %d frames late%s; shown %d, "
                     "%d-%d frames each, %.1f ms apart (sd %.1f)%s",
                     chosen, speed, workEma, late, frames, even ? "" : " (even pacing off)", ffShown,
                     ffPerMin == 99 ? 0 : ffPerMin, ffPerMax, gapMean, gapSd,
                     getenv("N64_FF_SHOWK") && *getenv("N64_FF_SHOWK") == '1' ? " (every Kth shown)" : "");
                logAt = lastWake; late = 0; frames = 1;
                ffShown = 0; ffPerMin = 99; ffPerMax = 0; ffGapSum = ffGapSq = 0;
            }
        }
        // Fast-forward shows at most ~60 frames a second so presenting doesn't cap the speed.
        bool show = true;
        if (catchUp && g_vulkan && catchUpKeep == 2 && g_vk.refreshNs() * g_av.timing.fps * kCatchUpSpeed > 1e9 &&
            ++catchUpSinceLeft >= 16) {
            show = false;
            catchUpSinceLeft = 0;
            ++catchUpLeft;
        }
        if (ff) {
            auto now = std::chrono::steady_clock::now();
            // A frame is shown once 16 ms have passed since the last one shown. Dev (2026-11-10): N64_FF_SHOWK=1
            // shows every Kth frame instead (K = frames per shown frame at the paced speed, at most ~60 shown a second
            // or the panel's rate if lower), so each shown frame moves the game on by the same amount. Duo, Conker at
            // 4x: by time 4-5 frames each, 18.7 ms apart (sd 0.3), 7.5% of frames late; every 4th: 4 each, 16.7 ms
            // apart (sd 1.7), 12.5% late (showing more costs the Duo). Odin 2 Portal the same either way. Not a
            // measured win, so the timer stays until both have been looked at.
            static const bool counted = getenv("N64_FF_SHOWK") && *getenv("N64_FF_SHOWK") == '1';
            ++ffSinceShown;
            if (counted) {
                const uint64_t rn = g_vulkan ? g_vk.refreshNs() : 0;
                const double hz = std::min(rn ? 1e9 / (double)rn : 60.0, 62.5);
                const int k = std::max(1, (int)std::lround(g_av.timing.fps * g_ffSpeedNow.load() / hz));
                show = ffSinceShown >= k;
            } else {
                // The gap is a panel frame (60 Hz) less half a paced frame, so the frame that lands near 16.7 ms is shown even
                // when the paced sleep wakes a little late. A flat 16.0 ms left 0.67 ms at 2x (frames 8.33 ms apart): on the
                // Thor, as the clocks settled, a third or fourth frame went by and frames were held 25-33 ms. Dev:
                // N64_FF_GAP_US=<us> sets a fixed gap as before.
                static const long fixedUs = getenv("N64_FF_GAP_US") ? atol(getenv("N64_FF_GAP_US")) : -1;
                const double frameUs = 1e6 / (g_av.timing.fps * std::max(1.0f, (float)g_ffSpeedNow.load()));
                const long gapUs = fixedUs >= 0 ? fixedUs : std::max(8000L, (long)(1e6 / 60.0 - frameUs / 2));
                show = now - ffLastShown >= std::chrono::microseconds(gapUs);
            }
            if (ffDueOn && g_vulkan) { show = show || ffDue; ffDue = show; ffFrameAt = now; } // the slot is timed from frame starts
            if (show && !(ffDueOn && g_vulkan)) {
                if (ffShown++ > 0) {
                    const double gap = std::chrono::duration<double, std::milli>(now - ffLastShown).count();
                    ffGapSum += gap; ffGapSq += gap * gap;
                    ffPerMin = std::min(ffPerMin, ffSinceShown); ffPerMax = std::max(ffPerMax, ffSinceShown);
                }
                ffLastShown = now; ffSinceShown = 0;
            }
        }
        // The monitor's frame window: from here (pacing) to the next frame's pacing. Not measured: fast-forward, a
        // benchmark, paused (a frame advance step), rewind, slow motion.
        hitch::rates(g_av.timing.fps);
        hitch::frame(ff || g_bench || g_paused || rewinding || slow || catchUp || (g_netplay && g_netplayPausedBy));
        // Dev (2026-11-22, moving benches): a benchmark logs the time at every 600th frame, so a fixed frame range (the same game
        // frames every run from a state with scripted input) can be timed.
        if (g_bench) {
            static uint32_t lastMark = 0;
            uint32_t f = g_framesRun.load();
            if (f / 600 != lastMark / 600) {
                lastMark = f;
                LOGI("bench mark: frame %u at %.2f ms", f, std::chrono::duration<double, std::milli>(
                    std::chrono::steady_clock::now().time_since_epoch()).count());
            }
        }
        if (!ff && !g_bench && !g_paused && !rewinding) { // paused: a frame advance step, no audio to wait for
            auto t0 = std::chrono::steady_clock::now();
            g_audio.setPanelRefreshNs(g_vulkan ? g_vk.refreshNs() : 0);
            g_audio.setDisplayPaces(g_vulkan && g_vk.timedPacing());
            if (!slow) { hitch::Span span(hitch::PACE); g_audio.waitForRoom(); }
            else g_audio.keepAlive(); // settings audit 2026-12-10 (A1): a lost stream reopens in slow motion too
            if (g_audioStatusCb) g_audioStatusCb(!slow, g_audio.occupancyPct(), !slow && g_audio.ranDrySinceLastAsked());
            double aw = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
            g_statAudioWaitMs += aw;
            // No sound and no new picture from the game, no look at the controllers, and its processor at work: no wait for these
            // frames (quiet_run.h). N64_QUIET_RUN=0: as before. Never in a room (every player's game keeps the same time), with run-ahead (its hidden frames read
            // the controllers and draw too), nor with black frames or pictures drawn in between, which count on timed frames.
            static DevEnv eQuiet("N64_QUIET_RUN");
            // A pause, a state, a reset or codes since the last frame: what it did says nothing about this one, so it isn't counted.
            if (const uint32_t c = freeze::changes.load(std::memory_order_relaxed); c != quietChanges) { quietChanges = c; quietFresh = true; }
            const bool fresh = std::exchange(quietFresh, false);
            const uint32_t drawnNow = g_framesDrawn.load(std::memory_order_relaxed);
            bool hurry = false;
            if (fresh) { quietOn = false; quietRun.reset(); }
            else if (!eQuiet.is('0') && !slow && !catchUp && !devSlow && !netplay && !runAhead && !Display::opts().bfi && !(g_vulkan && g_vk.framegenOn())) {
                hurry = quietRun.next(g_frameAudio > 0 || freeze::lastRead || !quietRun.looks() || !freeze::cpuBusy(), g_frameAudio > 0, drawnNow != quietDrawn);
                if (hurry && !quietOn) { quietAt = steadyMs(); quietFrom = quietRun.skipped; }
                else if (!hurry && quietOn)
                    LOGI("no sound and no new picture from the game: %d frames without a wait took %lld ms, %.1f ms of sound queued (%d so far)",
                         quietRun.skipped - quietFrom + 1, (long long)(steadyMs() - quietAt), g_audio.fillMs(), quietRun.runs);
            } else quietRun.reset();
            quietOn = hurry;
            if (hurry && g_vulkan) { quietPaceOff = true; g_vk.setPaceOff(true); } // timed pacing sleeps before a frame, not knowing it has no picture
            quietDrawn = drawnNow;
            traceFrame(aw);
            // Speed cap. Audio sync and vsync normally pace, but a game that stops producing audio
            // (New Tetris) ran at the panel rate on 120 Hz: 2x. 2% slack keeps it out of the way
            // of audio pacing and rate control.
            auto now = std::chrono::steady_clock::now();
            // Dev: N64_SLOW_PCT=<n> caps the game at n% of full speed, as a device that can't keep up (time stretch test).
            static DevEnv eSlow("N64_SLOW_PCT"); // dev_env.h: changes mid-game
            const double capSpeed = eSlow.get() ? std::clamp(atoi(eSlow.get()), 10, 100) / 100.0 : 1.02;
            capNext += std::chrono::microseconds((long long)(1e6 / (g_av.timing.fps * (slow ? slowPct / 100.0 : catchUp ? kCatchUpSpeed : capSpeed))));
            if (hurry) capNext = now;
            // Slow motion and netplay's catch-up aren't at the game's own rate: their waits say nothing about the slots.
            if (g_vulkan && !slow && !catchUp) g_vk.setHeldMs(aw + std::max(0.0, std::chrono::duration<double, std::milli>(capNext - now).count()));
            if (capNext > now) { hitch::Span span(hitch::PACE); std::this_thread::sleep_until(capNext); }
            else if (now - capNext > std::chrono::milliseconds(50)) capNext = now; // behind: don't sprint
            if (logResume) { // the queue item "Resume wait": what the first frame after a pause waited on
                logResume = false;
                LOGI("resume: first frame waited %.1f ms for audio, %.1f ms for the speed cap, %.1f ms of sound queued",
                     aw, std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - now).count(), g_audio.fillMs());
            }
        } else { quietOn = false; quietRun.reset(); } // fast-forward, rewind or a paused step
        if ((ff || rewinding) && !g_bench && !g_paused) {
            g_audio.keepAlive(); // fast-forward, rewind: no wait, but a lost stream still reopens (settings audit 2026-12-10, A1)
        }
        // Dev (2026-12-06, queue 60 Hz lag ideas (b) / (4), DuckStation's pre-frame sleep): N64_FRAME_DELAY=<ms> sleeps
        // that long after the frame's pacing and before it runs, so the game reads its input later and the picture still
        // makes its slot; "auto" sleeps the refresh less the slowest of the last 60 frames' work less 3 ms (never more than
        // 60% of the refresh). Off when unset; Vulkan, normal speed only. Not counted as the frame's work.
        static DevEnv eDelay("N64_FRAME_DELAY");
        static double delayWork[60] = {};
        static int delayAt = 0;
        const bool delayOn = g_vulkan && eDelay.get() && *eDelay.get() && !ff && !g_bench && !g_paused && !rewinding &&
                             !slow && !catchUp;
        auto frameDelayMs = [&]() -> double {
            const char *v = eDelay.get();
            if (strcmp(v, "auto") != 0) return std::clamp(atof(v), 0.0, 30.0);
            const double period = g_vk.refreshNs() > 0 ? g_vk.refreshNs() / 1e6 : 1e3 / g_av.timing.fps;
            double worst = 0;
            for (double w : delayWork) worst = std::max(worst, w);
            return std::clamp(period - worst - 3.0, 0.0, period * 0.6);
        };
        // One retro_run, shown or not; the frame's time (acquire + run + present), or < 0 when the swapchain was rebuilt.
        int64_t emuNs = 0; // the frame's work without the present, for laterRule
        auto runOne = [&](bool showIt) -> double {
            if (g_vulkan) {
                auto t0 = std::chrono::steady_clock::now();
                if (!g_vk.beginFrame(showIt)) { // swapchain recreated, try again
                    hitch::unmeasured();
                    g_vk.takePacedMs(); // its pacing sleep isn't the next frame's
                    return -1;
                }
#ifdef JOEY64_LS_PILOT
                armInterpolation(showIt);
#endif
                if (g_vk.framegenOn()) laterStop("pictures are drawn in between"); // decided just now, before this frame's present
                double delayedMs = 0;
                if (delayOn && showIt) {
                    const double d = frameDelayMs();
                    if (d > 0.05) {
                        auto ds = std::chrono::steady_clock::now();
                        { hitch::Span span(hitch::PACE); std::this_thread::sleep_for(std::chrono::microseconds((long long)(d * 1000))); }
                        delayedMs = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - ds).count();
                    }
                    static int64_t delayLogAt = 0;
                    if (steadyMs() - delayLogAt >= 5000) {
                        delayLogAt = steadyMs();
                        LOGI("frame delay: %.1f ms before the frame (N64_FRAME_DELAY=%s)", delayedMs, eDelay.get());
                    }
                }
                auto t1 = std::chrono::steady_clock::now();
                const int presentsBefore = g_statPresents;
                const uint64_t presentNsBefore = g_vk.presentNs(), fenceNsBefore = g_vk.fenceWaitNs();
                const uint64_t pinWaitNsBefore = pinCheck && g_rdpWaitNs ? g_rdpWaitNs() : 0;
                if (boostOn) { clockBoost.enable(!ff && !g_bench && !rewinding && !slow && !devSlow && !g_paused); clockBoost.frameStart(); }
                if (!runCoreFrame()) {
                    g_vk.endFrame(); // release any acquired image, then go straight to the shutdown wait
                    return -1;
                }
                auto t3 = std::chrono::steady_clock::now();
                // The core's own present (video_refresh inside retro_run) is present time, not emulation.
                const double presentInRunMs = (g_vk.presentNs() - presentNsBefore) / 1e6;
                emuNs = std::max<int64_t>(0, std::chrono::duration_cast<std::chrono::nanoseconds>(t3 - t1).count() - (int64_t)(g_vk.presentNs() - presentNsBefore));
                const double fenceInRunMs = (g_vk.fenceWaitNs() - fenceNsBefore) / 1e6; // the core's wait_sync_index
                if (pinShort && !ff && std::chrono::duration<double, std::milli>(t3 - t1).count() - presentInRunMs >
                                            0.85e3 / g_av.timing.fps) {
                    ++pinLong;
                    if (pinCheck && pinHeavy && pinTesting && g_rdpWaitNs && g_rdpWaitNs() - pinWaitNsBefore >= 2000000 && ++pinTestLong >= 2) {
                        const int64_t nowMs = steadyMs();
                        pinTesting = 0; pinQuiet = 0; pinOn = pinStart(); pinSince = nowMs; pinHoldS = pinHoldS < 60 ? 60 : 120;
                        LOGI("GPU clock pin back on: test ended after %lld ms at its second long frame (next test in %d s)",
                             (long long)(nowMs - pinTestAt), pinHoldS);
                    }
                }
                if (pinLate && !ff) {
                    const unsigned late = hitch::readyLate();
                    const int64_t nowMs = steadyMs();
                    if (late != lateSeen && pinHeavy && pinTesting) { // the test failed: the same as its second long frame
                        pinTesting = 0; pinQuiet = 0; pinOn = pinStart(); pinSince = nowMs; pinHoldS = pinHoldS < 60 ? 60 : 120;
                        LOGI("GPU clock pin back on: test ended after %lld ms by a late picture (next test in %d s)",
                             (long long)(nowMs - pinTestAt), pinHoldS);
                    } else if (late != lateSeen && pinHeavy && !lateHold && !pinOn) {
                        lateHoldS = lateEnded && nowMs - lateEnded < 60000 ? std::min(lateHoldS * 2, 240) : 60;
                        const bool started = clockPin.start();
                        lateHold = started; lateUntil = nowMs + lateHoldS * 1000LL;
                        LOGI("GPU clock hold on late pictures %s: %u late so far (for %d s)", started ? "on" : "failed", late, lateHoldS);
                    } else if (lateHold && nowMs >= lateUntil) {
                        lateHold = false; lateEnded = nowMs;
                        if (!pinOn && !fgClock.held) clockPin.stop();
                        LOGI("GPU clock hold on late pictures over after %d s", lateHoldS);
                    }
                    lateSeen = late;
                }
                if (fgClockOn) {
                    ++fgFrames;
                    const int64_t nowMs = steadyMs(), windowMs = nowMs - fgClockAt;
                    if (windowMs >= 1000) {
                        const bool on = !ff && g_vk.framegenOn(), hot = Thermal::status() >= 2 || Thermal::fastForwardSpeed() < 4;
                        // a window much over a second had a pause or a load in it: its rate says nothing
                        const double speed = windowMs <= 1500 ? fgFrames * 1000.0 / (g_av.timing.fps * windowMs) : -1;
                        fgClockAt = nowMs; fgFrames = 0;
                        const auto step = fgClock.second(on, hot, speed);
                        if (step == FramegenClock::Hold) {
                            if (clockPin.start()) {
                                g_vk.framegenFresh(); // what it took at the low clock doesn't count
                                LOGI("framegen: GPU clock held, the game ran at %.0f%% with it (for %d s)", speed * 100, fgClock.holdS);
                            } else { fgClock.drop(); fgClockOn = false; LOGI("framegen: the GPU clock can't be held"); }
                        } else if (step == FramegenClock::LetGo) fgLetGo(!on ? "off" : hot ? "the device is hot" : "the game kept up");
                        else if (fgClock.held && fgClock.heldS % 30 == 0)
                            LOGI("framegen: GPU clock held %u of %u s with it on", fgClock.heldS, fgClock.onS);
                    }
                }
                if (spinShortUs && g_rdpSetSpin) {
                    if (!ff && std::chrono::duration<double, std::milli>(t3 - t1).count() - presentInRunMs > 0.85e3 / g_av.timing.fps) ++spinLong;
                    ++spinFrames;
                    const int64_t nowMs = steadyMs();
                    if (nowMs - spinCheckAt >= 1000) {
                        const int64_t windowMs = nowMs - spinCheckAt;
                        spinCheckAt = nowMs;
                        double gpuPct = -1;
                        if (spinGpuPct > 0 && g_rdpGpuNs) {
                            const uint64_t n = g_rdpGpuNs(), d = n >= spinGpuNsBefore ? n - spinGpuNsBefore : 0;
                            if (spinGpuNsBefore && spinFrames > 0 && d > 0) gpuPct = 100.0 * (d / 1e6 / spinFrames) / (1e3 / g_av.timing.fps);
                            spinGpuNsBefore = n;
                        }
                        spinGpuBound = gpuPct >= spinGpuPct;
                        // a window much over a second had a pause or a load in it: its rate says nothing
                        const bool behind = windowMs <= 1500 && spinFrames < 0.97 * g_av.timing.fps * windowMs / 1000.0;
                        if (spinLong >= 3 && !spinGpuBound && (behind || !spinBehindRule)) spinHoldUntil = nowMs + (spinBehindRule ? 10000 : 0);
                        spinBase = g_bench || ff || (spinBehindRule ? nowMs < spinHoldUntil : spinLong >= 3 && !spinGpuBound);
                        const bool want = spinBase || (speedHold.on() && !spinGpuBound);
                        if (want != spinOn || spinChanges == 0) {
                            g_rdpSetSpin(want ? spinShortUs : 0);
                            if (++spinChanges <= 20 || spinChanges % 100 == 0)
                                LOGI("GPU wait spin %s: %d long frames, %d run in the last second%s%s (%d changes)", want ? "on" : "off", spinLong,
                                     spinFrames, g_bench ? ", uncapped" : ff ? ", fast-forward" : speedHold.on() ? ", below full speed" : "",
                                     spinLong >= 3 && spinGpuBound ? ", the GPU's drawing fills them" : "", spinChanges);
                            spinOn = want;
                        }
                        if (spinGpuBound && spinLong >= 3) {
                            static int64_t boundLogAt = 0;
                            if (nowMs - boundLogAt >= 10000) { boundLogAt = nowMs; LOGI("GPU wait spin held off: GPU drew %.0f%% of the frame", gpuPct); }
                        }
                        spinLong = 0; spinFrames = 0;
                    }
                }
                const bool boosting = boostOn && boostFrames && !ff && !g_bench;
                if (boosting && pinOn) { pinStop(); pinOn = false; pinTesting = 0; pinQuiet = 0; }
                if (pinShort && g_rdpWaits && !boosting) {
                    const int64_t nowMs = steadyMs();
                    if (nowMs - pinCheckAt >= 1000) {
                        if ((pinCheck || pinLate) && pinGpuMin > 0) {
                            const uint64_t n = g_rdpGpuNs ? g_rdpGpuNs() : 0, gd = n >= pinGpuNsBefore ? n - pinGpuNsBefore : 0;
                            const bool was = pinHeavy;
                            if (pinGpuNsBefore && gd > 0) pinGpuPct = (int)(gd / 1e4 / (double)(nowMs - pinCheckAt)) * (pinOn || lateHold ? 2 : 1);
                            pinGpuNsBefore = n;
                            pinHeavy = n == 0 || pinGpuPct >= pinGpuMin; // no GPU time from this driver: the rules stay on
                            if (was != pinHeavy) LOGI("GPU clock pin: the GPU has %s work (%d%%)", pinHeavy ? "real" : "little", pinGpuPct);
                        }
                        pinCheckAt = nowMs;
                        const unsigned w = g_rdpWaits(), d = w - pinWaitsBefore;
                        pinWaitsBefore = w;
                        const int longFrames = pinLong; pinLong = 0;
                        if (speedHold.busy()) {
                            // the speed hold has the clock, or tests without it: a pin now would spoil both
                        } else if (pinTesting == 2) {
                            pinTesting = 1; // the clock is still coming down: this second doesn't count
                        } else if (pinTesting == 1) {
                            pinTesting = 0;
                            if ((longFrames >= 3 || ff) && d >= 10) {
                                pinQuiet = 0; pinOn = pinStart(); pinSince = nowMs; pinHoldS = std::min(pinHoldS * 2, 120);
                                LOGI("GPU clock pin back on: %d long frames without it (next test in %d s)", longFrames, pinHoldS);
                            } else { pinHoldS = 10; LOGI("GPU clock pin stays off: %d long frames without it", longFrames); }
                        } else if (pinOn && (d < 10 ? ++pinQuiet >= 5 : !ff && !lateHold && nowMs - pinSince >= pinHoldS * 1000LL)) {
                            pinStop(); pinOn = false;
                            if (d < 10) { pinHoldS = 10; LOGI("GPU clock pin off: no GPU waits for 5 s"); }
                            else { pinTesting = 2; pinTestLong = 0; pinTestAt = nowMs; LOGI("GPU clock pin let go for a test after %d s", pinHoldS); }
                        } else if (!pinOn && d >= 10 && (longFrames >= 3 || ff)) {
                            pinQuiet = 0; pinOn = pinStart(); pinSince = nowMs;
                            LOGI("GPU clock pin %s: %u GPU waits, %d long frames in the last second", pinOn ? "on" : "failed", d, longFrames);
                        } else if (d >= 10) pinQuiet = 0;
                    }
                } else if (pinOnWaits && g_rdpWaits && !boosting) {
                    const int64_t nowMs = steadyMs();
                    if (nowMs - pinCheckAt >= 1000) {
                        pinCheckAt = nowMs;
                        const unsigned w = g_rdpWaits(), d = w - pinWaitsBefore;
                        pinWaitsBefore = w;
                        if (d >= 10) {
                            pinQuiet = 0;
                            if (!pinOn) { pinOn = clockPin.start(); LOGI("GPU clock pin %s: %u GPU waits in the last second", pinOn ? "on" : "failed", d); }
                        } else if (pinOn && ++pinQuiet >= 5) { clockPin.stop(); pinOn = false; LOGI("GPU clock pin off: no GPU waits for 5 s"); }
                    }
                }
                if (ff && ffDueOn && ffDue && g_statPresents != presentsBefore) { // a new picture went out: the slot is used
                    ffDue = false;
                    if (ffShown++ > 0) {
                        const double gap = std::chrono::duration<double, std::milli>(ffFrameAt - ffLastShown).count();
                        ffGapSum += gap; ffGapSq += gap * gap;
                        ffPerMin = std::min(ffPerMin, ffSinceShown); ffPerMax = std::max(ffPerMax, ffSinceShown);
                    }
                    ffLastShown = ffFrameAt; ffSinceShown = 0;
                }
                g_vk.endFrame();
                if (boostOn) {
                    const uint64_t waited = g_rdpWaitNs ? g_rdpWaitNs() : 0; // since the last frame's end: a rewind moment's waits too
                    const double waitMs = (boostWaitSeen ? (waited - boostWaitSeen) / 1e6 : 0) + fenceInRunMs;
                    boostWaitSeen = waited;
                    const uint64_t drew = g_rdpGpuNs ? g_rdpGpuNs() : 0;
                    const double gpuMs = boostGpuSeen && drew > boostGpuSeen ? (drew - boostGpuSeen) / 1e6 : 0;
                    boostGpuSeen = drew;
                    clockBoost.frameEnd(std::chrono::duration<double, std::milli>(t3 - t1).count() - presentInRunMs + betweenMs, waitMs, 1e3 / g_av.timing.fps, gpuMs);
                    if (steadyMs() - boostLogAt >= 5000) {
                        boostLogAt = steadyMs();
                        if (const std::string b = clockBoost.take(); !b.empty()) LOGI("GPU clock boost: %s", b.c_str());
                    }
                }
                {
                    auto t4 = std::chrono::steady_clock::now();
                    g_statEmuMs += std::chrono::duration<double, std::milli>(t3 - t1).count() - presentInRunMs;
                    g_statPresentMs += std::chrono::duration<double, std::milli>(t4 - t3).count() + presentInRunMs;
                    g_statFenceMs += fenceInRunMs;
                }
                g_statWaitMs += std::chrono::duration<double, std::milli>(t1 - t0).count();
                auto t2 = std::chrono::steady_clock::now();
                g_statRunMs += std::chrono::duration<double, std::milli>(t2 - t1).count();
                // Timed pacing sleeps in beginFrame: that wait isn't the frame's work (the graph, Frame, slow frames, workTotals).
                double frameMs = std::chrono::duration<double, std::milli>(t2 - t0).count() - g_vk.takePacedMs() - delayedMs;
                if (delayOn) { delayWork[delayAt] = std::max(frameMs, 0.0); delayAt = (delayAt + 1) % 60; }
                return frameMs > 0 ? frameMs : 0.01;
            }
            auto t0 = std::chrono::steady_clock::now();
            glBindFramebuffer(GL_FRAMEBUFFER, g_egl.fbo());
            if (!runCoreFrame()) return -1; // includes the swap, so the vsync wait lands here
            double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
            g_statRunMs += ms;
            return ms;
        };
        // Run-ahead: not while fast-forwarding, rewinding, stepping paused, before the core can take a state, or in the
        // frames before N64_STATE loads.
        const bool ahead = runAhead > 0 && !ff && !rewinding && !g_paused && stateWait <= 0 &&
                           stateReady();
        if (probeAt >= 0 && probeFrame >= 0) g_probeMask = probePress && probeFrame >= probeAt && probeFrame < probeAt + 20 ? 1 : 0;
        const int rbWindow = rbHave ? rbWindowFn() : 0;
        const bool rb = rbWindow > 0 && !rewinding && !g_paused && stateReady();
        if (!ahead && rb) {
            using clk = std::chrono::steady_clock;
            if (rbRing.empty()) {
                // games that read the pad every other frame need twice the frames. Each state is ~16 MB, so the full ring
                // (~510 MB at the default window) is capped at an eighth of the device's memory as rewind is (0.2.8 audit
                // item 5, 2026-11-30: a 2 GB device keeps ~15), never under the window itself + 2; a rollback deeper
                // than the ring is the existing tooDeep path.
                size_t want = (size_t)rbWindow * 2 + 6;
                const long pages = sysconf(_SC_PHYS_PAGES), pg = sysconf(_SC_PAGE_SIZE);
                const uint64_t total = pages > 0 && pg > 0 ? (uint64_t)pages * (uint64_t)pg : 0;
                const uint64_t slot = (uint64_t)core.serialize_size() + (1u << 20);
                if (total && slot > (1u << 20)) {
                    const size_t fit = (size_t)((total / 8) / slot), least = (size_t)rbWindow + 2;
                    if (fit < want) want = fit > least ? fit : least;
                }
                rbRing.resize(want);
                LOGI("netplay rollback: keeping %zu frames' states (window %d, %llu MB of %llu MB)", rbRing.size(), rbWindow,
                     (unsigned long long)((slot * rbRing.size()) >> 20), (unsigned long long)(total >> 20));
            }
            if (rbHoldFn && rbHoldFn()) {
                // rb25: time sync says we're ahead: this frame isn't run. The last frame's sound plays again through the
                // paced write, so the sound keeps its rate and the game really falls one frame back (a 16 ms sleep was made
                // up by the next frames' audio waits).
                rbPumpFn(0);
                if (!g_rbLastAudio.empty()) g_audio.write(g_rbLastAudio.data(), g_rbLastAudio.size() / 2);
                ++rbs.syncHolds;
                continue;
            }
            double extra = 0;
            {
                // This frame's state (taken below) replaces the oldest one. If no other kept state is from before an
                // input still missing that a guess went past, the frame waits for the room instead (a game that doesn't
                // read the pad for a while kept running and left the wrong guess impossible to undo). Before the
                // rollback (rb13): an input heard while waiting that shows a guess wrong is undone from the state the
                // wait kept; done after it, that state was dropped first ("too deep", then a desync).
                const size_t R = rbRing.size();
                auto coversNeed = [&](const uint32_t* need) {
                    for (const RbSlot& s : rbRing) {
                        if (&s == &rbRing[rbFrame % R] || !s.ok || rbFrame - s.frame >= R) continue; // (the one going)
                        bool before = true;
                        for (int p = 0; p < 4; ++p) if ((int32_t)(s.np[p] - need[p]) > 0) before = false;
                        if (before) return true;
                    }
                    return false;
                };
                uint32_t need[4];
                rbNeedFn(need);
                if (rbFrame >= R && !coversNeed(need)) {
                    int waited = 0;
                    bool quiet = false;
                    while (!coversNeed(need)) {
                        if (!rbPumpFn(2)) { quiet = true; break; } // the room went quiet: the core's own wait says so next
                        waited += 2;
                        rbNeedFn(need);
                    }
                    if (waited >= 40 || quiet)
                        LOGI("netplay rollback: frame %u held %d ms for counts %u/%u%s", rbFrame, waited, need[0], need[1],
                             quiet ? " (room quiet: gave up)" : "");
                    ++rbs.holds; rbs.holdMs += waited;
                }
            }
            uint32_t bad[4];
            if (unsigned m = rbBadFn(bad)) {
                // At the frame's start (before its own state and the shown frame): a wrong guess heard since goes back to the
                // newest kept state from before it and runs the frames up to this one again. Done after the shown frame
                // before, the picture those hidden frames drew was skipped as a repeat: 1.6 s without a new picture.
                int best = -1;
                for (size_t i = 0; i < rbRing.size(); ++i) {
                    const RbSlot& s = rbRing[i];
                    // (rb20: a full ring back is still there: this frame's state replaces it only below, and the wait
                    // above may have kept it for exactly this guess; skipping it gave "too deep" and a desync)
                    if (!s.ok || rbFrame - s.frame > rbRing.size()) continue;
                    bool before = true;
                    for (int p = 0; p < 4; ++p)
                        if ((m >> p & 1) && (int32_t)(s.np[p] - bad[p]) > 0) before = false;
                    if (before && (best < 0 || (int32_t)(s.frame - rbRing[best].frame) > 0)) best = (int)i;
                }
                if (best < 0) {
                    ++rbs.tooDeep;
                    static int told = 0;
                    if (told++ < 5) {
                        uint32_t lo[5] = {}; uint32_t loFrame = 0; bool have = false;
                        for (const RbSlot& s : rbRing)
                            if (s.ok && rbFrame - s.frame < rbRing.size() && (!have || (int32_t)(s.frame - loFrame) < 0)) { loFrame = s.frame; memcpy(lo, s.np, sizeof lo); have = true; }
                        LOGE("netplay rollback: too deep at frame %u: wrong guesses mask %u at counts %u/%u, oldest state frame %u counts %u/%u",
                             rbFrame, m, bad[0], bad[1], loFrame, lo[0], lo[1]);
                    }
                } else {
                    const uint32_t from = rbRing[best].frame;
                    auto l0 = clk::now();
                    saveGoesBack();
                    rumbleWaits();
                    g_rbState = true;
                    const bool loaded = core.unserialize(rbRing[best].st.data(), rbRing[best].st.size());
                    if (!loaded) companion::giveUp("a state that did not load");
                    g_rbState = false;
                    g_rumbleAhead.stateBack();
                    if (!loaded) LOGE("netplay rollback: the state from frame %u didn't load", rbRing[best].frame);
                    auto* sram = static_cast<uint8_t*>(core.get_memory_data(RETRO_MEMORY_SAVE_RAM));
                    size_t sramSize = core.get_memory_size(RETRO_MEMORY_SAVE_RAM);
                    if (loaded && sram && rbRing[best].sram.size() == sramSize) memcpy(sram, rbRing[best].sram.data(), sramSize);
                    if (loaded) rbRestoreFn(rbRing[best].np);
                    auto l1 = clk::now();
                    rbs.loadMs += std::chrono::duration<double, std::milli>(l1 - l0).count();
                    rbReplayingFn(1);
                    g_raReplay = g_raMute = g_raHide = true;
                    const bool replayed = loaded && replayFrames(from, rbFrame, [&](uint32_t f) {
                        if (f != from) rbTake(f);
                        double m2 = runOne(false);
                        if (m2 > 0) extra += m2;
                        return m2;
                    });
                    g_raReplay = g_raMute = g_raHide = false; // g_raFresh stays: the shown frame below shows what they drew
                    rbReplayingFn(0);
                    const bool complete = replayed && g_running && !g_coreShutDown && !gpuLost();
                    saveIsBack(complete);
                    if (complete) g_rumbleAhead.done(from, giveRumble);
                    else g_rumbleAhead.drop();
                    const int depth = (int)(rbFrame - from);
                    ++rbs.rollbacks; rbs.replayed += depth; rbs.deepest = std::max(rbs.deepest, depth);
                    extra += std::chrono::duration<double, std::milli>(l1 - l0).count();
                }
            }
            auto k0 = clk::now();
            rbTake(rbFrame);
            {
                // the core guesses only inputs a kept state is from before: the oldest one's counts
                int oldest = -1;
                for (size_t i = 0; i < rbRing.size(); ++i) {
                    const RbSlot& s = rbRing[i];
                    if (!s.ok || rbFrame - s.frame >= rbRing.size()) continue;
                    if (oldest < 0 || (int32_t)(s.frame - rbRing[oldest].frame) < 0) oldest = (int)i;
                }
                if (oldest >= 0) rbFloorFn(rbRing[oldest].np);
            }
            auto k1 = clk::now();
            rbs.takeMs += std::chrono::duration<double, std::milli>(k1 - k0).count();
            g_rbAudioNow.clear();
            g_rbKeepAudio = rbHoldFn != nullptr;
            g_rumbleAhead.frame(rbFrame);
            double ms = runOne(show);
            g_rbKeepAudio = false;
            if (!g_rbAudioNow.empty()) g_rbLastAudio.swap(g_rbAudioNow);
            if (ms < 0) continue;
            g_raFresh = false; // (a rollback's hidden frames drew it; this shown frame has used it)
            ++rbFrame;
            const double all = ms + extra + std::chrono::duration<double, std::milli>(k1 - k0).count();
            rbs.replayMs += extra; rbs.worstMs = std::max(rbs.worstMs, all);
            noteFrameTime(all);
            if (++rbs.frames >= 300) {
                LOGI("netplay rollback: in %d frames: %d rollbacks, %d frames run again (deepest %d), %d too deep, %d states refused, %d frames held for a missing input (%d ms), %d skipped for time sync; per frame: keep state %.2f ms, rollback %.2f ms (load %.2f); worst frame %.1f ms",
                     rbs.frames, rbs.rollbacks, rbs.replayed, rbs.deepest, rbs.tooDeep, rbs.refused, rbs.holds, rbs.holdMs, rbs.syncHolds,
                     rbs.takeMs / rbs.frames, rbs.replayMs / rbs.frames, rbs.loadMs / rbs.frames, rbs.worstMs);
                rbs = {};
            }
        } else if (ahead && raPreempt && padWords) {
            using clk = std::chrono::steady_clock;
            if (g_vulkan) {
                auto p0 = clk::now();
                g_vk.paceAhead(); // timed pacing waits before the buttons are read, as below
                g_vk.takePacedMs();
                g_statWaitMs += std::chrono::duration<double, std::milli>(clk::now() - p0).count();
            }
            // A state loaded, a reset or a cheat since: the kept states are from before it.
            const uint32_t seen = freeze::changes.load(std::memory_order_relaxed);
            if (seen != preSeen || !g_preRan) { preSeen = seen; for (auto& s : preRing) s.ok = false; prePadKnown = false; }
            // Another resolution since: the RDP's own part of the kept states (registers, hidden bits, TMEM) went with the
            // renderer that had them. The next frames keep new ones.
            const uint32_t switches = g_rdpSwitches ? g_rdpSwitches() : 0;
            if (switches != preSwitches) {
                int old = 0;
                for (auto& s : preRing) { old += s.ok; s.ok = false; }
                if (old) LOGI("run-ahead: %d kept states from before the resolution changed dropped", old);
                preSwitches = switches;
            }
            g_preRan = true;
            sampleButtons();
            g_pollPending = false;
            for (int p = 0; p < kPorts; ++p) for (int i = 0; i < 2; ++i) for (int a = 0; a < 2; ++a) g_preAnalog[p][i][a] = (int16_t)g_analog[p][i][a].load();
            g_preSampled = true;
            uint32_t pad[4] = {};
            padWords(pad);
            if (!prePadKnown) preTaps.reset(preFrame);
            const bool other = prePadKnown && memcmp(pad, prePad, sizeof pad) != 0;
            const bool changed = other || (raForce > 0 && preFrame % raForce == 0);
            uint32_t ranFrom = preFrame;
            memcpy(prePad, pad, sizeof pad); prePadKnown = true;
            double extra = 0;
            if (changed) {
                // The oldest kept state (the core takes none while an RSP task runs) that leaves the last press a frame.
                const int best = preTaps.pick(preRing, preFrame, other);
                if (best < 0) ++prs.noState;
                else {
                    const uint32_t from = preRing[best].frame;
                    auto l0 = clk::now();
                    saveGoesBack();
                    rumbleWaits();
                    g_keptState = best;
                    const bool loaded = core.unserialize(preRing[best].st.data(), preRing[best].st.size());
                    if (!loaded) companion::giveUp("a state that did not load");
                    g_keptState = -1;
                    g_rumbleAhead.stateBack();
                    if (loaded) giveCheatOriginals(preRing[best].cheats, RunAheadLoad);
                    else LOGE("run-ahead: a kept state didn't load");
                    auto* sram = static_cast<uint8_t*>(core.get_memory_data(RETRO_MEMORY_SAVE_RAM));
                    const size_t sramSize = core.get_memory_size(RETRO_MEMORY_SAVE_RAM);
                    if (loaded && sram && preRing[best].sram.size() == sramSize) memcpy(sram, preRing[best].sram.data(), sramSize);
                    const double loadMs = std::chrono::duration<double, std::milli>(clk::now() - l0).count();
                    auto a0 = clk::now();
                    bool replayed = false;
                    if (loaded) {
                        g_raReplay = g_raMute = g_raHide = true;
                        replayed = replayFrames(from, preFrame, [&](uint32_t f) {
                            if (f != from) preTake(f);
                            const double ms = runOne(false);
                            if (ms >= 0) ++prs.again;
                            return ms;
                        });
                        if (replayed) ranFrom = from;
                        g_raReplay = g_raMute = g_raHide = false; // g_raFresh stays: the frame below shows what they drew
                    }
                    const bool complete = replayed && g_running && !g_coreShutDown && !gpuLost();
                    saveIsBack(complete);
                    if (complete) g_rumbleAhead.done(from, giveRumble);
                    else g_rumbleAhead.drop();
                    const double againMs = std::chrono::duration<double, std::milli>(clk::now() - a0).count();
                    prs.loadMs += loadMs; prs.againMs += againMs; extra = loadMs + againMs;
                    ++prs.back;
                }
            }
            preTaps.ran(other, ranFrom);
            auto k0 = clk::now();
            preTake(preFrame);
            extra += std::chrono::duration<double, std::milli>(clk::now() - k0).count();
            g_rumbleAhead.frame(preFrame);
            const double ms = runOne(show);
            g_preSampled = false;
            g_raFresh = false;
            ++preFrame;
            if (ms < 0) { if (g_vulkan) g_vk.dropPaceAhead(); preRing[(preFrame - 1) % preRing.size()].ok = false; continue; }
            prs.worstMs = std::max(prs.worstMs, ms + extra);
            noteFrameTime(ms + extra);
            if (++prs.frames >= 300) {
                LOGI("run-ahead: preemptive, per frame: keep state %.2f ms (worst %.1f); %d of %d frames went back (put back %.2f ms, run again %.2f ms each), %d run again, %d states refused, %d times none kept, worst frame %.1f ms",
                     prs.keepMs / std::max(1, prs.frames + prs.again), prs.worstKeepMs, prs.back, prs.frames, prs.loadMs / std::max(1, prs.back), prs.againMs / std::max(1, prs.back), prs.again, prs.refused, prs.noState, prs.worstMs);
                prs = {};
            }
        } else if (!ahead) {
            g_preRan = false;
            const bool stands = std::exchange(g_redrawnStands, false);
            double ms = runOne(show && !stands);
            if (stands && g_vulkan) { g_vk.keptPictureBack(); g_vk.dropKeptPicture(); }
            if (ms < 0) continue;
            noteFrameTime(ms);
        } else {
            using clk = std::chrono::steady_clock;
            // Timed pacing waits here, before the real frame's input poll, not in the shown frame (paceAhead; audit
            // 2026-12-08, R1). The wait isn't the frame's work. N64_RA_PACE_AHEAD=0 (dev, changes mid-game): as before.
            static DevEnv eRaPace("N64_RA_PACE_AHEAD");
            const bool raPaceAhead = !eRaPace.is('0');
            static int raPaceLogged = -1;
            if (raPaceLogged != (int)raPaceAhead) {
                raPaceLogged = (int)raPaceAhead;
                LOGI("run-ahead: timed pacing waits %s", raPaceAhead ? "before the real frame" : "in the shown frame (N64_RA_PACE_AHEAD=0)");
            }
            if (g_vulkan && raPaceAhead) {
                auto p0 = clk::now();
                g_vk.paceAhead();
                g_vk.takePacedMs();
                g_statWaitMs += std::chrono::duration<double, std::milli>(clk::now() - p0).count();
            }
            g_raHide = true;
            double ms = runOne(false); // the real frame: its sound plays, its picture is replaced below
            g_raHide = false;
            if (std::exchange(g_redrawnStands, false) && g_vulkan) { g_raFresh = false; g_vk.keptPictureBack(); g_vk.dropKeptPicture(); }
            if (ms < 0) { if (g_vulkan) g_vk.dropPaceAhead(); continue; }
            auto s0 = clk::now();
            size_t n = core.serialize_size();
            sizeState(raState, n);
            g_raState = true;
            bool saved = n > 0 && core.serialize(raState.data(), n);
            g_raState = false;
            if (saved) takeCheatOriginals(raCheats);
            // The cartridge's save memory (EEPROM, SRAM, FlashRAM, Controller Pak) isn't in the core's state: what the
            // extra frames write there would stay. Kept with the state and put back (a guard: none of the games tested
            // has written it in an extra frame yet). Until then a crash, or a driver that never comes back from showing
            // the extra frame, writes the kept one. N64_RA_SAVERAM=0 leaves it out.
            static const bool keepSaveRam = !(getenv("N64_RA_SAVERAM") && *getenv("N64_RA_SAVERAM") == '0');
            if (saved && keepSaveRam) saveGoesBack();
            auto s1 = clk::now();
            raSaveMs += std::chrono::duration<double, std::milli>(s1 - s0).count();
            double extra = 0;
            if (!saved) {
                // The core takes no state while an RSP task is still running at the frame's end (it would be lost and
                // the game would wait for it for good): this frame goes without run-ahead, its own picture shown.
                ++raRefused;
                g_raPrevShown = false;
                if (g_raFresh) {
                    if (g_vulkan) g_vk.showAgain();
                    else if (g_egl.hasWindow() && g_lastW && g_lastH) g_egl.present((int)g_lastW, (int)g_lastH, g_hw.bottom_left_origin);
                }
                g_raFresh = false;
            } else {
                g_raReplay = g_raMute = true;
                rumbleWaits(); // until the state is back
                for (int k = 1; k <= runAhead; ++k) {
                    g_raHide = k < runAhead;
                    double m = runOne(k == runAhead);
                    if (m > 0) extra += m;
                }
                g_raReplay = g_raMute = g_raHide = g_raFresh = false;
            }
            if (g_vulkan) g_vk.dropPaceAhead(); // no state and nothing new: no shown frame used the pacing
            auto l0 = clk::now();
            if (saved) {
                g_raState = true;
                const bool back = core.unserialize(raState.data(), raState.size());
                if (!back) companion::giveUp("a state that did not load");
                g_raState = false;
                if (back) g_rumbleAhead.drop(); else g_rumbleAhead.stay(giveRumble);
                giveCheatOriginals(raCheats, RunAheadLoad);
                if (saveIsBack(false)) ++raSaveRamPutBack;
            }
            auto l1 = clk::now();
            raLoadMs += std::chrono::duration<double, std::milli>(l1 - l0).count();
            raExtraMs += extra;
            ++raFrames;
            noteFrameTime(ms + extra + std::chrono::duration<double, std::milli>(s1 - s0).count() +
                          std::chrono::duration<double, std::milli>(l1 - l0).count());
            if (raFrames >= 300) {
                LOGI("run-ahead: per frame: take state %.2f ms, extra frames %.2f ms, put back %.2f ms; %d of %d frames without (no state), save memory put back %d times",
                     raSaveMs / raFrames, raExtraMs / raFrames, raLoadMs / raFrames, raRefused, raFrames, raSaveRamPutBack);
                raSaveMs = raLoadMs = raExtraMs = 0; raFrames = 0; raRefused = 0; raSaveRamPutBack = 0;
            }
        }
        if (probeAt >= 0 && probeFrame >= 0) {
            if (probeLen > 0 ? probeFrame >= probeAt && probeFrame < probeAt + probeLen : probeFrame >= probeAt - 3 && probeFrame <= probeAt + 20) {
                std::vector<uint8_t> px; unsigned pw = g_lastW, ph = g_lastH;
                bool ok = g_vulkan ? g_vk.capture(px, pw, ph) : g_egl.capture((int)g_lastW, (int)g_lastH, g_hw.bottom_left_origin, px);
                uint64_t h = 1469598103934665603ull;
                for (size_t i = 0; ok && i < px.size(); i++) h = (h ^ px[i]) * 1099511628211ull;
                LOGI("lagprobe %d %s %016llx", probeFrame - probeAt, g_probeMask ? "A" : "-", (unsigned long long)h);
                // N64_LAG_PROBE_DUMP=<dir>: each probed frame's pixels too, <dir>/probe<n>_<w>x<h>.rgba (to see what differs).
                if (const char* dump = getenv("N64_LAG_PROBE_DUMP"); ok && dump && *dump) {
                    char path[512];
                    snprintf(path, sizeof path, "%s/probe%d_%ux%u.rgba", dump, probeFrame - probeAt, pw, ph);
                    if (FILE* f = fopen(path, "wb")) { fwrite(px.data(), 1, px.size(), f); fclose(f); }
                }
            }
            ++probeFrame;
        }
        const auto betweenFrom = std::chrono::steady_clock::now();
        if (companion::active() && companion::visible) {
            if (rewinding || g_paused || g_netplay || Cheevos::hardcore() || !g_running || g_surfaceChanged || g_packRedraw ||
                g_liveOptionsChanged || g_vk.swapBuilds() != laterBuilds || (g_rdpSwitches && g_rdpSwitches() != laterSwitches) ||
                g_coreShutDown || g_gpuLost || stateWait > 0 || g_statePending) companion::clear();
            else companion::sample(pageEpoch, static_cast<const uint8_t*>(core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM)),
                                   core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM), g_rdpWaits, g_rdpDrawing);
        }
        if (Cheevos::waitingForRam())
            Cheevos::ramReady(static_cast<uint8_t*>(core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM)), core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM));
        // Its moments are of the game with the other disk in.
        if (g_ddChanging && g_ddStatus() != 1) { g_ddChanging = false; g_rewind.clear(); }
        if (!rewinding) {
            Cheevos::doFrame();
            if (Cheevos::takeReset()) {
                companion::jumped();
                // Hardcore turned on mid-game: the game restarts (RetroAchievements' rule), its cheats go, and
                // rewind starts over.
                core.reset();
                g_audio.discard();
                Cheevos::reset();
                freeze::disturbed.fetch_add(1, std::memory_order_relaxed); freeze::changes.fetch_add(1, std::memory_order_relaxed);
                g_rewind.clear();
                g_gsButton = false;
                applyCheats(true);
                LOGI("Hardcore on: game restarted");
            }
            if (g_framesRun > 60) {
                hitch::Span span(hitch::STATE);
                g_rewind.record([] { return core.serialize_size(); },
                                [](void* d, size_t n) { g_rewindSave = true; const bool ok = core.serialize(d, n); g_rewindSave = false; return ok; },
                                [](std::vector<uint8_t>& p, std::vector<uint8_t>& cheats) { Cheevos::captureProgress(p); takeCheatOriginals(cheats); });
            }
        }
        // State-request ring: normal play only (not fast-forward, rewind, a benchmark, or before a dev state loads).
        { hitch::Span span(hitch::STATE);
        g_stateRing.frame(!rewinding && !ff && !g_bench && !g_paused && stateWait <= 0, g_av.timing.fps,
                          [] { return core.serialize_size(); }, [](void* d, size_t n) { return !wideWait(true) && serializeOwn(d, n); }); }
        betweenMs += (std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - betweenFrom).count() - betweenMs) / 8;
        // Not g_paused: a pause (the pause menu, the background) runs no frames, and the frame it lands in ran at normal
        // speed, so the pause neither counts nor breaks the freeze check: a FROZEN play stays frozen through the menu and
        // Recents. A frame advance step does break it.
        bool missSample = false; // this frame counts for the missed pictures' hold: nothing above it stopped the holds
        if (speedSample) {
            if (!g_vk.hasWindow()) { speedDrop("no window"); clockBoost.enable(false); }
            else if (g_paused || g_statePending || g_surfaceChanged || pinOn || pinTesting || fgClock.held) speedDrop("a pause, a state, or the clock is held for something else"); // the pin may have started in this frame
            else if (Thermal::status() >= 2) speedDrop("heat");
            else {
                using E = speedhold::Event;
                const int64_t ns = std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
                E e = E::None;
                double fps = 0;
                if (speedWindow.frame(ns, g_av.timing.fps, g_rdpWaits(), holdWaits ? g_rdpWaitNs() : 0)) {
                    if (speedHold.busy() ? speedWindow.whole() : speedWindow.still()) {
                        fps = speedWindow.speed() * g_av.timing.fps;
                        e = speedHold.second(ns / 1000000, speedWindow.speed(), speedWindow.waited());
                    }
                } else if (speedWindow.lost()) { // half a second without a frame, or another rate; it has started over by itself (not speedDrop: that stops the window, and the next frame would be lost too)
                    const bool miss = missHold.stop(), speed = speedHold.stop();
                    if (miss || speed) { speedApply(); LOGI("%s hold off: the game stood still or changed its rate", speed ? "speed" : "missed pictures"); }
                }
                missSample = !speedWindow.lost();
                if (e == E::On && missHold.stop()) LOGI("missed pictures hold off: the speed hold has the clock");
                if (e != E::None) { speedWindow.fresh(); speedApply(); }
                if (e == E::On || e == E::BackOn) LOGI("speed hold %s: %.1f of %.1f fps with %u GPU waits, %.1f ms a frame (for %d s)", e == E::On ? "on" : "back on", fps, g_av.timing.fps, speedWindow.waits(), speedWindow.waitMs(), speedHold.holdS());
                else if (e == E::LetGo) LOGI("speed hold let go for a test: %.0f%% speed with it", speedHold.with() * 100);
                else if (e == E::StaysOff) LOGI("speed hold stays off: %.1f of %.1f fps without it", fps, g_av.timing.fps);
                else if (e == E::NoHelp) LOGI("speed hold stays off: %.0f%% speed with it, %.0f%% without (next try in %d s)", speedHold.with() * 100, speedHold.without() * 100, speedHold.awayS());
                else if (e == E::Ended) LOGI("speed hold off: no GPU waits for 5 s");
                if (speedHold.on() || missHold.on()) clockBoost.speedHold(true); // it ends by itself when no frame comes
            }
        }
        if (missHoldOn) {
            const auto g = hitch::gpuFrames();
            const bool missed = g.missed != missSeen.missed && !missSkip, near = g.near != missSeen.near && !missSkip;
            if (missSkip) --missSkip;
            missSeen = g;
            heldMissed += missed; heldNear += near;
            const int64_t nowMs = steadyMs();
            if (missSample && !speedHold.busy()) {
                using E = speedhold::Event;
                const E e = missHold.frame(nowMs, missed, near);
                if (e == E::On || e == E::BackOn || e == E::LetGo || e == E::NoHelp) speedApply();
                if (e == E::On || e == E::BackOn) LOGI("missed pictures hold %s: a frame waited on the GPU too long (for %d s)", e == E::On ? "on" : "back on", missHold.holdS());
                else if (e == E::LetGo) LOGI("missed pictures hold let go after %d s, %u frames missed with it", missHold.holdS(), missHold.missed());
                else if (e == E::StaysOff) LOGI("missed pictures hold stays off: none missed for %d s", speedhold::MissHold::kWatchS);
                else if (e == E::NoHelp) LOGI("missed pictures hold off: %u frames missed with it in %d s (next try in %d s)", missHold.missed(), missHold.holdS(), missHold.awayS());
            }
            const double took = heldAt ? (double)(nowMs - heldAt) : 0;
            heldAt = nowMs;
            if (took < 1000) { heldOfMs += took; if (speedHold.on() || missHold.on()) heldMs += took; }
            if (nowMs - heldLogAt >= 5000) {
                if (heldLogAt && (heldMs > 0 || heldMissed || heldNear))
                    LOGI("GPU clock held for speed or missed pictures: %.1f of %.1f s; frames that waited on the GPU too long %u, nearly %u", heldMs / 1000, heldOfMs / 1000, heldMissed, heldNear);
                heldLogAt = nowMs; heldMs = heldOfMs = 0; heldMissed = heldNear = 0;
            }
        }
        if (laterMode == 2) {
            const uint64_t held = g_vk.presentNs(), work = g_vk.laterWorkNs();
            presentlater::Step st;
            if (laterPlay && g_vk.hasWindow() && !g_vk.framegenOn())
                st = laterRule.frame({std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now().time_since_epoch()).count(),
                                      g_av.timing.fps, emuNs, (int64_t)(held - laterHeld), (int64_t)(work - laterWork)});
            laterHeld = held; laterWork = work;
            if (st.changed) {
                g_vk.setPresentLater(laterRule.on());
                if (st.useless) LOGI("present thread off: no faster with it, %.1f%% speed against %.1f%% before (not again for %d s)", st.speed * 100,
                                     laterRule.before() * 100, laterRule.secondsBlocked());
                else if (st.known) LOGI("present thread on: it helped this game before");
                else if (st.tried) LOGI("present thread on again: slower without it (next try after %d s)", laterRule.secondsToTry());
                else LOGI("present thread %s%s: %.1f%% speed, %.0f%% of the second in present, CPU and GPU in a row %.0f%% (ends after %d s of room, tried without after %d s)",
                          laterRule.on() ? "on" : "off", st.quick ? " in the first seconds" : "", st.speed * 100, st.held * 100, st.serial * 100, laterRule.secondsNeeded(), laterRule.secondsToTry());
            }
            if (laterEarly && laterMemory.has(laterKey) != laterRule.helped()) {
                const bool kept = laterMemory.set(laterKey, laterRule.helped());
                LOGI("present thread: this game at this resolution %s it from now on%s", laterRule.helped() ? "starts with" : "starts without", kept ? "" : " (not kept: couldn't write it)");
            }
        }
        freeze::frame(ff || g_bench || stepped || rewinding || slow || catchUp || g_netplay);
        g_audio.frameRan();
        logStats();
        if (stateWait > 0 && --stateWait == 0) {
            std::vector<char> s;
            if (FILE* f = fopen(statePath, "rb")) {
                fseek(f, 0, SEEK_END); sizeState(s, (size_t)ftell(f)); fseek(f, 0, SEEK_SET);
                s.resize(fread(s.data(), 1, s.size(), f)); fclose(f);
            }
            companion::jumped();
            bool ok = !s.empty() && core.unserialize(s.data(), s.size());
            if (ok) { giveCheatOriginals({}, PlayerLoad); g_audio.stateLoaded(); }
            freeze::disturbed.fetch_add(1, std::memory_order_relaxed); freeze::changes.fetch_add(1, std::memory_order_relaxed);
            LOGI("state %s: %s (%zu bytes)", statePath, ok ? "loaded" : "FAILED", s.size());
            if (probeAt >= 0) probeFrame = 0;
        }
        // Dev (env N64_STATE_SAVE=<frame>:<frame>... (any one character between; --es env splits at commas) and
        // N64_STATE_SAVE_TO=<path prefix>): writes the core's raw state
        // (what N64_STATE loads) to <prefix><frame>.raw once that many frames have run, e.g. from a game's attract
        // demo, for the widescreen / 60 fps finders when no gameplay state exists (2026-11-10).
        {
            static std::vector<uint32_t> saveAt;
            static const char* saveTo = getenv("N64_STATE_SAVE_TO");
            static bool saveParsed = false;
            if (!saveParsed) {
                saveParsed = true;
                if (const char* e = getenv("N64_STATE_SAVE"))
                    for (const char* p = e; *p;) {
                        char* end; unsigned long v = strtoul(p, &end, 10);
                        if (end == p) break;
                        saveAt.push_back((uint32_t)v);
                        p = *end ? end + 1 : end;
                    }
                if (!saveTo || !*saveTo) saveAt.clear();
            }
            const uint32_t ran = g_framesRun.load();
            for (size_t k = 0; k < saveAt.size(); k++) {
                if (!saveAt[k] || ran < saveAt[k]) continue;
                const uint32_t at = saveAt[k];
                saveAt[k] = 0;
                std::vector<char> s(core.serialize_size());
                bool ok = !s.empty() && core.serialize(s.data(), s.size());
                std::string path = std::string(saveTo) + std::to_string(at) + ".raw";
                if (ok) {
                    if (FILE* f = fopen(path.c_str(), "wb")) { ok = fwrite(s.data(), 1, s.size(), f) == s.size(); ok = fclose(f) == 0 && ok; }
                    else ok = false;
                }
                LOGI("state save %s at frame %u: %s (%zu bytes)", path.c_str(), ran, ok ? "written" : "FAILED", s.size());
            }
        }
        // Dev (env N64_HASH_RAM=<n>): logs a hash of RDRAM every n frames after the state loads (from the start without one), to check that two
        // builds emulate the same thing (benchmark runs are deterministic from a state).
        static const int hashEvery = getenv("N64_HASH_RAM") ? atoi(getenv("N64_HASH_RAM")) : 0;
        static int hashFrame = 0;
        if (hashEvery > 0 && (stateWait <= 0 || g_startLoaded) && ++hashFrame % hashEvery == 0) {
            // Async parallel-RDP copies its drawing into RDRAM on a worker as the GPU finishes: without the settle the
            // hash raced it (RG353P 2026-11-21: 9 of 9 hashes raced, the RDRAM dumps of two runs identical).
            if (g_rdpSettle) g_rdpSettle();
            auto* mem = static_cast<const uint32_t*>(core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM));
            size_t words = core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM) / 4;
            auto hashNow = [&]() {
                uint64_t x = 1469598103934665603ull;
                for (size_t i = 0; mem && i < words; i++) x = (x ^ mem[i]) * 1099511628211ull;
                return x;
            };
            // Hash until two in a row match: on the RG353P (Mali, async parallel-RDP) writes still landed after the
            // settle, so every hash raced while the RDRAM dumps of two runs were identical (2026-11-21).
            uint64_t h = hashNow();
            int tries = 1;
            for (uint64_t prev = ~h; prev != h && tries < 200; tries++) {
                prev = h;
                usleep(1000);
                h = hashNow();
            }
            LOGI("ramhash %d %016llx%s", hashFrame, (unsigned long long)h, tries >= 200 ? " (never settled)" : tries > 2 ? " (settled)" : "");
            // N64_HASH_RAM_TWICE=1: hash again at once; a different second hash means the RDP was still writing RDRAM
            // while the host read it (the hash itself races, not the emulation).
            static const bool hashTwice = getenv("N64_HASH_RAM_TWICE") && getenv("N64_HASH_RAM_TWICE")[0] == '1';
            if (hashTwice) {
                uint64_t h2 = 1469598103934665603ull;
                for (size_t i = 0; mem && i < words; i++) h2 = (h2 ^ mem[i]) * 1099511628211ull;
                if (h2 != h) LOGI("ramhash-race %d %016llx %016llx", hashFrame, (unsigned long long)h, (unsigned long long)h2);
            }
            // N64_RAM_DUMP=<dir>:<from>:<to>: RDRAM at each hashed frame from..to, <dir>/ram<frame>.bin (to see what differs).
            static const char* ramDump = getenv("N64_RAM_DUMP");
            static int dumpFrom = -1, dumpTo = -1; static char dumpDir[256];
            if (ramDump && dumpFrom < 0) sscanf(ramDump, "%255[^:]:%d:%d", dumpDir, &dumpFrom, &dumpTo) == 3 || (dumpFrom = dumpTo = -2);
            if (ramDump && hashFrame >= dumpFrom && hashFrame <= dumpTo) {
                char path[320]; snprintf(path, sizeof path, "%s/ram%d.bin", dumpDir, hashFrame);
                // Through a user-space copy, as the DUMP broadcast below: write() from smart sync's protected pages fails.
                std::vector<uint32_t> copy(mem, mem + (mem ? words : 0));
                if (FILE* f = fopen(path, "wb")) { fwrite(copy.data(), 4, copy.size(), f); fclose(f); }
            }
        }
        {
            std::lock_guard<std::mutex> lk(g_dumpMutex);
            if (!g_dumpPath.empty()) {
                auto* mem = static_cast<const uint8_t*>(core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM));
                size_t size = core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM);
                // Copied in user space first: smart sync keeps RDRAM pages protected, and write() straight from them
                // fails with EFAULT in the kernel (no fault for smart sync's handler to take), which left 0-byte dumps.
                std::vector<uint8_t> copy(mem ? mem : nullptr, mem ? mem + size : nullptr);
                if (FILE* f = mem ? fopen(g_dumpPath.c_str(), "wb") : nullptr) {
                    size_t n = fwrite(copy.data(), 1, copy.size(), f); fclose(f);
                    LOGI("dump: wrote %zu of %zu bytes of RDRAM to %s", n, size, g_dumpPath.c_str());
                }
                g_dumpPath.clear();
            }
        }
        if (++framesSinceSaveCheck >= 120) { framesSinceSaveCheck = 0; flushSave(true); }
        if (crashTestAt > 0 && (long)g_framesRun == crashTestAt) {
            LOGE("N64_CRASH_TEST: crashing at frame %ld", crashTestAt);
            g_diskPrint.fetch_xor(1); // the flush then writes, as it does after a change
            volatile int* bad = nullptr;
            *bad = 1;
        }
        if (rewindEvery > 0 && g_framesRun > 60)
            rewindTest.frame(rewindEvery, [] { return core.serialize_size(); }, [](void* d, size_t n) { return core.serialize(d, n); });
        if (useHint) {
            const int64_t capped = hintPct > 0 && hintPct <= 100 && g_av.timing.fps > 0
                                   ? (int64_t)(1e9 / g_av.timing.fps * hintPct / 100) : 1000000000LL / 60 / 2;
            perfHint.setTargetNs((ff || g_bench) && hintFfNs > 0 ? hintFfNs : capped);
            if (hintGpu) {
                const uint64_t g = rdpGpuNs ? rdpGpuNs() : 0;
                perfHint.reportFrameWithGpu((int64_t)(g_lastFrameWorkMs * 1e6), (int64_t)(g >= hintGpuBefore ? g - hintGpuBefore : 0));
                hintGpuBefore = g;
            } else if (hintWall) perfHint.reportWorkNs((int64_t)(g_lastFrameWorkMs * 1e6));
            else perfHint.reportFrame();
            if (!hintPowerAsked) { hintPowerAsked = true; perfHint.preferPowerEfficiency(); }
        }
        if (split && checkSplitCore()) splitIn = 30; // back on cpu 7 alone once it's up again
        // A new renderer (the resolution changed in play) brings new threads, which start on this thread's one core and took
        // turns with it until the next look, up to 10 s: RG DDS 4x to 3.5x, longest frame 1122 ms, 511 with no split. Moved
        // before the next frame.
        const uint32_t renderers = g_rdpRenderers ? g_rdpRenderers() : 0;
        if (renderers != renderersSeen) {
            renderersSeen = renderers;
            if (split && g_splitInit) splitIn = 1;
        }
        if (split && --splitIn == 0) {
            splitIn = splitBigCores() ? 600 : 30; // a parked fastest core: again in half a second
            if (hintMode == 2 && !hintThreadsAdded) { perfHint.addThreads(coreWorkerThreads()); hintThreadsAdded = true; }
        }
    }
    quietPaceBack();
    clockBoost.stop(); // their threads end before the core and the renderer go
    clockPin.stop();
    serveStateRequest(false, true);   // a request that came too late fails now, not at its timeout
    g_stateRing.finish();             // meta.json says this session's play time before the launcher reads it
    flushSave();
    g_crashArmed = false; // the core's save RAM goes with unload_game
    Cheevos::gameUnloaded();
    if (g_hw.context_destroy) g_hw.context_destroy();
    vruDetach();
    companion::end();
    core.unload_game();
    g_audioStatusCb = nullptr;
    npPauseStop();
    NetplayServer::stop();
    g_netplay = false;
    g_catchUpAsked = false;
    g_catchUpNow = 0.0;
    g_npRoomSave = false;
    core.deinit();
    g_coreInited = false;
    g_audio.close();
    if (g_vulkan) g_vk.destroy();
    else g_egl.destroy();
}

} // namespace

// ---- JNI -------------------------------------------------------------------

#define JNI(name) Java_com_joeysretro_joey64_NativeBridge_##name

// 4-character game code from the cartridge header (0x3B, e.g. "NPFE"), whatever the ROM's byte order.
std::string romGameId(const std::vector<uint8_t>& rom) {
    if (rom.size() < 0x40) return "";
    auto at = [&](size_t i) -> char {
        switch (rom[0]) {
            case 0x37: return rom[i ^ 1];   // .v64: 16-bit byte-swapped
            case 0x40: return rom[i ^ 3];   // .n64: 32-bit little-endian
            default:   return rom[i];       // .z64: big-endian
        }
    };
    std::string id;
    for (size_t i = 0x3B; i < 0x3F; ++i) { char c = at(i); id += (c >= 0x20 && c < 0x7F) ? c : '?'; }
    return id;
}

// Per-game cartridge fixes (2026-12-01): a dump whose code doesn't run on a
// core without the CPU's data cache gets the bytes that do in the copy the core is given (the user's file is never
// written). Matched by game code, header CRCs, size and the bytes being there as dumped; offsets and bytes in .z64 order,
// whatever the file's byte order. The core boots a ROM whose header CRC doesn't match with the checksum it computes.
// N64_CART_FIX=0 turns them off.
struct CartFix { const char* id; uint32_t crc1, crc2; size_t size; size_t offset; uint8_t was[4], now[4]; const char* why; };
static const CartFix kCartFixes[] = {
    // Thornmarked (N64brew Game Jam 2020 demo, NTSC NEDE and PAL NEDP: the same code at the same place):
    // terrain_init (0x80003300) allocates one 0x88-byte display-list block but builds two lists, the second past its
    // end; later allocations write over it. On hardware the lists stay in the CPU's data cache (only the vertices are
    // written back), so RDRAM keeps them; mupen64plus has no data cache and the RSP ran junk: black screen. The block
    // made 0x110 (addiu a0, zero, 0x88 at 0x800033b8) holds both (queue 'Thornmarked: cause found', 2026-11-16: a ROM so
    // patched reached PRESS START on the Pocket Block).
    {"NED", 0x3C9CEB20, 0xCC5094E9, 2591882, 0x3FB8, {0x24, 0x04, 0x00, 0x88}, {0x24, 0x04, 0x01, 0x10},
     "Thornmarked: its terrain display lists get a block that holds both"},
};

// The index in [rom] of .z64 byte [i], for the file's byte order.
static size_t z64Index(const std::vector<uint8_t>& rom, size_t i) {
    switch (rom[0]) {
        case 0x37: return i ^ 1;
        case 0x40: return i ^ 3;
        default:   return i;
    }
}

// Applies the fix for [rom] if there is one; the log line, or "" when none applies. The bytes it changed go in [undo]
// (index, old byte), so the caller can put the user's bytes back once the core has its copy.
std::string applyCartFix(std::vector<uint8_t>& rom, std::vector<std::pair<size_t, uint8_t>>& undo) {
    if (rom.size() < 0x40) return "";
    const char* off = getenv("N64_CART_FIX");
    if (off && *off == '0') return "";
    auto be32 = [&](size_t i) {
        uint32_t v = 0;
        for (size_t k = 0; k < 4; ++k) v = (v << 8) | rom[z64Index(rom, i + k)];
        return v;
    };
    const std::string id = romGameId(rom);
    for (const CartFix& f : kCartFixes) {
        if (id.compare(0, 3, f.id) != 0 || be32(0x10) != f.crc1 || be32(0x14) != f.crc2 || rom.size() != f.size) continue;
        if (f.offset + 4 > rom.size() || (f.offset & 3)) continue;
        bool as = true, done = true;
        for (size_t k = 0; k < 4; ++k) {
            const uint8_t b = rom[z64Index(rom, f.offset + k)];
            as = as && b == f.was[k];
            done = done && b == f.now[k];
        }
        if (done) return std::string("cartridge fix: ") + f.why + " (already in this file)";
        if (!as) return std::string("cartridge fix: ") + f.why + ": not applied, other bytes at its place";
        for (size_t k = 0; k < 4; ++k) {
            const size_t i = z64Index(rom, f.offset + k);
            undo.emplace_back(i, rom[i]);
            rom[i] = f.now[k];
        }
        return std::string("cartridge fix: ") + f.why;
    }
    return "";
}

// A beta dumped with a blank game code (the four bytes at 0x3B zero or spaces) gets its release's code in the copy the
// core is given, from N64_GAME_CODE (the app's RomCodes table, by the header CRCs), so the core and the lists here treat
// it as that game: its VRU port, its save type by code, its game-list entry (found by CRC, since the copy's MD5 changes)
// and the renderer and RSP lists below. A header with a code of its own is never changed. The bytes go in [undo] like a
// cartridge fix's.
std::string applyGameCode(std::vector<uint8_t>& rom, std::vector<std::pair<size_t, uint8_t>>& undo) {
    const char* code = getenv("N64_GAME_CODE");
    if (!code || strlen(code) != 4 || rom.size() < 0x40) return "";
    for (size_t k = 0; k < 4; ++k) if (!isalnum((unsigned char)code[k])) return "";
    for (size_t k = 0; k < 4; ++k) {
        const uint8_t b = rom[z64Index(rom, 0x3B + k)];
        if (b != 0x00 && b != 0x20) return "";
    }
    for (size_t k = 0; k < 4; ++k) {
        const size_t i = z64Index(rom, 0x3B + k);
        undo.emplace_back(i, rom[i]);
        rom[i] = (uint8_t)code[k];
    }
    return std::string("game code: the header has none, ") + code + " (its release's)";
}

// For the session log: what was loaded, so a tester's log names the exact dump (header name, CRCs, size, byte order).
std::string romSummary(const std::vector<uint8_t>& rom) {
    if (rom.size() < 0x40) return "too small for an N64 ROM";
    auto at = [&](size_t i) -> uint8_t {
        switch (rom[0]) {
            case 0x37: return rom[i ^ 1];
            case 0x40: return rom[i ^ 3];
            default:   return rom[i];
        }
    };
    auto be32 = [&](size_t i) { return (uint32_t)at(i) << 24 | (uint32_t)at(i + 1) << 16 | (uint32_t)at(i + 2) << 8 | at(i + 3); };
    std::string name;
    for (size_t i = 0x20; i < 0x34; ++i) { uint8_t c = at(i); name += (c >= 0x20 && c < 0x7F) ? (char)c : '?'; }
    while (!name.empty() && name.back() == ' ') name.pop_back();
    char out[200];
    snprintf(out, sizeof out, "header \"%s\", id %s, version %u, CRC %08X %08X, %zu bytes, %s", name.c_str(),
             romGameId(rom).c_str(), at(0x3F), be32(0x10), be32(0x14), rom.size(),
             rom[0] == 0x37 ? "v64 (byte-swapped)" : rom[0] == 0x40 ? "n64 (little-endian)" : rom[0] == 0x80 ? "z64" : "unknown byte order");
    return out;
}

// dev_env.h: the debug ENV broadcast's switches, applied by the game thread between frames.
namespace devenv {
std::atomic<uint32_t> gen{0};
static std::mutex g_mutex;
static std::string g_pending;
static std::atomic<bool> g_queued{false};
// Mid-game values by name (nullptr: unset); the strings live in g_values for the process, so a pointer DevEnv holds
// stays good after a later change.
static std::map<std::string, const char*> g_over;
static std::deque<std::string> g_values;
void queue(const char* kvs) {
    std::lock_guard<std::mutex> lk(g_mutex);
    if (!g_pending.empty()) g_pending += ',';
    g_pending += kvs;
    g_queued = true;
}
bool queued() { return g_queued.load(std::memory_order_relaxed); }
void applyQueued() {
    std::string all;
    { std::lock_guard<std::mutex> lk(g_mutex); all.swap(g_pending); g_queued = false; }
    size_t at = 0;
    while (at <= all.size()) {
        size_t end = all.find(',', at); if (end == std::string::npos) end = all.size();
        const std::string kv = all.substr(at, end - at); at = end + 1;
        const size_t eq = kv.find('=');
        if (eq == std::string::npos || eq == 0) { if (!kv.empty()) LOGE("dev env: \"%s\" isn't KEY=value", kv.c_str()); continue; }
        const std::string k = kv.substr(0, eq), v = kv.substr(eq + 1);
        // Kept in our own table, not setenv()'d (audit 0.2.10 Low 6: setenv on the game thread raced getenv on the
        // audio, core and driver threads); only DevEnv reads change mid-game, and they read this table first.
        {
            std::lock_guard<std::mutex> lk(g_mutex);
            if (v.empty()) g_over[k] = nullptr;
            else { g_values.push_back(v); g_over[k] = g_values.back().c_str(); }
        }
        LOGI("dev env (mid-game): %s=%s", k.c_str(), v.empty() ? "(unset)" : v.c_str());
    }
    gen.fetch_add(1, std::memory_order_release);
}
const char* get(const char* name) {
    {
        std::lock_guard<std::mutex> lk(g_mutex);
        auto it = g_over.find(name);
        if (it != g_over.end()) return it->second;
    }
    return getenv(name);
}
}

extern "C" {
// The page from the game (companion.h). A plan, or null to give it up; the game thread takes it over at its next frame.
JNIEXPORT jboolean JNICALL JNI(pagePlan)(JNIEnv* env, jobject, jint token, jintArray plan) {
    return companion::offer(env, token, plan) ? JNI_TRUE : JNI_FALSE;
}
JNIEXPORT void JNICALL JNI(pageVisible)(JNIEnv*, jobject, jint token, jboolean visible) { companion::show(token, visible); }
JNIEXPORT jboolean JNICALL JNI(pagePaused)(JNIEnv*, jobject) { return g_paused ? JNI_TRUE : JNI_FALSE; }
JNIEXPORT jint JNICALL JNI(pageJumps)(JNIEnv*, jobject) { return jint(companion::jumps.load()); }
JNIEXPORT jintArray JNICALL JNI(pageValues)(JNIEnv* env, jobject, jint token) { return companion::copy(env, token); }
JNIEXPORT jbyteArray JNICALL JNI(pageTextures)(JNIEnv* env, jobject, jint token, jint epoch) { return companion::pictureCopy(env, token, epoch); }
JNIEXPORT void JNICALL JNI(pageRetry)(JNIEnv*, jobject, jint token, jint epoch) { companion::again(token, epoch); }

JNIEXPORT void JNICALL JNI(crashFlush)(JNIEnv*, jobject) { crashWriteSave(0); }

// Since when (ns, 0: not in one) the game thread and the present thread have been in a call that shows a picture.
JNIEXPORT void JNICALL JNI(screenCalls)(JNIEnv* env, jobject, jlongArray out) {
    jlong v[screencall::THREADS];
    for (int i = 0; i < screencall::THREADS; ++i) v[i] = screencall::g_slots[i].since.load(std::memory_order_acquire);
    env->SetLongArrayRegion(out, 0, screencall::THREADS, v);
}
// That thread's call never came back: the GPU counts as lost, so nothing more waits for it. Doesn't block.
JNIEXPORT void JNICALL JNI(screenLost)(JNIEnv*, jobject, jint thread) {
    if (g_vulkan && thread >= 0 && thread < screencall::THREADS) g_vk.screenLost(screencall::g_slots[thread].what.load());
}
// The save RAM of a game whose thread is stuck in the driver, once per process: no save is written here after it.
JNIEXPORT void JNICALL JNI(stuckFlush)(JNIEnv*, jobject) { crashWriteSave(-1); }


JNIEXPORT jboolean JNICALL JNI(loadCore)(JNIEnv* env, jobject, jstring path, jstring sys, jstring save) {
    const char* p = env->GetStringUTFChars(path, nullptr);
    core.handle = dlopen(p, RTLD_NOW | RTLD_LOCAL);
    if (!core.handle) LOGE("dlopen %s: %s", p, dlerror());
    env->ReleaseStringUTFChars(path, p);
    if (!core.handle) return JNI_FALSE;

    const char* s = env->GetStringUTFChars(sys, nullptr);  g_systemDir = s; env->ReleaseStringUTFChars(sys, s);
    const char* v = env->GetStringUTFChars(save, nullptr); g_saveDir = v;   env->ReleaseStringUTFChars(save, v);

    bool ok = sym(core.init, "retro_init") && sym(core.deinit, "retro_deinit")
        && sym(core.get_system_av_info, "retro_get_system_av_info")
        && sym(core.set_environment, "retro_set_environment")
        && sym(core.set_video_refresh, "retro_set_video_refresh")
        && sym(core.set_audio_sample, "retro_set_audio_sample")
        && sym(core.set_audio_sample_batch, "retro_set_audio_sample_batch")
        && sym(core.set_input_poll, "retro_set_input_poll")
        && sym(core.set_input_state, "retro_set_input_state")
        && sym(core.set_controller_port_device, "retro_set_controller_port_device")
        && sym(core.load_game, "retro_load_game")
        && sym(core.unload_game, "retro_unload_game")
        && sym(core.run, "retro_run")
        && sym(core.get_memory_data, "retro_get_memory_data")
        && sym(core.get_memory_size, "retro_get_memory_size")
        && sym(core.cheat_reset, "retro_cheat_reset")
        && sym(core.cheat_set, "retro_cheat_set")
        && sym(core.unserialize, "retro_unserialize")
        && sym(core.serialize_size, "retro_serialize_size")
        && sym(core.serialize, "retro_serialize")
        && sym(core.reset, "retro_reset");
    if (!ok) return JNI_FALSE;
    core.load_game_special = reinterpret_cast<decltype(core.load_game_special)>(dlsym(core.handle, "retro_load_game_special"));
    g_rdpWaits = reinterpret_cast<unsigned (*)()>(dlsym(core.handle, "joey64_rdp_waits"));
    g_rdpWaitNs = reinterpret_cast<uint64_t (*)()>(dlsym(core.handle, "joey64_rdp_wait_ns"));
    g_rdpDrawing = reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_rdp_drawing"));
    g_rewind.setGpu({g_rdpDrawing, g_rdpWaitNs});
    g_prepareNs = reinterpret_cast<void (*)(uint64_t*)>(dlsym(core.handle, "joey64_prepare_ns"));
    g_slotWaitNs = reinterpret_cast<uint64_t (*)()>(dlsym(core.handle, "joey64_rdp_slot_wait_ns"));
    rg353pLaunch = reinterpret_cast<void (*)(unsigned)>(dlsym(core.handle, "joey64_rg353p_launch"));
    g_rdpGpuNs = reinterpret_cast<uint64_t (*)()>(dlsym(core.handle, "joey64_rdp_gpu_ns"));
#ifdef JOEY64_LS_PILOT
    configureInterp = reinterpret_cast<InterpPair>(dlsym(core.handle, "joey64_interp_pair"));
    interpGpuFull = reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_interp_gpu_full"));
    nextPicture = reinterpret_cast<decltype(nextPicture)>(dlsym(core.handle, "joey64_next_picture"));
    g_vk.setLsFeatures(reinterpret_cast<VkContext::LsFeatures>(dlsym(core.handle, "joey64_ls_features")));
#endif
    g_wideDown = reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_wide_down"));
    g_wideShape = reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_wide_shape"));
    g_ddChange = reinterpret_cast<int (*)(const char*, const char*)>(dlsym(core.handle, "joey64_dd_change"));
    g_ddStatus = reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_dd_status"));
    g_ddPutNow = reinterpret_cast<int (*)(const char*, const char*)>(dlsym(core.handle, "joey64_dd_put_now"));
    g_ddDiskId = reinterpret_cast<int (*)(char*)>(dlsym(core.handle, "joey64_dd_disk_id"));
    g_ddStateId = reinterpret_cast<int (*)(const void*, size_t, char*)>(dlsym(core.handle, "joey64_dd_state_id"));
    g_ddChanging = false;
    g_wideShapeSet = reinterpret_cast<void (*)(int)>(dlsym(core.handle, "joey64_wide_shape_set"));
    g_codeChanged = reinterpret_cast<void (*)(uint32_t, unsigned)>(dlsym(core.handle, "joey64_code_changed"));
    g_cheatOriginals = reinterpret_cast<size_t (*)(void*, size_t)>(dlsym(core.handle, "joey64_cheat_originals"));
    g_cheatOriginalsSet = reinterpret_cast<void (*)(const void*, size_t, int)>(dlsym(core.handle, "joey64_cheat_originals_set"));
    Display::opts().flat43 = false;
    g_rdpSettle = reinterpret_cast<void (*)()>(dlsym(core.handle, "joey64_rdp_settle"));
    g_rdpGpuLost = reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_rdp_gpu_lost"));
    g_gpuNoteFrame = reinterpret_cast<void (*)(uint32_t)>(dlsym(core.handle, "joey64_gpu_note_frame"));
    g_gpuNoteWrite = reinterpret_cast<int (*)(char*, int, int)>(dlsym(core.handle, "joey64_gpu_note_write"));
    g_vk.noteSubmit = reinterpret_cast<void (*)(char, int)>(dlsym(core.handle, "joey64_gpu_note_submit"));
    g_rdpCompiling = reinterpret_cast<uint64_t (*)()>(dlsym(core.handle, "joey64_rdp_compiling"));
    g_rdpRenderers = reinterpret_cast<uint32_t (*)()>(dlsym(core.handle, "joey64_rdp_renderers"));
    g_rdpSwitchWait = reinterpret_cast<void (*)(int)>(dlsym(core.handle, "joey64_rdp_switch_wait"));
    g_rdpSwitchPending = reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_rdp_switch_pending"));
    g_rdpSwitches = reinterpret_cast<uint32_t (*)()>(dlsym(core.handle, "joey64_rdp_switches"));
    g_rdpPictureScale = reinterpret_cast<uint32_t (*)()>(dlsym(core.handle, "joey64_rdp_picture_scale"));
    g_packSet = reinterpret_cast<uint32_t (*)(const char*, const char*, unsigned)>(dlsym(core.handle, "joey64_rdp_texpack_set"));
    g_packShow = reinterpret_cast<uint32_t (*)(int)>(dlsym(core.handle, "joey64_rdp_texpack_show"));
    g_packState = reinterpret_cast<void (*)(uint32_t*)>(dlsym(core.handle, "joey64_rdp_texpack_state"));
    g_packRedraw = false; g_lookRedraw = false; g_lookDrawn = LookNone;
    g_vk.onImage = g_rdpPictureScale ? noteImage : nullptr;
    freeze::cpuProbe = reinterpret_cast<int (*)(uint32_t*, int)>(dlsym(core.handle, "joey64_cpu_probe"));
    g_rdpPrepare = reinterpret_cast<uint64_t (*)()>(dlsym(core.handle, "joey64_rdp_prepare"));
    g_rdpPrepareSkip = reinterpret_cast<void (*)()>(dlsym(core.handle, "joey64_rdp_prepare_skip"));
    g_rdpSetSpin = reinterpret_cast<void (*)(unsigned)>(dlsym(core.handle, "joey64_rdp_set_wait_spin_us"));
    vruAttach(core.handle, g_systemDir.c_str());   // Voice Recognition Unit (Hey You, Pikachu!): the core's VRU calls come to vru.cpp
    { std::atomic<int>* v = Display::viTrim(); for (int i = 0; i < 4; ++i) v[i] = 0; }

    core.set_environment(environment);
    core.set_video_refresh(video_refresh);
    core.set_audio_sample(audio_sample);
    core.set_audio_sample_batch(audio_batch);
    core.set_input_poll(input_poll);
    core.set_input_state(input_state);
    // A game screen whose start failed before the game ran (no ROM, loadGame refused) never reached the emulation
    // thread's deinit: the core was still up, and the next screen's init failed (CoreStartup err=2, Thor 2026-11-08).
    if (g_coreInited) { LOGI("core: still up from a start that failed, shutting it down first"); core.deinit(); }
    crashInstall();
    core.init();
    g_coreInited = true;
    return JNI_TRUE;
}

JNIEXPORT void JNICALL JNI(setSurface)(JNIEnv* env, jobject, jobject surface) {
    companion::clear();
    uint64_t asked;
    g_vk.wantSize(0, 0); // a new window: its surfaceChanged gives the size
    {
        std::lock_guard<std::mutex> lk(g_surfaceMutex);
        if (g_pendingWindow) ANativeWindow_release(g_pendingWindow);
        g_pendingWindow = surface ? ANativeWindow_fromSurface(env, surface) : nullptr;
        g_surfaceChanged = true;
        if (g_blackAsked) { g_blackAsked = false; g_blackDue = true; }
        asked = ++g_surfaceAsked;
    }
    // A paused game takes the change at once (its loop wakes for it), not at its next frame.
    { std::lock_guard<std::mutex> pl(g_pauseMutex); }
    g_pauseCv.notify_all();
    // surfaceDestroyed: nothing may draw to the surface once it returns (Android's contract). The emulation thread lets
    // go of it at its next pass, between frames or at once while paused; this waits for that, at most 500 ms, so a
    // stuck thread can't hold the main thread (code audit 3, p5 L2). No game running, or a GPU that stopped answering
    // (nothing is drawn): nothing to wait for.
    if (surface || !g_running || !g_thread.joinable() || (g_vulkan && g_vk.lost())) return;
    std::unique_lock<std::mutex> lk(g_surfaceMutex);
    if (!g_surfaceCv.wait_for(lk, std::chrono::milliseconds(500), [&] { return g_surfaceDone >= asked; }))
        LOGI("surface: the game hadn't let go of the window after 500 ms");
}

JNIEXPORT void JNICALL JNI(surfaceBlack)(JNIEnv*, jobject) { std::lock_guard<std::mutex> lk(g_surfaceMutex); g_blackAsked = true; }

JNIEXPORT void JNICALL JNI(surfaceResized)(JNIEnv*, jobject, jint w, jint h) { g_vk.wantSize(w, h); g_surfaceResized = true; }

// Note: loadGame runs on the UI thread and makes the context current there;
// start() hands the context to the emulation thread.
JNIEXPORT void JNICALL JNI(setVulkanDriver)(JNIEnv* env, jobject, jstring dir, jstring name, jstring hooks, jstring tmp) {
    auto str = [env](jstring s) { const char* c = env->GetStringUTFChars(s, nullptr); std::string r = c; env->ReleaseStringUTFChars(s, c); return r; };
    VkContext::setCustomDriver(str(dir).c_str(), str(name).c_str(), str(hooks).c_str(), str(tmp).c_str());
}

JNIEXPORT jstring JNICALL JNI(probeVulkan)(JNIEnv* env, jobject, jboolean custom) {
    return toJava(env, VkContext::probe(custom));
}

static std::atomic<uint64_t (*)()> g_warmProgress{nullptr};
static std::atomic<void (*)()> g_warmStop{nullptr};

// Pipeline warm-up at library import (2026-12-17; PipelineWarmup.kt, run in its own process): the core builds
// parallel-RDP's known pipelines and the records in [list] into the driver's pipeline cache file in [folder], with
// no game (core joey64_rdp_warmup). The driver is the one setVulkanDriver set, as for a game. Returns "<rc>|<what>":
// rc 0 built, 1 the cache was there, negative failed; -100 the core has no warm-up, -101 no driver.
JNIEXPORT jstring JNICALL JNI(warmPipelines)(JNIEnv* env, jobject, jstring corePath, jstring folder, jstring list,
                                             jint scale, jint helpers, jboolean force) {
    auto str = [env](jstring s) { if (!s) return std::string(); const char* c = env->GetStringUTFChars(s, nullptr); std::string r = c; env->ReleaseStringUTFChars(s, c); return r; };
    const std::string core = str(corePath), dir = str(folder), lst = str(list);
    void* h = dlopen(core.c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!h) { LOGE("warm-up: dlopen %s: %s", core.c_str(), dlerror()); return toJava(env, "-100|no core"); }
    using Warm = int (*)(PFN_vkGetInstanceProcAddr, const char*, const char*, unsigned, unsigned, int, char*, unsigned);
    auto warm = reinterpret_cast<Warm>(dlsym(h, "joey64_rdp_warmup"));
    if (!warm) { LOGE("warm-up: the core has no joey64_rdp_warmup"); return toJava(env, "-100|no warm-up in the core"); }
    g_warmProgress = reinterpret_cast<uint64_t (*)()>(dlsym(h, "joey64_rdp_warm_progress"));
    g_warmStop = reinterpret_cast<void (*)()>(dlsym(h, "joey64_rdp_warm_stop"));
    PFN_vkGetInstanceProcAddr gipa = VkContext::instanceProcAddr();
    if (!gipa) return toJava(env, "-101|no driver");
    char out[256] = {};
    int rc = warm(gipa, dir.c_str(), lst.empty() ? nullptr : lst.c_str(), (unsigned)scale, (unsigned)helpers, force ? 1 : 0, out, sizeof out);
    LOGI("warm-up: %d %s", rc, out);
    return toJava(env, std::to_string(rc) + "|" + out);
}

// The warm-up's progress while warmPipelines runs (launch handoff, 2026-12-19): built | queued << 32, -1 with a core
// that doesn't say (or before warmPipelines loaded it). Read by PipelineWarmupService's progress thread.
JNIEXPORT jlong JNICALL JNI(warmProgress)(JNIEnv*, jobject) {
    auto f = g_warmProgress.load();
    return f ? (jlong)f() : -1;
}

// Asks the running warm-up to stop early (builds in flight finish, the rest skipped, what was built saved: rc 3).
// False with a core that can't (the caller then stops the service, which kills the process).
JNIEXPORT jboolean JNICALL JNI(warmStop)(JNIEnv*, jobject) {
    auto f = g_warmStop.load();
    if (!f) return JNI_FALSE;
    f();
    return JNI_TRUE;
}

JNIEXPORT jstring JNICALL JNI(glInfo)(JNIEnv* env, jobject) {
    return toJava(env, EglContext::glInfo());
}

// Settings › Video (display_opts.h): the picture's shape (0:0 = stretch), integer scaling, black frames.
JNIEXPORT void JNICALL JNI(setDisplay)(JNIEnv*, jobject, jint aspW, jint aspH, jint integer, jboolean bfi) {
    auto& o = Display::opts();
    o.aspW = aspW; o.aspH = aspH; o.integer = integer; o.bfi = bfi;
}

// Settings › Video › Crop edges: tenths of a line of the N64's 240 off every edge, 0 off (display_opts.h cutOf).
// Clears a game's own edges; keeps the zoom.
JNIEXPORT void JNICALL JNI(setCrop)(JNIEnv*, jobject, jint tenths) {
    const int none[4] = {};
    auto& o = Display::opts();
    o.cropWord.store(Display::Opts::cropPack(std::max(0, std::min(640, (int)tenths)), none, o.cropNow().zoom), std::memory_order_release);
}

// Crop edges › Zoom: the picture this many percent bigger, only what runs off the window cut (100 off, up to 150;
// display_opts.h zoomCut), or below 100 (down to 70) smaller with a border all round (fitWhole). Away from 100 it is used
// instead of the crop and the edges, which it keeps for when it goes back.
JNIEXPORT void JNICALL JNI(setZoom)(JNIEnv*, jobject, jint percent) {
    auto& o = Display::opts();
    const Display::Opts::Crop c = o.cropNow();
    o.cropWord.store(Display::Opts::cropPack(c.tenths, c.edges, std::max(70, std::min(150, (int)percent))), std::memory_order_release);
}

// A game's own crop for each edge (display_opts.h edges): left, top, right, bottom in tenths of a line of 240; all 0
// goes back to setCrop's same amount on every edge.
JNIEXPORT void JNICALL JNI(setCropEdges)(JNIEnv*, jobject, jint l, jint t, jint r, jint b) {
    auto& o = Display::opts();
    const jint v[4] = {l, t, r, b};
    int e[4];
    for (int i = 0; i < 4; ++i) e[i] = std::max(0, std::min(640, (int)v[i]));
    const Display::Opts::Crop c = o.cropNow();
    o.cropWord.store(Display::Opts::cropPack(c.tenths, e, c.zoom), std::memory_order_release); // keeps setCrop's amount and the zoom
}

// Crop edges › Trim the game's border: off shows the border the game leaves around its picture (display_opts.h cutOf).
JNIEXPORT void JNICALL JNI(setTrim)(JNIEnv*, jobject, jboolean on) {
    Display::opts().trim = on == JNI_TRUE;
}

// The game's measured border for the whole play (assets/gametrim.tsv, ten thousandths of the picture: left, top,
// right, bottom), or [on] false: none measured, so no crop (readViTrim).
JNIEXPORT void JNICALL JNI(setTrimFixed)(JNIEnv*, jobject, jint l, jint t, jint r, jint b, jboolean on) {
    const jint v[4] = {l, t, r, b};
    for (int i = 0; i < 4; ++i) g_trimFix[i].store(std::max(0, std::min(4000, (int)v[i])), std::memory_order_relaxed);
    g_trimFixed.store(on == JNI_TRUE, std::memory_order_release);
    if (on == JNI_TRUE) LOGI("border: this game's measured one for the play (%d %d %d %d)", l, t, r, b);
}

// The border in use this play (left, top, right, bottom in ten thousandths; all 0 for none: an unmeasured game),
// for the Crop edges preview over the paused game.
JNIEXPORT jintArray JNICALL JNI(viTrim)(JNIEnv* env, jobject) {
    jint t[4];
    std::atomic<int>* v = Display::viTrim();
    for (int i = 0; i < 4; ++i) t[i] = v[i].load();
    jintArray a = env->NewIntArray(4);
    if (a) env->SetIntArrayRegion(a, 0, 4, t);
    return a;
}

// Android's compositor deadline in microseconds (MainActivity's PaceDeadline; 0 not known), for N64_PACE_DEADLINE=1.
JNIEXPORT void JNICALL JNI(setPaceDeadline)(JNIEnv*, jobject, jint us) {
    g_vk.setPaceDeadlineUs(std::max(0, (int)us));
}

// A panel down the right over the paused game: per mille of the window's width it covers, 0 none (display_opts.h fit).
JNIEXPORT void JNICALL JNI(setPanelRight)(JNIEnv*, jobject, jint perMille) {
    Display::opts().panelRight = std::max(0, std::min(800, (int)perMille));
}

// Fill the camera cutout Off: the cutout's safe insets in px of a refW x refH window (display_opts.h fit); all 0 none.
JNIEXPORT void JNICALL JNI(setSafeArea)(JNIEnv*, jobject, jint l, jint t, jint r, jint b, jint refW, jint refH) {
    auto& o = Display::opts();
    o.safe[0] = std::max(0, (int)l); o.safe[1] = std::max(0, (int)t); o.safe[2] = std::max(0, (int)r); o.safe[3] = std::max(0, (int)b);
    o.safeRefW = refW; o.safeRefH = refH;
}

// Touch controls in portrait: the picture's top in per mille of the window's height, -1 centred.
JNIEXPORT void JNICALL JNI(setPortraitTop)(JNIEnv*, jobject, jint perMille) {
    auto& o = Display::opts();
    if (perMille == 0 && o.portraitTop != 0) o.pageEdge = 0;
    o.portraitTop = perMille;
}

JNIEXPORT jint JNICALL JNI(portraitPageEdge)(JNIEnv*, jobject) {
    return Display::opts().pageEdge.load();
}

// Settings › Video › Colour: percent (-50..50) and gamma in hundredths; Sharpening: 0 off, 1 CAS, 2 FSR.
JNIEXPORT void JNICALL JNI(setColour)(JNIEnv*, jobject, jint brightness, jint contrast, jint saturation, jint gamma) {
    auto& o = Display::opts();
    Display::Opts::Edit edit(o.edits);
    o.brightness = brightness; o.contrast = contrast; o.saturation = saturation; o.gamma = gamma;
}

JNIEXPORT void JNICALL JNI(setSharpen)(JNIEnv*, jobject, jint mode, jint strength) {
    auto& o = Display::opts();
    Display::Opts::Edit edit(o.edits);
    o.sharpen = mode; o.strength = strength;
}

// Settings › Video › HDR (display_opts.h Hdr): [screen] before Vulkan starts, the rest any time.
JNIEXPORT void JNICALL JNI(setHdr)(JNIEnv*, jobject, jboolean screen, jboolean on, jint paper, jint peak, jint sun) {
    auto& h = Display::hdr();
    h.screen = screen; h.paper = paper; h.peak = peak; h.sun = sun;
    h.on.store(on, std::memory_order_release);
}

// 0 the normal picture, 1 HDR10, 2 HDR10 was asked for and couldn't be started.
JNIEXPORT jint JNICALL JNI(hdrState)(JNIEnv*, jobject) { return Display::hdr().state.load(std::memory_order_acquire); }

// Settings › Video's Picture rows (display_opts.h, look.glsl): ids = up to four shaders in order (0 none),
// params = 8 settings (0..255) per shader, then Shader scale, Sides, colour-blind help, the overlay's
// opacity (0 = off) and Place the game (tenths of a percent; w 0 = centred). Any time.
JNIEXPORT jlong JNICALL JNI(pageOpen)(JNIEnv* env, jobject, jobject surface) {
    ANativeWindow* win = ANativeWindow_fromSurface(env, surface);
    if (!win) return 0;
    auto page = std::make_unique<EglContext>();
    bool ok = page->init(true) && page->attachWindow(win);
    ANativeWindow_release(win);
    if (!ok) { page->destroy(); return 0; }
    return reinterpret_cast<jlong>(page.release());
}

JNIEXPORT jboolean JNICALL JNI(pageDraw)(JNIEnv* env, jobject, jlong handle, jobject bitmap, jboolean preset) {
    AndroidBitmapInfo info{};
    void* px = nullptr;
    if (!handle || AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        AndroidBitmap_lockPixels(env, bitmap, &px) != ANDROID_BITMAP_RESULT_SUCCESS) return false;
    bool ok = reinterpret_cast<EglContext*>(handle)->pageFrame(px, info.stride, info.width, info.height, preset);
    AndroidBitmap_unlockPixels(env, bitmap);
    return ok;
}

JNIEXPORT void JNICALL JNI(pageClose)(JNIEnv*, jobject, jlong handle) {
    auto* page = reinterpret_cast<EglContext*>(handle);
    if (page) { page->destroy(); delete page; }
}

JNIEXPORT void JNICALL JNI(setLook)(JNIEnv* env, jobject, jintArray ids, jintArray params, jint scale, jint sides,
                                    jint colourBlind, jint overlay, jint placeX, jint placeY, jint placeW) {
    auto& o = Display::opts();
    jint id[4] = {}, pr[32] = {};
    if (ids) env->GetIntArrayRegion(ids, 0, std::min<jsize>(4, env->GetArrayLength(ids)), id);
    if (params) env->GetIntArrayRegion(params, 0, std::min<jsize>(32, env->GetArrayLength(params)), pr);
    Display::Opts::Edit edit(o.edits);
    for (int i = 0; i < 4; ++i) {
        uint32_t a = 0, b = 0;
        for (int k = 0; k < 4; ++k) {
            a |= (uint32_t)(std::clamp(pr[i * 8 + k], 0, 255)) << (8 * k);
            b |= (uint32_t)(std::clamp(pr[i * 8 + 4 + k], 0, 255)) << (8 * k);
        }
        o.pa[i] = a; o.pb[i] = b; o.ids[i] = (uint32_t)std::max(0, id[i]);
    }
    o.scale = scale; o.sides = sides; o.colourBlind = colourBlind; o.overlay = std::clamp(overlay, 0, 100);
    o.placeX = placeX; o.placeY = placeY; o.placeW = placeW;
}

// The sides (slot 0) or overlay (slot 1) image: RGBA8, top row first; null clears it. Any time.
JNIEXPORT void JNICALL JNI(setLookImage)(JNIEnv* env, jobject, jint slot, jbyteArray rgba, jint w, jint h) {
    Display::Image& img = slot == 0 ? Display::sidesImage() : Display::overlayImage();
    // In 64 bits: w * h * 4 overflowed an int for huge sizes, and Image::set then copied past the array (code audit 3, p5 L6).
    if (!rgba || w <= 0 || h <= 0 || (int64_t)env->GetArrayLength(rgba) < (int64_t)w * h * 4) { img.set(nullptr, 0, 0); return; }
    jbyte* p = env->GetByteArrayElements(rgba, nullptr);
    img.set(reinterpret_cast<const uint8_t*>(p), w, h);
    env->ReleaseByteArrayElements(rgba, p, JNI_ABORT);
}

// ---- Your own RetroArch preset (libra.h) ----

namespace {
std::string jstr(JNIEnv* env, jstring s) {
    if (!s) return "";
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string r = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return r;
}

std::vector<std::pair<std::string, float>> jparams(JNIEnv* env, jobjectArray names, jfloatArray values) {
    std::vector<std::pair<std::string, float>> out;
    if (!names || !values) return out;
    jsize n = std::min(env->GetArrayLength(names), env->GetArrayLength(values));
    std::vector<jfloat> v(n);
    if (n) env->GetFloatArrayRegion(values, 0, n, v.data());
    for (jsize i = 0; i < n; ++i) {
        auto s = (jstring)env->GetObjectArrayElement(names, i);
        out.emplace_back(jstr(env, s), v[i]);
        env->DeleteLocalRef(s);
    }
    return out;
}

jobjectArray jstrings(JNIEnv* env, const std::vector<std::string>& v) {
    jobjectArray a = env->NewObjectArray((jsize)v.size(), env->FindClass("java/lang/String"), nullptr);
    for (size_t i = 0; i < v.size(); ++i) {
        jstring s = toJava(env, v[i]);
        env->SetObjectArrayElement(a, (jsize)i, s);
        env->DeleteLocalRef(s);
    }
    return a;
}
} // namespace

// The preset the game draws with (null or "": none) and the settings changed from the preset's own. Any time.
JNIEXPORT void JNICALL JNI(setSlang)(JNIEnv* env, jobject, jstring path, jobjectArray names, jfloatArray values) {
    Libra::set(jstr(env, path), jparams(env, names, values));
}

// How the newest chain went: "ok\n<path>", "error\n<path>\n<message>", or "" before it was tried.
JNIEXPORT jstring JNICALL JNI(slangStatus)(JNIEnv* env, jobject) {
    return toJava(env, Libra::status());
}

JNIEXPORT jboolean JNICALL JNI(slangAvailable)(JNIEnv*, jobject) {
    return Libra::available() ? JNI_TRUE : JNI_FALSE;
}

// A preset's settings, six strings each (name, description, the preset's value, minimum, maximum, step);
// on failure {"!", message}.
JNIEXPORT jobjectArray JNICALL JNI(slangParams)(JNIEnv* env, jobject, jstring path) {
    std::vector<Libra::ParamInfo> ps;
    std::string err;
    std::vector<std::string> out;
    if (!Libra::params(jstr(env, path).c_str(), ps, err)) return jstrings(env, {"!", err});
    char buf[64];
    for (auto& p : ps) {
        out.push_back(p.name); out.push_back(p.description);
        for (float f : {p.value, p.minimum, p.maximum, p.step}) { snprintf(buf, sizeof buf, "%g", f); out.push_back(buf); }
    }
    return jstrings(env, out);
}

// The preset drawn on argb (w x h, top row first) at outW x outH, as ARGB; null on failure with err[0] the message.
JNIEXPORT jintArray JNICALL JNI(slangPreview)(JNIEnv* env, jobject, jstring path, jobjectArray names, jfloatArray values,
                                              jintArray argb, jint w, jint h, jint outW, jint outH, jobjectArray err) {
    // In 64 bits (w * h overflowed an int for huge sizes; code audit 3, p5 L6), and a preview of at most 64 M pixels.
    if (!argb || w <= 0 || h <= 0 || outW <= 0 || outH <= 0 || (int64_t)env->GetArrayLength(argb) < (int64_t)w * h ||
        (int64_t)outW * outH > (1 << 26)) return nullptr;
    std::vector<jint> px((size_t)w * h);
    env->GetIntArrayRegion(argb, 0, w * h, px.data());
    std::vector<uint8_t> rgba((size_t)w * h * 4);
    for (size_t i = 0; i < px.size(); ++i) {
        uint32_t c = (uint32_t)px[i];
        rgba[i * 4] = (c >> 16) & 255; rgba[i * 4 + 1] = (c >> 8) & 255; rgba[i * 4 + 2] = c & 255; rgba[i * 4 + 3] = 255;
    }
    std::vector<uint8_t> out;
    std::string e;
    if (!Libra::preview(jstr(env, path).c_str(), jparams(env, names, values), rgba.data(), w, h, outW, outH, out, e)) {
        if (err && env->GetArrayLength(err) > 0) { jstring s = toJava(env, e); env->SetObjectArrayElement(err, 0, s); env->DeleteLocalRef(s); }
        return nullptr;
    }
    std::vector<jint> res((size_t)outW * outH);
    if (out.size() < res.size() * 4) return nullptr;
    for (size_t i = 0; i < res.size(); ++i)
        res[i] = (jint)(0xFF000000u | ((uint32_t)out[i * 4] << 16) | ((uint32_t)out[i * 4 + 1] << 8) | out[i * 4 + 2]);
    jintArray a = env->NewIntArray((jsize)res.size());
    if (a) env->SetIntArrayRegion(a, 0, (jsize)res.size(), res.data());
    return a;
}

JNIEXPORT void JNICALL JNI(slangPreviewClose)(JNIEnv*, jobject) {
    Libra::previewClose();
}

// Sharp display (sharp-bilinear final scale); MainActivity also turns the VI blur filters off.
JNIEXPORT void JNICALL JNI(setSharp)(JNIEnv*, jobject, jboolean on) {
    g_vk.setSharp(on);
}

JNIEXPORT void JNICALL JNI(setRenderer)(JNIEnv*, jobject, jboolean vulkan) {
    companion::clear();
    g_vulkan = vulkan;
    g_optionOverrides["mupen64plus-rdp-plugin"] = vulkan ? "parallel" : "gliden64";
    g_optionOverrides["mupen64plus-rsp-plugin"] = vulkan ? "parallel" : "hle";
    g_optionsDirty = true;
}

JNIEXPORT void JNICALL JNI(setDdCart)(JNIEnv* env, jobject, jstring path) {
    const char* s = env->GetStringUTFChars(path, nullptr);
    g_ddCart = s;
    env->ReleaseStringUTFChars(path, s);
}

// A 64DD disk's RetroAchievements hash (the whole disk file's MD5), "" for a cartridge: see Cheevos::gameLoaded.
JNIEXPORT void JNICALL JNI(setDiskHash)(JNIEnv* env, jobject, jstring md5) {
    const char* s = env->GetStringUTFChars(md5, nullptr);
    g_diskHash = s;
    env->ReleaseStringUTFChars(md5, s);
}

// Each port's Game Boy game and save (four of each, "" = none). The core's subsystem takes one pair for the play (the
// first port's that has one); the core (tpak-ports) reads each port's own from N64_TPAK_ROM_<n> / N64_TPAK_RAM_<n>, set
// (empty for a port without one) whenever any port has one, so players 2-4 don't get player 1's game (README (44)).
JNIEXPORT void JNICALL JNI(setTransferPak)(JNIEnv* env, jobject, jobjectArray roms, jobjectArray saves) {
    g_tpakRom.clear(); g_tpakSave.clear();
    for (int i = 0; i < 4; i++) {
        auto get = [&](jobjectArray a) {
            std::string v;
            if (a && i < env->GetArrayLength(a)) {
                auto js = (jstring)env->GetObjectArrayElement(a, i);
                if (js) { const char* c = env->GetStringUTFChars(js, nullptr); v = c; env->ReleaseStringUTFChars(js, c); env->DeleteLocalRef(js); }
            }
            return v;
        };
        g_tpakRoms[i] = get(roms); g_tpakSaves[i] = get(saves);
        if (g_tpakRom.empty() && !g_tpakRoms[i].empty()) { g_tpakRom = g_tpakRoms[i]; g_tpakSave = g_tpakSaves[i]; }
    }
    for (int i = 0; i < 4; i++) {
        std::string r = "N64_TPAK_ROM_" + std::to_string(i + 1), s = "N64_TPAK_RAM_" + std::to_string(i + 1);
        if (g_tpakRom.empty()) { unsetenv(r.c_str()); unsetenv(s.c_str()); }
        else { setenv(r.c_str(), g_tpakRoms[i].c_str(), 1); setenv(s.c_str(), g_tpakSaves[i].c_str(), 1); }
    }
}

JNIEXPORT void JNICALL JNI(setWithoutRunAhead)(JNIEnv* env, jobject, jobjectArray pairs) {
    g_withoutRunAhead.clear();
    for (jsize i = 0, n = env->GetArrayLength(pairs); i < n; ++i) {
        auto s = (jstring)env->GetObjectArrayElement(pairs, i);
        const char* c = env->GetStringUTFChars(s, nullptr);
        if (const char* eq = strchr(c, '=')) g_withoutRunAhead.emplace_back(std::string(c, eq), eq + 1);
        env->ReleaseStringUTFChars(s, c);
        env->DeleteLocalRef(s);
    }
}

// A plain ROM read into memory by the app instead of copied to its cache (HeldRom.kt), by the app's number for it.
static std::mutex g_heldRomsMutex;
static std::map<int, std::shared_ptr<std::vector<uint8_t>>> g_heldRoms;
static std::shared_ptr<std::vector<uint8_t>> heldRom(const char* path) {
    if (strncmp(path, "held:", 5) != 0) return nullptr;
    std::lock_guard<std::mutex> lk(g_heldRomsMutex);
    auto it = g_heldRoms.find(atoi(path + 5));
    return it == g_heldRoms.end() ? nullptr : it->second;
}
JNIEXPORT jobject JNICALL JNI(romHold)(JNIEnv* env, jobject, jint id, jint size) {
    if (size <= 0) return nullptr;
    std::shared_ptr<std::vector<uint8_t>> rom;
    try { rom = std::make_shared<std::vector<uint8_t>>((size_t)size); }
    catch (const std::bad_alloc&) { LOGE("no memory to hold a ROM of %d bytes", size); return nullptr; }
    jobject bytes = env->NewDirectByteBuffer(rom->data(), size);
    if (!bytes) return nullptr;
    std::lock_guard<std::mutex> lk(g_heldRomsMutex);
    g_heldRoms[id] = std::move(rom);
    return bytes;
}
JNIEXPORT void JNICALL JNI(romDrop)(JNIEnv*, jobject, jint id) {
    std::lock_guard<std::mutex> lk(g_heldRomsMutex);
    g_heldRoms.erase(id);
}

JNIEXPORT jboolean JNICALL JNI(loadGame)(JNIEnv* env, jobject, jstring rom, jstring saveName, jboolean rg353p) {
    rg353pPending = false;
    rg353pRead = rg353pInvalid = false;
    resetSessionStats();
    companion::end();
    freeze::reset();
    g_startScale.reset();
    g_loadStart = std::chrono::steady_clock::now();
    vruGameLoading();   // Hey You, Pikachu!'s speech model, off this thread
    g_coreRan = false;
    g_coreShutDown = false;
    g_gpuLost = false;
    g_ddIplMissing = false;
    g_ownFiles = false;
    g_vruGame = false;
    g_ddIplDev = false;
    g_netplayLost = false;
    g_netplayStatus = 0;
    g_netplayHostLeftMs = 0;
    g_netplayWaitingFor = 0;
    g_netplayJoinFailed = 0;
    if (!g_vulkan) {
        if (!g_egl.init()) return JNI_FALSE;
        applySurfaceIfChanged();
    }

    const char* p = env->GetStringUTFChars(rom, nullptr);
    // A 64DD disk: the core reads the disk (and the cartridge, if any) itself; buf holds the cartridge for the
    // per-game rules below, empty for a disk on its own.
    const bool disk = isDiskPath(p);
    const auto held = disk ? nullptr : heldRom(p);
    FILE* f = held ? nullptr : fopen(disk ? g_ddCart.c_str() : p, "rb");
    std::vector<uint8_t> buf;
    std::vector<std::pair<size_t, uint8_t>> cartUndo;
    // The held ROM's bytes are used in place (a 64 MB game isn't in memory once more) and go back unchanged.
    struct Lent {
        std::vector<uint8_t>* from; std::vector<uint8_t>& buf; std::vector<std::pair<size_t, uint8_t>>& undo;
        ~Lent() { if (from) { for (const auto& u : undo) buf[u.first] = u.second; from->swap(buf); } }
    } lent{held.get(), buf, cartUndo};
    if (held) buf.swap(*held);
    if (f) {
        // A failed ftell (-1) became a huge resize, and a short read left zeros counted as ROM.
        long n = fseek(f, 0, SEEK_END) == 0 ? ftell(f) : -1;
        if (n > 0 && fseek(f, 0, SEEK_SET) == 0) { buf.resize((size_t)n); buf.resize(fread(buf.data(), 1, buf.size(), f)); }
        if (buf.empty()) LOGE("can't read the ROM %s", p);
        fclose(f);
    }
    // Sync by default on Adreno (MainActivity). Elsewhere, games that break with async parallel-RDP (their
    // CPU reads the framebuffer, which async can serve stale): Pokemon Snap
    // (photo checks), The New Tetris (async: halts on a "secret cheat, power off" screen after ~10 s),
    // Resident Evil 2 and Cruis'n USA (async: black screen), Yoshi's Story and Spider-Man (async: the intro
    // draws, then every frame renders black from ~25 s; on the Flip's Mali since 2026-11-05, flip-blk-*, and
    // Yoshi's Story on Adreno in fast-forward), Blast Corps (async on the recompiler: freezes on the Rareware logo
    // ~2 s in on the Flip's Mali, 2026-11-11 bc-flip/bc3-flip; the cached interpreter and sync both play it), Tony
    // Hawk's Pro Skater 2 (async on Mali: stops drawing ~35 s in, the emulation spinning; Pocket Block 2026-11-16:
    // async 2 of 6 runs as shipped, 6 of 6 with the compile thread off; sync 0 of 6, 59.5 fps, run 9.0 vs 8.6 ms), Onegai
    // Monsters (async on the Flip's Mali: black at 0.2 fps, the game spinning on "Unaligned dword write"; the cached
    // interpreter too; sync plays the title and intro, 2026-11-16 og2-flip), Knife Edge (async on Mali: the VI goes off ~5 s in
    // with Unaligned dword write 800cbc84, black from then on; every region, RG 476H and RG477M; sync plays it, as the
    // Odin 3 Portal's default sync did, 2026-11-29 blk1 gp3 / keA-keE), Hey You, Pikachu! (async on Mali: leaving the
    // bedroom, the game frees the Z buffer at 8038f800 and loads a compressed scene file there; the RDP's late Z writes
    // land on it, its LZH decoder builds a table from the bad data, writes past it over the OS event table and the game
    // crashes, picture and sound stopped; one player's RG 406H twice, our RG477M 3 of 3 async, sync 0 of 2 at 59.5-60
    // fps, 2026-12-07 rw1/rw2i/sync1-2; Pikachuu Genki de Chuu shares the code). An explicit option override (--es opts) wins.
    static const char* const kSyncRdpGames[] = {"NPF", "NRI", "NRE", "NCU", "NYS", "NSL", "NBC", "NTQ", "NOM", "NKE", "NPG"};
    if (!disk) { const std::string gc = applyGameCode(buf, cartUndo); if (!gc.empty()) LOGI("%s", gc.c_str()); }
    std::string id = romGameId(buf);
    g_wideBase = id.compare(0, 3, "NPD") == 0 ? 0x7F000000u - 0x220000u : 0x80000000u; // Perfect Dark's code is mapped by the TLB
    if (!disk) { const std::string fix = applyCartFix(buf, cartUndo); if (!fix.empty()) LOGI("%s", fix.c_str()); }
    auto idIn = [&](auto& list) { return std::any_of(std::begin(list), std::end(list), [&](const char* g) { return id.compare(0, 3, g) == 0; }); };
    g_ffKeepSync = idIn(kSyncRdpGames);
    g_vruGame = !disk && id.size() >= 3 && (id.compare(1, 2, "PG") == 0 || id.compare(1, 2, "D6") == 0); // the core's own test, by the same two letters
    // Per-GPU additions (GpuRules' N64_SYNC_GAMES: 3-character game ids, comma-separated; Mali: NPD, faster on smart sync
    // than async there). Not kept in fast-forward: these games play right async.
    const auto idInEnv = [&](const char* name) {
        const char* e = getenv(name);
        if (!e || id.size() < 3) return false;
        const std::string list(e);
        for (size_t p = 0; p < list.size();) {
            size_t q = list.find(',', p);
            if (q == std::string::npos) q = list.size();
            if (q - p == 3 && list.compare(p, 3, id, 0, 3) == 0) return true;
            p = q + 1;
        }
        return false;
    };
    const bool gpuSync = idInEnv("N64_SYNC_GAMES");
    // Per-GPU lists for single games, decided again for each game (Adreno 722: The New Tetris). N64_COPY_ALIAS_GAMES: the
    // core's smart sync copy alias, which it reads at the game's start; N64_RDP_SMART_COPY_ALIAS wins.
    // N64_IN_FLIGHT2_GAMES: two frames in flight; N64_FRAMES_IN_FLIGHT wins (VkContext::beginFrame).
    {
        static bool aliasOurs = false;
        if (aliasOurs) { unsetenv("N64_RDP_SMART_COPY_ALIAS"); aliasOurs = false; }
        if (idInEnv("N64_COPY_ALIAS_GAMES") && !getenv("N64_RDP_SMART_COPY_ALIAS")) {
            setenv("N64_RDP_SMART_COPY_ALIAS", "1", 1); aliasOurs = true;
            LOGI("smart sync copy alias: on for this game on this GPU");
        }
        g_vk.setGameFlightCap(idInEnv("N64_IN_FLIGHT2_GAMES") ? 2 : 0);
    }
    auto syncOpt = g_optionOverrides.find("mupen64plus-parallel-rdp-synchronous");
    if (syncOpt != g_optionOverrides.end()) g_rdpSync = syncOpt->second == "True";
    else {
        g_rdpSync = idIn(kSyncRdpGames) || gpuSync;
        if (gpuSync && !idIn(kSyncRdpGames)) LOGI("parallel-RDP synchronous for this game on this GPU (N64_SYNC_GAMES)");
    }
    g_optionOverrides["mupen64plus-parallel-rdp-synchronous"] = g_rdpSync ? "True" : "False";
    g_optionsDirty = true;
    // Cruis'n USA's own page-level smart sync rule (kPageSmartGames, 2026-11-13) is gone: the core's precise mode no
    // longer opens a page beside drawn bytes for 0.5 ms before the GPU is done (core main,
    // 2026-11-16), which was the race its RSP looped forever in. Every game runs on parallel-RSP.
    // World Driver Championship, Stunt Racer 64 and Gauntlet Legends (NGX, NGD) were on cxd4 for a
    // black picture; the core has their rules now (rsp_core.c rsp_interrupt_event, parallel.cpp).
    // For A/B runs against cxd4: --es opts "mupen64plus-rsp-plugin=cxd4". CPU core: the dynamic
    // recompiler for every game (Sin and Punishment's English patch, the last game on the cached
    // interpreter, runs on it since core 19eff8c compiles code in cartridge ROM). --es opts wins.
    if (!g_optionOverrides.count("mupen64plus-cpucore"))
        g_optionOverrides["mupen64plus-cpucore"] = "dynamic_recompiler";
    // Every game runs at its original frame rate (2026-11-14):
    // no game gets a faster CPU on its own any more. From 2026-11-06
    // GoldenEye, Conker, Mario Kart 64 and Yoshi's Story had CountPerOp=1 on Adreno 730+
    // (N64_SMOOTHER=1, still set by GpuRules for the Overclock popup), and GoldenEye drew up
    // to 60 frames a second. Overclock 2x/4x is the setting for anyone who wants it.
    g_sessInterpreter = g_optionOverrides["mupen64plus-cpucore"] == "dynamic_recompiler" ? 0 : 1;
    LOGI("game id %s, parallel-RDP %s, %s", id.c_str(), g_rdpSync ? "synchronous" : "async",
         g_optionOverrides["mupen64plus-cpucore"].c_str());
    LOGI("ROM %s: %s", p, romSummary(buf).c_str());
    for (auto& [k, v] : g_optionOverrides) LOGI("option in effect: %s = %s", k.c_str(), v.c_str());
    // Netplay host (dev, 2026-11-10): N64_NETPLAY_SERVE=port:players:delay opens the room in this process and
    // joins it as player 1; the core reads N64_NETPLAY=host:port:player when its emulation thread starts.
    if (const char* e = getenv("N64_NETPLAY_SERVE")) {
        int port = 45000, players = 2, delay = 2;
        sscanf(e, "%d%*[^0-9]%d%*[^0-9]%d", &port, &players, &delay);
        if (strstr(e, "auto")) delay = -1; // port:players:auto = adaptive input delay (2-12 frames)
        if (NetplayServer::start(port, players, delay) && !getenv("N64_NETPLAY")) {
            char v[64]; snprintf(v, sizeof v, "127.0.0.1:%d:1", port);
            setenv("N64_NETPLAY", v, 1);
        }
    }
    { const char* np = getenv("N64_NETPLAY"); g_netplay = np && *np;
      const char* last = g_netplay ? strrchr(np, ':') : nullptr;
      g_npRoomSave = g_netplay && !(last && atoi(last + 1) == 1); }
    // Frame skip (Settings › Emulation, N64_FRAMESKIP 1 every other frame / 2 when behind; parallel-RDP reads it as the
    // game loads): never in a netplay room, where every player must draw the same frames (frameskip mockup).
    // Nor in a game that builds its picture from the last frame through the CPU: Resident Evil 2's warning screen (and its
    // fades) reads the previous frame back, and with every other frame left undrawn that is a buffer the RDP never drew,
    // so the screen went black but for the text (RG353P 2026-11-23, fskre-*: black in 3 of 3 runs with draws left out,
    // whole with only scanouts skipped). The core's texture rule can't see a read that isn't the RDP's.
    static const char* const kNoFrameSkipGames[] = {"NRE"};
    // GPU time in the stats line (g_rdpGpuNs): on where the driver has hostQueryReset (Vulkan 1.2 core or
    // VK_EXT_host_query_reset, from the probe), unless the env already says (N64_GPU_TIME=1 or 0 wins). Audit 0.2.13 S4:
    // without hostQueryReset the core resets its timestamp queries inside the command buffers, a path barely run, so
    // there (older Malis, PowerVR) it stays off and the stats line has no "GPU drew" part. The core reads it once, when
    // parallel-RDP starts, so it is set before the game loads; one we set for an earlier game in this process is
    // decided again.
    {
        static bool gpuTimeOurs = false;
        if (gpuTimeOurs) { unsetenv("N64_GPU_TIME"); gpuTimeOurs = false; }
        if (!getenv("N64_GPU_TIME")) {
            const int reset = VkContext::hostQueryReset();
            if (reset == 1) { setenv("N64_GPU_TIME", "1", 1); gpuTimeOurs = true; }
            LOGI("GPU time: %s", reset == 1 ? "on (the driver has hostQueryReset)"
                                 : reset == 0 ? "off (the driver has no hostQueryReset)" : "off (no Vulkan probe)");
        }
    }
    if (g_netplay && getenv("N64_FRAMESKIP")) { unsetenv("N64_FRAMESKIP"); LOGI("frame skip: off in a netplay room"); }
    else if (idIn(kNoFrameSkipGames) && getenv("N64_FRAMESKIP")) { unsetenv("N64_FRAMESKIP"); LOGI("frame skip: off for this game (it reads its last picture back)"); }
    else if (const char* fs = getenv("N64_FRAMESKIP"))
        LOGI("frame skip: %s", *fs == '2' ? "when behind" : *fs == '1' ? "every other frame" : "off");
    // Steady picture size (the core's N64_VI_TRIM_STEADY, parallel-RDP's border trim): Resident Evil 2 moves its VI area
    // a few pixels at every camera cut, and each new area trimmed made the picture grow or shrink and change shape
    // (player report via 2026-12-02; players' logs: about 20 areas within 2%). With it a new area of
    // about the same size only moves the cut. An explicit N64_VI_TRIM_STEADY wins.
    static const char* const kSteadyTrimGames[] = {"NRE"};
    if (idIn(kSteadyTrimGames) && !getenv("N64_VI_TRIM_STEADY")) {
        setenv("N64_VI_TRIM_STEADY", "1", 1);
        LOGI("picture size: steady for this game (its border moves at camera cuts)"); }
    // RDP CPU copy on slow GPUs (GpuRules N64_CPU_COPY_GPU, Adreno 610-640; 2026-11-24): for the
    // listed games the core draws a CPU copy of the RDP's work and answers read-backs from it rather than waiting for
    // the GPU. Smart sync only (the answer lives in its page fault path), never in a netplay room, and an explicit
    // N64_RDP_CPUCOPY wins. Conker on the RG 55G1: +37% (39.4 -> 53.7 fps, ccab3-55g1); games with no read-backs to
    // answer only pay its CPU cost, so they stay off.
    static const char* const kCpuCopyGames[] = {"NFU"};
    if (getenv("N64_CPU_COPY_GPU") && idIn(kCpuCopyGames) && g_rdpSync && !g_netplay && !getenv("N64_RDP_CPUCOPY")) {
        setenv("N64_RDP_CPUCOPY", "1", 1); setenv("N64_RDP_CPUCOPY_ANSWER", "1", 1);
        LOGI("RDP CPU copy: on for this game (slow GPU)"); }
    // The room's address stays out of the session log (code audit 3, p1 L4): its port and this player's number.
    if (g_netplay) { const char* np = getenv("N64_NETPLAY"); const char* tail = strchr(np, ':');
        LOGI("netplay: on (port and player %s): state loads, Reset, rewind, fast-forward, slow motion, frame advance and cheat changes are off",
             tail ? tail + 1 : "?"); }
    if (g_netplay) { g_npPausedNow = false; g_netplayPausedBy = 0; npPauseStart(getenv("N64_NETPLAY")); }
    // A start that fails from here on undoes what it started (code audit 3, M11: the room, its router mapping and the
    // pause notices ran on, and the next netplay start in this process ended the app assigning to the joinable pause
    // thread; p5 L5: the GLES context stayed current on the main thread and the next start's init leaked it).
    auto failed = [&]() -> jboolean {
        npPauseStop();
        NetplayServer::stop();
        g_netplay = false;
        g_npRoomSave = false;
        if (!g_vulkan) g_egl.destroy();
        return JNI_FALSE;
    };
    retro_game_info info{ held ? nullptr : p, buf.data(), buf.size(), nullptr };
    bool ok;
    if (disk) {
        // The core looks for the IPL BIOS (the 64DD's boot ROM) in <system>/Mupen64plus: the disk's region's own
        // (IPL_JPN.n64, IPL_USA.n64, IPL_DEV.n64), else IPL.n64.
        std::string dir = g_systemDir + "/Mupen64plus/";
        bool ipl = false;
        for (const char* n : {"IPL_JPN.n64", "IPL_USA.n64", "IPL_DEV.n64", "IPL.n64"}) ipl = ipl || access((dir + n).c_str(), R_OK) == 0;
        g_ownFiles = true;
        retro_game_info dd[2] = { { p, nullptr, 0, nullptr }, { g_ddCart.c_str(), nullptr, 0, nullptr } };
        LOGI("64DD disk %s, %s", p, g_ddCart.empty() ? "no cartridge" : ("cartridge " + g_ddCart).c_str());
        if (!ipl) { LOGE("64DD: no IPL BIOS: the data folder's bios/ has none of IPL_JPN.n64, IPL_USA.n64, IPL_DEV.n64, IPL.n64 (copied to %s)", dir.c_str()); ok = false; }
        else if (!core.load_game_special) { LOGE("64DD: the core has no retro_load_game_special"); ok = false; }
        else if (!g_ddCart.empty() && buf.empty()) ok = false; // can't read the cartridge (logged above)
        else ok = core.load_game_special(1 /* RETRO_GAME_TYPE_DD */, dd, g_ddCart.empty() ? 1 : 2);
    } else if (!g_tpakRom.empty() && core.load_game_special && !buf.empty()) {
        // The Transfer Pak: the core's subsystem takes the Game Boy save, the Game Boy game and the cartridge, and
        // reads the cartridge from its path itself; ports whose pak option is "transfer" get the Game Boy game.
        g_ownFiles = true;
        retro_game_info tp[3] = { { g_tpakSave.c_str(), nullptr, 0, nullptr }, { g_tpakRom.c_str(), nullptr, 0, nullptr },
                                  { p, nullptr, 0, nullptr } };
        for (int i = 0; i < 4; i++)
            if (!g_tpakRoms[i].empty()) LOGI("Transfer Pak, port %d: Game Boy game %s, save %s", i + 1, g_tpakRoms[i].c_str(), g_tpakSaves[i].c_str());
        ok = core.load_game_special(2 /* RETRO_GAME_TYPE_TRANSFERPAK */, tp, 3);
    } else {
        ok = !buf.empty() && core.load_game(&info);
    }
    env->ReleaseStringUTFChars(rom, p);
    if (!ok) { LOGE("retro_load_game failed"); return failed(); }
    // The core knows better than the way the game was started: it also takes a disk or a Game Boy game lying beside the
    // cartridge, and a cartridge that doesn't take a Transfer Pak never writes to the Game Boy game set for all games.
    if (auto own = reinterpret_cast<int (*)()>(dlsym(core.handle, "joey64_own_files"))) g_ownFiles = own() != 0;
    if (runAheadGate(g_ownFiles, g_vruGame, g_withoutRunAhead))
        LOGI("run-ahead: off, %s", g_ownFiles ? "the game writes a disk or a Game Boy save of its own" : "the game listens to the microphone");
    // The core copied the ROM (libretro.c retro_load_game): the user's own bytes come back for the save name's hash and
    // RetroAchievements' hash below, so a cartridge fix changes neither (code review 2026-12-05 of 17073145).
    for (const auto& u : cartUndo) buf[u.first] = u.second;

    g_portsChanged = false;
    applyPorts();
    g_cheatsChanged = false;
    applyCheats(true);

    uint64_t hash = 1469598103934665603ull; // FNV-1a of the ROM
    for (uint8_t b : buf) hash = (hash ^ b) * 1099511628211ull;
    g_romHash = hash;
    char hashName[32];
    snprintf(hashName, sizeof hashName, "/%016llx.srm", (unsigned long long)hash);
    const char* sn = env->GetStringUTFChars(saveName, nullptr);
    std::string named = sn;
    env->ReleaseStringUTFChars(saveName, sn);
    if (named.empty()) {
        g_savePath = g_saveDir + hashName;
        g_saveFallbackPath.clear();
    } else {
        g_savePath = g_saveDir + "/" + named + ".srm";
        g_saveFallbackPath = g_saveDir + hashName;
    }
    loadSave();
    crashArm();
    // A disk on its own is hashed as the disk (the library's MD5 of the whole file, as rc_hash_n64 hashes an .ndd; report
    // 1423: SimCity 64 had no hash, so its set never loaded). A disk with a cartridge keeps the cartridge's hash (buf):
    // RetroAchievements keys F-Zero X [Subset - Expansion Kit] to F-Zero X (Japan)'s 58d200d4.
    const bool diskAlone = disk && g_ddCart.empty();
    Cheevos::gameLoaded(buf.data(), buf.size(), static_cast<uint8_t*>(core.get_memory_data(RETRO_MEMORY_SYSTEM_RAM)),
                        core.get_memory_size(RETRO_MEMORY_SYSTEM_RAM), diskAlone ? g_diskHash.c_str() : nullptr);
    core.get_system_av_info(&g_av);
    LOGI("game loaded: %ux%u max, %.2f fps, %.0f Hz", g_av.geometry.max_width, g_av.geometry.max_height,
         g_av.timing.fps, g_av.timing.sample_rate);
    g_vk.setContentRate(g_av.timing.fps);

    if (g_vulkan) {
        if (!g_hwRequested || g_hw.context_type != RETRO_HW_CONTEXT_VULKAN) {
            LOGE("core did not request a Vulkan context"); return failed();
        }
        if (!g_vk.init(g_negotiation)) return failed();
        applySurfaceIfChanged();
        if (g_hw.context_reset) g_hw.context_reset();
    } else {
        g_egl.ensureFbo(g_av.geometry.max_width, g_av.geometry.max_height);
        if (g_hwRequested && g_hw.context_reset) g_hw.context_reset();
    }
    g_audio.setFrameRate(g_av.timing.fps);
    g_audio.open((int)(g_av.timing.sample_rate + 0.5));

    if (!g_vulkan) // release for run thread
        eglMakeCurrent(eglGetCurrentDisplay(), EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    rg353pPending = rg353p && rg353pRead && !rg353pInvalid && rg353pExact();
    return JNI_TRUE;
}

JNIEXPORT void JNICALL JNI(start)(JNIEnv* env, jobject) {
    if (g_running) return;
    if (g_coreStuck) { LOGE("start: the core is stuck from the last game, not started"); return; }
    g_running = true;
    { std::lock_guard<std::mutex> lk(g_threadEndMutex); g_threadEnded = false; }
    JavaVM* vm = nullptr;
    env->GetJavaVM(&vm);
    g_thread = std::thread([vm] {
        // The emulation thread is attached to the JVM for its whole life (2026-11-24): it can drop the last reference to
        // an old window (attachWindow's vkDestroySurfaceKHR), and Android's BLASTBufferQueue destructor then runs its
        // Java hang callback's cleanup, which needs a JNIEnv. Unattached that was a null dereference: RG 476H, a game
        // in the background and a frontend launching another (SIGSEGV in nativeSetTransactionHangCallback's lambda).
        // Attached under the name it already has (release audit 0.2.8): with no name ART names it "Thread-NN", the core's
        // threads made from it take that name, and coreWorkerThreads, which finds them by the process name, found none.
        JNIEnv* threadEnv = nullptr;
        char name[16] = {};
        pthread_getname_np(pthread_self(), name, sizeof(name));
        JavaVMAttachArgs args{JNI_VERSION_1_6, name[0] ? name : nullptr, nullptr};
        bool attached = vm && vm->AttachCurrentThread(&threadEnv, &args) == JNI_OK;
        runLoop();
        g_ffUpscale.release(); g_ffUpscale.settle(false); g_vk.setFfSharp(false); // ended in a fast-forward: not into the next game
        if (attached) vm->DetachCurrentThread();
        hitch::threadEnd();
        { std::lock_guard<std::mutex> lk(g_threadEndMutex); g_threadEnded = true; }
        g_threadEndCv.notify_all();
    });
}

// How long the core has been in the frame it's running now (0: between frames). A few seconds means it's stuck.
JNIEXPORT jlong JNICALL JNI(coreStuckMs)(JNIEnv*, jobject) {
    // A paused room holds every other player's frame open until the pause ends (reports 4855, 4857, 4860: joiners who
    // left meanwhile were filed as stuck).
    // A picture that doesn't come back from the driver holds the game the same way, between frames too.
    // The present thread's too: the next picture or state waits for it.
    int64_t shownMs = 0;
    for (const auto& s : screencall::g_slots)
        if (const int64_t t = s.since.load(std::memory_order_acquire)) shownMs = std::max<int64_t>(shownMs, (screencall::nowNs() - t) / 1000000);
    if (g_netplay && g_netplayPausedBy) return shownMs;
    const int64_t since = g_runSince;
    return std::max<int64_t>(shownMs, since ? steadyMs() - since : 0);
}

// The core's pipeline compiles (joey64_rdp_compiling: running in the low 16 bits, finished above), -1 on an older core.
JNIEXPORT jint JNICALL JNI(vruMicAsks)(JNIEnv*, jobject) {
    return vruMicAsks();
}

JNIEXPORT jlong JNICALL JNI(coreCompiling)(JNIEnv*, jobject) {
    return g_rdpCompiling ? (jlong)g_rdpCompiling() : -1;
}

// The resolution the game is drawn at (across | down << 4), or 0 while one chosen in play isn't drawn yet: its shaders are being
// built, or a fast-forward is below it.
JNIEXPORT jint JNICALL JNI(resolutionSettled)(JNIEnv*, jobject) { return g_settledScale.settled(); }
// The one its first picture was drawn at, or 0: none yet, or it was changed before one.
JNIEXPORT jint JNICALL JNI(resolutionAtStart)(JNIEnv*, jobject) { return g_startScale.get(); }

// The core's Preparing graphics wait: done (bits 0-15), total (16-31), state (32-39: 0 none, 1 waiting, 2 compiling); -1 on an older core.
JNIEXPORT jlong JNICALL JNI(corePrepare)(JNIEnv*, jobject) {
    return g_rdpPrepare ? (jlong)g_rdpPrepare() : -1;
}

JNIEXPORT void JNICALL JNI(corePrepareSkip)(JNIEnv*, jobject) {
    if (g_rdpPrepareSkip) g_rdpPrepareSkip();
}

// Vulkan: failed swapchain creates in a row (0 once one is made, and on GLES).
JNIEXPORT jint JNICALL JNI(swapchainFails)(JNIEnv*, jobject) {
    return g_vulkan ? (jint)g_vk.swapchainFails() : 0;
}

JNIEXPORT jint JNICALL JNI(videoStats)(JNIEnv*, jobject) {
    return g_vulkan ? g_vk.videoStats() : 0;
}

// Interpolation as it runs in this play (VkContext::interpolationState).
JNIEXPORT jint JNICALL JNI(interpolationState)(JNIEnv*, jobject) {
    return g_vulkan ? (jint)g_vk.interpolationState() : 0;
}

// The probed GPU's maxComputeWorkGroupInvocations (0: not probed).
JNIEXPORT jint JNICALL JNI(computeGroupLimit)(JNIEnv*, jobject, jboolean custom) {
    return (jint)VkContext::computeGroupLimit(custom == JNI_TRUE);
}

// Paused: draws the last picture again with the display settings as they are now. Does nothing if running.
JNIEXPORT void JNICALL JNI(showAgain)(JNIEnv*, jobject) {
    if (!g_paused) return;
    { std::lock_guard<std::mutex> pl(g_pauseMutex); g_showAgain = true; }
    g_pauseCv.notify_all();
}

// Where a picture of imgW x imgH goes in a winW x winH window with the display settings as they are now (Display::fit,
// as both presents place the game): x, y, w, h, then what comes off it (left, top, right, bottom pixels: the game's
// border and Crop edges, as the presents cut them). [trim]: the game's border saved with the picture (null: none).
// For the state's picture held over a start (HeldPicture): placed without its border it showed the border and the
// game grew when it took over (Smash, 2026-11-17).
JNIEXPORT jintArray JNICALL JNI(pictureRect)(JNIEnv* env, jobject, jint winW, jint winH, jint imgW, jint imgH, jintArray trim, jboolean flat) {
    int x = 0, y = 0, w = winW, h = winH;
    int given[4] = {0, 0, 0, 0};
    if (trim && env->GetArrayLength(trim) >= 4) env->GetIntArrayRegion(trim, 0, 4, given);
    Display::Cut c;
    Display::heldFlat() = flat ? 1 : 0;
    if (winW > 0 && winH > 0 && imgW > 0 && imgH > 0) {
        bool crop = Display::cutOf(imgW, imgH, c, given, winW, winH);
        double shape = crop ? Display::cutShape(imgW, imgH, c, given) : 1.0;
        Display::fit(winW, winH, imgW - c.l - c.r, imgH - c.t - c.b, x, y, w, h, shape);
    }
    Display::heldFlat() = -1;
    jint r[8] = {x, y, w, h, c.l, c.t, c.r, c.b};
    jintArray out = env->NewIntArray(8);
    if (out) env->SetIntArrayRegion(out, 0, 8, r);
    return out;
}

// Frame advance: while paused, the game runs one more frame and stays paused. Does nothing if not paused.
JNIEXPORT void JNICALL JNI(stepFrame)(JNIEnv*, jobject) {
    if (!g_paused || g_netplay || Cheevos::hardcore()) return;
    { std::lock_guard<std::mutex> pl(g_pauseMutex); if (g_stepFrames < 4) ++g_stepFrames; }
    g_pauseCv.notify_all();
}

JNIEXPORT void JNICALL JNI(pause)(JNIEnv*, jobject, jboolean p) {
    companion::clear();
    { // one step for a paused picture that ends just now (redrawPaused)
        std::lock_guard<std::mutex> pl(g_pauseMutex);
        if (!p) { g_stepFrames = 0; g_packRedraw = false; g_lookRedraw = false; g_lookDrawn = LookNone; ++g_pausesOver; }
        g_paused = p;
    }
    if (g_netplay && g_npPausedNow.exchange(p) != (bool)p) g_npPauseCv.notify_all();
    g_audio.setPaused(p);
    g_pauseCv.notify_all();
}

JNIEXPORT void JNICALL JNI(setOption)(JNIEnv* env, jobject, jstring key, jstring value) {
    rg353pPending = false;
    const char* k = env->GetStringUTFChars(key, nullptr);
    const char* v = env->GetStringUTFChars(value, nullptr);
    g_optionOverrides[k] = v;
    g_optionsDirty = true;
    LOGI("option override: %s = %s", k, v);
    env->ReleaseStringUTFChars(key, k);
    env->ReleaseStringUTFChars(value, v);
}

JNIEXPORT void JNICALL JNI(addCheat)(JNIEnv* env, jobject, jstring code) {
    const char* c = env->GetStringUTFChars(code, nullptr);
    {
        std::lock_guard<std::mutex> lk(g_cheatsMutex);
        g_cheats.emplace_back(c);
    }
    env->ReleaseStringUTFChars(code, c);
}

// The codes Hardcore keeps (the widescreen code), set before loadGame; they are also in the plain list for Casual.
JNIEXPORT void JNICALL JNI(setHardcoreCodes)(JNIEnv* env, jobject, jobjectArray codes) {
    std::vector<std::string> next;
    jsize n = env->GetArrayLength(codes);
    for (jsize i = 0; i < n; ++i) {
        auto s = (jstring)env->GetObjectArrayElement(codes, i);
        const char* c = env->GetStringUTFChars(s, nullptr);
        next.emplace_back(c);
        env->ReleaseStringUTFChars(s, c);
        env->DeleteLocalRef(s);
    }
    std::lock_guard<std::mutex> lk(g_cheatsMutex);
    g_hcCheats = std::move(next);
}

// Core options for a running game (keys[i] = values[i]): taken between frames, a paused game's on resume.
JNIEXPORT void JNICALL JNI(setOptionsLive)(JNIEnv* env, jobject, jobjectArray keys, jobjectArray values) {
    rg353pPending = false;
    std::vector<std::pair<std::string, std::string>> next;
    jsize n = std::min(env->GetArrayLength(keys), env->GetArrayLength(values));
    for (jsize i = 0; i < n; ++i) {
        auto ks = (jstring)env->GetObjectArrayElement(keys, i);
        auto vs = (jstring)env->GetObjectArrayElement(values, i);
        const char* k = env->GetStringUTFChars(ks, nullptr);
        const char* v = env->GetStringUTFChars(vs, nullptr);
        next.emplace_back(k, v);
        env->ReleaseStringUTFChars(ks, k);
        env->ReleaseStringUTFChars(vs, v);
        env->DeleteLocalRef(ks);
        env->DeleteLocalRef(vs);
    }
    {
        std::lock_guard<std::mutex> lk(g_liveOptionsMutex);
        for (auto& kv : next) g_liveOptions.push_back(std::move(kv));
        companion::clear();
        g_settledScale.ask();
    }
    g_liveOptionsChanged = true;
}

static void packAsked(uint32_t number) {
    companion::clear();
    g_packAsked = number;
    {
        std::lock_guard<std::mutex> pl(g_pauseMutex);
        if (!g_paused) return;
        g_packRedraw = true;
    }
    g_pauseCv.notify_all();
}
// The running game's texture pack: [dir] as N64_RDP_TEXPACK, its warm-up list
// and the most memory it may take in MB. Taken in between frames; a paused game's picture is drawn again. False: not here.
JNIEXPORT jboolean JNICALL JNI(setTexPack)(JNIEnv* env, jobject, jstring dir, jstring warm, jint mb) {
    if (!g_packSet || !g_thread.joinable()) return JNI_FALSE;
    const char* d = env->GetStringUTFChars(dir, nullptr);
    const char* w = env->GetStringUTFChars(warm, nullptr);
    const uint32_t n = g_packSet(d, w, (unsigned)mb);
    env->ReleaseStringUTFChars(dir, d);
    env->ReleaseStringUTFChars(warm, w);
    packAsked(n);
    return JNI_TRUE;
}
// The running game's texture pack on or off; off, it stays in memory.
JNIEXPORT jboolean JNICALL JNI(showTexPack)(JNIEnv*, jobject, jboolean on) {
    if (!g_packShow || !g_thread.joinable()) return JNI_FALSE;
    packAsked(g_packShow(on ? 1 : 0));
    return JNI_TRUE;
}
// Paused, with video settings changed (setOptionsLive before it): the picture is drawn again with them. False: not paused.
JNIEXPORT jboolean JNICALL JNI(redrawPaused)(JNIEnv*, jobject) {
    if (!g_thread.joinable()) return JNI_FALSE;
    {
        std::lock_guard<std::mutex> pl(g_pauseMutex);
        if (!g_paused) return JNI_FALSE;
        g_lookRedraw = true; g_lookDrawn = LookWaits;
    }
    g_pauseCv.notify_all();
    return JNI_TRUE;
}
// How that went: LookRedraw.
JNIEXPORT jint JNICALL JNI(redrawState)(JNIEnv*, jobject) { return g_lookDrawn; }
// How it stands: 0 none loaded, 1 its index is being read, 2 in, 3 couldn't be read; the last change is taken in (1) or not
// yet (0); of the textures drawn now, how many come from the pack, and how many there are. Null on an older core.
JNIEXPORT jintArray JNICALL JNI(texPackState)(JNIEnv* env, jobject) {
    if (!g_packState || !g_thread.joinable()) return nullptr;
    uint32_t s[5] = {};
    g_packState(s);
    const jint v[4] = {(jint)s[0], s[1] == g_packAsked.load() || g_packAsked == 0, (jint)s[2], (jint)s[3]};
    jintArray out = env->NewIntArray(4);
    if (out) env->SetIntArrayRegion(out, 0, 4, v);
    return out;
}

// Automatic widescreen's changes to the game's memory (address, the game's own word, the wide one), before loadGame.
JNIEXPORT void JNICALL JNI(setWideCamera)(JNIEnv* env, jobject, jintArray pokes) {
    const jsize n = env->GetArrayLength(pokes);
    std::vector<jint> v((size_t)n);
    if (n) env->GetIntArrayRegion(pokes, 0, n, v.data());
    std::vector<WideWord> words;
    for (jsize i = 0; i + 2 < n; i += 3) words.push_back({(uint32_t)v[i], (uint32_t)v[i + 1], (uint32_t)v[i + 2]});
    g_wideCamera.set(std::move(words));
    g_wideWait = {};
    g_wideAside = {};
}

// Replaces every cheat; a running game takes them between frames (a paused one when it resumes).
JNIEXPORT void JNICALL JNI(setCheats)(JNIEnv* env, jobject, jobjectArray codes) {
    if (g_netplay && g_thread.joinable()) { LOGI("netplay: cheat change refused"); return; }
    if (Cheevos::hardcore()) { LOGI("cheats: change refused, Hardcore is on"); return; }
    std::vector<std::string> next;
    jsize n = env->GetArrayLength(codes);
    for (jsize i = 0; i < n; ++i) {
        auto s = (jstring)env->GetObjectArrayElement(codes, i);
        const char* c = env->GetStringUTFChars(s, nullptr);
        next.emplace_back(c);
        env->ReleaseStringUTFChars(s, c);
        env->DeleteLocalRef(s);
    }
    {
        std::lock_guard<std::mutex> lk(g_cheatsMutex);
        g_cheats.swap(next);
    }
    g_cheatsChanged = true;
}

// The GameShark button down or up; the game takes it between frames.
JNIEXPORT void JNICALL JNI(setGameShark)(JNIEnv*, jobject, jboolean down) {
    if (g_netplay || (down && Cheevos::hardcore())) return;
    if (g_gsButton.exchange(down) == (bool)down) return;
    LOGI("GameShark button %s", down ? "down" : "up");
    g_cheatsChanged = true;
}

JNIEXPORT void JNICALL JNI(dumpRam)(JNIEnv* env, jobject, jstring path) {
    const char* p = env->GetStringUTFChars(path, nullptr);
    { std::lock_guard<std::mutex> lk(g_dumpMutex); g_dumpPath = p; }
    env->ReleaseStringUTFChars(path, p);
}

JNIEXPORT void JNICALL JNI(setFastForward)(JNIEnv*, jobject, jboolean on) {
    g_fastForward = on && !g_netplay;
}

JNIEXPORT void JNICALL JNI(setFastForwardSpeed)(JNIEnv*, jobject, jint percent) {
    g_ffSpeedPct = percent <= 0 ? 0 : std::clamp((int)percent, 100, 400); // 0: no limit
}

JNIEXPORT void JNICALL JNI(setSlowMotion)(JNIEnv*, jobject, jint percent) {
    g_slowPct = percent <= 0 || g_netplay ? 0 : std::clamp((int)percent, 10, 99);
}

JNIEXPORT void JNICALL JNI(setRewind)(JNIEnv*, jobject, jboolean on, jint every, jint maxMoments) {
    g_rewindOnCfg = on && !g_netplay; g_rewindEveryCfg = std::max(1, (int)every); g_rewindMaxCfg = std::max(1, (int)maxMoments);
    g_rewindCfgChanged = true;
}

JNIEXPORT void JNICALL JNI(setRewinding)(JNIEnv*, jobject, jboolean held) {
    companion::clear();
    g_rewindHeld = held && !g_netplay;
}

// [moments that can still be gone back to, most kept, frames gone back since the press, 1 at the oldest].
JNIEXPORT jintArray JNICALL JNI(rewindInfo)(JNIEnv* env, jobject) {
    jint v[4] = {g_rewind.moments(), g_rewind.maxMoments(), g_rewindBackFrames.load(), g_rewindAtOldest ? 1 : 0};
    jintArray a = env->NewIntArray(4);
    env->SetIntArrayRegion(a, 0, 4, v);
    return a;
}

// Settings › Audio. Volume, mute, mono and fast-forward sound apply at once; latency when the stream
// next opens (call before loadGame).
JNIEXPORT void JNICALL JNI(audioDevicesChanged)(JNIEnv*, jobject) { g_audio.devicesChanged(); }
JNIEXPORT void JNICALL JNI(setSpeakers)(JNIEnv*, jobject, jint a, jint b) { g_audio.setSpeakers((int)a, (int)b); }
JNIEXPORT void JNICALL JNI(setOutputs)(JNIEnv* env, jobject, jintArray ids, jintArray kinds) {
    const jsize n = std::min(env->GetArrayLength(ids), env->GetArrayLength(kinds));
    std::vector<jint> i((size_t)n), k((size_t)n);
    env->GetIntArrayRegion(ids, 0, n, i.data()); env->GetIntArrayRegion(kinds, 0, n, k.data());
    g_audio.setOutputs(i.data(), k.data(), (int)n);
}

JNIEXPORT void JNICALL JNI(setAudio)(JNIEnv*, jobject, jint volume, jboolean mute, jboolean mono, jint ffSound, jboolean keepPitch, jint latency) {
    g_audio.setMix((int)volume, mute, mono);
    g_audio.setLatencyMode(std::clamp((int)latency, 0, 2));
    g_ffSound = std::clamp((int)ffSound, 0, 2);
    g_keepPitch = keepPitch;
    g_audio.setKeepPitch(keepPitch);
}

// HostEvents (host_events.h): the count of one kind so far, and a wait until it reaches [until] (timeoutMs at most).
JNIEXPORT jlong JNICALL JNI(hostEvent)(JNIEnv*, jobject, jint kind) {
    return (jlong)HostEvents::seq((HostEvents::Kind)kind);
}
JNIEXPORT jlong JNICALL JNI(waitHostEvent)(JNIEnv*, jobject, jint kind, jlong until, jint timeoutMs) {
    return (jlong)HostEvents::wait((HostEvents::Kind)kind, (uint64_t)until, (int)timeoutMs);
}

JNIEXPORT jint JNICALL JNI(rumble)(JNIEnv*, jobject) {
    return (jint)rumbleMask();
}

JNIEXPORT jint JNICALL JNI(waitRumble)(JNIEnv*, jobject, jint wasMask, jint timeoutMs) {
    std::unique_lock<std::mutex> lock(g_rumbleMutex);
    using namespace std::chrono;
    const auto us = [] { return duration_cast<microseconds>(steady_clock::now().time_since_epoch()).count(); };
    const int64_t end = us() + timeoutMs * 1000LL;
    for (;;) {
        const int64_t t = us();
        if (g_rumbleHold.news(t)) g_rumbleHold.tell(t);
        if (g_rumbleHold.told() != (int)wasMask) return (jint)g_rumbleHold.told();
        const int64_t held = g_rumbleHold.next();
        const int64_t until = held && held < end ? held : end;
        if (t >= end) return (jint)wasMask;
        if (until > t) g_rumbleChanged.wait_for(lock, microseconds(until - t));
    }
}

// 0 running, 1 the core shut down, 2 it shut down after it could not load the 64DD IPL; netplay 3 the connection was
// lost, 4-6 the join failed, 8 the host closed the room (player 1 left up to 30 s before the connection went).
JNIEXPORT jint JNICALL JNI(coreShutDown)(JNIEnv*, jobject) {
    if (!g_coreShutDown) return 0;
    if (g_gpuLost) return 7;
    if (g_ddIplMissing) return g_ddIplDev ? 9 : 2;
    if (g_netplayJoinFailed) return g_netplayJoinFailed.load();
    if (g_netplayLost) {
        const int64_t left = g_netplayHostLeftMs.load();
        return left && steadyMs() - left < 30000 ? 8 : 3;
    }
    return 1;
}

JNIEXPORT jboolean JNICALL JNI(saveHeld)(JNIEnv*, jobject) { return g_saveHeld.load(); }
JNIEXPORT jlong JNICALL JNI(saveRamFailed)(JNIEnv*, jobject) { return (jlong)g_saveFailedBytes.load(); }

// [in a room (1/0), hosting it (1/0), players joined (bit per player; the host only), status (bit 0 de-synced,
// bits 1-4 player 1-4 left; the host's is the room's own), the paused player 1-4 (0 = none),
// the player this game waits for 1-4 (0 = none; set after 1 s of waiting)].
// The host's room on the router: [0] = Upnp::State (0 off, 1 looking, 2 open, 3 no UPnP router, 4 refused,
// 5 opened but behind another NAT), then "ip:port" others outside use (empty until 2 or 5).
JNIEXPORT jstring JNICALL JNI(netplayOutside)(JNIEnv* env, jobject) {
    std::string s = std::to_string((int)Upnp::state()) + " " + Upnp::outside();
    return toJava(env, s); // the router's answer: not trusted to be UTF-8
}

// Play together's room screen (before the game): the room's port on the router, kept for the game's room server.
JNIEXPORT void JNICALL JNI(netplayUpnpOpen)(JNIEnv*, jobject, jint port) {
    const char* u = getenv("N64_NETPLAY_UPNP");
    if (!u || strcmp(u, "0") != 0) Upnp::open((int)port);
}
JNIEXPORT void JNICALL JNI(netplayUpnpClose)(JNIEnv*, jobject) { Upnp::close(); }

JNIEXPORT jintArray JNICALL JNI(netplayInfo)(JNIEnv* env, jobject) {
    bool host = NetplayServer::running();
    int pausedBy = host ? (NetplayServer::status() >> 5) & 7 : g_netplayPausedBy.load();
    jint v[8] = {g_netplay ? 1 : 0, host ? 1 : 0, host ? NetplayServer::registeredMask() : 0,
                 (jint)((host ? (NetplayServer::status() | g_netplayStatus) : g_netplayStatus.load()) & 0x1F),
                 pausedBy, g_netplayWaitingFor.load(), g_npPlayer.load(),
                 host ? NetplayServer::inputDelay() : g_npDelay.load()};
    jintArray out = env->NewIntArray(8);
    if (out) env->SetIntArrayRegion(out, 0, 8, v);
    return out;
}

// The room's players, "1|AYN Thor|18;2|Odin 3|24": player number, name (N64_NETPLAY_NAME or the device model),
// that player's own ping to the room in ms (smoothed; the host's is its own loopback, ~0). Updated once a second;
// empty until the room's first list arrives. A player who left is not listed.
JNIEXPORT jstring JNICALL JNI(netplayPlayers)(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> rl(g_npRosterMutex);
    return toJava(env, g_npRoster);
}

// Auto's speed check: [0] the work of every frame not fast-forwarded, ms, [1] how many frames, in this process.
JNIEXPORT void JNICALL JNI(workTotals)(JNIEnv* env, jobject, jdoubleArray out) {
    double v[] = {g_workSum.load(), (double)g_workFrames.load()};
    if (env->GetArrayLength(out) >= 2) env->SetDoubleArrayRegion(out, 0, 2, v);
}
JNIEXPORT jint JNICALL JNI(framesRun)(JNIEnv*, jobject) {
    return (jint)g_framesRun.load();
}
JNIEXPORT jint JNICALL JNI(framesDrawn)(JNIEnv*, jobject) {
    return (jint)g_framesDrawn.load();
}
// Send reports: the run's numbers so far into out (see NativeBridge.sessionStats for the order); returns how many.
JNIEXPORT jint JNICALL JNI(sessionStats)(JNIEnv* env, jobject, jdoubleArray out) {
    uint32_t hist[kSessBuckets]; uint64_t total = 0;
    for (int i = 0; i < kSessBuckets; ++i) { hist[i] = g_sessFrameHist[i].load(std::memory_order_relaxed); total += hist[i]; }
    auto pct = [&](double q) -> double {
        if (!total) return -1;
        uint64_t want = (uint64_t)std::ceil(total * q), seen = 0;
        for (int i = 0; i < kSessBuckets; ++i) { seen += hist[i]; if (seen >= want) return i + 1; }
        return kSessBuckets;
    };
    int lw = g_sessLatWindows.load();
    unsigned hangs = 0; double hangMaxMs = 0;
    hitch::sessionHangs(hangs, hangMaxMs);
    soundstats::Session snd;
    { std::lock_guard<std::mutex> lk(g_sessSoundMutex); snd = g_sessSound; }
    double v[] = {
        (double)g_sessUnderruns.load(), lw ? g_sessLatSum.load() / lw : -1, lw ? g_sessLatMax.load() : -1,
        (double)g_sessThermalMax.load(), (double)g_sessHeadroomMax.load(), (double)g_sessGovernorDrops.load(),
        g_rdpSync ? 1.0 : 0.0, (double)g_sessInterpreter.load(),
        g_firstFrameMs.load(), (double)total, pct(0.95), pct(0.99), (double)g_sessSlowFrames.load(), g_sessionGpuUs.load() / 1000.0,
        (double)g_audio.totalHeardUnderruns(), g_intervalHitchUs.exchange(0, std::memory_order_relaxed) / 1000.0,
        (double)hangs, hangMaxMs,
        snd.start, snd.high, snd.low, snd.end, (double)snd.raised[0], (double)snd.raised[1], (double)snd.raised[2],
        snd.device(), snd.deviceMax, (double)snd.path.mode, snd.path.burstMs, (double)snd.path.exclusive, (double)snd.path.out,
        (double)snd.changes,
    };
    jsize n = std::min((jsize)(sizeof v / sizeof v[0]), env->GetArrayLength(out));
    env->SetDoubleArrayRegion(out, 0, n, v);
    return n;
}
// The freeze check's counts since the last call into out (see NativeBridge.freezeProbe for the order); returns how many.
JNIEXPORT jint JNICALL JNI(freezeProbe)(JNIEnv* env, jobject, jlongArray out) {
    std::vector<jlong> v = {
        (jlong)freeze::frames.exchange(0), (jlong)freeze::skipped.exchange(0), (jlong)freeze::pictures.exchange(0),
        (jlong)freeze::readFrames.exchange(0), (jlong)freeze::presses.exchange(0), (jlong)freeze::disturbed.exchange(0),
    };
    uint32_t lines[freeze::kLines], counts[freeze::kLines]; int n; uint32_t other, samples;
    {
        std::lock_guard<std::mutex> lk(freeze::mu);
        n = freeze::pcN; other = freeze::pcOther; samples = freeze::pcSamples;
        std::copy(freeze::pcLine, freeze::pcLine + n, lines); std::copy(freeze::pcCount, freeze::pcCount + n, counts);
        freeze::pcN = 0; freeze::pcOther = 0; freeze::pcSamples = 0;
    }
    v.push_back((jlong)samples);
    v.push_back((jlong)freeze::viIgnored.exchange(0));
    v.push_back((jlong)freeze::audioFrames.exchange(0));
    v.push_back((jlong)other);
    v.push_back((jlong)n);
    for (int i = 0; i < n; ++i) { v.push_back((jlong)lines[i]); v.push_back((jlong)counts[i]); }
    jsize k = std::min((jsize)v.size(), env->GetArrayLength(out));
    env->SetLongArrayRegion(out, 0, k, v.data());
    return k;
}
JNIEXPORT jdouble JNICALL JNI(contentFps)(JNIEnv*, jobject) {
    return g_av.timing.fps;
}
// The newest frame times (ms), oldest first, into out; returns how many were written.
JNIEXPORT jint JNICALL JNI(frameTimes)(JNIEnv* env, jobject, jfloatArray out) {
    uint32_t n = g_frameRingCount.load(std::memory_order_acquire);
    uint32_t want = std::min<uint32_t>({n, kFrameRing, (uint32_t)env->GetArrayLength(out)});
    float tmp[kFrameRing];
    for (uint32_t i = 0; i < want; ++i) tmp[i] = g_frameRing[(n - want + i) % kFrameRing];
    env->SetFloatArrayRegion(out, 0, (jsize)want, tmp);
    return (jint)want;
}

// The session log file (LogFiles.kt), and lines from the Kotlin side so both halves land in one file in order
JNIEXPORT void JNICALL JNI(openLog)(JNIEnv* env, jobject, jstring path) {
    if (!path) { joeyLogOpen(nullptr); return; }
    const char* p = env->GetStringUTFChars(path, nullptr);
    joeyLogOpen(p);
    env->ReleaseStringUTFChars(path, p);
}

JNIEXPORT void JNICALL JNI(flushLog)(JNIEnv*, jobject) { joeyLogFlush(1000); }

JNIEXPORT void JNICALL JNI(log)(JNIEnv* env, jobject, jint prio, jstring tag, jstring msg) {
    const char* t = env->GetStringUTFChars(tag, nullptr);
    const char* m = env->GetStringUTFChars(msg, nullptr);
    joeyLog(prio, t, "%s", m);
    env->ReleaseStringUTFChars(msg, m);
    env->ReleaseStringUTFChars(tag, t);
}

// After a stop() that returned false: 0 the core has closed since, 1 it's closing (a shader compile holds it), 2 it's stuck.
JNIEXPORT jint JNICALL JNI(stopLeft)(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lk(g_threadEndMutex);
    g_lateStop.note(steadyMs(), coreCompiles());
    const LateStop::Left left = g_lateStop.left(steadyMs(), g_threadEnded);
    if (left == LateStop::Ended) g_coreStuck = false;
    return left;
}

// False when the emulation thread didn't end within STOP_WAIT_MS: a shader compile holds it (stopLeft says when it's over),
// or the core is stuck in a frame. Stuck, it's left running, turned down to the lowest priority, and no game starts in this
// process again (the next one restarts it, switchGame).
JNIEXPORT jboolean JNICALL JNI(stop)(JNIEnv*, jobject) {
    if (!g_running) return g_coreStuck ? JNI_FALSE : JNI_TRUE;
    companion::clear();
    g_running = false;
    g_pauseCv.notify_all();
    // A host's core can be waiting in its own room (for players to register, up to 30 s, or for their input):
    // closing the room first ends that wait, so leaving takes no longer than with nobody in the room (2026-11-10:
    // a room nobody joined took 20 s to quit). Called again after the run loop, which then does nothing.
    // A joiner's core can be waiting the same way on someone else's room: the core's joey64_netplay_abort shuts
    // its connection, which ends the wait (cores without it wait as before).
    if (g_netplay && core.handle)
        if (auto abortNp = reinterpret_cast<void (*)()>(dlsym(core.handle, "joey64_netplay_abort"))) abortNp();
    if (g_netplay && NetplayServer::running()) NetplayServer::stop();
    if (g_thread.joinable()) {
        // The loop checks g_running between frames; a frame takes ms, so seconds means the core never came back.
        // A core in its Preparing graphics wait (the first frame after a shader-changing update, up to minutes on a
        // little-core-only CPU) is told to skip it, so a quit during the wait ends that frame instead of reading as
        // stuck. Told again every slice: a wait that begins after the first call clears the skip when it starts.
        constexpr int STOP_WAIT_MS = 3000, STOP_SLICE_MS = 100;
        bool ended = false;
        { std::lock_guard<std::mutex> lk(g_threadEndMutex); g_lateStop.begin(steadyMs(), coreCompiles()); }
        for (int waited = 0; !ended && waited < STOP_WAIT_MS; waited += STOP_SLICE_MS) {
            if (g_rdpPrepareSkip) g_rdpPrepareSkip();
            std::unique_lock<std::mutex> lk(g_threadEndMutex);
            ended = g_threadEndCv.wait_for(lk, std::chrono::milliseconds(STOP_SLICE_MS), [] { return g_threadEnded; });
            g_lateStop.note(steadyMs(), coreCompiles());
        }
        if (ended) g_thread.join();
        else if (g_lateStop.left(steadyMs(), false) == LateStop::Closing) {
            LOGI("stop: a shader compile holds the core after %d ms: it closes once the driver is done", STOP_WAIT_MS);
            g_coreStuck = true; // until stopLeft() sees it end
            g_thread.detach();
        } else {
            const int64_t since = g_runSince;
            LOGE("stop: the core has been in one frame for %lld ms and didn't stop in %d ms: left behind, this process "
                 "runs no game again", since ? (long long)(steadyMs() - since) : -1LL, STOP_WAIT_MS);
            g_coreStuck = true;
            if (pid_t tid = g_emuTid) { setpriority(PRIO_PROCESS, tid, 19); }
            g_thread.detach();
        }
    }
    // So a waiting request can't miss the wake-up. Not for a thread left behind: it may hold this lock for good (a picture
    // asked for while the driver hangs), and this is the main thread.
    if (!g_coreStuck) std::lock_guard<std::mutex> lk(g_stateMutex);
    g_stateCv.notify_all();
    return g_coreStuck ? JNI_FALSE : JNI_TRUE;
}

// The achievements' progress taken with this thread's last saveState (stateProgress hands it over).
thread_local std::vector<uint8_t> t_stateProgress;
// The VRU game's word list taken with this thread's last saveState (stateVru hands it over).
thread_local std::vector<uint8_t> t_stateVru;
// Automatic widescreen: the picture's shape at this thread's last saveState (stateWide hands it over).
thread_local std::vector<uint8_t> t_stateWide;
// What the game had where cheats changed its memory, at this thread's last saveState (stateCheats hands it over).
thread_local std::vector<uint8_t> t_stateCheats;

// The core's state between frames (paused or not), or null if it couldn't be taken in [timeoutMs].
JNIEXPORT jbyteArray JNICALL JNI(saveState)(JNIEnv* env, jobject, jint timeoutMs) {
    StateRequest req;
    req.save = true;
    t_stateProgress.clear();
    t_stateVru.clear();
    t_stateWide.clear();
    t_stateCheats.clear();
    if (!runStateRequest(req, timeoutMs) || !req.ok) return nullptr;
    t_stateProgress.swap(req.achv);
    t_stateVru.swap(req.vru);
    t_stateWide.swap(req.wide);
    t_stateCheats.swap(req.cheats);
    jbyteArray out = env->NewByteArray((jsize)req.data.size());
    if (out) env->SetByteArrayRegion(out, 0, (jsize)req.data.size(), reinterpret_cast<const jbyte*>(req.data.data()));
    return out;
}

// The last frame the core drew, between frames (paused or not): 8 bytes of width and height (little-endian
// u32 each), then top-down RGBA8 rows. Null if there's none or it took over [timeoutMs].
JNIEXPORT jbyteArray JNICALL JNI(captureFrame)(JNIEnv* env, jobject, jint timeoutMs) {
    StateRequest req;
    req.capture = true;
    if (!runStateRequest(req, timeoutMs) || !req.ok || req.data.size() != (size_t)req.w * req.h * 4) return nullptr;
    jbyteArray out = env->NewByteArray((jsize)(req.data.size() + 8));
    if (!out) return nullptr;
    uint8_t head[8];
    for (int i = 0; i < 4; ++i) { head[i] = (uint8_t)(req.w >> (8 * i)); head[4 + i] = (uint8_t)(req.h >> (8 * i)); }
    env->SetByteArrayRegion(out, 0, 8, reinterpret_cast<const jbyte*>(head));
    env->SetByteArrayRegion(out, 8, (jsize)req.data.size(), reinterpret_cast<const jbyte*>(req.data.data()));
    return out;
}

// The pause menu's Reset (the console's reset button), between frames; also while paused. False if
// it wasn't served in [timeoutMs].
JNIEXPORT jboolean JNICALL JNI(resetGame)(JNIEnv*, jobject, jint timeoutMs) {
    if (g_netplay) return JNI_FALSE;
    StateRequest req;
    req.reset = true;
    return runStateRequest(req, timeoutMs) && req.ok ? JNI_TRUE : JNI_FALSE;
}

// Puts [data] (the core's state, unwrapped) back between frames. Waits for the core to be ready, so
// it can be called right after start(); false if it failed or wasn't served in [timeoutMs].
JNIEXPORT jbyteArray JNICALL JNI(stateProgress)(JNIEnv* env, jobject) {
    if (t_stateProgress.empty()) return nullptr;
    jbyteArray out = env->NewByteArray((jsize)t_stateProgress.size());
    if (out) env->SetByteArrayRegion(out, 0, (jsize)t_stateProgress.size(), reinterpret_cast<const jbyte*>(t_stateProgress.data()));
    t_stateProgress.clear();
    return out;
}

JNIEXPORT jbyteArray JNICALL JNI(stateVru)(JNIEnv* env, jobject) {
    if (t_stateVru.empty()) return nullptr;
    jbyteArray out = env->NewByteArray((jsize)t_stateVru.size());
    if (out) env->SetByteArrayRegion(out, 0, (jsize)t_stateVru.size(), reinterpret_cast<const jbyte*>(t_stateVru.data()));
    t_stateVru.clear();
    return out;
}

JNIEXPORT jbyteArray JNICALL JNI(stateWide)(JNIEnv* env, jobject) {
    if (t_stateWide.empty()) return nullptr;
    jbyteArray out = env->NewByteArray((jsize)t_stateWide.size());
    if (out) env->SetByteArrayRegion(out, 0, (jsize)t_stateWide.size(), reinterpret_cast<const jbyte*>(t_stateWide.data()));
    t_stateWide.clear();
    return out;
}

JNIEXPORT jbyteArray JNICALL JNI(stateCheats)(JNIEnv* env, jobject) {
    if (t_stateCheats.empty()) return nullptr;
    jbyteArray out = env->NewByteArray((jsize)t_stateCheats.size());
    if (out) env->SetByteArrayRegion(out, 0, (jsize)t_stateCheats.size(), reinterpret_cast<const jbyte*>(t_stateCheats.data()));
    t_stateCheats.clear();
    return out;
}

// A disk's 4 characters as text: a disk that isn't a finished game's can have any bytes there.
static const char* printableId(char* id) {
    for (int i = 0; i < 4; ++i) if (id[i] < 0x20 || id[i] > 0x7e) id[i] = '?';
    return id;
}

JNIEXPORT jboolean JNICALL JNI(loadState)(JNIEnv* env, jobject, jbyteArray data, jbyteArray achv, jbyteArray vru, jbyteArray wide, jbyteArray cheats, jstring disk, jstring diskWas, jboolean start, jint timeoutMs) {
    g_loadUnseen = false;
    if (g_netplay) { LOGI("netplay: state load refused"); return JNI_FALSE; }
    StateRequest req;
    req.save = false;
    req.start = start;
    jsize n = env->GetArrayLength(data);
    sizeState(req.data, (size_t)n);
    env->GetByteArrayRegion(data, 0, n, reinterpret_cast<jbyte*>(req.data.data()));
    if (achv) {
        jsize a = env->GetArrayLength(achv);
        req.achv.resize((size_t)a);
        env->GetByteArrayRegion(achv, 0, a, reinterpret_cast<jbyte*>(req.achv.data()));
    }
    if (vru) {
        jsize a = env->GetArrayLength(vru);
        req.vru.resize((size_t)a);
        env->GetByteArrayRegion(vru, 0, a, reinterpret_cast<jbyte*>(req.vru.data()));
    }
    if (wide && env->GetArrayLength(wide) == 1) {
        req.wide.resize(1);
        env->GetByteArrayRegion(wide, 0, 1, reinterpret_cast<jbyte*>(req.wide.data()));
    }
    if (cheats) {
        jsize a = env->GetArrayLength(cheats);
        req.cheats.resize((size_t)a);
        env->GetByteArrayRegion(cheats, 0, a, reinterpret_cast<jbyte*>(req.cheats.data()));
    }
    if (disk) {
        auto text = [&](jstring s) { std::string out; if (s) { const char* c = env->GetStringUTFChars(s, nullptr); out = c; env->ReleaseStringUTFChars(s, c); } return out; };
        req.putDisk = true;
        req.disk = text(disk);
        req.diskWas = text(diskWas);
    }
    const bool served = runStateRequest(req, timeoutMs);
    g_loadUnseen = !req.seen;
    return served && req.ok ? JNI_TRUE : JNI_FALSE;
}

// The 64DD's drive: [path] in ("": the disk out), [now]: what's in it. False: no 64DD game, or a change is under way.
JNIEXPORT jboolean JNICALL JNI(changeDisk)(JNIEnv* env, jobject, jstring now, jstring path) {
    if (!g_running || !g_ddChange || !g_ddStatus) return JNI_FALSE;
    const char* n = env->GetStringUTFChars(now, nullptr);
    const char* p = env->GetStringUTFChars(path, nullptr);
    const bool ok = g_ddChange(n, p) != 0;
    if (ok) g_ddChanging = true;
    env->ReleaseStringUTFChars(path, p);
    env->ReleaseStringUTFChars(now, n);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL JNI(diskStatus)(JNIEnv*, jobject) { return g_running && g_ddStatus ? g_ddStatus() : 0; }

JNIEXPORT jstring JNICALL JNI(diskId)(JNIEnv* env, jobject) {
    char id[5];
    return g_running && g_ddDiskId && g_ddDiskId(id) ? env->NewStringUTF(printableId(id)) : nullptr;
}

JNIEXPORT jstring JNICALL JNI(stateDiskId)(JNIEnv* env, jobject, jbyteArray data) {
    if (!g_ddStateId) return nullptr;
    char id[5];
    const jsize n = env->GetArrayLength(data);
    void* p = env->GetPrimitiveArrayCritical(data, nullptr);
    const bool known = p && g_ddStateId(p, (size_t)n, id) != 0;
    if (p) env->ReleasePrimitiveArrayCritical(data, p, JNI_ABORT);
    return known ? env->NewStringUTF(printableId(id)) : nullptr;
}

JNIEXPORT jboolean JNICALL JNI(loadUnseen)(JNIEnv*, jobject) { return g_loadUnseen ? JNI_TRUE : JNI_FALSE; }

static int64_t tapClockMs() {
    timespec ts; clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000LL + ts.tv_nsec / 1000000;
}

JNIEXPORT void JNICALL JNI(setButtons)(JNIEnv*, jobject, jint port, jint mask) {
    if (port < 0 || port >= kPorts) return;
    const int was = g_buttons[port].exchange(mask), down = mask & ~was;
    g_tapEdges[port].change(was, mask, tapClockMs());
    if (down) freeze::presses.fetch_add(1, std::memory_order_relaxed);
}

// The train levers encode levels. Stretching a changed bit would combine two detents.
// Keep ordinary short-tap handling only for A/B/X/Start/Select.
JNIEXPORT void JNICALL JNI(setTrainButtons)(JNIEnv*, jobject, jint mask) {
    constexpr int momentary = 0x200f;
    const int was = g_buttons[2].exchange(mask);
    g_tapEdges[2].change(was & momentary, mask & momentary, tapClockMs());
}

// Plays a macro on [port] from its next poll: each step's RetroPad bits and stick for its frames.
// [repeat]: again and again until stopMacro.
JNIEXPORT void JNICALL JNI(playMacro)(JNIEnv* env, jobject, jint port, jintArray masks, jintArray sx, jintArray sy,
                                      jintArray frames, jboolean repeat) {
    if (port < 0 || port >= kPorts) return;
    if (Cheevos::hardcore()) { LOGI("macro refused, Hardcore is on"); return; } // 2026-11-16: no macros in Hardcore
    jsize n = env->GetArrayLength(masks);
    if (n <= 0 || env->GetArrayLength(sx) != n || env->GetArrayLength(sy) != n || env->GetArrayLength(frames) != n) return;
    std::vector<jint> m(n), x(n), y(n), f(n);
    env->GetIntArrayRegion(masks, 0, n, m.data());
    env->GetIntArrayRegion(sx, 0, n, x.data());
    env->GetIntArrayRegion(sy, 0, n, y.data());
    env->GetIntArrayRegion(frames, 0, n, f.data());
    std::vector<MacroStepN> steps((size_t)n);
    for (jsize i = 0; i < n; ++i) steps[i] = {m[i] & 0xffff, x[i], y[i], std::max(1, std::min(60, (int)f[i]))};
    std::lock_guard<std::mutex> lk(g_macroMutex);
    MacroPlay& p = g_macro[port];
    p.steps = std::move(steps);
    p.repeat = repeat; p.stopping = false; p.active = true; p.idx = 0; p.left = p.steps[0].frames;
    g_macroAny = true;
}

// Stops [port]'s macro: [now] at once (the pause menu, a state loaded), else a repeating one after its pass.
JNIEXPORT void JNICALL JNI(stopMacro)(JNIEnv*, jobject, jint port, jboolean now) {
    if (port < 0 || port >= kPorts) return;
    std::lock_guard<std::mutex> lk(g_macroMutex);
    if (now) g_macro[port].active = false; else g_macro[port].stopping = true;
}

JNIEXPORT void JNICALL JNI(setTurbo)(JNIEnv*, jobject, jint port, jint mask, jint perSecond) {
    if (port < 0 || port >= kPorts) return;
    g_turboSpeed[port] = std::max(1, std::min(30, (int)perSecond));
    g_turboMask[port] = mask & 0xffff;
}

JNIEXPORT void JNICALL JNI(setTurboOn)(JNIEnv*, jobject, jboolean on) { g_turboOn = on; }
// A press taken back (LidTouch): a poll that hasn't seen it never will, and one that has holds it no longer.
JNIEXPORT void JNICALL JNI(forgetTaps)(JNIEnv*, jobject, jint port, jint mask) {
    if (port < 0 || port >= kPorts) return;
    g_tapEdges[port].taps.fetch_and(~mask);
    g_tapForget[port] |= mask;
}
JNIEXPORT void JNICALL JNI(setDevEnv)(JNIEnv* env, jobject, jstring kvs) {
    const char* s = env->GetStringUTFChars(kvs, nullptr);
    if (s) { devenv::queue(s); env->ReleaseStringUTFChars(kvs, s); }
}

JNIEXPORT void JNICALL JNI(setAnalog)(JNIEnv*, jobject, jint port, jint i, jint x, jint y) {
    if (port < 0 || port >= kPorts || i < 0 || i > 1) return;
    g_analog[port][i][0] = x; g_analog[port][i][1] = y;
}

// Which ports have a controller (bit per port); takes effect at the next loadGame.
JNIEXPORT void JNICALL JNI(setPortsPresent)(JNIEnv*, jobject, jint mask) {
    g_portsPresent = (mask & ((1 << kPorts) - 1)) | 1; // player 1 is always plugged in
    g_portsChanged = true; // applied between frames if a game is running; loadGame applies it anyway
}

} // extern "C"
