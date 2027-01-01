#pragma once
#include <cstdint>

namespace rollback {

// Called before replacing this frame's slot. A wrong guess already reported by
// the core is handled before the replacement and can still use that slot.
template<class Ring, class Mark>
bool canAdvance(const Ring& ring, uint32_t frame, const uint32_t* need, Mark mark) {
    for (const auto& s : ring) {
        if (&s == &ring[frame % ring.size()] || !s.ok || frame - s.frame >= ring.size()) continue;
        bool before = true;
        for (int p = 0; p < 4; ++p)
            if (int32_t(s.np[p] - need[p]) > 0) before = false;
        if (before) return true;
    }

    // Saves can be refused for an entire ring. rb_need returns the current
    // count for each player with no outstanding prediction. In that case
    // pumping the room cannot help. Only running the frame can yield a save.
    uint32_t current[5];
    mark(current);
    for (int p = 0; p < 4; ++p)
        if (need[p] != current[p]) return false;
    return true;
}

// rbTake records counts even on a refused save. With no usable state,
// publishing those counts prevents the core guessing past a missing input
// on the strength of a state that has already been overwritten.
template<class Ring>
const uint32_t* floorCounts(const Ring& ring, uint32_t frame) {
    const auto* oldest = &ring[frame % ring.size()];
    for (const auto& s : ring) {
        if (!s.ok || frame - s.frame >= ring.size()) continue;
        if (!oldest->ok || int32_t(s.frame - oldest->frame) < 0) oldest = &s;
    }
    return oldest->np;
}

} // namespace rollback
