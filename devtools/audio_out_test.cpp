// Runs the real app/src/main/cpp/audio_out.cpp with a stand-in for AAudio and a clock the test moves: what the time stretch
// and Keep pitch hold back must not come out after a loaded state, a pause, a rewind or a long break. Runs on a PC:
//   g++ -pthread -std=c++20 -O1 -I devtools/audio_stub -I app/src/main/cpp devtools/audio_out_test.cpp -o audio_out_test && ./audio_out_test
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cstdlib>
#include <ctime>
#include <thread>
#include <vector>
#include <atomic>
#include <mutex>
#include <string>
#include <algorithm>
#include <cmath>
static long long g_now = 1000000000LL;
static int testClock(clockid_t, timespec* ts) { ts->tv_sec = g_now / 1000000000LL; ts->tv_nsec = g_now % 1000000000LL; return 0; }
#define clock_gettime testClock
#define private public
#include "../app/src/main/cpp/audio_out.cpp"
#undef private

AAudioStream g_as; AAudioStreamBuilder g_ab; AAudioStream_dataCallback g_cb; void* g_user; bool g_run = false; int64_t g_out = 0;
void joeyLog(int, const char*, const char*, ...) {}
namespace hitch { std::atomic<bool> g_on{false}; Thr g_emu; thread_local bool t_emu = false; }

static int fails = 0, checks = 0;
static void check(bool ok, const char* where, const char* what) { ++checks; if (!ok) { ++fails; printf("FAIL %s: %s\n", where, what); } }

constexpr int kRate = 32000, kFrame = 533;         // a 60 fps game's sound for one frame
constexpr int16_t kOld = 24000, kNew = -8000;      // the scene before and the one after: never the same sign

static void pass(double ms) { // the device plays on
    static float b[192];
    static long long next = 0;
    const long long end = g_now + (long long)(ms * 1e6);
    if (next < g_now) next = g_now;
    while (next <= end) { g_now = next; if (g_run) g_cb(&g_as, g_user, b, 96); next += 2000000; }
    g_now = end;
}
static void sound(AudioOut& a, int16_t v, size_t frames = kFrame) {
    static std::vector<int16_t> b; b.assign(frames * 2, v);
    a.write(b.data(), frames);
}
static void fast(AudioOut& a, int16_t v, double speed, bool keep) {
    static std::vector<int16_t> b; b.assign(kFrame * 2, v);
    a.writeFast(b.data(), kFrame, speed, 1.0f, keep);
}
struct Put { size_t n = 0, old = 0; float first = 0; }; // what went into the queue since [from]
static Put put(AudioOut& a, size_t from) {
    Put p;
    for (size_t i = from, w = a.w_.load(); i != w; i = (i + 1) % a.cap_) {
        if (!p.n++) p.first = a.ring_[i];
        if (a.ring_[i] > kNew / 32768.0f + 0.01f) ++p.old;
    }
    return p;
}
static void slowFrames(AudioOut& a, int n) { for (int i = 0; i < n; ++i) { a.frameRan(); ++a.stFrames_; sound(a, kOld); pass(1000.0 / 60 / 0.8); } }
struct Before { double avg, drc; int offs; };
static const char* g_switch; // which switch the slow scene stretches with
static Before slowScene(AudioOut& a) { // 80% speed until the stretch is on and holds sound back
    setenv(g_switch, "1", 1); a.setFrameRate(60); a.open(kRate); unsetenv(g_switch); a.setKeepPitch(true); a.avgWrite_ = 1600; a.drcI_ = 0.002;
    slowFrames(a, 160);
    a.avgWrite_ = 2000; a.drcI_ = -0.009; // what a slow stretch teaches the frame wait and the rate control
    return {a.stAvg_, a.stDrc_, a.stOffs_};
}
static void forgotten(AudioOut& a, const char* name, const Before& b, size_t from) {
    const Put p = put(a, from);
    check(p.n > 0, name, "the new sound plays");
    check(p.old == 0, name, "none of the old scene's sound comes out");
    check(p.n && std::fabs(p.first - kNew / 32768.0f) < 0.01f, name, "the first sample is the new sound's");
    check(!a.stActive_ && a.stOffs_ == b.offs + 1, name, "the stretch is off, and counted");
    check(std::fabs(a.avgWrite_ - b.avg) < 1 && std::fabs(a.drcI_ - std::clamp(b.drc, -0.003, 0.003)) < 1e-9, name, "the frame wait and the rate control are as before the stretch");
}

static void stretch() { // the time stretch, with g_switch
    const std::string sw = std::string(g_switch) + ": ";
    { // a slow frame isn't another scene: what is held belongs before the sound that follows
        AudioOut a; slowScene(a);
        check(a.stActive_ && a.stIn_.size() / 2 > a.stTailEnd_, (sw + "the slow scene").c_str(), "the stretch is on and holds sound");
        const size_t w = a.w_.load(); pass(150); for (int i = 0; i < 4; ++i) sound(a, kNew);
        check(a.stActive_ && put(a, w).old > a.stSeek_, (sw + "a slow frame of 150 ms").c_str(), "the stretch goes on, nothing is skipped");
    }
    for (int ms : {20, 100, 150, 249, 400}) { // a loaded state, a reset, the end of a rewind
        AudioOut a; const Before b = slowScene(a);
        pass(ms); a.discard();
        const size_t w = a.w_.load(); sound(a, kNew);
        forgotten(a, (sw + "a loaded state after " + std::to_string(ms) + " ms").c_str(), b, w);
    }
    for (int ms : {40, 150, 400}) {
        AudioOut a; const Before b = slowScene(a);
        a.setPaused(true); pass(ms); a.setPaused(false); pass(2);
        const size_t w = a.w_.load(); sound(a, kNew);
        forgotten(a, (sw + "a pause of " + std::to_string(ms) + " ms").c_str(), b, w);
    }
    for (int ms : {250, 600}) for (int way = 0; way < 4; ++way) { // nothing marks it, and fast-forward or slow motion may follow
        AudioOut a; const Before b = slowScene(a);
        for (int i = 0; i < 6; ++i) { pass(ms / 6.0 * (way && ms == 250 ? 2 : 1)); if (i < 5) sound(a, kNew, 0); } // empty writes aren't sound
        const size_t w = a.w_.load();
        const char* names[] = {"normal speed", "fast-forward", "Keep pitch, fast-forward", "Keep pitch, slow motion"};
        for (int i = 0; i < (way ? 8 : 1); ++i) { if (!way) sound(a, kNew); else fast(a, kNew, way == 3 ? 0.5 : 2.0, way > 1); }
        const Put p = put(a, w);
        const std::string n = sw + "a break of " + std::to_string(ms) + " ms, then " + names[way];
        if (!way) forgotten(a, n.c_str(), b, w);
        else check(p.n > 0 && p.old == 0 && std::fabs(p.first - kNew / 32768.0f) < 0.01f && !a.stActive_, n.c_str(), "only new sound, the stretch is off");
    }
    { // fast-forward out of a slow scene ends the stretch the same way
        AudioOut a; const Before b = slowScene(a);
        const size_t w = a.w_.load(); fast(a, kNew, 2.0, false);
        forgotten(a, (sw + "fast-forward while it stretches").c_str(), b, w);
    }
}

static void loadDrain() {
    AudioOut a;
    a.open(kRate);
    a.setPanelRefreshNs(8333333);
    a.stateLoaded();
    check(!a.loadFrames_, "load", "fast output keeps its wait");
    a.slowPath_ = true;
    a.discard();
    check(!a.loadFrames_, "load", "ordinary discard does not arm");
    setenv("N64_AUDIO_LOAD_DRAIN", "0", 1);
    a.stateLoaded();
    check(!a.loadFrames_, "load", "dev switch off");
    unsetenv("N64_AUDIO_LOAD_DRAIN");
    a.stateLoaded();
    check(a.loadFrames_ > 0, "load", "slow mixer armed");
    a.keepAlive();
    check(!a.loadFrames_, "load", "a speed change cancels it");

    // Stand in for the mixer just before a burst. At 20 ms above target the ordinary
    // wait would suppress the positive correction. The stopped test clock has no callback.
    a.target_ = 60 * 96;
    a.w_ = a.lastW_ = a.target_ + 20 * 96;
    a.stateLoaded();
    a.waitForRoom();
    check(a.step_ > a.baseStep_ && a.step_ <= a.baseStep_ * 1.0051, "load", "bounded rate correction");
    check(a.fill() == a.target_ + 20 * 96, "load", "no samples cut");
    a.w_ = a.lastW_ = a.target_;
    for (int i = 1; i < 1500; ++i) a.waitForRoom();
    check(!a.loadFrames_, "load", "normal ceiling restored");
}

// Keep the simulated clock and callbacks still while handing the fake device
// back to the test. Real frames never wait here.
static void settle(AudioOut& a) {
    auto end = std::chrono::steady_clock::now() + std::chrono::seconds(8);
    while (a.recovering_) {
        if (std::chrono::steady_clock::now() > end) std::abort();
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
}

static void blockedDevice() {
    const char* name = "slow open";
    AudioOut a;
    a.open(kRate);
    static std::atomic<bool> opening{false};
    g_beforeOpen = [] {
        opening = true;
        std::this_thread::sleep_for(std::chrono::seconds(5));
    };
    AudioOut::onError(&g_as, &a, AAUDIO_ERROR_TIMEOUT);
    auto start = std::chrono::steady_clock::now();
    a.waitForRoom();
    while (!opening && std::chrono::steady_clock::now() - start < std::chrono::seconds(1))
        std::this_thread::yield();
    check(opening, name, "worker entered open");
    a.setPaused(true);
    a.whilePaused();
    a.setPaused(false);
    for (int i = 0; i < 300; ++i) {
        a.waitForRoom();
        sound(a, kNew);
        a.keepAlive();
        fast(a, kNew, 2, false);
        double fill, target;
        int underruns;
        a.takeStats(true, fill, target, underruns);
        check(a.outputLatencyMs() == -1 && !a.fillMs() && a.occupancyPct() == 100,
              name, "producer and stats skip the recovering device");
    }
    a.setPaused(true);
    check(a.recovering_ && std::chrono::steady_clock::now() - start < std::chrono::seconds(1),
          name, "300 frames finish during a five second open");
    settle(a);
    g_beforeOpen = nullptr;
    check(!g_run && a.stream_, name, "pause during open survives");
    a.setPaused(false);
    pass(10);
    sound(a, kNew);
    check(g_run && a.fillMs() > 0, name, "sound resumes");
}

static void recovery() {
    const char* name = "output recovery";
    {
        AudioOut routes;
        routes.open(kRate);
        routes.setPaused(true);
        for (int i = 0; i < 4; ++i) {
            routes.devicesChanged();
            routes.whilePaused(); settle(routes);
        }
        routes.setPaused(false);
        check(g_run && routes.opens_ == 5 && !routes.retryNs_, name, "routine route changes do not throttle resume");
        routes.close();
    }
    AudioOut a;
    a.setFrameRate(60);
    a.open(kRate);
    for (int i = 0; i < 3; ++i) {
        pass(4);
        a.waitForRoom(); settle(a);
        g_now += 60000000;
        check(a.waitBudgetUs() <= 0, name, "no wait after callbacks stop");
        sound(a, kOld, kRate / 2); // more than the ring can hold
        a.waitForRoom(); settle(a);
        check(a.resumeDrop_, name, "discard the excess on a late callback");
        g_now += 450000000;
        a.waitForRoom(); settle(a);
    }
    check(!g_run && !a.stream_ && a.opens_ == 3, name, "one callback cannot defeat backoff");
    pass(9900);
    a.keepAlive(); settle(a);
    check(!g_run, name, "no early probe");
    pass(101);
    a.waitForRoom(); settle(a);
    check(g_run && a.opens_ == 4, name, "probe after ten seconds");
    a.lost_ = true;
    a.keepAlive(); settle(a);
    check(!g_run, name, "error callback also backs off");
    pass(10001);
    a.keepAlive(); settle(a);
    pass(16000);
    a.lost_ = true;
    a.waitForRoom(); settle(a);
    check(g_run && a.opens_ == 6, name, "prompt recovery after healthy playback");
    a.close();
    g_openResult = -896;
    check(!a.open(kRate), name, "initial Android open failure");
    for (int i = 0; i < 2; ++i) { pass(1001); a.waitForRoom(); settle(a); }
    g_openResult = 0;
    pass(9000);
    a.waitForRoom(); settle(a);
    check(!g_run, name, "failed opens also back off");
    pass(1001);
    a.waitForRoom(); settle(a);
    check(g_run, name, "failed initial open eventually recovers");
    for (int i = 0; i < 5; ++i) {
        g_now += 2100000000LL; // device opens but never asks for sound
        a.keepAlive(); settle(a);
        check(!g_run, name, "silent probe returns to backoff");
        g_now += 10000000000LL;
        a.keepAlive(); settle(a);
        check(g_run, name, "silent probes never disable the watchdog");
    }
    pass(10);
    check(!a.resumeDrop_, name, "sound resumes");
    a.close();
}

// The first frames can bring several frames' sound at once (a start, a loaded state): the smoothed wait must not hold the
// game back below the target for it afterwards.
static void firstLump() {
    for (const double first : {0.0, 0.5, 1.0, 3.0, 6.0}) {
        AudioOut a; a.setFrameRate(60); a.open(kRate);
        a.setPanelRefreshNs(8333333);
        double low = 0;
        for (int i = 0; i < 300; ++i) {
            a.w_ = a.r_.load();                                              // empty: no real wait in the test
            a.lastW_ = (a.w_ + a.cap_ - (size_t)(1600 * (i == 1 ? first : 1))) % a.cap_; // what the frame before wrote
            a.waitForRoom();
            if (i > 1) low = std::min(low, a.excess_);
        }
        check(a.smooth_ && low > -1600, "first frames", "the wait stays above the target after a first lump");
        a.close();
    }
}

int main() {
    firstLump();
    blockedDevice();
    recovery();
    loadDrain();
    // Keep pitch and the plain ways of playing, with the stretch off as in the app.
    const char* ways[] = {"normal speed", "fast-forward", "Keep pitch, fast-forward", "Keep pitch, slow motion", "Keep pitch playing off"};
    const auto play = [](AudioOut& a, int way, int16_t v) {
        if (way == 0) sound(a, v);
        else if (way == 4) { for (int i = 0; i < 6; ++i) fast(a, v, 0.5, true); sound(a, v); }
        else fast(a, v, way == 3 ? 0.5 : 2.0, way > 1);
    };
    for (int cut = 0; cut < 4; ++cut) for (int from = 0; from < 5; ++from) for (int to = 0; to < 4; ++to) {
        const char* cuts[] = {"a loaded state", "a pause of 40 ms", "nothing for 600 ms", "only empty writes for 600 ms"};
        AudioOut a; a.setFrameRate(60); a.open(kRate); a.setKeepPitch(true); a.avgWrite_ = 1600; a.drcI_ = 0.002;
        for (int i = 0; i < 30; ++i) { sound(a, kOld); pass(1000.0 / 60); }
        for (int i = 0; i < 20; ++i) { play(a, from, kOld); pass(1000.0 / 60); }
        const double avg = a.keepPitch_ ? a.stAvg_ : a.avgWrite_;
        if (cut == 0) a.discard();
        else if (cut == 1) { a.setPaused(true); pass(40); a.setPaused(false); pass(2); }
        else for (int i = 0; i < 6; ++i) { pass(100); if (cut == 3) { if (i & 1) sound(a, kNew, 0); else a.writeFast(nullptr, 0, 2.0, 1.0f, i & 2); } }
        const size_t w = a.w_.load();
        for (int i = 0; i < 8; ++i) play(a, to, kNew);
        const Put p = put(a, w);
        const std::string n = std::string(ways[from]) + ", " + cuts[cut] + ", " + ways[to];
        check(p.n > 0 && p.old == 0, n.c_str(), "only new sound");
        check(p.n && std::fabs(p.first - kNew / 32768.0f) < 0.01f, n.c_str(), "from its first sample");
        pass(100); sound(a, kNew); pass(1000); // a new break: back at normal speed
        sound(a, kNew);
        check(!a.keepPitch_ && std::fabs(a.avgWrite_ - avg) < 1, n.c_str(), "the frame wait is as before Keep pitch");
    }
    for (int from = 0; from < 5; ++from) { // a slow frame isn't a break
        AudioOut a; a.setFrameRate(60); a.open(kRate); a.setKeepPitch(true);
        for (int i = 0; i < 50; ++i) { play(a, from, kOld); pass(1000.0 / 60); }
        pass(180); check(!a.startsOver(from == 3 ? 0.5 : 1), ways[from], "a slow frame of 200 ms isn't a break");
    }
    { // slow motion's sound comes further apart: four frames' sound at a time at 20% is 333 ms
        AudioOut a; a.setFrameRate(60); a.open(kRate); a.setKeepPitch(true);
        bool cut = false;
        for (int i = 0; i < 40; ++i) sound(a, kOld), pass(1000.0 / 60);
        for (int i = 0; i < 10; ++i) { for (int k = 0; k < 4; ++k) fast(a, kOld, 0.2, true); pass(4000.0 / 60 / 0.2); cut |= !a.keepPitch_ || a.fresh_ || a.startsOver(0.2); }
        check(!cut, "Keep pitch, 20%", "the time between its sounds isn't a break");
    }
    for (const char* sw : {"N64_AUDIO_STRETCH"}) { g_switch = sw; stretch(); }
    printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
