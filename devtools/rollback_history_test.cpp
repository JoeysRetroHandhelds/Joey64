// g++ -std=c++17 -I app/src/main/cpp devtools/rollback_history_test.cpp -o rollback_history_test
#include "rollback_history.h"
#include <array>
#include <cassert>
#include <cstdio>

struct Slot {
    uint32_t frame;
    bool ok;
    uint32_t np[5];
};

template<unsigned N>
void check() {
    std::array<Slot, N> ring{};
    const uint32_t frame = 30 + N;
    Slot& outgoing = ring[frame % N];
    outgoing = {30, true, {31, 31, 0, 0, 30}};
    const uint32_t count = frame + 1;
    auto mark = [=](uint32_t* p) {
        p[0] = p[1] = count;
        p[2] = p[3] = 0;
        p[4] = frame;
    };
    uint32_t need[4] = {count, count - 1, 0, 0};
    auto ready = [&]() { return rollback::canAdvance(ring, frame, need, mark); };
    assert(!ready()); // only the state about to be replaced can undo the guess
    need[1] = count;
    assert(ready()); // the missing input arrived during the wait
    assert(outgoing.ok && outgoing.frame == 30); // still available for a correction
    outgoing.ok = false;
    outgoing.frame = frame;
    mark(outgoing.np);
    assert(ready());
    assert(rollback::floorCounts(ring, frame) == outgoing.np);
    for (unsigned player = 0; player < 4; ++player) {
        --need[player]; // also exercise count wrap
        assert(!ready());
        Slot& kept = ring[(frame - 1) % N];
        kept = {frame - 1, true, {count, count, 0, 0, 0}};
        assert(!ready()); // saved after the prediction
        kept.np[player] = need[player];
        assert(ready());
        assert(rollback::floorCounts(ring, frame) == kept.np);
        kept.frame = frame - N - 1;
        assert(!ready()); // stale state
        ++need[player];
    }
    outgoing.ok = true;
    Slot& prior = ring[(frame - 2) % N];
    prior = {frame - 2, true, {count - 2, count - 2, 0, 0, 0}};
    assert(rollback::floorCounts(ring, frame) == prior.np);
}

int main() {
    check<25>();
    check<30>();
    std::puts("Rollback history checks passed");
}
