#include "joeylog.h"
#include "gpu_clock_boost.h"
#include "hitch_monitor.h"
#include <android/log.h>
#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <ctime>
#include <sys/resource.h>

#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64host", __VA_ARGS__)

namespace {
constexpr int64_t kMs = 1000000;
constexpr int64_t kHold = GpuBoostRule::kHold;
constexpr int64_t kResubmit = 25 * kMs; // KGSL drops the constraint 80 ms after the last command
constexpr int64_t kLongHold = 1000 * kMs; // holds this long say in the log what they were for
const char* const kWhy[] = {"", "asleep in present", "asleep in the frame", "by a late picture"};
int64_t clockNs(clockid_t c) { timespec t{}; clock_gettime(c, &t); return (int64_t)t.tv_sec * 1000000000 + t.tv_nsec; }
int64_t mono() { return clockNs(CLOCK_MONOTONIC); }
int clockMhz() {
    long hz = 0;
    if (FILE* f = fopen("/sys/class/kgsl/kgsl-3d0/gpuclk", "r")) { if (fscanf(f, "%ld", &hz) != 1) hz = 0; fclose(f); }
    return (int)(hz / 1000000);
}
}

bool GpuClockBoost::start(pthread_t emu, std::function<unsigned()> lateCount, bool frames) {
    if (thread_.joinable()) return true;
    priority_ = 1; // a ring of its own, or the clock waits for the game's long draw (gpu_clock_pin.cpp); 0 = the kernel's default
    if (const char* e = getenv("N64_PIN_BOOST_PRIO")) priority_ = std::clamp(atoi(e), 0, 15);
    if (!open()) { close(); return false; }
    if (const char* e = getenv("N64_PIN_BOOST_SCALE"); e && atof(e) > 0) scale_ = atof(e);
    if (const char* e = getenv("N64_PIN_BOOST_GPU_PCT"); e && *e) gpuPct_ = atoi(e);
    if (const char* e = getenv("N64_PIN_BOOST_LOOK_MS"); e && atof(e) > 0) look_ = (int64_t)(std::clamp(atof(e), 1.0, 14.0) * kMs);
    if (frames) LOGI("GPU clock boost: holds of %d ms, first look %.1f ms into a frame, heavy from %d%% of a frame", (int)(kHold / kMs), look_ / 1e6, gpuPct_);
    emu_ = emu; lateCount_ = std::move(lateCount); quit_ = false; frames_ = frames;
    thread_ = std::thread([this] { loop(); });
    return true;
}

void GpuClockBoost::stop() {
    if (!thread_.joinable()) return;
    { std::lock_guard<std::mutex> lk(m_); quit_ = true; }
    cv_.notify_all();
    thread_.join();
    close();
}

void GpuClockBoost::speedFrame(double fps, unsigned waits) {
    if (speed_.frame(mono(), fps, waits)) { nSpeed_.fetch_add(1, std::memory_order_relaxed); cv_.notify_all(); }
}

void GpuClockBoost::frameStart() {
    const int64_t t = mono();
    lastFrame_.store(t, std::memory_order_relaxed);
    frameAt_.store(t, std::memory_order_release);
}

void GpuClockBoost::frameEnd(double runMs, double waitMs, double frameMs, double gpuMs) {
    if (gpuMs > mostMs_.load(std::memory_order_relaxed)) mostMs_.store((float)gpuMs, std::memory_order_relaxed);
    if (gpuMs > 0 && gpuMs * 100 >= gpuPct_ * frameMs) heavyAt_.store(mono(), std::memory_order_relaxed);
    const unsigned i = gpuAt_.load(std::memory_order_relaxed);
    gpu_[i % kGpu].store((float)gpuMs, std::memory_order_relaxed);
    gpuAt_.store(i + 1, std::memory_order_release);
    frameAt_.store(0, std::memory_order_release);
    if (held_.load(std::memory_order_relaxed) && waitMs >= 1.0 && runMs + waitMs * (scale_ - 1) >= 0.85 * frameMs) {
        keepUntil_.store(mono() + kHold, std::memory_order_relaxed);
        kept_.fetch_add(1, std::memory_order_relaxed);
    }
}

std::string GpuClockBoost::gpuText() const {
    std::string s;
    const unsigned n = gpuAt_.load(std::memory_order_acquire);
    for (unsigned k = n > 8 ? n - 8 : 0; k < n; ++k) { char b[16]; snprintf(b, sizeof b, " %.1f", gpu_[k % kGpu].load(std::memory_order_relaxed)); s += b; }
    return s;
}

// 1: asleep in present, 2: asleep in the frame's own work, 0: neither (or waiting for sound, a save, the next slot).
int GpuClockBoost::asleepWhere(int64_t now, int64_t frame) {
    if (!frame || now - frame < look_) return 0;
    auto act = [] { return hitch::g_emu.act.load(std::memory_order_acquire); };
    const uint32_t a = act();
    if (a != hitch::RUN && a != hitch::PRESENT) return 0;
    clockid_t cpu;
    if (pthread_getcpuclockid(emu_, &cpu)) return 0;
    const int64_t c0 = clockNs(cpu), t0 = mono();
    std::this_thread::sleep_for(std::chrono::microseconds(a == hitch::PRESENT ? 2500 : 1000));
    const int64_t c1 = clockNs(cpu), t1 = mono();
    if (frameAt_.load(std::memory_order_acquire) != frame || act() != a) return 0;
    if (c1 - c0 > (t1 - t0) / 5) return 0; // it ran: the CPU's work, not a wait
    return a == hitch::PRESENT ? 1 : 2;
}

void GpuClockBoost::loop() {
    setpriority(PRIO_PROCESS, 0, -10); // late here is a late picture there
    int64_t until = 0, since = 0, sent = 0;
    int why = 0; // why the hold that runs was started
    int64_t leftAlone = 0; // the last frame whose wait in present started nothing
    // DEV (N64_PIN_BOOST_LOG=1): each start, with the clock before it and what it was over the next 80 ms.
    const char* logEnv = getenv("N64_PIN_BOOST_LOG");
    const bool logStarts = logEnv && *logEnv == '1';
    int64_t watchFrom = 0;
    std::string watched;
    int watchLast = 0;
    auto over = [&](int64_t now, const char* how) {
        heldNs_.fetch_add(now - since, std::memory_order_relaxed);
        if (now - since >= kLongHold)
            LOGI("GPU clock boost: held %.1f s, started %s, kept by %u frames' GPU waits%s", (now - since) / 1e9, kWhy[why],
                 kept_.load(std::memory_order_relaxed), how);
    };
    unsigned failed = 0, late = lateCount_ ? lateCount_() : 0;
    std::unique_lock<std::mutex> lk(m_);
    while (!quit_) {
        lk.unlock();
        int64_t now = mono();
        const bool on = on_.load(std::memory_order_relaxed);
        const int64_t frame = frameAt_.load(std::memory_order_acquire), last = lastFrame_.load(std::memory_order_relaxed);
        const unsigned n = lateCount_ ? lateCount_() : 0;
        if (on && frames_ && !since) {
            // One gate for both: a late picture is noticed in the running frame or just after the last one.
            const bool ok = rule_.frameOk(now, last);
            why = ok ? asleepWhere(now, frame) : 0;
            if (ok && !why && n != late) why = 3;
            const int64_t heavy = heavyAt_.load(std::memory_order_relaxed);
            if ((why == 3 && !GpuBoostRule::lateCounts(now, heavy)) || (why == 1 && !rule_.presentCounts(heavy))) {
                if (logStarts && (why == 3 || leftAlone != last)) LOGI("GPU clock boost not started, why %d: GPU ms%s", why, gpuText().c_str());
                if (why == 3 || leftAlone != last) nLight_.fetch_add(1, std::memory_order_relaxed); // a wait is seen every 3 ms
                if (why == 1) leftAlone = last;
                why = 0;
            }
            now = mono();
            if (why) {
                rule_.start(now, last, (GpuBoostRule::Why)why);
                until = now + kHold; since = now; keepUntil_.store(0, std::memory_order_relaxed);
                kept_.store(0, std::memory_order_relaxed);
                why_.store(why, std::memory_order_relaxed); since_.store(now, std::memory_order_relaxed);
                held_.store(true, std::memory_order_relaxed);
                if (logStarts) {
                    watchFrom = now; watchLast = clockMhz();
                    char b[96];
                    snprintf(b, sizeof b, "why %d, %.1f ms into the frame, %d MHz", why, frame ? (now - frame) / 1e6 : 0.0, watchLast);
                    watched = b; watched += ", GPU ms" + gpuText();
                }
                (why == 1 ? nPresent_ : why == 2 ? nFrame_ : nBehind_).fetch_add(1, std::memory_order_relaxed);
            }
        }
        late = n; // one shown late while the clock was up isn't the clock's
        if (since) {
            until = std::max(until, keepUntil_.load(std::memory_order_relaxed));
            if (!on || now >= until) {
                over(now, on ? "" : ", ended early");
                since = 0; rule_.end(now, heavyAt_.load(std::memory_order_relaxed)); held_.store(false, std::memory_order_relaxed);
            }
        }
        // One command stream for both reasons. A speed request never sets held_
        // or keepUntil_, so a long frame cannot renew the speed deadline.
        const int64_t speedUntil = speed_.deadline();
        const bool speed = on && now < speedUntil;
        if ((since || speed) && now - sent >= kResubmit) {
            sent = now;
            if (!submit() && ++failed == 1) LOGI("GPU clock boost: submit failed");
        }
        if (watchFrom) {
            if (const int c = clockMhz(); c != watchLast) {
                watchLast = c;
                char b[48];
                snprintf(b, sizeof b, ", %d after %.1f ms", c, (mono() - watchFrom) / 1e6);
                watched += b;
            }
            if (now - watchFrom > 80 * kMs) { LOGI("GPU clock boost start: %s, GPU ms then%s", watched.c_str(), gpuText().c_str()); watchFrom = 0; }
        }
        // The next look: 9 (look_), 13 and 15 ms into a frame, and every 3 ms while one runs over; on hold, the next command.
        // One that lands early in the next frame finds nothing there: a present asleep that soon mostly ends in time.
        int64_t next = now + 100 * kMs;
        if (watchFrom) next = now + kMs;
        else if (since) next = std::min(sent + kResubmit, until);
        else if (on && frames_ && last && now - last < 100 * kMs) {
            const int64_t in = now - last;
            next = in < look_ ? last + look_ : in < look_ + 4 * kMs ? last + look_ + 4 * kMs : frame ? now + 3 * kMs
                 : in < 15 * kMs ? last + 15 * kMs : now + 5 * kMs;
        }
        if (speed) next = std::min(next, std::min(speedUntil, sent + kResubmit));
        const int64_t wait = std::max<int64_t>(next - now, kMs / 2);
        lk.lock();
        cv_.wait_for(lk, std::chrono::nanoseconds(wait), [&] { return quit_ || speed_.deadline() > speedUntil; });
    }
    if (since) over(mono(), ", ended with the game");
}

std::string GpuClockBoost::take() {
    const unsigned a = nPresent_.exchange(0), b = nFrame_.exchange(0), c = nBehind_.exchange(0);
    const int64_t h = heldNs_.exchange(0);
    char on[128] = "";
    if (held_.load(std::memory_order_relaxed))
        snprintf(on, sizeof on, "held on for %.1f s, started %s, kept by %u frames' GPU waits", (mono() - since_.load(std::memory_order_relaxed)) / 1e9,
                 kWhy[why_.load(std::memory_order_relaxed)], kept_.load(std::memory_order_relaxed));
    char light[64] = "";
    const float most = mostMs_.exchange(0);
    if (const unsigned l = nLight_.exchange(0)) snprintf(light, sizeof light, "%u left alone (%.1f ms GPU work at most)", l, most);
    const unsigned speed = nSpeed_.exchange(0);
    if (!(a | b | c | speed) && !h) return *on && *light ? std::string(on) + ", " + light : *on ? on : light;
    char slow[64] = "";
    if (speed) snprintf(slow, sizeof slow, ", %u slow seconds requested 500 ms", speed);
    char s[416];
    snprintf(s, sizeof s, "%u started (asleep in present %u, in the frame %u, picture late %u), %.0f ms held in the ended ones%s%s%s%s%s", a + b + c, a, b, c,
             h / 1e6, *on ? ", " : "", on, *light ? ", " : "", light, slow);
    return s;
}
