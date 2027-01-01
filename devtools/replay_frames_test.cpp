// Host regression for preemptive and netplay rollback. A zero-duration frame ran.
#include "../app/src/main/cpp/replay_frames.h"
#include <cassert>
#include <initializer_list>
#include <cstdio>

int main() {
    int cases = 0;
    for (uint32_t base : {0u, 200u, UINT32_MAX - 1u}) {
        for (int count = 0; count <= 32; ++count) {
            for (int refuse = 0; refuse <= count; ++refuse) {
                const int kept = 100;
                int save = 0, calls = 0;
                bool complete = replayFrames(base, base + count, [&](uint32_t frame) {
                    assert(frame == base + calls);
                    save = ++calls;
                    return calls - 1 == refuse ? -1.0 : 0.0;
                });
                if (!complete) save = kept;
                assert(complete == (refuse == count));
                assert(save == (refuse == count ? count : kept));
                assert(calls == (refuse == count ? count : refuse + 1));
                ++cases;
            }
        }
    }
    assert(!replayFrames(5, 4, [](uint32_t) { assert(false); return 0; }));
    std::printf("%d replay cases passed\n", cases + 1);
}
