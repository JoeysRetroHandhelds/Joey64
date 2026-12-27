// The Rumble Pak in frames that are taken back or run again (run-ahead). What such frames, and the states put back around
// them, do to the motors waits here; a motor can't be taken back. Standard run-ahead drops it: its real frames say it all.
// Preemptive frames give the outcome once the frames have run again with the new buttons. Used on the game's thread only.
#pragma once
#include <cstdint>
#include <cstring>

class RumbleAhead {
public:
    static constexpr int kPorts = 4;
    // [now]: each port's weak and strong motor as they are.
    void begin(const uint16_t now[kPorts][2]) { memcpy(v_, now, sizeof v_); memcpy(was_, now, sizeof was_); on_ = 0; waits_ = true; }
    bool waits() const { return waits_; }
    void set(int port, int motor, uint16_t strength) {
        if (strength && !v_[port][0] && !v_[port][1]) on_ |= 1 << port;
        v_[port][motor] = strength;
    }
    // The state is back: what putting it back did to the motors is where they were then, no pulse of the game's.
    void stateBack() { on_ = 0; }
    void drop() { waits_ = false; }
    // The frames since frame [from] ran again. give(port, motor, strength) for each motor that is another now, and on and off
    // for a pulse that came and went in them, unless the player felt one from those frames already.
    template <class Give> void done(uint32_t from, Give give) { finish(give, true, from); }
    // The state didn't go back: the game goes on from the extra frames, so what they did counts. None of it was felt.
    template <class Give> void stay(Give give) { finish(give, false, 0); }
    // Frame [f] runs for real, and a motor that goes on in it.
    void frame(uint32_t f) { frame_ = f; }
    void wentOn(int port) { felt_ |= 1 << port; lastOn_[port] = frame_; }

private:
    template <class Give> void finish(Give give, bool again, uint32_t from) {
        waits_ = false;
        for (int p = 0; p < kPorts; ++p) {
            const bool was = was_[p][0] || was_[p][1], is = v_[p][0] || v_[p][1];
            const bool felt = again && felt_ & (1 << p) && (int32_t)(lastOn_[p] - from) >= 0;
            if (!was && !is && (on_ & (1 << p)) && !felt) { give(p, 0, 0xFFFF); give(p, 0, 0); }
            for (int m = 0; m < 2; ++m) if (v_[p][m] != was_[p][m]) give(p, m, v_[p][m]);
        }
    }
    bool waits_ = false;
    int on_ = 0, felt_ = 0;
    uint16_t v_[kPorts][2] = {}, was_[kPorts][2] = {};
    uint32_t frame_ = 0, lastOn_[kPorts] = {};
};
