#pragma once
// Which frame's picture a paused game shows after a texture pack change (libretro_host.cpp's redrawPaused). The game goes on
// unseen from a state, the picture is shown, the state goes back, and again while the pack is read or textures are waited for.
// Every round has to end at the same moment of the game: the one the first picture with this pack came at. The rule only;
// checked by devtools/paused_redraw_test.cpp.
class PausedRedraw {
public:
    enum { Wait = 12, Look = 24 }; // frames for the change to be taken in; from there on for a picture

    void start() { n_ = from_ = 0; taken_ = got_ = false; }

    // Before each frame of a round: one more? [taken]: the renderer has the pack that was asked for last. It takes a change in at
    // a new picture, which a slow game draws every third or fourth frame.
    bool goesOn(bool taken) {
        if (!taken_) {
            if (!taken) return n_ < Wait;
            taken_ = true;
            from_ = n_;
            if (n_) { at_ = 0; shown_ = false; } // taken in during this round: what was shown had another pack
        }
        return at_ ? n_ < at_ : !got_ && n_ - from_ < Look;
    }

    // After it. [picture]: it gave a new one. Those before the change was taken in are the old pack's. So is the first after the
    // state went back: the address from before the pause again, not the last one the renderer showed, so new to it.
    void ran(bool picture) {
        ++n_;
        if (!taken_ || !picture || (again_ && n_ == 1 && at_ != 1)) return;
        got_ = true;
    }

    // The round is over ([ok]: it wasn't cut short) and the state goes back. True: its picture is the one to show. On the way to
    // at_ that is the last one that came. None, or not got as far: the one on screen stays.
    bool end(bool ok) {
        again_ = true;
        last_ = ok && taken_ && got_ && (!at_ || n_ >= at_);
        if (!last_) return false;
        if (!at_) at_ = n_;
        return shown_ = true;
    }

    bool shown() const { return shown_; }         // a picture with the pack asked for last is on screen
    bool lastRound() const { return last_; }      // and it is the last round's
    int at() const { return at_; }                // the frame it is from, counted from the state

private:
    int n_ = 0, from_ = 0, at_ = 0;
    bool taken_ = false, got_ = false, again_ = false, shown_ = false, last_ = false;
};

// The rounds themselves. Every frame run unseen hands the host its picture too, in place of the one on screen, and the renderer
// uses its images again: a round whose picture isn't shown would leave the host with one nobody saw, and the next time the
// paused picture is drawn again (the Picture panel, the window back) that one came up. So a copy of what is on screen is kept,
// and it is the host's picture again when the last round's wasn't shown. No copy: no frame is run, or none after the round before.
// A finished round's picture that couldn't be put on screen (the window went) is the right one all the same: it stays the host's,
// for the next time it is drawn, and the rounds end there.
// [host]: goOn (not cut short), inTime (another round), taken (the pack asked for last), frame (runs one; false: it couldn't), begin / end (around a
// round's frames), back (the state from before; false: the game can't go on), beside / besideBack (what the frames change that
// isn't in the state: taken once, and back with it after every round, or a later round isn't the same moment of the game), show (false: it didn't get on screen),
// waiting (textures or the index), rest (between two rounds), keep (a copy of the picture on screen; false: there is none), putBack
// (that copy is the host's picture again).
struct PausedRounds { int pictures = 0, frames = 0; bool waiting = true, back = true, copied = true, shown = true; };
template <class Host> PausedRounds pausedRounds(PausedRedraw& round, Host& host) {
    PausedRounds r;
    bool seen = true; // the host's picture is the one on screen
    const auto beside = host.beside();
    r.copied = host.keep();
    while (r.copied && r.shown && r.waiting && host.goOn() && host.inTime()) {
        bool ok = true;
        host.begin();
        round.start();
        while (ok && round.goesOn(host.taken()) && (ok = host.goOn())) {
            bool picture = false;
            ok = host.frame(picture);
            seen = false;
            ++r.frames;
            round.ran(picture);
        }
        const bool drew = round.end(ok);
        host.end();
        r.back = host.back();
        host.besideBack(beside);
        if (!r.back) break;
        if (drew) { r.shown = host.show(); seen = true; r.pictures += r.shown; }
        r.waiting = ok && host.waiting();
        if (r.waiting && r.shown) {
            if (drew) r.copied = host.keep();
            if (r.copied) host.rest();
        }
    }
    if (!seen) host.putBack();
    return r;
}
