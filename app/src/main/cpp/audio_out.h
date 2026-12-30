#pragma once
#include <aaudio/AAudio.h>
#include <algorithm>
#include <atomic>
#include <climits>
#include <cstdint>
#include <mutex>
#include <condition_variable>
#include <thread>
#include <string>
#include <vector>
#include "lump_room.h"
#include "rate_control.h"
#include "slow_path.h"
#include "soft_limit.h"
#include "sound_stats.h"
#include "sound_silence.h"
#include "start_fill.h"

// AAudio low-latency output fed by a lock-free SPSC ring buffer of interleaved stereo float
// (float matches the device mixer, which the fast path needs).
// The stream runs at the device's native rate (so Android grants the fast path); write()
// linearly resamples from the core's rate.
class AudioOut {
public:
    ~AudioOut() { close(); }
    bool open(int srcRate);
    void close();
    // The game's own frame rate, before open(): the time stretch compares the frames run with it.
    void setFrameRate(double fps) { frameRate_ = fps; }
    // Called from the emulation thread. Only blocks if the ring is completely full.
    void write(const int16_t* frames, size_t frameCount);
    // Fast-forward sound (Settings › Audio): never blocks. Resamples [speed] times faster (sped up, higher
    // pitch), steered by the ring's fill so a game running below or above that speed neither runs dry nor
    // piles up; what doesn't fit is dropped. [gain] scales it (Quieter).
    void writeFast(const int16_t* frames, size_t frameCount, double speed, float gain, bool keepPitch = false);
    // Settings › Audio › Keep pitch is on (any thread): write then keeps the last sound played for writeFast to join.
    void setKeepPitch(bool on) { keepPitchSet_.store(on, std::memory_order_relaxed); }
    // Settings › Audio, any thread, applied in the callback (heard at once): volume 0-200 (a loudness
    // curve: gain = (v/100)^2; above 100 loud parts are held back, soft_limit.h), mute, mono (L+R averaged).
    void setMix(int volumePct, bool mute, bool mono);
    // Latency (Settings › Audio), read when the stream opens: 0 Auto (20 ms, grows to 150 on
    // underruns at full speed, as before), 1 Low (10 ms, never grows), 2 Safe (60 ms, grows to 150).
    void setLatencyMode(int mode) { latencyMode_ = mode; }
    void setPaused(bool p);
    // The game went somewhere else (a loaded state, a reset, the end of a rewind; any thread): the sound the time stretch and
    // Keep pitch hold back belongs to the last scene, so it is dropped before the next sound is written.
    void discard() { startFill_.end(); discard_.store(true, std::memory_order_release); }
    void stateLoaded(); // successful load, emulation thread
    // After a Continue's second load, after its discard(): the next sound waits for a full ring (start_fill.h). Emulation
    // thread. Not on Low, which keeps less than a frame.
    void fillFirst() { if (!recovering_ && startFillOn_ && grow_ && stream_) startFill_.arm(dstRate_); }
    void dontFill() { startFill_.end(); } // it doesn't wait any more
    // About once a second while the game is paused (emulation thread): an output that changed meanwhile (a headset gone
    // or back) is reopened then, so the resume starts a stream that is ready.
    void whilePaused();
    // A sound device came or went (Android's AudioDeviceCallback, any thread). Only used while paused.
    void devicesChanged() { devicesChanged_.store(true, std::memory_order_release); }
    // The device ids of the built-in speaker (AudioDeviceInfo), before open() and when a device comes or goes, any thread;
    // unknown (0): the shorter queue of slow_path.h isn't used.
    void setSpeakers(int a, int b) { speakers_[0] = a; speakers_[1] = b; }
    // Every sound output's id and kind (AudioDeviceInfo's id, soundstats::Out), for the report: before open() and when a
    // device comes or goes, any thread.
    void setOutputs(const int* ids, const int* kinds, int n);
    // What Android gave the stream now, for the report's sound numbers. Emulation thread, once per stats window.
    soundstats::Path path();
    // Milliseconds of sound queued in the ring now (the resume log line).
    double fillMs() const { return !recovering_ && cap_ && dstRate_ ? fill() / 2 * 1000.0 / dstRate_ : 0; }
    // Audio sync, called before each emulated frame: blocks until the ring holds at most the target
    // plus one frame, so the wait lands before the frame polls input rather than in the middle of it.
    // Also reopens the stream when the output device went away (see onError).
    void waitForRoom();
    // The stall watchdog and the reopen of a lost stream (route change, error), at the start of waitForRoom. Each frame
    // that skips waitForRoom (fast-forward, slow motion, rewind) calls it alone, so the sound comes back there too. The first
    // sound after a Continue doesn't wait there (fillFirst), also with their sound off.
    void keepAlive() { if (recovering_) return; loadFrames_ = 0; startFill_.end(); watchStream(); }
    // The panel's refresh period (0 = unknown), each frame before waitForRoom: smoothing is automatic on panels
    // faster than 60 Hz (see smooth_).
    void setPanelRefreshNs(uint64_t ns);
    // Each frame before waitForRoom: true while timed pacing paces the frames (see waitForRoom's rate control).
    void setDisplayPaces(bool on) { displayPaces_ = on; }
    // Device-side output latency in ms (AAudio timestamps: frames written but not yet played),
    // -1 if unknown. AAudio's buffer starts at 2 bursts and grows a burst per xrun.
    double outputLatencyMs();
    // Stats since the last call: mean ring fill and target in ms, underrun callbacks. keepingUp =
    // the emulation ran at full speed meanwhile: underruns then raise the target by 10 ms (devices
    // whose frames sometimes miss a vsync need more queued), up to kMaxTargetMs.
    void takeStats(bool keepingUp, double& fillMs, double& targetMs, int& underruns, double emulatedSecs = -1.0, bool tooSlow = false);
    // A frame has run (each one, at any speed): underruns while nothing is handed over are the game's own silence, or a
    // muted fast-forward (sound_silence.h). So are those before the first sound of the play that can be heard.
    void frameRan() { silent_.store(silence_.frame(), std::memory_order_relaxed); }
    // How many of the underruns came in such a silence since the last call, and how many did not (the ones that can be heard)
    // since the process started: a count of its own, as a total less the silent ones could be read halfway through an
    // underrun. takeStats and totalUnderruns have both kinds (the target's growth and the time stretch go by those).
    int takeSilentUnderruns() { return silentUnderruns_.exchange(0); }
    unsigned totalHeardUnderruns() const { return heardTotal_.load(std::memory_order_relaxed); }
    // Underruns since the last takeStats (N64_FRAME_TRACE).
    int underrunsNow() const { return underruns_.load(std::memory_order_relaxed); }
    // Audio frames per second since the last call: from the game (write) and taken by the device's callbacks. The
    // T820 report (2026-11-08) drained the ring at 61 emulated fps in windows where half the frames repeat; these
    // tell a game that brings less audio from a device that plays faster than its stated rate.
    void takeRates(double secs, double& inHz, double& outHz);
    // The ring's fill as a percent of the target (100 = at the target or above), for the core's audio buffer status
    // callback (its automatic frame skip, N64_FRAMESKIP=2, treats 33 or less as falling behind).
    unsigned occupancyPct() const { return !recovering_ && stream_ && target_ ? (unsigned)std::min<size_t>(100, fill() * 100 / target_) : 100; }
    // Whether the ring ran dry since the last call: a game below full speed drains it within each slow frame, so the
    // fill seen before a frame can still look healthy (Duo at 70% speed: 15 of 20 ms on average, 824 underruns in 5 s).
    unsigned totalUnderruns() const { return underrunsTotal_.load(std::memory_order_relaxed); }
    bool ranDrySinceLastAsked() { unsigned n = underrunsTotal_.load(std::memory_order_relaxed); bool dry = n != dryAsked_; dryAsked_ = n; return dry; }

private:
    static constexpr int kTargetMs = 20, kMaxTargetMs = 150;
    static aaudio_data_callback_result_t cb(AAudioStream*, void* user, void* data, int32_t frames);
    // A headset or Bluetooth device coming or going, or another route change, disconnects the
    // stream: its callbacks stop, so the ring would fill and every write stall. The error callback
    // only flags it (a stream can't be closed from its own callbacks); the next frame hands the stream
    // to a worker. The producer skips sound until recovery finishes.
    static void onError(AAudioStream*, void* user, aaudio_result_t error);
    bool openStream(bool again = false);   // again: a reopen during the play
    void watchStream();                    // keepAlive's own part
    void reopenIfLost(bool routeRefresh = false);
    void endStream(bool broken = false);   // stops and closes stream_ (exclusive ownership), see audio_out.cpp
    // Only the emulation thread can hand off the stream and ring. Publication
    // back to that thread uses recovering_. Pause requests use the mutex and
    // remain available even while Android blocks in close, open or start.
    std::mutex streamMutex_;
    std::condition_variable wake_;
    std::thread worker_;
    std::atomic<bool> recovering_{false};
    bool stopping_ = false, refresh_ = false;
    void recoveryLoop();
    void recover(bool routeRefresh);
    void stopWorker();
    std::atomic<bool> lost_{false};
    bool stalled_ = false;    // push gave up on a full ring; the emulation thread's own (push, open)
    std::atomic<bool> paused_{false};
    int srcRate_ = 0;
    int64_t retryNs_ = 0;     // when to try opening again after a failed reopen (0 = not failed)
    // Low-latency streams that keep timing out (report 789, 2026-12-02: an Odin 3 on the system driver, Super Mario 64:
    // AAUDIO_ERROR_TIMEOUT every ~2.2 s for the whole play, each reopen followed by up to a second of audio wait, 1-2 emu
    // fps, then the session ended "gone"): after kPlainTimeouts timeouts within kPlainWindowNs the stream is opened in
    // AAudio's plain mode (PERFORMANCE_MODE_NONE, shared: the mixer's normal path, more latency) for the rest of the play.
    // N64_AUDIO_PLAIN=1 (dev) starts in it, =0 never falls back.
    static constexpr int kPlainTimeouts = 3;
    static constexpr int64_t kPlainWindowNs = 20000000000LL;
    std::atomic<int> timeouts_{0};      // AAUDIO_ERROR_TIMEOUTs seen by onError (its own thread)
    int timeoutsSeen_ = 0;              // how many of them the emulation thread has counted
    int64_t timeoutTimes_[kPlainTimeouts] = {};
    bool plain_ = false;
    // Stall watchdog (report 357, 2026-11-30: an Odin 3 Portal's shared stream sent AAUDIO_ERROR_TIMEOUT and its callbacks
    // stopped; only DISCONNECTED reopened, so every frame waited on a ring that never drained and Paper Mario ran at
    // 3-9 fps). The callback stamps cbNs_; waitForRoom reopens a playing stream with no callback for kStallNs.
    // N64_AUDIO_STALL_WATCH=0 turns the watchdog off.
    static constexpr int64_t kStallNs = 500000000LL;
    // Audit 0.2.12 app 5: a start or resume gets kFirstNs to its first callback (a Bluetooth or USB output can be slow
    // to start, and each reopen started the 500 ms over, so one slower than that would never play); a stream that
    // ran and then stopped still gets kStallNs.
    static constexpr int64_t kFirstNs = 2000000000LL;
    // Report 5601: a few callbacks do not mean recovery. Two quick retries, then
    // one probe every 10 s until we go 15 s of playback without a failure.
    int64_t lastFailureNs_ = 0;
    int failures_ = 0;
    void scheduleRetry(int64_t now, bool failedOpen);
    // Stop pacing much sooner than we would tear down the stream. Allow two
    // normal 20 ms mixer periods plus jitter.
    static constexpr int64_t kNoWaitNs = 50000000LL;
    int64_t waitBudgetUs() const;
    std::atomic<int64_t> cbNs_{0};
    std::atomic<bool> devicesChanged_{false}; // devicesChanged, since the pause began
    std::atomic<int64_t> startedNs_{0};   // the stream's start or resume (the watchdog waits kFirstNs after it)
    bool stallWatch_ = true;
    // N64_AUDIO_STALL_TEST=<s> (dev): the stream's callback stops the stream after <s> s of output, once per process,
    // with no error, as a stream that stalls without saying so.
    double stallTestS_ = 0;
    int64_t stallTestUntilNs_ = 0; // N64_AUDIO_STALL_REPEAT=<s> stops each new stream for this test window
    long long stallTestFrames_ = 0;
    static std::atomic<bool> stallTestDone_;
    // N64_AUDIO_LOSE_TEST=<s> (dev): after <s> s of output the stream is marked lost while still started, once per process,
    // so the reopen closes a started stream that has played (report 2418's path: paused, not stopped, before closing).
    double loseTestS_ = 0;
    long long loseTestFrames_ = 0;
    static std::atomic<bool> loseTestDone_;
    AAudioStream* stream_ = nullptr;
    std::vector<float> ring_;
    size_t cap_ = 0; // in samples
    std::atomic<size_t> r_{0}, w_{0};
    bool push(float left, float right);
    void resample(const int16_t* frames, size_t frameCount); // write's own part: into the ring at the device's rate
    std::atomic<float> gain_{1.0f};
    softlimit::Limiter limit_; // the callback's
    std::atomic<bool> mono_{false};
    std::atomic<int> latencyMode_{0};
    bool grow_ = true;       // underruns may raise the target (not on Low)
    size_t fill() const { return (w_.load(std::memory_order_acquire) + cap_ - r_.load(std::memory_order_acquire)) % cap_; }
    int dstRate_ = 48000;
    size_t target_ = 0;      // samples the ring is kept near (audio latency)
    std::atomic<int> underruns_{0};
    std::atomic<unsigned> underrunsTotal_{0}; // never reset (ranDrySinceLastAsked)
    SoundSilence silence_;                    // emulation thread
    std::atomic<bool> silent_{false};
    std::atomic<int> silentUnderruns_{0};
    std::atomic<unsigned> heardTotal_{0};     // never reset, as underrunsTotal_
    std::atomic<bool> heard_{false};          // the play has had a sound that can be heard
    void soundWritten(const int16_t* s, size_t frames) {
        silence_.sound(); silent_.store(false, std::memory_order_relaxed);
        if (!heard_.load(std::memory_order_relaxed) && soundHeard(s, frames * 2)) heard_.store(true, std::memory_order_relaxed);
    }
    unsigned dryAsked_ = 0;
    // The game has put sound in the ring since open(). Before that the stream plays silence that isn't an
    // underrun (Paper Mario on the Portal 2026-11-14: 80-210 counted in every start's first 5 s).
    std::atomic<bool> fed_{false};
    // Resume (queue item "Resume wait"): the ring still holds the sound queued before the pause, and the stream
    // starts some ms after requestStart, so the first frame's audio wait slept until it had played (Odin 2 Portal
    // OoT: ~74 ms, the first picture ~190 ms after the last). setPaused(false) and a reopen set resumeDrop_; while it's
    // set waitForRoom and push don't wait (the speed cap paces, a full ring drops), and the callback's first run drops the oldest samples down
    // to keep_ (the target, kept by the game thread) and clears it. N64_RESUME_DROP=0: the old wait.
    std::atomic<bool> resumeDrop_{false};
    std::atomic<size_t> keep_{0};
    bool resumeDropOn_ = true;
    std::atomic<long long> srcFrames_{0}, outFrames_{0}; // takeRates
    std::atomic<long long> srcWin_{0}, outWin_{0}, shortWin_{0};       // the same per takeStats window (source gaps, see takeStats)
    bool sourceGuard_ = true;
    double fillSum_ = 0; int fillCount_ = 0;
    double baseStep_ = 1.0;  // nominal source frames per output frame
    double drcI_ = 0;        // integral part of the rate correction
    int frames_ = 0;         // waitForRoom calls since open (startup frames don't adapt the target)
    int xruns_ = 0;          // AAudio xrun count at the last check
    // Smoothed audio wait: games that hand over audio unevenly between frames (Perfect Dark: 0, then two frames'
    // worth, every other frame) made audio sync start frames ~5 then ~28 ms apart (judder on 120 Hz). The wait then
    // compares the fill minus excess_, a fading sum of each frame's audio above the running average. On by default
    // on panels faster than 60 Hz (Duo/Odin 3: Perfect Dark uneven 244-246 -> 28-39 per 5 s, lag 1.6-2.6 ms lower,
    // other games unchanged); off at 60 Hz, where vsync paces and it gained nothing (Flip). N64_AUDIO_SMOOTH=1/0
    // forces it on/off. smoothMode_: -1 auto, 0 off, 1 on.
    int smoothMode_ = -1;
    bool smooth_ = false;
    int loadFrames_ = 0;
    bool displayPaces_ = false; // setDisplayPaces
    int roomFrames_ = 0;
    uint64_t panelRefreshNs_ = 0;
    bool burstLogged_ = false;
    size_t lastW_ = 0;       // write index at the last waitForRoom
    double avgWrite_ = -1;   // running average of samples written per frame (-1 = none yet)
    double excess_ = 0;      // fading sum of (written - average), samples
    LumpRoom lump_;          // the most written in one frame lately, fading (~1%/frame), samples: see waitForRoom
    double step_ = 1.0;      // source frames per output frame
    double pos_ = 0.0;       // position between prev_ and the next source frame
    int16_t prev_[2] = {0, 0};
    // Dev switches (2026-11-18, morning report item 7, ideas from altru's design notes, our own code), all off unless set:
    // N64_AUDIO_FADE=1: an underrun fades the last sample out over kFadeFrames instead of a step to zero, and the sound
    // after it fades back in (a click each way without).
    bool fadeOn_ = false;
    static constexpr int kFadeFrames = 64;
    float last_[2] = {0, 0};           // the callback's last output frame (before gain)
    // The resume drop's crossfade (PPSSPP a071d82e02, 2026-11-21): the frames that would have played next, faded out
    // over the first kXfadeFrames after the jump while the kept sound fades in. N64_AUDIO_XFADE=0: a plain jump.
    static constexpr int kXfadeFrames = 128;
    bool xfadeOn_ = true;
    float xfade_[kXfadeFrames * 2] = {};
    int xfadeN_ = 0, xfadeAt_ = 0;     // frames in xfade_, and how many of them are played (callback thread)
    int fadeIn_ = 0;                   // frames of fade-in left after an underrun (callback thread)
    // Gap replay (N64_AUDIO_CONCEAL=0 turns it off): an underrun replays the last kConcealMs of played sound back and forth
    // (mirrored, so the turns join without a jump): once at full level, once fading out, then silence; the sound after
    // it fades in over kXfadeFrames. Underruns are counted as before. All but the counter: callback thread only.
    static constexpr int kConcealMs = 10;
    bool conceal_ = false, concealing_ = false;
    std::vector<float> hist_;          // the last kConcealMs played (before gain), a ring of whole stereo frames
    size_t histW_ = 0, histN_ = 0;     // its write place, and how many samples it holds
    long long concealAt_ = 0;          // frames of the replay played in this gap
    std::atomic<long long> concealedFrames_{0}; // per takeStats window
    bool replayFrame(long long k, float* out) const; // the replay's frame k; false (and silence) once it has ended
    // N64_AUDIO_SHRINK (on unless =0, since 2026-12-08): after 10 s (two stats windows) without an underrun, the grown target comes down 5 ms a window,
    // to where it started, so one bad scene doesn't keep its extra latency for the whole play.
    bool shrinkOn_ = true;
    int growOnceMs_ = 0;               // N64_AUDIO_GROW_ONCE (test only)
    bool growOnceDone_ = false;
    size_t startTarget_ = 0;
    ratectl::SteadyFill steadyFill_;   // what the rate control steers by (rate_control.h)
    bool steady_ = true;               // N64_AUDIO_STEADY=0: the rate control as before
    // Android's ordinary mixer path on the speaker (slow_path.h). N64_AUDIO_SLOW=0: the queue and buffer as before.
    std::atomic<int> speakers_[2] = {0, 0};
    bool slowPath_ = false;            // this stream is on it, with the shorter queue
    int slowLongMs_ = 0;               // where the target starts without it
    slowpath::Buffer slowBuf_;         // kept when the stream reopens, as the floor
    void slowBuffer();                 // more of it once it ran short
    slowpath::Floor slowFloor_;        // for the whole play
    slowpath::Room slowRoom_;
    std::atomic<int> slowLeft_{INT_MAX}; // least sound left in the ring after a callback this stats window (stereo samples)
    std::mutex outputsMutex_;
    std::vector<std::pair<int, int>> outputs_; // id, kind
    int opens_ = 0;                    // streams opened, for the report
    int quietWindows_ = 0;
    // Keep pitch (Settings › Audio): fast-forward's and slow motion's sound goes through the time stretch below at the
    // game's speed instead of being resampled, so it is shorter or longer but not higher or lower.
    std::atomic<bool> keepPitchSet_{false};
    bool keepPitch_ = false;           // writeFast is doing so now
    float fastGain_ = 1.0f, gainNow_ = 1.0f; // its volume (Quieter), applied as it leaves the stretch, and where the change to it is
    double keepSpeed_ = 1;             // the speed of its last sound
    bool keepDrain_ = false;           // back at normal speed, playing off what the ring holds over its target
    long long drainLeft_ = 0;          // source frames it may still take
    bool drainKeepPitch(const int16_t* frames, size_t frameCount);
    void endKeepPitch();
    void keepRecent(const int16_t* frames, size_t frameCount); // the last 55 ms played stay in stIn_
    bool stretchJoin();
    // Time stretch (dev, off unless N64_AUDIO_STRETCH=1): below full speed the game hands over less sound per real second than the
    // device plays, so the ring keeps running dry. Its sound is then stretched in time at its own pitch before the
    // resampler (our own SOLA): sequences of 40 ms joined over 8 ms at the best match within 15 ms. The speed is measured
    // in half-second steps (writes over 250 ms apart start a new one: a pause, a load), as the game's sound and as its
    // frames per real second; three in a row with both below kStretchOn turn it on (a game that is only quiet at full speed
    // doesn't, nor does one long frame, which can fall across two steps), and so do four with both below kStretchDry in
    // which the ring ran dry (a game a few percent slow, more than the rate control's 1% makes up for); four with the
    // smoothed speed above kStretchOff turn it off. While it's on nothing waits for audio: the speed cap
    // paces, and the tempo follows the ring's fill. All emulation thread only.
    static constexpr double kStretchOn = 0.95, kStretchDry = 0.985, kStretchOff = 0.99, kStretchMin = 0.35, kStretchMax = 1.05;
    bool stretchOn_ = false;           // the switch
    bool stActive_ = false;            // stretching now
    double frameRate_ = 60;
    double stSpeed_ = -1;              // the game's sound per real second, smoothed (-1 = none yet)
    double stFrameSpeed_ = 0;          // its frames, the same way
    int stFrames_ = 0;                 // frames in the step being measured
    double stWall_ = 0; long long stSrc_ = 0, stLastNs_ = 0; // the step being measured
    int stLow_ = 0, stDryLow_ = 0, stHigh_ = 0; // steps in a row past a threshold
    unsigned stDry_ = 0;               // totalUnderruns() when the step began
    size_t stSeq_ = 0, stOverlap_ = 0, stSeek_ = 0; // source frames
    std::vector<float> stIn_;          // the game's sound not yet used (from stPos_); while off, the last of what was played
    size_t stStart_ = 0;               // turning on: where in stIn_ the sound not yet played starts (0 = started)
    size_t stPos_ = 0;
    double stSkipFrac_ = 0;
    std::vector<float> stTail_;        // the last sequence's end, for the next join; empty before the first
    size_t stTailEnd_ = 0;             // where in stIn_ that end stops
    std::vector<int16_t> stOut_;
    double stTempoSum_ = 0, stCpuMs_ = 0; long long stTempoN_ = 0; int stOns_ = 0, stOffs_ = 0; // per takeStats window
    void stretchWrite(const int16_t* frames, size_t frameCount);
    void stretchSequences(double tempo);
    void stretchEmit(const float* frames, size_t frameCount);
    void stretchFlush();               // plays what is buffered as it is
    // Turning off: the ~55 ms the stretch holds would go into the ring at once, and the next frames would wait for it to
    // play (late pictures, and timed pacing falling behind its grid). The kept end joins the newest sound instead, with only
    // as much of it as the ring has room for; what is still above the target raises the audio wait's ceiling (stCarry_,
    // samples) and drains by the rate control's 1%.
    void stretchEnd();
    double stCarry_ = 0;
    double stAvg_ = -1;                // avgWrite_ when it turned on, put back when it turns off
    double stDrc_ = 0;                 // the rate control's integral part when it turned on, put back when it turns off
    void stretchReset();               // forgets the buffered sound
    std::atomic<bool> discard_{false}; // discard() was called since the last sound
    StartFill startFill_;              // fillFirst()
    bool startFillOn_ = true;          // N64_AUDIO_START_FILL=0: off
    bool fresh_ = false;               // the next sound starts from its own first sample, not from prev_
    long long soundNs_ = 0;            // when the last sound came (empty writes aren't sound), and at what speed
    double soundSpeed_ = 1;
    bool startsOver(double speed);     // before each sound: after a discard or a break of 250 ms nothing held is played
    void clocksBack();                 // the frame wait and the rate control as they were before the stretch
    void dropHeld();                   // stretch and Keep pitch off, what they hold isn't played
    // N64_AUDIO_CAPTURE=<file> (dev, 2026-11-18): the callback's output (after gain) for the first 30 s after the game's
    // first sound, written as raw float stereo at the device rate (a .f32 file) once full, from takeStats.
    std::vector<float> cap_buf_;
    std::atomic<size_t> capN_{0};
    bool capWritten_ = false;
    std::string capPath_;
};
