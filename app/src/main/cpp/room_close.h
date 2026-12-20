#pragma once
#include <algorithm>
#include <chrono>

// Room-thread only. UDP has no delivery acknowledgement. Allow a second status
// reply per remote player for loss, but never wait indefinitely for a silent peer.
class RoomClose {
    using Clock = std::chrono::steady_clock;
    Clock::time_point deadline{};
    unsigned pending = 0, once = 0;
public:
    bool closing = false;
    void begin(unsigned remoteMask, Clock::time_point now) {
        closing = true;
        pending = remoteMask;
        deadline = now + std::chrono::milliseconds(400);
    }
    void sent(int player) {
        if (player < 0 || player >= 4) return;
        unsigned bit = 1u << player;
        pending &= ~(once & bit);
        once |= bit;
    }
    void left(int player) { pending &= ~(1u << player); }
    int pollMs(int normal, Clock::time_point now) const {
        if (!closing) return normal;
        if (!pending || now >= deadline) return 0;
        return std::min(normal, (int)std::chrono::ceil<std::chrono::milliseconds>(deadline - now).count());
    }
};
