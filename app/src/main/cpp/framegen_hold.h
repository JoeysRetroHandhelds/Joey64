#pragma once
#include <cstdint>

// Frame generation: does this game finish its pictures early enough to show generated ones before its swap (no delay),
// or does the real picture have to wait a little for them? Decided from the last 32 pictures, one step at a time:
// hold when most were on screen for two slots or more and half of them or fewer were ready early (a mix shows uneven
// motion); back once nearly all are ready early again. A stretch at the screen's rate changes nothing: with no refresh to fill, the hold delays
// nothing. 300 pictures of a mix that is mostly at the screen's rate (GoldenEye, 48 fps) end the hold: it could never see 28 early there.
struct FramegenHold {
    uint32_t slow = 0, early = 0;
    unsigned seen = 0, switches = 0, mixed = 0;
    bool hold = false;

    // One new picture of the game: how many of the screen's slots (two a refresh at 120) the one before it was up, and whether it was handed over ahead of its swap.
    // True when the choice changed.
    bool picture(unsigned slots, bool wasEarly) {
        slow = slow << 1 | (slots >= 2 && slots <= 12);
        early = early << 1 | (wasEarly ? 1u : 0u);
        if (seen < 32) ++seen;
        if (seen < 32) return false;
        const int s = __builtin_popcount(slow), e = __builtin_popcount(slow & early);
        mixed = hold && s && s < 16 ? mixed + 1 : 0;
        const bool now = hold ? e < 28 && mixed < 300 : s >= 24 && e <= 16;
        if (now == hold) return false;
        hold = now;
        mixed = 0;
        seen = 0;       // a full window before the next change
        ++switches;
        return true;
    }
    void reset() { *this = {}; }
};

// Frame generation: does it fill this game at all? Off when fewer than half of the refreshes between the game's pictures got a generated
// one, over two windows of 300 refreshes in a row (one alone may be the start, or the hold being chosen); a game it cannot fill then runs
// as without it, with no delay and no cost. Tried again after a minute, then 2, 4 and 8, and only while the game draws at a steady rate with
// refreshes to fill, so a menu does not decide for the whole game. A game that draws 60 by itself (only120) leaves none empty and always has
// a half to fill at 120: there a steady rate is enough. A try that fills again starts over at a minute.
// Off too when the game itself falls behind (paced): on a weak GPU the generated pictures took so long that Cruis'n USA ran at a third of its
// speed, every refresh filled. A new try there costs seconds of slow motion, so there is one, after eight minutes and only at full speed.
// At 120 it goes down to 60 first, and sooner than it goes off: that costs little if it was wrong. For the rest of the play, but for a game that was only
// not filled at 120: once 60 is filled for two windows, 120 is tried again, then after 1, 2, 4 and 8 minutes. Tony Hawk's Pro Skater 2 has only flat
// pictures until its first level, nothing to fill, and is filled at 120 from there.
// A game that draws 60 by itself (its 60 fps setting is on) has nothing to fill at 60: only120 turns it off instead.
struct FramegenFill {
    enum Why : unsigned { None, Waits, Behind, Unfilled };
    bool two = false;           // set by the host: two pictures a refresh now
    bool only120 = false;       // set by the host
    unsigned down = None;       // why 120 became 60 in this play
    unsigned good = 0, tries120 = 0, wait120 = 0;     // at 60 since it was not filled at 120: filled windows in a row, tries, and until the next
    void to60(Why why) {
        if (only120) { tooHeavy(); return; }
        down = why; two = false; tries = 0; good = 0; clear();
        if (why == Unfilled && tries120) wait120 = firstWait << (tries120 < 4 ? tries120 - 1 : 3);
    }
    void tooHeavy() { off = behind = true; atSpeed = false; wait = firstWait * 8; ++behinds; clear(); }
    unsigned firstWait = 3600;
    bool off = false;
    unsigned up = 0, lastReal = 0, lastMade = 0, seen = 0, slots = 0, spare = 0, made = 0, bad = 0, wait = 0, tries = 0;
    bool dry = false;
    unsigned tailSpare = 0, tailMade = 0;
    uint32_t slow = 0;
    bool behind = false, atSpeed = false;       // off because the game fell behind; the last stretch while off ran at full speed
    unsigned frames = 0, late = 0, behinds = 0, gaps = 0;
    int64_t from = 0, last = 0, lastGap = 0;

    // Every frame of normal play, at its time: 120 frames (or 3 s of them, 2.2 at 120) that took over 30% longer than the game's rate, three times in a row, are too
    // slow; over 4% longer, six times; over 2.5%, which is still sound that breaks up, twelve. 120 at full speed take one of the twelve steps back.
    // With two pictures a refresh eight steps are enough. A gap over 250 ms (loading, a compile) is left out of the stretch, which goes on after it
    // (it used to start over: 107 ms frames with one of 267 ms every 30, Diddy Kong Racing at 4x on a Mali-G52, never made a whole stretch);
    // eight of them less than a second apart are no loading but the game at a few frames a second (a 30 fps game's drawn frames; the others are shorter), a stretch far too slow. True when it turned off or went to 60.
    bool paced(int64_t now, double hz) {
        const bool gap = last && now - last > 250000000 && now - last < 2000000000;
        if (gap) { ++gaps; lastGap = now; }
        else if (now - lastGap > 1000000000) gaps = 0;
        if (hz >= 1 && gaps == 8) {
            gaps = 0;
            from = last = now; frames = 0; atSpeed = false;
            if (off) { late = 0; return false; }
            late += 4;
            return tooLate();
        }
        if (!last || now - last >= 2000000000 || hz < 1) { from = last = now; frames = 0; return false; }
        if (gap) { from += now - last; last = now; return false; }
        last = now;
        if (++frames < 120 && (frames < 30 || now - from < (two ? 2200000000ll : 3000000000ll))) return false;
        const double took = double(now - from) * hz / (1e9 * frames);
        const bool tooSlow = took > 1.025;
        from = now; frames = 0;
        atSpeed = !tooSlow;
        if (off) late = 0;
        else if (tooSlow) late += took > 1.3 ? 4 : took > 1.04 ? 2 : 1;
        else if (late) --late;
        return tooLate();
    }
    bool tooLate() {
        if (late < (two ? 8u : 12u)) return false;
        if (two) to60(Behind);
        else tooHeavy();
        return true;
    }
    // Every refresh of normal play: the pictures the screen takes a refresh (2 at 120), and the real and generated ones shown so far.
    // True when the choice changed.
    bool refresh(unsigned perRefresh, unsigned real, unsigned generated) {
        ++up;
        if (wait) --wait;
        if (wait120) --wait120;
        if (real == lastReal) return false;
        const unsigned u = up, pics = real - lastReal, gen = generated - lastMade;
        up = 0; lastReal = real; lastMade = generated;
        slow = slow << 1 | (u >= (only120 && off && !behind ? 1u : 2u) && u <= 6);
        if (seen < 32) ++seen;
        if (off) {
            if (wait || seen < 32 || __builtin_popcount(slow) < 24 || (behind && (behinds > 1 || !atSpeed))) return false;
            off = behind = false;
            clear();
            return true;
        }
        if (u > 6) return false;                    // loading, or a still picture: nothing to judge
        const unsigned n = u * perRefresh;
        // Native graphics validation can take the whole first window. If the first
        // generated picture arrives in the second, judge one full window after it.
        // No output at all still times out as before. Speed checks are independent.
        if (gen && generated == gen && bad) bad = 0;
        if (only120 && two && slots >= 180 * perRefresh) {
            tailSpare += n > pics ? n - pics : 0;
            tailMade += gen;
        }
        slots += n;
        spare += n > pics ? n - pics : 0;
        made += gen;
        if (slots < 300 * perRefresh) return false;
        if (spare * 10 >= slots) {                  // fewer than a tenth to fill: a game at the screen's rate, nothing to judge
            if (made * 2 < spare) {
                // A static stretch can end partway through the second window. If the last
                // two seconds filled at least half the gaps, judge one full window
                // of moving pictures before stopping. Two empty windows still stop as usual.
                if (!(only120 && two && dry && tailMade >= 60 && tailMade * 2 >= tailSpare)) ++bad;
                good = 0;
            } else { bad = tries = 0; ++good; }
        }
        dry = made == 0;
        tailSpare = tailMade = 0;
        slots = spare = made = 0;
        if (down == Unfilled && good >= 2 && !wait120) {
            down = None;
            ++tries120;
            clear();
            return true;
        }
        if (bad < 2) return false;
        if (two && !only120) { to60(Unfilled); return true; }
        off = true;
        wait = firstWait << (tries < 3 ? tries : 3);
        ++tries;
        clear();
        return true;
    }
    // Every frame. pair: the screen can take two pictures a refresh of the game now (120 Hz, on its grid, normal speed). A game that draws 60 by itself
    // has nothing to fill without that: true, nothing is to be made or judged until it can again.
    bool idle(bool pair, unsigned real, unsigned generated) {
        if (!only120 || pair) return false;
        skip(real, generated);
        return true;
    }
    // Paused, fast-forward, slow motion: what was seen so far does not count.
    void skip(unsigned real, unsigned generated) {
        dry = false;
        tailSpare = tailMade = up = slots = spare = made = frames = late = gaps = 0;
        last = 0; lastReal = real; lastMade = generated;
    }
    void clear() {
        dry = false;
        tailSpare = tailMade = slots = spare = made = bad = seen = frames = late = gaps = 0;
        slow = 0; last = 0;
    }
};
