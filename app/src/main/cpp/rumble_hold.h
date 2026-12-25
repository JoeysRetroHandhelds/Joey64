// What the app is told about the Rumble Pak motors. The game switches a motor on and off as often as it likes; the app's
// thread wakes when something changed and can only see how it is then, so a pulse that was over before it woke was never
// felt (Resident Evil 2 switches the motor on and off within one frame). Here every switch-on is told once, and a motor
// told as on stays on for kHoldUs at least; a pulse of that length or longer ends when the game ends it.
// Times are microseconds of any one steady clock. Not thread safe: the host calls it under its rumble lock.
#pragma once
#include <cstdint>

class RumbleHold {
public:
    static constexpr int kPorts = 4;
    // One frame: a pulse a frame long with a frame's rest after it keeps its rest, and nothing the game holds longer changes.
    static constexpr int64_t kHoldUs = 16000;

    // A switch-on this soon after the switch-off goes on with the same pulse: no motor rests in that time, and a new hold
    // from it would run over the rest that follows (Resident Evil 2 switches off, on and off again within a millisecond).
    static constexpr int64_t kSameUs = 4000;

    // The game switched [port]'s motor at [t].
    void set(int port, bool on, int64_t t) {
        if (port < 0 || port >= kPorts) return;
        const int bit = 1 << port;
        if (on && !(now_ & bit)) { started_ |= bit; if (t - ended_[port] >= kSameUs) fresh_ |= bit; }
        else if (!on && (now_ & bit)) ended_[port] = t;
        if (on) now_ |= bit; else now_ &= ~bit;
    }
    // How the motors are to the game.
    int game() const { return now_; }
    // How they are to be for the app at [t], and noted as told.
    int tell(int64_t t) {
        const int want = wanted(t);
        for (int p = 0; p < kPorts; ++p) {
            const int bit = 1 << p;
            if ((want & bit) && (started_ & bit) && ((fresh_ & bit) || !(told_ & bit))) until_[p] = t + kHoldUs;
        }
        started_ = fresh_ = 0;
        return told_ = want;
    }
    // What it was told last (a new game screen's thread starts from none).
    int told() const { return told_; }
    // tell() would say something new at [t], or take note of a new pulse.
    bool news(int64_t t) const { return started_ || wanted(t) != told_; }
    // When a held motor is to go off, 0 when none is held for the app only.
    int64_t next() const {
        int64_t n = 0;
        for (int p = 0; p < kPorts; ++p)
            if ((told_ & ~now_ & (1 << p)) && (!n || until_[p] < n)) n = until_[p];
        return n;
    }

private:
    int wanted(int64_t t) const {
        int m = now_ | started_;
        for (int p = 0; p < kPorts; ++p) if ((told_ & (1 << p)) && t < until_[p]) m |= 1 << p;
        return m;
    }
    int now_ = 0, started_ = 0, fresh_ = 0, told_ = 0;
    int64_t until_[kPorts] = {}, ended_[kPorts] = {-kSameUs, -kSameUs, -kSameUs, -kSameUs};
};
