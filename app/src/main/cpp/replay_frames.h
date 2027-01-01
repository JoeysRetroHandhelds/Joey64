#pragma once
#include <cstdint>

// Only a complete replay replaces the current save. A refused frame has not
// advanced the core, so later snapshots would also be labelled incorrectly.
template<class Run>
bool replayFrames(uint32_t from, uint32_t until, Run run) {
    while (static_cast<int32_t>(from - until) < 0) {
        if (run(from) < 0) return false;
        ++from;
    }
    return from == until;
}
