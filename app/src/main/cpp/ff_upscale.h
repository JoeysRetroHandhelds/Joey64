#pragma once
// Fast-forward's own resolution: which option values the core is given while a fast-forward steps down, and when the chosen
// resolution and its look come back. No Vulkan, no clock: the run loop asks, and tells whether the core still draws at another
// resolution than the option's. Checked by devtools/ff_upscale_test.cpp. Emulation thread only.
//
// Fast-forward used to drop straight to 1x, which was jarring (2026-11-14). Now it keeps the resolution and steps down one
// level at a time (to 4x, 2x, 1x) only while the game can't hold the chosen speed; a game that holds it never changes.
// N64_FF_UPSCALE=drop gives the old 1x at once, N64_FF_KEEP_UPSCALE=1 never steps down. The setting in use before is restored
// after ("" = none was overridden).
#include <atomic>
#include <cstdint>
#include <string>
#include <unordered_map>

// The option's samples across and down: "4x" is 4 and 4, "1x2" is 1 and 2.
struct UpscaleStep { int across = 1, down = 1; int samples() const { return across * down; } };
inline UpscaleStep upscaleStep(const char* v) {
    UpscaleStep s;
    if (!v || *v < '1' || *v > '9') return s;
    s.across = s.down = *v - '0';
    if (v[1] == 'x' && v[2] >= '1' && v[2] <= '9') s.down = v[2] - '0';
    return s;
}
inline std::string upscaleName(UpscaleStep s) {
    return std::to_string(s.across) + "x" + (s.across == s.down ? "" : std::to_string(s.down));
}

class FfUpscale {
public:
    using Options = std::unordered_map<std::string, std::string>;
    static constexpr const char* kUpscale = "mupen64plus-parallel-rdp-upscaling";
    // Below the chosen resolution fast-forward looks like Settings > Video > Look's Sharp (2026-11-14): VI anti-aliasing and
    // VI bilinear off (they smear a 1x picture) and Sharp pixels' blit.
    static constexpr const char* kLook[2] = {"mupen64plus-parallel-rdp-vi-aa", "mupen64plus-parallel-rdp-vi-bilinear"};

    explicit FfUpscale(Options& options) : opts(options) {}

    // One level down, or straight to 1x with [drop]. [shown]: the scale the game is drawn at, which is still the one before
    // while a chosen resolution waits for its shaders. A step goes down from the lower of the two: from the chosen one it
    // could be a step up to a resolution nothing was built for. False at 1x. The game goes on at [shown] until the lower
    // one's shaders are there, as for a resolution chosen in play; its look comes with it (settle). [hurry]: at once, without
    // them, which stops the picture for up to a second the first time (N64_FF_STEP_WAIT=0).
    bool stepDown(UpscaleStep shown, bool drop = false, bool hurry = false) {
        const std::string set = value(kUpscale, "1x");
        const std::string now = shown.samples() < upscaleStep(set.c_str()).samples() ? upscaleName(shown) : set;
        // To 4x, 2x, then 1x from any step: the ones between them would change too little to judge, each with its own shaders.
        const int samples = upscaleStep(now.c_str()).samples();
        const char* next = samples > 16 && !drop ? "4x" : samples > 4 && !drop ? "2x" : samples > 1 ? "1x" : nullptr;
        if (!next) return false;
        if (!stepped_) { chosen = value(kUpscale, ""); stepped_ = true; }
        from = now;
        opts[kUpscale] = next;
        atOnce_ = drop || hurry;
        return true;
    }

    // Back to where the last step down came from, never past the chosen one: the step didn't make fast-forward faster (the CPU,
    // not the GPU, held it back; review 2026-11-15, such a game went all the way to 1x for nothing). False when the chosen one
    // is already on, which a hotkey may have picked meanwhile.
    bool stepUp() {
        if (!stepped_) return false;
        const std::string now = value(kUpscale, "1x"), want = chosen.empty() ? "1x" : chosen;
        if (now == want || upscaleStep(from.c_str()).samples() >= upscaleStep(want.c_str()).samples()) release();
        else { opts[kUpscale] = from; atOnce_ = false; }
        return value(kUpscale, "1x") != now;
    }

    // The end of a fast-forward: the chosen resolution is asked for again. The look stays until it shows (settle).
    void release() {
        atOnce_ = false;
        if (!stepped_) return;
        put(kUpscale, chosen);
        stepped_ = false;
    }

    // An option changed in play. True: kept for later, when the resolution or its look comes back.
    bool live(const std::string& key, const std::string& v) {
        if (stepped_ && key == kUpscale) {
            chosen = v;
            if (v == value(kUpscale, "1x")) release(); // it's the one on now
            return true;
        }
        for (int i = 0; i < 2; i++) if (look && key == kLook[i]) { lookBefore[i] = v; return true; }
        return false;
    }

    // Before a frame. [pending]: the core hasn't read the options yet, or still draws at another resolution than theirs. The
    // look comes and goes with the resolution, not with the request for it. True when it changed.
    bool settle(bool pending) {
        if (pending || look == stepped_) return false;
        for (int i = 0; i < 2; i++) {
            if (stepped_) { lookBefore[i] = value(kLook[i], ""); opts[kLook[i]] = "False"; }
            else put(kLook[i], lookBefore[i]);
        }
        look = stepped_;
        return true;
    }

    bool stepped() const { return stepped_; }
    bool sharp() const { return look; }
    // The next change doesn't wait for its shaders.
    bool atOnce() const { return atOnce_; }

private:
    std::string value(const char* key, const char* otherwise) const {
        auto it = opts.find(key);
        return it != opts.end() ? it->second : otherwise;
    }
    void put(const char* key, const std::string& v) { if (v.empty()) opts.erase(key); else opts[key] = v; }

    Options& opts;
    std::string chosen, from, lookBefore[2];
    bool stepped_ = false, look = false, atOnce_ = false;
};

// What the UI thread is told of a resolution it asked for: nothing until the core draws at one it stays with, then which one,
// which can be a lower one than asked for (memory). Requests are numbered, and the number and the scale go over in one value,
// so a request is never taken for settled by what was true before it.
class SettledScale {
public:
    // UI thread: a request is on its way. Together with the options themselves, under their lock.
    void ask() { asked_.fetch_add(1, std::memory_order_relaxed); }
    // Emulation thread: the options were taken, under the same lock.
    void take() { taken_ = asked_.load(std::memory_order_relaxed); }
    // Emulation thread, before each frame. [waits]: the core hasn't read them, draws at another one still, or fast-forward is
    // below the chosen one.
    void tell(bool waits, UpscaleStep drawn) {
        told_.store(taken_ << 8 | (waits ? 0u : uint32_t(drawn.across & 15) | uint32_t(drawn.down & 15) << 4), std::memory_order_relaxed);
    }
    // UI thread: across | down << 4, or 0 while the last request waits.
    int settled() const {
        const uint32_t told = told_.load(std::memory_order_relaxed);
        return told >> 8 == (asked_.load(std::memory_order_relaxed) & 0xffffffu) ? int(told & 0xffu) : 0;
    }

private:
    std::atomic<uint32_t> asked_{0}, told_{0};
    uint32_t taken_ = 0;
};

// The resolution a game's first picture was drawn at: the start's own, a lower one than the option's when that didn't fit the
// GPU's memory. Not known when a resolution was chosen, or a fast-forward stepped down, before that picture: the picture's
// could be either's then.
class StartScale {
public:
    // Before the emulation thread runs.
    void reset() { open_ = true; scale_.store(0, std::memory_order_relaxed); }
    // Emulation thread.
    void changed() { open_ = false; }
    void picture(uint32_t scale) { if (open_ && scale) { open_ = false; scale_.store(scale, std::memory_order_relaxed); } }
    // UI thread: across | down << 4, or 0.
    int get() const { return int(scale_.load(std::memory_order_relaxed)); }

private:
    std::atomic<uint32_t> scale_{0};
    bool open_ = false;
};
