// screen_recover.h: what follows a screen call that failed with anything but the results that have an answer of their own (out
// of date, a lost surface, a lost GPU). They were only logged, so with a driver that keeps giving one the picture stayed still
// until the game was started again. No Vulkan here: checked by devtools/screen_recover_test.cpp.
#pragma once
#include <algorithm>
#include <cstdint>
#include <cstdlib>

namespace screenrecover {

// The first failure makes the swapchain again at once. After more of them within 10 s the window has none for 0.25 s, and
// from the ninth on for 0.5, 1, 2 and at most 4 s: a driver that never recovers costs no more than a try every 4 s. The game
// stands still meanwhile, as it does without a window.
class Backoff {
public:
    // True: make it again now. False: drop it, mayTry() says when the next one may be made.
    bool failed(int64_t now) {
        if (run_ && now - last_ > kQuietNs) run_ = 0;
        last_ = now;
        if (++run_ == 1) { next_ = now; return true; }
        next_ = now + std::min<int64_t>(kFirstNs << std::clamp(run_ - 8, 0, 8), kMostNs);
        return false;
    }
    bool mayTry(int64_t now) const { return now >= next_; }
    int run() const { return run_; }

private:
    static constexpr int64_t kFirstNs = 250000000, kMostNs = 4000000000, kQuietNs = 10000000000;
    int run_ = 0;
    int64_t last_ = 0, next_ = 0;
};

// Dev: "<n>:<result>/<n>-<m>:<result>/...": what call [n] (or [n] to [m]) gives instead of [real].
inline int forced(const char* list, long call, int real) {
    for (const char* p = list; p && *p;) {
        char* e = nullptr;
        const long from = strtol(p, &e, 10);
        if (e == p) break;
        const long to = *e == '-' ? strtol(e + 1, &e, 10) : from;
        if (*e != ':') break;
        const int give = (int)strtol(e + 1, &e, 10);
        if (call >= from && call <= to) return give;
        p = *e == '/' ? e + 1 : nullptr;
    }
    return real;
}

} // namespace screenrecover
