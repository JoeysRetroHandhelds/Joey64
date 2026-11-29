#include "host_events.h"
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <mutex>

namespace HostEvents {
namespace {
std::atomic<uint64_t> g_seq[Count];
std::atomic<int> g_waiters{0};
std::mutex g_m;
std::condition_variable g_cv;
}

void bump(Kind k) {
    if (k < 0 || k >= Count) return;
    g_seq[k].fetch_add(1);
    // Frame bumps every frame: the lock and notify only while someone waits.
    if (g_waiters.load() > 0) {
        { std::lock_guard<std::mutex> lk(g_m); }
        g_cv.notify_all();
    }
}

uint64_t seq(Kind k) { return (k < 0 || k >= Count) ? 0 : g_seq[k].load(); }

uint64_t wait(Kind k, uint64_t until, int timeoutMs) {
    if (k < 0 || k >= Count) return 0;
    std::unique_lock<std::mutex> lk(g_m);
    g_waiters.fetch_add(1);
    g_cv.wait_for(lk, std::chrono::milliseconds(timeoutMs < 0 ? 0 : timeoutMs), [&] { return g_seq[k].load() >= until; });
    g_waiters.fetch_sub(1);
    return g_seq[k].load();
}
}
