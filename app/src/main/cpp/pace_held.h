#pragma once
// Timed pacing: is the time the game is behind its picture slots time it can't make up?
// After a long frame the next slots are the old ones, so a game with time to spare catches up (vk_context.cpp, Catch-up).
// But the speed cap drops its own debt after 50 ms, and the audio ring may be full: then one of them holds every frame at
// the game's rate while the slots stay behind, 0.35 ms less a frame. On its way back the picture crosses the compositor's
// deadline, two land on one refresh and every other one is never shown (Retroid Pocket 5, Paper Mario with interpolation:
// up to 13 in a row after a 50 ms frame). So: two frames in a row that couldn't sleep, were held by the cap or the
// audio, and still started more than half a refresh late for their slot, aim from now. That costs one repeated refresh, so not
// for less: at 1 ms late it showed as many still refreshes as it saved. Used with generated pictures only: without them it
// changed nothing that could be seen (F-Zero X, 60 pictures a second).
namespace pace {
struct Held {
    static constexpr double kHeldMs = 0.3;
    int n = 0;
    // slept: the frame before this one slept for its slot. heldMs: this frame's wait for the audio and the speed cap.
    // lateMs: how far past its slot's start this frame begins, limitMs: half a refresh. True: aim from now.
    bool add(bool slept, double heldMs, double lateMs, double limitMs, int frames = 2) {
        // In a row: a frame that isn't one of them, or the rule being off, starts the count over.
        if (frames <= 0 || slept || !(heldMs > kHeldMs && lateMs > limitMs)) { n = 0; return false; }
        if (++n < frames) return false;
        n = 0;
        return true;
    }
};
}
