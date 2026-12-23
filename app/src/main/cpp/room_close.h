#pragma once
#include <algorithm>
#include <chrono>

// UDP send completion cannot prove delivery. Keep serving input requests until
// peers leave via TCP or the existing 400 ms grace period expires.
class RoomClose {
    using Clock = std::chrono::steady_clock;
    Clock::time_point deadline{};
    unsigned pending = 0;
public:
    bool closing = false;
    void begin(unsigned remoteMask, Clock::time_point now) {
        closing = true;
        pending = remoteMask;
        deadline = now + std::chrono::milliseconds(400);
    }
    void left(int player) { pending &= ~(1u << player); }
    int pollMs(int normal, Clock::time_point now) const {
        if (!closing) return normal;
        if (!pending || now >= deadline) return 0;
        return std::min(normal, (int)std::chrono::ceil<std::chrono::milliseconds>(deadline - now).count());
    }
};
