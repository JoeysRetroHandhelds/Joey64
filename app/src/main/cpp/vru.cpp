// Voice Recognition Unit (Hey You, Pikachu!; Densha de Go! 64 can use it too). The core puts the VRU in controller
// port 4 for those games and hands its calls to us through joey64_vru_set_callbacks:
//  - the game sends the words it listens for (ClearVRUWords, then SendVRUWord once per word): we look each up in
//    kVruWords (sound codes -> English) and keep the list, in the game's order;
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
#include <dlfcn.h>
#include <sys/stat.h>

#include <algorithm>
#include <atomic>
#include <cstdlib>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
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
    VoskModel* model = nullptr;
    bool tried = false;
};

std::mutex g_lock;
std::vector<std::string> g_words;     // registered words, in the game's order ("" = a word we don't know)
int g_wordCount = 0, g_wordListSize = 0;
std::vector<int16_t> g_audio;
bool g_micOn = false;
AAudioStream* g_stream = nullptr;
Vosk g_vosk;
std::string g_systemDir;   // the core's system folder (<system>/vru/model)
std::atomic<int> g_micAsks{0};   // times the game turned the mic on this play (the app's "Microphone off" pop-up)

aaudio_data_callback_result_t onAudio(AAudioStream*, void*, void* data, int32_t frames)
{
    std::lock_guard<std::mutex> l(g_lock);
    if (g_micOn && g_audio.size() < kMaxSamples) {
        const int16_t* s = static_cast<const int16_t*>(data);
        size_t n = std::min<size_t>(frames, kMaxSamples - g_audio.size());
        g_audio.insert(g_audio.end(), s, s + n);
    }
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

void openMic()
{
    if (g_stream) return;
    AAudioStreamBuilder* b = nullptr;
    if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return;
    AAudioStreamBuilder_setDirection(b, AAUDIO_DIRECTION_INPUT);
    AAudioStreamBuilder_setSampleRate(b, kRate);
    AAudioStreamBuilder_setChannelCount(b, 1);
    AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_I16);
    AAudioStreamBuilder_setInputPreset(b, AAUDIO_INPUT_PRESET_VOICE_RECOGNITION);
    AAudioStreamBuilder_setDataCallback(b, onAudio, nullptr);
    aaudio_result_t r = AAudioStreamBuilder_openStream(b, &g_stream);
    AAudioStreamBuilder_delete(b);
    if (r != AAUDIO_OK) {
        LOGW("VRU: microphone not opened (%s); is the microphone permission given?", AAudio_convertResultToText(r));
        g_stream = nullptr;
        return;
    }
    r = AAudioStream_requestStart(g_stream);
    LOGI("VRU: microphone open, %d Hz (start %s)", AAudioStream_getSampleRate(g_stream), AAudio_convertResultToText(r));
}

bool loadVosk()
{
    if (g_vosk.tried) return g_vosk.model != nullptr;
    g_vosk.tried = true;
    const char* picked = getenv("N64_VRU_MODEL");
    std::string modelDir = picked && *picked ? std::string(picked) : g_systemDir + "/vru/model";
    struct stat st{};
    if (stat(modelDir.c_str(), &st) != 0) {
        LOGW("VRU: no speech model at %s, so nothing is ever heard", modelDir.c_str());
        return false;
    }
    g_vosk.lib = dlopen("libvosk.so", RTLD_NOW);
    if (!g_vosk.lib) {
        LOGW("VRU: libvosk.so not loaded (%s), so nothing is ever heard", dlerror());
        return false;
    }
#define VSYM(f, n) g_vosk.f = reinterpret_cast<decltype(g_vosk.f)>(dlsym(g_vosk.lib, n))
    VSYM(model_new, "vosk_model_new");
    VSYM(rec_new_grm, "vosk_recognizer_new_grm");
    VSYM(rec_free, "vosk_recognizer_free");
    VSYM(accept, "vosk_recognizer_accept_waveform");
    VSYM(final_result, "vosk_recognizer_final_result");
    VSYM(set_log_level, "vosk_set_log_level");
    VSYM(set_max_alt, "vosk_recognizer_set_max_alternatives");
#undef VSYM
    if (!g_vosk.model_new || !g_vosk.rec_new_grm || !g_vosk.rec_free || !g_vosk.accept || !g_vosk.final_result) {
        LOGW("VRU: libvosk.so is missing functions");
        return false;
    }
    if (g_vosk.set_log_level) g_vosk.set_log_level(-1);
    g_vosk.model = g_vosk.model_new(modelDir.c_str());
    LOGI("VRU: speech model %s", g_vosk.model ? "loaded" : "failed to load");
    return g_vosk.model != nullptr;
}

std::string hexOf(const uint16_t* w, uint16_t n)
{
    std::string h;
    char b[8];
    for (uint16_t i = 0; i < n; ++i) { snprintf(b, sizeof b, "%04X", w[i]); h += b; }
    return h;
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

void cbClearWords(uint8_t length)
{
    std::lock_guard<std::mutex> l(g_lock);
    g_words.clear();
    g_wordCount = 0;
    g_wordListSize = length;
}

void cbSendWord(uint16_t length, const uint16_t* word, uint8_t lang)
{
    std::string hex = hexOf(word, length), found;
    for (const VruWord& w : kVruWords)
        if (hex == w.hex) { found = w.words; break; }
    std::lock_guard<std::mutex> l(g_lock);
    g_words.push_back(found);
    ++g_wordCount;
    if (found.empty()) LOGW("VRU: word %d unknown (lang %u, %s)", g_wordCount - 1, lang, hex.c_str());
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
        g_micOn = state != 0;
        if (g_micOn) g_audio.clear();
    }
    LOGI("VRU: mic %s", state ? "on" : "off");
    if (state) g_micAsks.fetch_add(1, std::memory_order_relaxed);
    if (state) openMic();
}

void cbReadResults(uint16_t* error_flags, uint16_t* num_results, uint16_t* mic_level, uint16_t* voice_level,
                   uint16_t* voice_length, uint16_t* matches)
{
    *num_results = 0;
    *mic_level = 0xBB8;
    *voice_level = 0xBB8;
    *voice_length = 0x8004;
    for (int i = 0; i < 10; i += 2) { matches[i] = 0x7FFF; matches[i + 1] = 0; }

    std::vector<int16_t> audio;
    std::vector<std::string> words;
    {
        std::lock_guard<std::mutex> l(g_lock);
        audio.swap(g_audio);
        words = g_words;
    }
    if (!loadVosk()) { LOGI("VRU: %zu ms recorded, no recognizer", audio.size() * 1000 / kRate); return; }

    // the grammar: the game's words (each once) and [unk], so vosk only ever answers with one of them
    std::string grammar = "[";
    std::vector<std::string> uniq;
    for (const std::string& w : words)
        if (!w.empty() && std::find(uniq.begin(), uniq.end(), w) == uniq.end()) uniq.push_back(w);
    for (const std::string& w : uniq) grammar += "\"" + w + "\", ";
    grammar += "\"[unk]\"]";
    VoskRecognizer* rec = g_vosk.rec_new_grm(g_vosk.model, (float)kRate, grammar.c_str());
    if (!rec) { *error_flags = 0x8000; LOGW("VRU: recognizer not made"); return; }
    if (g_vosk.set_max_alt) g_vosk.set_max_alt(rec, 3);
    g_vosk.accept(rec, reinterpret_cast<const char*>(audio.data()), (int)(audio.size() * sizeof(int16_t)));
    std::vector<std::string> heard = heardTexts(g_vosk.final_result(rec));
    g_vosk.rec_free(rec);

    std::vector<std::string> found;
    for (const std::string& w : uniq) {
        bool hit = false;
        for (const std::string& h : heard) if (h.find(w) != std::string::npos) { hit = true; break; }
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
        LOGI("VRU: %zu ms, heard \"%s\": none of the game's words", audio.size() * 1000 / kRate, heardList.c_str());
        return;
    }
    *num_results = (uint16_t)found.size();
    LOGI("VRU: %zu ms, heard \"%s\": %zu match(es), first \"%s\"", audio.size() * 1000 / kRate, heardList.c_str(),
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

// How many times the game has turned the mic on since the game started (player 1 holding Z).
int vruMicAsks() { return g_micAsks.load(std::memory_order_relaxed); }

// When the game closes: stop the microphone.
void vruDetach()
{
    g_micAsks.store(0, std::memory_order_relaxed);
    std::lock_guard<std::mutex> l(g_lock);
    g_micOn = false;
    g_audio.clear();
    g_words.clear();
    if (g_stream) { AAudioStream_requestStop(g_stream); AAudioStream_close(g_stream); g_stream = nullptr; }
}
