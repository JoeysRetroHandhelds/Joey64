#pragma once
// How long the unseen, silent run of a state goes on before a Continue starts for real (libretro_host.cpp runUnseen): the
// recompiler starts with nothing compiled, so a game's first frames take 100 to 600 ms and the sound has holes. Pure
// arithmetic, so devtools/start_run_test.cpp can check it on a PC.
class StartRun {
public:
    static constexpr int kInTime = 10;      // this many frames in a row inside the game's own frame time: it's warm
    static constexpr int kFrames = 60;      // at most
    static constexpr double kMs = 700.0;    // at most, the frame that passes it included in full
    enum class End { None, InTime, Frames, Time };

    StartRun(double periodMs, double mostMs) : period_(periodMs), most_(mostMs) {}
    // A frame took [ms]. Not None: that was the last one.
    End frame(double ms) {
        ++frames_; total_ += ms;
        if (ms > slowest_) slowest_ = ms;
        row_ = ms <= period_ ? row_ + 1 : 0;
        if (most_ > kMs) return total_ >= most_ ? End::Time : End::None; // a test asked for longer: that long, whatever the frames take
        if (row_ >= kInTime) return End::InTime;
        if (total_ >= most_) return End::Time;
        return frames_ >= kFrames ? End::Frames : End::None;
    }
    int frames() const { return frames_; }
    double total() const { return total_; }
    double slowest() const { return slowest_; }

private:
    double period_, most_, total_ = 0, slowest_ = 0;
    int frames_ = 0, row_ = 0;
};
