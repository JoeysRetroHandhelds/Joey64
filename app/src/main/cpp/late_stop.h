#pragma once
// A game that's quit while the core still compiles a shader: the core ends once the driver is done with the one in hand
// (several seconds on a Mali-G52), longer than stop() waits. That core isn't stuck: it closes by itself, so the process
// needn't end for it. Pure rule, tested by devtools/late_stop_test.cpp.
#include <cstdint>

struct LateStop {
    enum Left { Ended = 0, Closing = 1, Stuck = 2 };
    static constexpr int64_t LIMIT_MS = 30000; // from the quit: a driver that never comes back
    static constexpr int64_t REST_MS = 3000;   // after the last compile: what the core itself needs to close

    // compiles: joey64_rdp_compiling (running in the low 16 bits, finished above), or -1 on an older core.
    void begin(int64_t now, int64_t compiles) {
        from = now;
        busyAt = -1;
        seen = compiles;
        note(now, compiles);
    }
    void note(int64_t now, int64_t compiles) {
        if (compiles < 0) return;
        if ((compiles & 0xffff) || compiles != seen) busyAt = now;
        seen = compiles;
    }
    Left left(int64_t now, bool ended) const {
        if (ended) return Ended;
        return busyAt >= 0 && now - busyAt < REST_MS && now - from < LIMIT_MS ? Closing : Stuck;
    }

private:
    int64_t from = 0, busyAt = -1, seen = -1;
};
