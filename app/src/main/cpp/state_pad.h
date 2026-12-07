#pragma once
#include <cstddef>

// Every buffer handed to retro_unserialize keeps spare room after its end. The Thor's libc memcpy (memcpy_opt, a
// vendor copy) reads past the end of its source: a state whose last byte was the last byte of its mapping crashed in
// the core's final copy of the state (report 1219, SIGSEGV at the first byte after a scudo secondary mapping). The
// core reads exactly to the end, so the room is never read for real.
constexpr size_t kStatePad = 4096;

/** v.resize(n) with kStatePad bytes of capacity after it. Capacity moves with swap(), so buffers swapped around keep it. */
template <class V>
inline void sizeState(V& v, size_t n) {
    if (v.capacity() < n + kStatePad) v.reserve(n + kStatePad);
    v.resize(n);
}
