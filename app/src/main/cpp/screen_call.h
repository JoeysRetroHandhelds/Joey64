// The calls into the GPU driver that hand a picture to the screen, and since when a thread has been in one. They have
// no time limit of their own: a driver that never comes back from vkAcquireNextImageKHR or vkQueuePresentKHR left the
// game screen standing with no message and no way out but a force stop. MainActivity counts (PresentHang.kt).
// A mark goes around the locks such a call waits for too: whoever holds them may be the one that hangs.
#pragma once
#include <atomic>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <android/log.h>
#include "joeylog.h"

namespace screencall {

enum Thread { GAME = 0, PRESENT_LATER = 1, THREADS = 2 };

struct Slot { std::atomic<int64_t> since{0}; std::atomic<const char*> what{""}; };
inline Slot g_slots[THREADS];

inline int64_t nowNs() { timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return (int64_t)t.tv_sec * 1000000000 + t.tv_nsec; }

// For the length of a scope. One inside another (a rebuild from inside an acquire) counts as the outer one.
class Mark {
public:
    Mark(Thread t, const char* what) : s_(g_slots[t]), mine_(s_.since.load(std::memory_order_relaxed) == 0) {
        if (!mine_) return;
        s_.what.store(what, std::memory_order_relaxed);
        s_.since.store(nowNs(), std::memory_order_release);
    }
    ~Mark() { if (mine_) s_.since.store(0, std::memory_order_release); }
    Mark(const Mark&) = delete;
    Mark& operator=(const Mark&) = delete;
private:
    Slot& s_;
    const bool mine_;
};

// Dev N64_SCREEN_HOLD=<acquire|present|rebuild>:<n>:<s>: the n-th such call is held s seconds, 0 for good.
inline void hold(const char* place) {
    static const char* const test = getenv("N64_SCREEN_HOLD");
    if (!test) return;
    const size_t len = strlen(place);
    if (strncmp(test, place, len) != 0 || test[len] != ':') return;
    static std::atomic<long> calls{0};
    char* e = nullptr;
    const long n = strtol(test + len + 1, &e, 10);
    if (++calls != n) return;
    const long s = *e == ':' ? strtol(e + 1, nullptr, 10) : 0;
    joeyLog(ANDROID_LOG_INFO, "joey64host", "screen call: %s %ld held %s (N64_SCREEN_HOLD)", place, n, s ? "for a while" : "for good");
    const int64_t end = nowNs() + s * 1000000000ll;
    while (!s || nowNs() < end) { timespec ts{0, 20000000}; nanosleep(&ts, nullptr); }
    joeyLog(ANDROID_LOG_INFO, "joey64host", "screen call: %s %ld let go after %ld s", place, n, s);
}

}  // namespace screencall
