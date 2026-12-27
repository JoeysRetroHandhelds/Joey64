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
