// Voice Recognition Unit (Hey You, Pikachu!; Densha de Go! 64 can use it too). The core puts the VRU in controller
// port 4 for those games and hands its calls to us through joey64_vru_set_callbacks:
//  - the game sends the words it listens for (ClearVRUWords, then SendVRUWord once per word): we look each up in
//    kVruWords (sound codes -> English) and keep the list, in the game's order; a Japanese game's words come as
//    kana and are kept as kana, for the Japanese model (issue #18, Joey 2026-12-06: Japanese model first);
//  - player 1 holding Z is "talking": the game turns the mic on (SetMicState) and we record it (AAudio, 16 kHz mono);
//  - when the player lets go the game asks for the result (ReadVRUResults): the recording is matched against the
//    word list and up to five matches go back as word numbers, as RMG's input plugin does (Source/RMG-Input/VRU.cpp,
//    GPL-3).
// The matching itself uses vosk (offline speech recognition) when its library (libvosk.so) and a model are there
// (N64_VRU_MODEL, set by the app to files/system/vru/<lang>: SpeechModels.kt; else <system>/vru/model); without them
// the VRU still works but always answers "nothing heard".
#include "joeylog.h"
#include "vru_words.h"

#include <aaudio/AAudio.h>
#include <condition_variable>
#include <chrono>
#include <dlfcn.h>
#include <sys/stat.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdlib>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_set>
#include <vector>

#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64vru", __VA_ARGS__)
#define LOGW(...) joeyLog(ANDROID_LOG_WARN, "joey64vru", __VA_ARGS__)

namespace {

constexpr int kRate = 16000;
constexpr size_t kMaxSamples = kRate * 8;   // 8 s of talking at most

struct Callbacks {
    void (*send_word)(uint16_t, const uint16_t*, uint8_t);
    void (*set_mic)(int);
    void (*read_results)(uint16_t*, uint16_t*, uint16_t*, uint16_t*, uint16_t*, uint16_t*);
    void (*clear_words)(uint8_t);
};

// vosk C API (vosk_api.h), loaded at run time
struct VoskModel; struct VoskRecognizer;
struct Vosk {
    void* lib = nullptr;
    VoskModel* (*model_new)(const char*) = nullptr;
    VoskRecognizer* (*rec_new_grm)(VoskModel*, float, const char*) = nullptr;
    void (*rec_free)(VoskRecognizer*) = nullptr;
    int (*accept)(VoskRecognizer*, const char*, int) = nullptr;
    const char* (*final_result)(VoskRecognizer*) = nullptr;
    void (*set_log_level)(int) = nullptr;
    void (*set_max_alt)(VoskRecognizer*, int) = nullptr;
    void (*model_free)(VoskModel*) = nullptr;
    VoskModel* model = nullptr;
    std::string modelDir;       // the folder the loaded model came from (audit 0.2.13 S2: one per game, not per process)
    bool broken = false;        // libvosk.so can't be used: no retry this process
    std::string failedDir;      // the last folder whose model failed to load: not tried again while it's the one asked for
    std::string missingDir;     // the last folder found with no model (logged once, looked at again each time)
    int liveRecs = 0;           // recognizers made from the loaded model and not freed yet (under g_loadLock)
};

std::mutex g_lock;
std::vector<std::string> g_words;     // registered words, in the game's order ("" = a word we don't know)
int g_wordCount = 0, g_wordListSize = 0;
std::vector<int16_t> g_audio;
bool g_micOn = false;
AAudioStream* g_stream = nullptr;
// The rate the microphone stream really runs at (VRU leftovers 2026-12-06): AAudio may open it at another rate than the
// 16000 asked for, and vosk was told 16000 whatever came, so a 48 kHz stream heard words three times too slow. onAudio
// turns any other rate into 16000 (linear; speech has little above 8 kHz to fold back). g_resPos is the next sample's
// place in the input, from the callback's first frame (-1..0: between the last callback's last frame and this first).
int g_micRate = kRate;
double g_resPos = 0;
float g_resLast = 0;
Vosk g_vosk;
// The model's words that aren't plain ASCII (graph/words.txt; the Japanese model's ~200k, the English model's none):
// a kana word the game sends is split into these for the grammar (phraseOf), as most of Densha de Go! 64's 39 aren't
// one word in the model (ひゃくにじゅうご -> ひゃく にじゅ うご). Filled when a model loads (under g_loadLock).
std::unordered_set<std::string> g_vocab;
std::string g_systemDir;   // the core's system folder (<system>/vru/model)
std::atomic<int> g_micAsks{0};   // times the game turned the mic on this play (the app's "Microphone off" pop-up)
// The microphone's input preset (2026-12-08, a player's Retroid Pocket 2S, Unisoc T618, Android 11: the stream opened
// and ran, 0.6-4.5 s per press, yet vosk heard nothing every time; the phone's recorder app worked). Voice recognition
// first; a recording of 0.3 s or more that is digital silence (peak under 4: a real microphone's noise floor is far
// above that) moves the next one to the next preset, for the rest of the process. N64_VRU_PRESET=<0-3> (dev) picks one.
const aaudio_input_preset_t kPresets[] = { AAUDIO_INPUT_PRESET_VOICE_RECOGNITION, AAUDIO_INPUT_PRESET_GENERIC,
                                           AAUDIO_INPUT_PRESET_CAMCORDER, AAUDIO_INPUT_PRESET_UNPROCESSED };
const char* const kPresetNames[] = { "voice recognition", "generic", "camcorder", "unprocessed" };
int g_preset = -1;   // index into kPresets (-1: not read yet; under g_lock)

aaudio_data_callback_result_t onAudio(AAudioStream*, void*, void* data, int32_t frames)
{
    std::lock_guard<std::mutex> l(g_lock);
    if (g_micOn && g_audio.size() < kMaxSamples && frames > 0) {
        const int16_t* s = static_cast<const int16_t*>(data);
        if (g_micRate == kRate) {
            size_t n = std::min<size_t>(frames, kMaxSamples - g_audio.size());
            g_audio.insert(g_audio.end(), s, s + n);
        } else {
            const double step = (double)g_micRate / kRate;
            while (g_audio.size() < kMaxSamples) {
                const int i0 = (int)std::floor(g_resPos);
                if (i0 + 1 >= frames) break;
                const float a = i0 < 0 ? g_resLast : s[i0], b = s[i0 + 1];
                g_audio.push_back((int16_t)std::lrint(a + (b - a) * (float)(g_resPos - i0)));
                g_resPos += step;
            }
            g_resPos = std::max(g_resPos - frames, -1.0);
            g_resLast = s[frames - 1];
        }
    }
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

// The microphone thread (2026-12-01, RP5): opening the stream took 32 ms and decoding a 2.4 s recording at the
// game's ReadVRUResults 70 ms, both on the emulation thread, and the stream stayed open after the game turned the mic
// off (Android's mic dot on, the output's underruns until its target grew to 90 ms). Now this thread opens the stream
// when the game turns the mic on and closes it when it turns it off, feeds the recognizer every 50 ms while it records,
// and makes the result when the game asks for it, so ReadVRUResults only waits for the last 50 ms of decoding.
std::condition_variable g_cv;
std::thread g_micThread;
// Each recording's number (audit 0.2.12 app 2): bumped when the game turns the mic on and when the game closes, so
// micLoop starts every recording with a new recognizer and its count of fed samples at 0, whether or not the last
// one ended with ReadVRUResults (mic off without asking, a 3 s timeout, a quit while Z was held).
unsigned g_recGen = 0;
bool g_finishAsked = false;     // ReadVRUResults is waiting for the result
bool g_resultReady = false;
std::vector<std::string> g_heard; // the result: vosk's alternatives
size_t g_heardSamples = 0;
bool g_noRecognizer = false;
int g_finalMs = 0;               // vosk's last pass over the recording, for the log
std::vector<std::string> g_grammarWords; // the game's words, each once, for this recording's recognizer

void openMic()
{
    if (g_stream) return;
    AAudioStreamBuilder* b = nullptr;
    if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return;
    AAudioStreamBuilder_setDirection(b, AAUDIO_DIRECTION_INPUT);
    AAudioStreamBuilder_setSampleRate(b, kRate);
    AAudioStreamBuilder_setChannelCount(b, 1);
    AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_I16);
    int preset;
    {
        std::lock_guard<std::mutex> l(g_lock);
        if (g_preset < 0) {
            const char* e = getenv("N64_VRU_PRESET");
            g_preset = (e && e[0] >= '0' && e[0] <= '3') ? e[0] - '0' : 0;
        }
        preset = g_preset;
    }
    AAudioStreamBuilder_setInputPreset(b, kPresets[preset]);
    AAudioStreamBuilder_setDataCallback(b, onAudio, nullptr);
    AAudioStream* st = nullptr;
    aaudio_result_t r = AAudioStreamBuilder_openStream(b, &st);
    AAudioStreamBuilder_delete(b);
    if (r != AAUDIO_OK) {
        LOGW("VRU: microphone not opened (%s); is the microphone permission given?", AAudio_convertResultToText(r));
        return;
    }
    const int rate = AAudioStream_getSampleRate(st);
    {
        std::lock_guard<std::mutex> l(g_lock);
        g_micRate = rate > 0 ? rate : kRate;
        g_resPos = 0; g_resLast = 0;
    }
    r = AAudioStream_requestStart(st);
    LOGI("VRU: microphone open, %d Hz%s, %s input (start %s)", rate,
         rate > 0 && rate != kRate ? ", turned into 16000 for the recognizer" : "", kPresetNames[preset],
         AAudio_convertResultToText(r));
    std::lock_guard<std::mutex> l(g_lock);
    g_stream = st;
}

void closeMic()
{
    AAudioStream* st;
    { std::lock_guard<std::mutex> l(g_lock); st = g_stream; g_stream = nullptr; }
    if (!st) return;
    AAudioStream_requestStop(st);
    AAudioStream_close(st);
    LOGI("VRU: microphone closed");
}

// Loading the model reads ~70 MB (RP5 2026-12-01: 437 ms and 35k page faults on the emulation thread at the first
// listen, 113 audio underruns), so it starts on its own thread when the game loads or sends its words (preloadVosk);
// anything that needs it before then waits on this lock.
std::mutex g_loadLock;
std::condition_variable g_recsGone;   // liveRecs fell to 0 (under g_loadLock)

// libvosk.so and its functions, once a process (g_loadLock held).
bool loadLib()
{
    if (g_vosk.lib) return true;
    if (g_vosk.broken) return false;
    g_vosk.broken = true;   // until every function is found below
    g_vosk.lib = dlopen("libvosk.so", RTLD_NOW);
    if (!g_vosk.lib) {
        LOGW("VRU: libvosk.so not loaded (%s), so nothing is ever heard", dlerror());
        return false;
    }
#define VSYM(f, n) g_vosk.f = reinterpret_cast<decltype(g_vosk.f)>(dlsym(g_vosk.lib, n))
    VSYM(model_new, "vosk_model_new");
    VSYM(model_free, "vosk_model_free");
    VSYM(rec_new_grm, "vosk_recognizer_new_grm");
    VSYM(rec_free, "vosk_recognizer_free");
    VSYM(accept, "vosk_recognizer_accept_waveform");
    VSYM(final_result, "vosk_recognizer_final_result");
    VSYM(set_log_level, "vosk_set_log_level");
    VSYM(set_max_alt, "vosk_recognizer_set_max_alternatives");
#undef VSYM
    if (!g_vosk.model_new || !g_vosk.rec_new_grm || !g_vosk.rec_free || !g_vosk.accept || !g_vosk.final_result) {
        LOGW("VRU: libvosk.so is missing functions");
        dlclose(g_vosk.lib);
        g_vosk.lib = nullptr;
        return false;
    }
    if (g_vosk.set_log_level) g_vosk.set_log_level(-1);
    g_vosk.broken = false;
    return true;
}

// Audit 0.2.13 S2: a process can run several games (Hey You, Pikachu! then Densha de Go! 64), each with its own
// model (N64_VRU_MODEL, set by MainActivity per game). The loaded model is freed when another folder is asked for, but
// only once no recognizer made from it is left: micLoop holds at most one and frees it when the game closes (vruDetach
// bumps g_recGen), so this waits up to 2 s for it; still in use, the model stays and false is returned, and the next
// call (micLoop's own, which never holds one then) swaps it.
bool unloadModel(std::unique_lock<std::mutex>& load)
{
    if (!g_vosk.model) return true;
    if (!g_recsGone.wait_for(load, std::chrono::seconds(2), [] { return g_vosk.liveRecs == 0; })) {
        LOGW("VRU: the %s model is still in use; it's swapped at the next listen", g_vosk.modelDir.c_str());
        return false;
    }
    LOGI("VRU: speech model %s let go", g_vosk.modelDir.c_str());
    if (g_vosk.model_free) g_vosk.model_free(g_vosk.model);   // older libvosk without it: left loaded (never seen)
    g_vosk.model = nullptr;
    g_vosk.modelDir.clear();
    g_vosk.failedDir.clear();
    g_vocab.clear();
    return true;
}

// The model for the folder asked for now loaded (g_loadLock held through `load`).
bool loadVoskLocked(std::unique_lock<std::mutex>& load)
{
    const char* picked = getenv("N64_VRU_MODEL");
    std::string modelDir = picked && *picked ? std::string(picked) : g_systemDir + "/vru/model";
    if (g_vosk.model && g_vosk.modelDir == modelDir) return true;
    if (g_vosk.model && !unloadModel(load)) return false;
    if (g_vosk.broken) return false;
    // Audit 0.2.12 app 1 (2026-12-01): a missing model is looked for again on the next call, so a model downloaded
    // after a game ran without one (Play without voice, then Download and play) is used without restarting Joey64.
    struct stat st{};
    if (stat(modelDir.c_str(), &st) != 0) {
        if (g_vosk.missingDir != modelDir)
            LOGW("VRU: no speech model at %s, so nothing is heard until one is there", modelDir.c_str());
        g_vosk.missingDir = modelDir;
        return false;
    }
    g_vosk.missingDir.clear();
    if (modelDir == g_vosk.failedDir) return false;   // this folder's files can't be used: not again until another is asked for
    if (!loadLib()) return false;
    g_vosk.model = g_vosk.model_new(modelDir.c_str());
    LOGI("VRU: speech model %s %s", modelDir.c_str(), g_vosk.model ? "loaded" : "failed to load");
    if (!g_vosk.model) { g_vosk.failedDir = modelDir; return false; }
    g_vosk.failedDir.clear();
    g_vosk.modelDir = modelDir;
    g_vocab.clear();
    if (FILE* f = fopen((modelDir + "/graph/words.txt").c_str(), "r")) {
        char line[512];
        while (fgets(line, sizeof line, f)) {
            if (static_cast<unsigned char>(line[0]) < 0x80) continue;
            char* sp = strrchr(line, ' ');
            if (sp) g_vocab.emplace(line, sp - line);
        }
        fclose(f);
    }
    if (!g_vocab.empty()) LOGI("VRU: the model has %zu non-English words for kana words", g_vocab.size());
    return true;
}

bool loadVosk()
{
    std::unique_lock<std::mutex> load(g_loadLock);
    return loadVoskLocked(load);
}

std::string hexOf(const uint16_t* w, uint16_t n)
{
    std::string h;
    char b[8];
    for (uint16_t i = 0; i < n; ++i) { snprintf(b, sizeof b, "%04X", w[i]); h += b; }
    return h;
}

// A Japanese game's word as kana (UTF-8), or "" when it isn't one. Japanese VRU games send their words as Shift-JIS
// kana (libultra's osVoiceSetWord): Densha de Go! 64's 35 are hiragana in its ROM at 0x84BC0 (issue #18). Each code is
// tried as sent and byte-swapped, as the core's packing isn't checked on a device yet; zeros are padding.
std::string kanaOf(const uint16_t* w, uint16_t n)
{
    for (int swap = 0; swap < 2; ++swap) {
        std::string s;
        bool ok = true, any = false;
        for (uint16_t i = 0; i < n && ok; ++i) {
            uint16_t v = swap ? uint16_t((w[i] >> 8) | (w[i] << 8)) : w[i];
            if (v == 0) continue;
            const unsigned hi = v >> 8, lo = v & 0xFF;
            unsigned cp = 0;
            if (hi == 0x82 && lo >= 0x9F && lo <= 0xF1) cp = 0x3041 + (lo - 0x9F);          // hiragana
            else if (hi == 0x83 && lo >= 0x40 && lo <= 0x7E) cp = 0x30A1 + (lo - 0x40);     // katakana
            else if (hi == 0x83 && lo >= 0x80 && lo <= 0x96) cp = 0x30E0 + (lo - 0x80);
            else if (v == 0x815B) cp = 0x30FC;                                               // long mark
            else { ok = false; break; }
            s += char(0xE0 | (cp >> 12));
            s += char(0x80 | ((cp >> 6) & 0x3F));
            s += char(0x80 | (cp & 0x3F));
            any = true;
        }
        if (ok && any) return s;
    }
    return std::string();
}

// texts vosk heard (its "alternatives"), parsed by hand: [{"confidence": .., "text": "..."}, ...]
std::vector<std::string> heardTexts(const char* json)
{
    std::vector<std::string> out;
    const char* p = json;
    while (p && (p = strstr(p, "\"text\"")) != nullptr) {
        p = strchr(p + 6, '"');
        if (!p) break;
        const char* e = strchr(p + 1, '"');
        if (!e) break;
        std::string t(p + 1, e);
        if (!t.empty()) out.push_back(t);
        p = e + 1;
    }
    return out;
}

// A word as the grammar gives it to vosk: English as it is; kana split into the fewest of the model's words (g_vocab),
// joined by spaces; "" when it can't be split (the English model, or a sound the model has no word for). The split
// only has to say the same sounds: vosk answers with the pieces, and the match below takes the spaces out again.
std::string phraseOf(const std::string& w)
{
    bool ascii = true;
    for (char ch : w) if (static_cast<unsigned char>(ch) >= 0x80) { ascii = false; break; }
    if (ascii) return w;
    std::vector<size_t> at;   // where each UTF-8 character starts, and the end
    for (size_t i = 0; i < w.size(); ++i) if ((static_cast<unsigned char>(w[i]) & 0xC0) != 0x80) at.push_back(i);
    at.push_back(w.size());
    const size_t n = at.size() - 1;
    std::vector<int> pieces(n + 1, -1), next(n + 1, -1);
    pieces[n] = 0;
    for (size_t i = n; i-- > 0;)
        for (size_t j = n; j > i; --j)
            if (pieces[j] >= 0 && (pieces[i] < 0 || pieces[j] + 1 < pieces[i]) &&
                g_vocab.count(w.substr(at[i], at[j] - at[i]))) {
                pieces[i] = pieces[j] + 1; next[i] = (int)j;
            }
    if (pieces[0] < 0) return "";
    std::string out;
    for (size_t i = 0; i < n; i = (size_t)next[i]) {
        if (!out.empty()) out += ' ';
        out += w.substr(at[i], at[next[i]] - at[i]);
    }
    return out;
}

VoskRecognizer* newRecognizer(const std::vector<std::string>& uniq)
{
    // the grammar: the game's words (each once) and [unk], so vosk only ever answers with one of them
    std::string grammar = "[";
    for (const std::string& w : uniq) {
        const std::string p = phraseOf(w);
        if (p.empty()) { LOGW("VRU: the speech model has no words for %s; it can't be heard", w.c_str()); continue; }
        grammar += "\"" + p + "\", ";
    }
    grammar += "\"[unk]\"]";
    VoskRecognizer* rec = g_vosk.rec_new_grm(g_vosk.model, (float)kRate, grammar.c_str());
    if (rec && g_vosk.set_max_alt) g_vosk.set_max_alt(rec, 3);
    return rec;
}

// A recognizer from the model the current game asks for, loaded or swapped first (audit 0.2.13 S2). Made under
// g_loadLock, so the model and g_vocab can't change under it, and counted, so the model isn't freed while it's alive.
VoskRecognizer* makeRecognizer(const std::vector<std::string>& uniq)
{
    std::unique_lock<std::mutex> load(g_loadLock);
    if (!loadVoskLocked(load)) return nullptr;
    VoskRecognizer* rec = newRecognizer(uniq);
    if (rec) ++g_vosk.liveRecs;
    return rec;
}

void freeRecognizer(VoskRecognizer* rec)
{
    if (!rec) return;
    g_vosk.rec_free(rec);
    std::lock_guard<std::mutex> load(g_loadLock);
    if (--g_vosk.liveRecs == 0) g_recsGone.notify_all();
}

void micLoop()
{
    VoskRecognizer* rec = nullptr;
    size_t fed = 0;
    unsigned gen = 0;
    bool tried = false;   // this mic-on's open was tried (no retry without the permission)
    std::unique_lock<std::mutex> l(g_lock);
    for (;;) {
        // Idle (mic off, no result asked for, no stream): sleep until cbSetMic, cbReadResults or vruDetach wakes it
        // (audit 0.2.12 app minor: it woke 20 times a second for the rest of the process after the first VRU game).
        if (!g_micOn && !g_finishAsked && g_stream == nullptr && gen == g_recGen)
            g_cv.wait(l, [&] { return g_micOn || g_finishAsked || gen != g_recGen; });
        else
            g_cv.wait_for(l, std::chrono::milliseconds(50));
        if (gen != g_recGen || fed > g_audio.size()) {   // a new recording: nothing of the last one carries over
            gen = g_recGen; fed = 0;
            if (rec) { VoskRecognizer* old = rec; rec = nullptr; l.unlock(); freeRecognizer(old); l.lock(); }
        }
        bool on = g_micOn, finish = g_finishAsked, open = g_stream != nullptr;
        if (!on) tried = false;
        if (on && !open && !finish && !tried) {   // the game turned the mic on
            fed = 0; tried = true;
            l.unlock(); openMic(); l.lock();
            continue;
        }
        if (!on && open) { l.unlock(); closeMic(); l.lock(); }
        // new audio: into this recording's recognizer (made when the model is there)
        if ((on || finish) && fed < g_audio.size()) {
            std::vector<int16_t> chunk(g_audio.begin() + fed, g_audio.end());
            std::vector<std::string> uniq = g_grammarWords;
            l.unlock();
            if (!rec) rec = makeRecognizer(uniq);
            if (rec) { g_vosk.accept(rec, reinterpret_cast<const char*>(chunk.data()), (int)(chunk.size() * sizeof(int16_t))); }
            l.lock();
            if (rec) fed += chunk.size();
        }
        if (finish && (fed >= g_audio.size() || !rec)) {
            size_t samples = g_audio.size();
            // the recording's level, for the log (and reports), and the silent-microphone check above
            int peak = 0;
            double sq = 0;
            for (int16_t v : g_audio) { const int a = v < 0 ? -(int)v : v; if (a > peak) peak = a; sq += (double)v * v; }
            const int rms = samples ? (int)std::lrint(std::sqrt(sq / (double)samples)) : 0;
            const int usedPreset = g_preset < 0 ? 0 : g_preset;
            LOGI("VRU: recording %zu ms, level peak %d rms %d (%s input)", samples * 1000 / kRate, peak, rms,
                 kPresetNames[usedPreset]);
            if (samples >= (size_t)kRate * 3 / 10 && peak < 4 && usedPreset < 3 && !getenv("N64_VRU_PRESET")) {
                g_preset = usedPreset + 1;
                LOGW("VRU: the microphone gave only silence with the %s input; the next recording tries %s",
                     kPresetNames[usedPreset], kPresetNames[g_preset]);
            }
            std::vector<std::string> uniq = g_grammarWords;   // copied under the lock (VRU leftovers: it was read after unlocking)
            l.unlock();
            std::vector<std::string> heard;
            if (!rec) rec = makeRecognizer(uniq);   // nothing was recorded
            const bool noModel = rec == nullptr;   // no model (or none for this game's folder): nothing to ask
            auto t0 = std::chrono::steady_clock::now();
            if (rec) { heard = heardTexts(g_vosk.final_result(rec)); freeRecognizer(rec); rec = nullptr; }
            const int finalMs = (int)std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - t0).count();
            l.lock();
            g_finalMs = finalMs;   // written under the lock cbReadResults reads it under
            g_heard = heard; g_heardSamples = samples; g_noRecognizer = noModel;
            g_audio.clear(); fed = 0;
            g_finishAsked = false; g_resultReady = true;
            g_cv.notify_all();
        }
    }
}

// One background load at a time; another may start later while no model is loaded (audit 0.2.12 app 1), and after
// each game closes (vruDetach clears g_modelReady), so the next game's folder is checked (audit 0.2.13 S2).
std::atomic<bool> g_preloading{false}, g_modelReady{false};
void preloadVosk()
{
    if (g_modelReady.load() || g_preloading.exchange(true)) return;
    std::thread([] { g_modelReady.store(loadVosk()); g_preloading.store(false); }).detach();
}

void cbClearWords(uint8_t length)
{
    std::lock_guard<std::mutex> l(g_lock);
    g_words.clear();
    g_wordCount = 0;
    g_wordListSize = length;
}

void cbSendWord(uint16_t length, const uint16_t* word, uint8_t lang)
{
    preloadVosk();
    std::string hex = hexOf(word, length), found;
    for (const VruWord& w : kVruWords)
        if (hex == w.hex) { found = w.words; break; }
    // A Japanese game's word (issue #18): kept as kana for the Japanese model, which SpeechModels.kt picks for the
    // game (Densha de Go! 64, Pikachuu Genki de Chuu).
    const bool kana = found.empty() && !(found = kanaOf(word, length)).empty();
    std::lock_guard<std::mutex> l(g_lock);
    g_words.push_back(found);
    ++g_wordCount;
    if (kana) LOGI("VRU: word %d is %s (lang %u, %s)", g_wordCount - 1, found.c_str(), lang, hex.c_str());
    else if (found.empty()) LOGW("VRU: word %d unknown (lang %u, %s)", g_wordCount - 1, lang, hex.c_str());
    if (g_wordCount == g_wordListSize) {
        std::string list;
        for (size_t i = 0; i < g_words.size(); ++i) {
            if (g_words[i].empty()) continue;
            if (!list.empty()) list += ", ";
            list += g_words[i];
        }
        LOGI("VRU: the game listens for %d words: %s", g_wordCount, list.c_str());
    }
}

void cbSetMic(int state)
{
    {
        std::lock_guard<std::mutex> l(g_lock);
        if (state && !g_micOn) {
            ++g_recGen;
            g_audio.clear();
            g_grammarWords.clear();
            for (const std::string& w : g_words)
                if (!w.empty() && std::find(g_grammarWords.begin(), g_grammarWords.end(), w) == g_grammarWords.end())
                    g_grammarWords.push_back(w);
        }
        g_micOn = state != 0;
        if (!g_micThread.joinable()) g_micThread = std::thread(micLoop);
    }
    g_cv.notify_all();
    LOGI("VRU: mic %s", state ? "on" : "off");
    if (state) g_micAsks.fetch_add(1, std::memory_order_relaxed);
}

void cbReadResults(uint16_t* error_flags, uint16_t* num_results, uint16_t* mic_level, uint16_t* voice_level,
                   uint16_t* voice_length, uint16_t* matches)
{
    *num_results = 0;
    *mic_level = 0xBB8;
    *voice_level = 0xBB8;
    *voice_length = 0x8004;
    for (int i = 0; i < 10; i += 2) { matches[i] = 0x7FFF; matches[i + 1] = 0; }

    std::vector<std::string> words, uniq, heard;
    size_t samples = 0;
    bool noRec = false;
    {
        std::unique_lock<std::mutex> l(g_lock);
        words = g_words;
        uniq = g_grammarWords;
        if (!g_micThread.joinable()) g_micThread = std::thread(micLoop);
        g_resultReady = false;
        g_finishAsked = true;
        g_cv.notify_all();
        auto asked = std::chrono::steady_clock::now();
        // the last 50 ms of audio to decode, or the model still loading (it started when the game began)
        if (!g_cv.wait_for(l, std::chrono::seconds(3), [] { return g_resultReady; })) {
            LOGW("VRU: no result in 3 s");
            g_finishAsked = false;
            return;
        }
        heard = g_heard; samples = g_heardSamples; noRec = g_noRecognizer;
        LOGI("VRU: result after %d ms (vosk's last pass %d ms)", (int)std::chrono::duration_cast<std::chrono::milliseconds>(
            std::chrono::steady_clock::now() - asked).count(), g_finalMs);
    }
    if (noRec) { LOGI("VRU: %zu ms recorded, no recognizer", samples * 1000 / kRate); return; }

    std::vector<std::string> found;
    std::vector<std::string> joined;   // each answer without its spaces, for kana words said as several model words
    for (const std::string& h : heard) {
        std::string j;
        for (char ch : h) if (ch != ' ') j += ch;
        joined.push_back(j);
    }
    for (const std::string& w : uniq) {
        bool hit = false;
        for (size_t k = 0; k < heard.size(); ++k) {
            const bool kanaWord = !w.empty() && static_cast<unsigned char>(w[0]) >= 0x80;
            if ((kanaWord ? joined[k] : heard[k]).find(w) != std::string::npos) { hit = true; break; }
        }
        if (hit) { found.push_back(w); if (found.size() == 5) break; }
    }
    std::sort(found.begin(), found.end(), [](const std::string& a, const std::string& b) { return a.size() > b.size(); });
    for (size_t i = 0; i < found.size(); ++i) {
        size_t idx = std::find(words.begin(), words.end(), found[i]) - words.begin();
        matches[i * 2] = (uint16_t)idx;
        matches[i * 2 + 1] = (uint16_t)(i * 256);
    }
    std::string heardList;
    for (const std::string& h : heard) heardList += (heardList.empty() ? "" : " | ") + h;
    if (found.empty() && !heard.empty()) {
        *error_flags = 0x4000;   // heard something, but none of the game's words
        matches[0] = 0;
        *num_results = 1;
        LOGI("VRU: %zu ms, heard \"%s\": none of the game's words", samples * 1000 / kRate, heardList.c_str());
        return;
    }
    *num_results = (uint16_t)found.size();
    LOGI("VRU: %zu ms, heard \"%s\": %zu match(es), first \"%s\"", samples * 1000 / kRate, heardList.c_str(),
         found.size(), found.empty() ? "" : found[0].c_str());
}

} // namespace

// After the core is loaded: give it our VRU calls (cores without the VRU export are left alone).
void vruAttach(void* coreHandle, const char* systemDir)
{
    g_systemDir = systemDir ? systemDir : "";
    auto set = reinterpret_cast<void (*)(const Callbacks*)>(dlsym(coreHandle, "joey64_vru_set_callbacks"));
    if (!set) return;
    static const Callbacks cb = { cbSendWord, cbSetMic, cbReadResults, cbClearWords };
    set(&cb);
}

// A game is loading: when it's a Voice Recognition Unit game the app has a model for (N64_VRU_MODEL, set before
// loadGame), the model loads now in the background. A start from a save state never sends its words again (RP5
// 2026-12-01: the load fell on the first listen, a 483 ms frame).
void vruGameLoading()
{
    const char* picked = getenv("N64_VRU_MODEL");
    if (picked && *picked) preloadVosk();
}

// How many times the game has turned the mic on since the game started (player 1 holding Z).
int vruMicAsks() { return g_micAsks.load(std::memory_order_relaxed); }

// When the game closes: stop the microphone.
void vruDetach()
{
    g_micAsks.store(0, std::memory_order_relaxed);
    {
        std::lock_guard<std::mutex> l(g_lock);
        g_micOn = false;
        ++g_recGen;
        g_audio.clear();
        g_words.clear();
        g_wordCount = 0;
        g_wordListSize = 0;
    }
    g_cv.notify_all();   // micLoop frees its recognizer, so the next game can swap the model
    g_modelReady.store(false);   // the next game may want another model (audit 0.2.13 S2)
    closeMic();   // at once, not at the thread's next turn
}

// The game's word list, for a save state's "VRU " block (VRU leftovers 2026-12-06): the game sends its words to the
// VRU only when a scene starts, and the core's state doesn't hold them (RMG neither), so a state loaded before the game
// sends them again listened for an old list, or none (a start from a state). "" when the game has sent none.
// "VRU1\n<the list's size>\n", then each word and "\n" ("" for a word not known).
std::string vruStateWords()
{
    std::lock_guard<std::mutex> l(g_lock);
    if (g_words.empty()) return std::string();
    std::string s = "VRU1\n" + std::to_string(g_wordListSize) + "\n";
    for (const std::string& w : g_words) { s += w; s += '\n'; }
    return s;
}

// A state's "VRU " block was loaded: its words replace the list (a state without one leaves the list as it is).
void vruStateLoaded(const uint8_t* data, size_t size)
{
    if (size < 7 || memcmp(data, "VRU1\n", 5) != 0) return;
    std::vector<std::string> lines;
    std::string cur;
    for (size_t i = 5; i < size; ++i) {
        if (data[i] == '\n') { lines.push_back(cur); cur.clear(); } else cur += (char)data[i];
    }
    if (lines.empty()) return;
    const int listSize = atoi(lines[0].c_str());
    lines.erase(lines.begin());
    if (lines.size() > 255 || listSize < 0 || listSize > 255) return;
    {
        std::lock_guard<std::mutex> l(g_lock);
        g_words = lines;
        g_wordCount = (int)lines.size();
        g_wordListSize = listSize;
    }
    LOGI("VRU: %zu words from the save state", lines.size());
    if (!lines.empty()) preloadVosk();
}
