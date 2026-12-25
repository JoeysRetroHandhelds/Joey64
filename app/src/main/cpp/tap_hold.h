// Which buttons a poll shows the game, from what happened since the last one. One port, 16 buttons, no Android in it:
// devtools/tap_hold_test.cpp runs it on a PC.
//
// A tap no poll saw down (pressed and let go between two polls: adb's key presses, a touch tap) is held for kMinTapPolls
// polls: some games (Pokemon Snap's tutorial) ignore a press that is visible for a single frame. A press the poll sees
// down is held for at least minPress polls and then follows the button: a hold of 4 for every press made a quick tap of
// jump a full hop in Smash Remix (player, 2026-12-05: short hops need jump let go within the jump squat).
// A button pressed again while the game still sees the press before it (a fast double tap: the first one's hold isn't
// over, or it was let go and pressed between two polls) shows one released poll first, so the game gets two presses, not
// one long one (measured 2026-12-24 in Smash: taps of 10 ms, 20 ms apart, lost 99% before). Such a second press comes a
// poll or so later than it was made; a single press is shown exactly as before. A release shorter than kBounceMs is the
// switch bouncing, not a second press.
#pragma once
#include <atomic>
#include <cstdint>

struct TapHold {
    static constexpr int kMinTapPolls = 4;
    static constexpr int kBounceMs = 8;

    // The emulation thread, once a poll. [taps]: pressed since the last poll; [forget]: presses taken back (LidTouch);
    // [down]: held now; [bounced]: of [taps], those that were let go for less than kBounceMs. Returns the buttons shown.
    int poll(int taps, int forget, int down, int bounced, int minPress, bool again) {
        const int gap = again ? (taps & ~bounced & shown) & ~forget : 0;
        taps = (taps & ~gap) | later;
        int held = 0;
        for (int i = 0; i < 16; ++i) {
            const int b = 1 << i;
            // Still down: shown as long as it's held, at least minPress polls; already let go: kMinTapPolls.
            if (taps & b) hold[i] = (down & b) ? minPress : kMinTapPolls;
            if ((forget | gap) & b) hold[i] = 0;
            if (hold[i] > 0) { --hold[i]; held |= b; }
        }
        later = gap;
        shown = (down | held) & ~gap;
        return shown;
    }

private:
    int hold[16] = {}, shown = 0, later = 0;
};

// The UI side of one port: presses and their releases as they come, taken by the emulation thread at its next poll.
struct TapEdges {
    std::atomic<int> taps{0}, bounced{0};
    // [mask]: the buttons down from now on, [was]: before; [nowMs]: any clock that only goes forward.
    void change(int was, int mask, int64_t nowMs) {
        const int down = mask & ~was, up = was & ~mask;
        int quick = 0;
        for (int i = 0; i < 16; ++i) {
            const int b = 1 << i;
            if (up & b) upAt[i].store(nowMs, std::memory_order_relaxed);
            if ((down & b) && nowMs - upAt[i].load(std::memory_order_relaxed) < TapHold::kBounceMs) quick |= b;
        }
        if (!down) return;
        // A press after a real release since the last poll counts as one, whatever bounced before or after it.
        const int real = down & ~quick, seen = taps.load();
        bounced |= quick & ~seen;
        bounced &= ~real;
        taps |= down;
    }

private:
    std::atomic<int64_t> upAt[16] = {{-1000}, {-1000}, {-1000}, {-1000}, {-1000}, {-1000}, {-1000}, {-1000},
                                     {-1000}, {-1000}, {-1000}, {-1000}, {-1000}, {-1000}, {-1000}, {-1000}};
};
