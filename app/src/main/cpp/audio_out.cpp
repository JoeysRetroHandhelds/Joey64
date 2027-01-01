#include "joeylog.h"
#include "audio_out.h"
#include "audio_route.h"
#include "hitch_monitor.h"
#include "display_opts.h"
#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <thread>
#define LOGE(...) joeyLog(ANDROID_LOG_ERROR, "joey64host", __VA_ARGS__)

#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64host", __VA_ARGS__)

static_assert(slowpath::kPerfNone == AAUDIO_PERFORMANCE_MODE_NONE, "slow_path.h");
static_assert(audioroute::kOk == AAUDIO_OK && audioroute::kOpen == AAUDIO_STREAM_STATE_OPEN &&
              audioroute::kStarting == AAUDIO_STREAM_STATE_STARTING && audioroute::kStarted == AAUDIO_STREAM_STATE_STARTED &&
              audioroute::kDisconnected == AAUDIO_STREAM_STATE_DISCONNECTED, "audio_route.h repeats AAudio's values");

std::atomic<bool> AudioOut::stallTestDone_{false};
std::atomic<bool> AudioOut::loseTestDone_{false};

namespace {
int64_t nowNs() {
    timespec ts; clock_gettime(CLOCK_MONOTONIC, &ts);
    return ts.tv_sec * 1000000000LL + ts.tv_nsec;
}
}

bool AudioOut::open(int srcRate) {
    stopWorker();
    std::lock_guard<std::mutex> lk(streamMutex_);
    // A second open (another game in this process) closes the stream it had first.
    endStream();
    stalled_ = false;
    fed_.store(false, std::memory_order_relaxed);
    silence_.reset(); silent_.store(false, std::memory_order_relaxed); heard_.store(false, std::memory_order_relaxed);
    { const char* pe = getenv("N64_AUDIO_PLAIN"); plain_ = pe && *pe == '1'; }
    timeoutsSeen_ = timeouts_.load(std::memory_order_relaxed);
    for (auto& t : timeoutTimes_) t = 0;
    srcRate_ = srcRate;
    { const char* fe = getenv("N64_AUDIO_START_FILL"); startFillOn_ = !(fe && *fe == '0'); }
    paused_ = false;
    lost_ = false;
    retryNs_ = 0;
    const char* repeat = getenv("N64_AUDIO_STALL_REPEAT");
    const int seconds = repeat ? std::clamp(atoi(repeat), 0, 600) : 0;
    stallTestUntilNs_ = seconds ? nowNs() + seconds * 1000000000LL : 0;
    slowFloor_ = {}; slowBuf_ = {}; slowRoom_ = {};
    failures_ = 0;
    if (openStream()) return true;
    scheduleRetry(nowNs(), true);
    return false;
}

void AudioOut::onError(AAudioStream*, void* user, aaudio_result_t error) {
    LOGE("audio: stream error %d (%s), reopening it", error, AAudio_convertResultToText(error));
    // Every error, not only DISCONNECTED: after AAUDIO_ERROR_TIMEOUT (report 357) the stream played nothing again.
    if (error == AAUDIO_ERROR_TIMEOUT) static_cast<AudioOut*>(user)->timeouts_.fetch_add(1, std::memory_order_relaxed);
    static_cast<AudioOut*>(user)->lost_ = true;
}

// A started stream that never asked for sound since its start or resume is paused, not stopped, before it closes: on
// an exclusive (MMAP) stream a stop first works out when the DSP has read what was written, from a clock model that
// never got a timestamp, and Android aborted there (report 1268, Retroid Pocket Duo, 0.2.12: SIGABRT "ubsan:
// mul-overflow" in IsochronousClockModel::convertPositionToTime <- prepareBuffersForStop <- requestStop, from the
// stall watchdog's reopen after a resume). Close stops a stream that is still active, so it is left paused first.
// A stream being reopened ([broken]: an error callback or the stall watchdog) is closed that way too, whatever it played
// before: report 2418 (Duo, 0.2.14, Mario Golf) aborted the same way in requestStop on a stream that had played 22
// minutes, then stopped asking for sound and timed out, so its clock model was as stale as a silent stream's.
void AudioOut::endStream(bool broken) {
    if (!stream_) return;
    const aaudio_stream_state_t st = AAudioStream_getState(stream_);
    const bool silent = broken || cbNs_.load(std::memory_order_relaxed) < startedNs_;
    if (silent && (st == AAUDIO_STREAM_STATE_STARTING || st == AAUDIO_STREAM_STATE_STARTED)) {
        if (AAudioStream_requestPause(stream_) == AAUDIO_OK) {
            aaudio_stream_state_t next = AAUDIO_STREAM_STATE_UNINITIALIZED;
            AAudioStream_waitForStateChange(stream_, AAUDIO_STREAM_STATE_PAUSING, &next, 200000000LL);
        }
        LOGI("audio: a %s stream (state %d) paused before closing, not stopped", broken ? "lost" : "silent", (int)st);
    } else if (audioroute::stopBeforeClose(broken, (int)st)) {
        AAudioStream_requestStop(stream_);
    }
    AAudioStream_close(stream_);
    stream_ = nullptr;
}

void AudioOut::scheduleRetry(int64_t now, bool failedOpen) {
    if (now - lastFailureNs_ >= 15000000000LL) failures_ = 0;
    lastFailureNs_ = now;
    failures_ = std::min(3, failures_ + 1);
    if (failures_ == 3) {
        retryNs_ = now + 10000000000LL;
        LOGE("audio: repeated output failures, playing without sound for 10 s before retrying");
    } else if (failedOpen) {
        retryNs_ = now + 1000000000LL;
    }
}

void AudioOut::reopenIfLost(bool routeRefresh) {
    if (!lost_ && !retryNs_) return;
    if (retryNs_ && nowNs() < retryNs_) return;
    std::lock_guard<std::mutex> lk(streamMutex_);
    refresh_ = routeRefresh;
    recovering_ = true;
    if (!worker_.joinable()) worker_ = std::thread(&AudioOut::recoveryLoop, this);
    wake_.notify_one();
}

void AudioOut::stopWorker() {
    if (!worker_.joinable()) return;
    {
        std::lock_guard<std::mutex> lk(streamMutex_);
        stopping_ = true;
    }
    wake_.notify_one();
    worker_.join();
    stopping_ = false;
    recovering_ = false;
}

void AudioOut::recoveryLoop() {
    std::unique_lock<std::mutex> lock(streamMutex_);
    for (;;) {
        wake_.wait(lock, [this] { return stopping_ || recovering_; });
        if (stopping_) return;
        const bool refresh = refresh_;
        lock.unlock();
        recover(refresh);
        lock.lock();
        // A pause or resume can race either the open or the start itself.
        bool playing = false;
        while (!stopping_ && stream_ && !lost_ && playing != !paused_) {
            playing = !paused_;
            lock.unlock();
            if (playing) startedNs_ = nowNs();
            const auto result = playing ? AAudioStream_requestStart(stream_) : AAudioStream_requestPause(stream_);
            if (result != AAUDIO_OK) lost_ = true;
            lock.lock();
        }
        recovering_ = false;
    }
}

void AudioOut::recover(bool routeRefresh) {
    for (const int n = timeouts_.load(std::memory_order_relaxed); timeoutsSeen_ < n; ++timeoutsSeen_) {
        const int64_t now = nowNs();
        for (int i = 0; i + 1 < kPlainTimeouts; ++i) timeoutTimes_[i] = timeoutTimes_[i + 1];
        timeoutTimes_[kPlainTimeouts - 1] = now;
        const char* pe = getenv("N64_AUDIO_PLAIN");
        if (!plain_ && !(pe && *pe == '0') && timeoutTimes_[0] && now - timeoutTimes_[0] <= kPlainWindowNs) {
            plain_ = true;
            LOGI("audio: %d stream timeouts in %.0f s: low latency off for this play (plain stream)", kPlainTimeouts,
                 (now - timeoutTimes_[0]) / 1e9);
        }
    }
    const int64_t t0 = nowNs();
    if (stream_) {
        endStream(true);
        // What the stats windows saw so far was the lost stream's.
        slowBuf_.lost(); slowRoom_ = {}; slowLeft_ = INT_MAX; quietWindows_ = 0;
        if (!routeRefresh) scheduleRetry(nowNs(), false);
    }
    lost_ = false;
    if (retryNs_ > t0) return; // no stream during backoff, so neither producer waits
    if (openStream(true)) {
        lastFailureNs_ = nowNs(); // Time spent waiting for Android is not healthy playback.
        retryNs_ = 0;
        LOGI("audio: stream reopened%s in %.0f ms", paused_ ? " while paused" : "", (nowNs() - t0) / 1e6);
    } else {
        scheduleRetry(nowNs(), true);
    }
}

void AudioOut::whilePaused() {
    if (recovering_ || !stream_ || !paused_) return;
    // A zero wait brings the state up to date with the audio server's; getState alone gives the last one seen here.
    aaudio_stream_state_t st = AAUDIO_STREAM_STATE_UNKNOWN;
    AAudioStream_waitForStateChange(stream_, AAUDIO_STREAM_STATE_UNKNOWN, &st, 0);
    const bool changed = devicesChanged_.exchange(false, std::memory_order_acq_rel);
    if (!audioroute::reopenWhilePaused(paused_, true, lost_, changed, (int)st, retryNs_)) return;
    LOGI("audio: the output changed while paused (stream state %d%s), reopening it", (int)st, changed ? ", a sound device came or went" : "");
    // Refreshing an otherwise healthy output is not evidence of a broken mixer.
    const bool routeRefresh = changed && !lost_ && st != AAUDIO_STREAM_STATE_DISCONNECTED;
    lost_ = true;
    reopenIfLost(routeRefresh);
}

bool AudioOut::openStream(bool again) {
    startFill_.end();
    const int srcRate = srcRate_;
    AAudioStreamBuilder* b = nullptr;
    if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return false;
    // No sample rate set: AAudio picks the device's native rate.
    AAudioStreamBuilder_setChannelCount(b, 2);
    AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_FLOAT);
    AAudioStreamBuilder_setPerformanceMode(b, plain_ ? AAUDIO_PERFORMANCE_MODE_NONE : AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    // A game's sound, matching the audio focus MainActivity takes (Settings › Audio, Play alongside other apps).
    const char* usage = getenv("N64_AUDIO_USAGE");
    if (!usage || *usage != '0') {
        AAudioStreamBuilder_setUsage(b, AAUDIO_USAGE_GAME);
        AAudioStreamBuilder_setContentType(b, AAUDIO_CONTENT_TYPE_SONIFICATION);
    }
    // Exclusive = AAudio's MMAP path where the device allows it, else AAudio falls back to shared (Flip).
    // Device latency: Duo 14-16 -> 10 ms, Odin 3 14 -> 9 ms. N64_AUDIO_EXCLUSIVE=0 turns it off.
    const char* excl = getenv("N64_AUDIO_EXCLUSIVE");
    if ((!excl || *excl != '0') && !plain_) AAudioStreamBuilder_setSharingMode(b, AAUDIO_SHARING_MODE_EXCLUSIVE);
    AAudioStreamBuilder_setDataCallback(b, &AudioOut::cb, this);
    AAudioStreamBuilder_setErrorCallback(b, &AudioOut::onError, this);
    aaudio_result_t res = AAudioStreamBuilder_openStream(b, &stream_);
    AAudioStreamBuilder_delete(b);
    if (res != AAUDIO_OK) { LOGE("AAudio open failed: %d", res); stream_ = nullptr; return false; }

    int dstRate = AAudioStream_getSampleRate(stream_);
    dstRate_ = dstRate;
    limit_.setRate(dstRate);
    baseStep_ = step_ = (double)srcRate / dstRate;
    drcI_ = 0; frames_ = 0; steadyFill_.reset();
    // ~20 ms kept queued (stereo samples) to start; the rest of the ring is slack for slow frames.
    // Settings › Audio's Latency: Low starts at 10 ms and stays, Safe starts at 60.
    const int mode = latencyMode_.load();
    // With run-ahead Auto starts at 40 ms (2026-11-21): its frames swing 11-22 ms and a 20 ms start crackled until
    // the target had grown (Odin 2 Portal, Smash 2x CRT light, run-ahead 1, capped: 0-6 underruns per 5 s after the
    // first window at 20 ms, none at 40 or 60). Netplay turns run-ahead off, so 20 ms there.
    // N64_AUDIO_START_MS=<ms> (dev): Auto's starting target.
    const char* sm = getenv("N64_AUDIO_START_MS");
    const char* ra = getenv("N64_RUNAHEAD");
    const bool netplay = (getenv("N64_NETPLAY") && *getenv("N64_NETPLAY")) || (getenv("N64_NETPLAY_SERVE") && *getenv("N64_NETPLAY_SERVE"));
    // Timed pacing (Steady, less lag; N64_SWAP_INTERVAL=2, the 120 Hz default since 0.2.8) also starts at 40 ms: at 20 ms
    // it underran for the first ~20 s until the target had grown (Odin 3 Portal DK64 256-263 underruns -> 24-25 at 40 ms,
    // RG 476H 151-161 -> 38-42, RG477M 42-49 -> 13-17; 50 ms the same as 40; poll->display unchanged).
    const char* si = getenv("N64_SWAP_INTERVAL");
    // Not in a netplay room (release audit 0.2.8): rooms keep 20 ms, as with run-ahead; timed pacing there wasn't measured.
    // 60 Hz timed pacing is the default since 2026-11-30 (N64_PACE60=0 off): with Lowest lag (no N64_SWAP_INTERVAL) the
    // start is 40 ms too (Flip b14end: 0 underruns either way). The stream opens before the swapchain says whether the
    // panel is within 1% of the game's rate, so Lowest lag on a screen that stays free-running (RG 55G1, or a 120 Hz screen
    // set to Lowest lag) also starts at 40 ms: up to 20 ms more sound latency there, no picture lag.
    const bool pace60 = !(getenv("N64_PACE60") && *getenv("N64_PACE60") == '0') && (!si || atoi(si) == 0);
    // Black frame insertion is timed pacing whatever Frame pacing says (VkContext::updateSwapInterval), so Steady on a
    // 120 Hz screen (N64_SWAP_INTERVAL=3) starts at 40 ms with it too (BFI and run-ahead audit 2026-12-08). Steady at
    // 60 Hz (1) has no spare refresh for black frames, so nothing changes there.
    const bool bfiTimed = Display::opts().bfi && si && atoi(si) == 3;
    const bool timed = (si && atoi(si) == 2) || pace60 || bfiTimed;
    const int autoStart = sm && atoi(sm) > 0 ? std::min(atoi(sm), (int)kMaxTargetMs)
                        : ((ra && atoi(ra) > 0) || timed) && !netplay ? std::min(40, (int)kMaxTargetMs) : kTargetMs;
    // N64_AUDIO_LOW_MS=<ms> (dev, 2026-11-30): Low's fixed target. 10 ms is under one video frame of audio (16.7 ms), and
    // games write once a frame or in lumps, so Low ran dry between writes (Odin 3 Portal: Banjo 772, Paper Mario 1149
    // underruns in 50 s, against 0-3 on Auto).
    const char* lowEnv = getenv("N64_AUDIO_LOW_MS");
    const int lowMs = lowEnv && atoi(lowEnv) > 0 ? std::min(atoi(lowEnv), (int)kMaxTargetMs) : 10;
    // Auto starts at three of the stream's bursts when that is more (2026-12-11, a Retroid Pocket Nova player's logs: no
    // low-latency stream, perf mode NONE with 960-frame (20 ms) bursts; a 40 ms start underran 14-44 times per 5 s until
    // the target had grown to 50-60 ms). The callback takes a whole burst at a time, so the ring needs room for one being
    // taken while the next frame's sound arrives. Only bursts of 15 ms or more: our devices' low-latency bursts are 2-10 ms
    // and keep today's start.
    // N64_AUDIO_BURST_START=0 (dev): the old start.
    const int burstFrames = AAudioStream_getFramesPerBurst(stream_);
    const int burstMs = dstRate > 0 ? (burstFrames * 1000 + dstRate - 1) / dstRate : 0;
    const char* bs = getenv("N64_AUDIO_BURST_START");
    const bool burstStart = !(bs && *bs == '0') && !(sm && atoi(sm) > 0) && burstMs >= 15;
    // At most 60 ms (Odin 3 Portal, plain stream with 40 ms bursts, run-ahead 1: three bursts started at 123 ms; 60 ms
    // underran 6-10 times in the first 5 s and never after, 40 ms 10-34, audab2-o3p).
    const int autoStartB = burstStart ? std::max(autoStart, std::min(3 * burstMs, 60)) : autoStart;
    // Android's ordinary mixer path on the built-in speaker (an equalizer on all sound, or no fast slot left): a shorter queue
    // and buffer, slow_path.h. Not with a start set by hand (N64_AUDIO_START_MS).
    const char* sl = getenv("N64_AUDIO_SLOW");
    const char* sd = getenv("N64_AUDIO_STEADY"); steady_ = !(sd && *sd == '0');
    const int outId = AAudioStream_getDeviceId(stream_);
    const bool speaker = outId > 0 && (outId == speakers_[0] || outId == speakers_[1]);
    slowPath_ = !(sl && *sl == '0') && !(sm && atoi(sm) > 0) && autoStartB > slowpath::kShortMs &&
                slowpath::applies(!plain_, AAudioStream_getPerformanceMode(stream_), speaker, mode == 0, netplay, burstMs);
    loadFrames_ = 0;
    slowLongMs_ = autoStartB;
    const char* room = getenv("N64_AUDIO_BURST_ROOM");
    roomFrames_ = room && *room == '0' ? 0 : burstFrames;
    burstLogged_ = false;
    const int startMs = mode == 1 ? lowMs : mode == 2 ? std::max(60, autoStartB) : autoStartB;
    grow_ = mode != 1;
    target_ = (size_t)dstRate * startMs / 1000 * 2;
    startTarget_ = slowPath_ ? (size_t)dstRate * std::min(slowFloor_.ms, startMs) / 1000 * 2 : target_; quietWindows_ = 0;
    keep_.store(target_, std::memory_order_relaxed);
    {
        const char* fd = getenv("N64_AUDIO_FADE"); fadeOn_ = fd && *fd == '1';
        // On by default since 2026-12-08; N64_AUDIO_SHRINK=0 turns it off.
        const char* sh = getenv("N64_AUDIO_SHRINK"); shrinkOn_ = !(sh && *sh == '0');
        const char* sg = getenv("N64_AUDIO_SOURCE_GUARD"); sourceGuard_ = !(sg && *sg == '0');
        // N64_AUDIO_GROW_ONCE=<ms> (test only): the target grows by this once, as if underruns had grown it, so the shrink
        // can be measured where a game doesn't underrun by itself.
        const char* go = getenv("N64_AUDIO_GROW_ONCE"); growOnceMs_ = go ? atoi(go) : 0; growOnceDone_ = false;
        if (fadeOn_ || shrinkOn_)
            LOGI("audio: dev switches:%s%s", fadeOn_ ? " underrun fade (N64_AUDIO_FADE)" : "",
                 shrinkOn_ ? " target shrinks back (N64_AUDIO_SHRINK)" : "");
    }
    last_[0] = last_[1] = 0; fadeIn_ = 0;
    if (const char* cp = getenv("N64_AUDIO_CAPTURE"); cp && *cp && cap_buf_.empty()) {
        capPath_ = cp;
        cap_buf_.assign((size_t)dstRate * 2 * 30, 0.0f);
        capN_ = 0; capWritten_ = false;
        LOGI("audio: capturing 30 s of output to %s (N64_AUDIO_CAPTURE)", cp);
    }
    {
        const char* cc = getenv("N64_AUDIO_CONCEAL"); conceal_ = !(cc && *cc == '0');
        hist_.assign(conceal_ ? (size_t)dstRate * kConcealMs / 1000 * 2 : 0, 0.0f);
        histW_ = histN_ = 0; concealing_ = false; concealAt_ = 0;
        concealedFrames_.store(0, std::memory_order_relaxed);
        if (conceal_) LOGI("audio: gap replay on (N64_AUDIO_CONCEAL=0 off): the last %d ms, back and forth", kConcealMs);
    }
    {
        const char* ts = getenv("N64_AUDIO_STRETCH"); stretchOn_ = ts && *ts == '1';
        stSeq_ = (size_t)srcRate * 40 / 1000; stOverlap_ = (size_t)srcRate * 8 / 1000; stSeek_ = (size_t)srcRate * 15 / 1000;
        stActive_ = false; stSpeed_ = -1; stCarry_ = 0; keepPitch_ = keepDrain_ = false; fastGain_ = gainNow_ = 1.0f; stretchReset();
        if (stretchOn_) LOGI("audio: time stretch ready (N64_AUDIO_STRETCH=1): on below %.1f%% speed, or %.1f%% when the ring runs dry, off above %.1f%%",
                             kStretchOn * 100, kStretchDry * 100, kStretchOff * 100);
    }
    { const char* rd = getenv("N64_RESUME_DROP"); resumeDropOn_ = !(rd && *rd == '0'); }
    { const char* xf = getenv("N64_AUDIO_XFADE"); xfadeOn_ = !(xf && *xf == '0'); }
    resumeDrop_.store(false, std::memory_order_relaxed);
    pos_ = 0.0; prev_[0] = prev_[1] = 0;
    cap_ = (size_t)dstRate * 2 * 2 / 5; // ~400 ms stereo: room for a game's 100 ms lump on top of the wait's ceiling
    ring_.assign(cap_, 0);
    r_ = w_ = 0;
    lastW_ = 0; avgWrite_ = -1; excess_ = 0; lump_.reset();
    { const char* sm = getenv("N64_AUDIO_SMOOTH"); smoothMode_ = sm && *sm == '1' ? 1 : sm && *sm == '0' ? 0 : -1; }
    smooth_ = smoothMode_ == 1;
    if (smoothMode_ >= 0) LOGI("audio: smoothed audio wait forced %s (N64_AUDIO_SMOOTH)", smooth_ ? "on" : "off");
    // AAudio defaults the buffer to its whole capacity (8 bursts on the Flip and the Portal: 43 and
    // 32 ms of extra latency). Start at 2 bursts; takeStats adds a burst per xrun.
    AAudioStream_setBufferSizeInFrames(stream_, (slowPath_ ? slowBuf_.halves : 4) * AAudioStream_getFramesPerBurst(stream_) / 2);
    xruns_ = 0;
    LOGI("audio: core %d Hz -> device %d Hz, perf mode %d, sharing %d, burst %d, buffer %d of %d, latency %s (target %d ms)", srcRate, dstRate,
         AAudioStream_getPerformanceMode(stream_), AAudioStream_getSharingMode(stream_), AAudioStream_getFramesPerBurst(stream_),
         AAudioStream_getBufferSizeInFrames(stream_), AAudioStream_getBufferCapacityInFrames(stream_),
         mode == 1 ? "low" : mode == 2 ? "safe" : "auto", startMs);
    if (!steady_) LOGI("audio: rate control as before (N64_AUDIO_STEADY=0)");
    if (slowPath_)
        LOGI("audio: ordinary mixer path on the speaker, shorter queue: %d ms, down to %d while it holds, %.1f bursts in the buffer (N64_AUDIO_SLOW=0 off)",
             startMs, std::min(slowFloor_.ms, startMs), slowBuf_.halves / 2.0);
    {
        const char* sw = getenv("N64_AUDIO_STALL_WATCH"); stallWatch_ = !(sw && *sw == '0');
        const char* st = getenv("N64_AUDIO_STALL_TEST"); stallTestS_ = st ? atof(st) : 0;
        stallTestFrames_ = 0;
        { const char* lt = getenv("N64_AUDIO_LOSE_TEST"); loseTestS_ = lt ? atof(lt) : 0; }
    }
    ++opens_;
    cbNs_.store(0, std::memory_order_relaxed);
    startedNs_ = nowNs();
    // Reopened mid-play: the game doesn't wait for the new output to start either (a Bluetooth one can take a while).
    if (again && resumeDropOn_) resumeDrop_.store(true, std::memory_order_release);
    // Reopened while paused: left open, the resume starts it.
    if (!again && !paused_ && AAudioStream_requestStart(stream_) != AAUDIO_OK) lost_ = true;
    return true;
}

void AudioOut::close() {
    stopWorker();
    std::lock_guard<std::mutex> lk(streamMutex_);
    retryNs_ = 0;
    if (!stream_) return;
    endStream();
}

void AudioOut::setPaused(bool p) {
    std::lock_guard<std::mutex> lk(streamMutex_);
    paused_ = p;
    if (p) devicesChanged_.store(false, std::memory_order_release); // while playing, the error callback tells
    if (!p) discard(); // the queue starts over too
    if (recovering_ || !stream_) return;
    if (!p && resumeDropOn_) resumeDrop_.store(true, std::memory_order_release);
    if (!p) startedNs_ = nowNs();
    if (p) { AAudioStream_requestPause(stream_); return; }
    const aaudio_result_t res = AAudioStream_requestStart(stream_);
    const aaudio_stream_state_t st = AAudioStream_getState(stream_);
    if (audioroute::lostAtStart(res, (int)st)) {
        // The emulation thread reopens it at its next frame; the stall watchdog took 2 s to notice.
        LOGE("audio: the stream didn't start after the pause (%d, stream state %d), reopening it", res, (int)st);
        lost_ = true;
    }
}

void AudioOut::setPanelRefreshNs(uint64_t ns) {
    if (recovering_) return;
    panelRefreshNs_ = ns;
    if (smoothMode_ != -1) return;
    bool on = ns > 0 && ns < 15000000; // faster than ~66 Hz
    if (on == smooth_) return;
    smooth_ = on;
    lastW_ = w_.load(std::memory_order_relaxed); avgWrite_ = -1; excess_ = 0;
    LOGI("audio: smoothed audio wait %s (panel refresh %.2f ms)", on ? "on" : "off", ns / 1e6);
}

void AudioOut::watchStream() {
    if (recovering_) return;
    if (stallWatch_ && stream_ && !paused_ && !lost_) {
        const int64_t now = nowNs(), cb = cbNs_.load(std::memory_order_relaxed);
        const bool started = cb >= startedNs_;   // a callback since the start or resume
        const int64_t since = started ? cb : startedNs_.load();
        // A delayed callback may still arrive before teardown. Trim stale audio
        // on the consumer side even if a large write raised the wait ceiling.
        if (resumeDropOn_ && now - since >= kNoWaitNs)
            resumeDrop_.store(true, std::memory_order_release);
        if (now - since > (started ? kStallNs : kFirstNs)) {
            LOGE("audio: no sound asked for in %.0f ms (stream state %d%s)", (now - since) / 1e6,
                 (int)AAudioStream_getState(stream_), started ? "" : ", never started");
            lost_ = true;
        }
    }
    reopenIfLost();
}

int64_t AudioOut::waitBudgetUs() const {
    const int64_t cb = cbNs_.load(std::memory_order_relaxed);
    return cb < startedNs_ ? 0 : (cb + kNoWaitNs - nowNs()) / 1000;
}

void AudioOut::slowBuffer() {
    if (!slowBuf_.due()) return;
    const int x = AAudioStream_getXRunCount(stream_);
    if (slowBuf_.enough(x - xruns_, fed_.load(std::memory_order_relaxed))) { xruns_ = x; return; }
    slowBuf_.ranShort();
    const int size = AAudioStream_setBufferSizeInFrames(stream_, slowBuf_.halves * AAudioStream_getFramesPerBurst(stream_) / 2);
    LOGI("audio: shorter queue: %d xruns, buffer now %d frames (%.1f bursts)%s", x - xruns_, size, slowBuf_.halves / 2.0,
         fed_.load(std::memory_order_relaxed) ? "" : ", before the first sound");
    xruns_ = x;
}

void AudioOut::setOutputs(const int* ids, const int* kinds, int n) {
    std::lock_guard<std::mutex> lk(outputsMutex_);
    outputs_.clear();
    for (int i = 0; i < n; ++i) outputs_.push_back({ids[i], kinds[i]});
}

soundstats::Path AudioOut::path() {
    soundstats::Path p;
    if (recovering_ || !stream_) return p;
    p.mode = AAudioStream_getPerformanceMode(stream_);
    p.burstMs = dstRate_ > 0 ? AAudioStream_getFramesPerBurst(stream_) * 1000.0 / dstRate_ : -1;
    p.exclusive = AAudioStream_getSharingMode(stream_) == AAUDIO_SHARING_MODE_EXCLUSIVE ? 1 : 0;
    p.opens = opens_;
    const int id = AAudioStream_getDeviceId(stream_);
    std::lock_guard<std::mutex> lk(outputsMutex_);
    for (const auto& [out, kind] : outputs_) if (out == id && id > 0) p.out = kind;
    return p;
}

void AudioOut::stateLoaded() {
    discard();
    const char* off = getenv("N64_AUDIO_LOAD_DRAIN");
    if (recovering_) return;
    loadFrames_ = slowPath_ && steady_ && !(off && *off == '0') ? 1500 : 0;
}

void AudioOut::waitForRoom() {
    watchStream();
    if (recovering_ || !stream_) return;
    if (slowPath_) slowBuffer();
    if (resumeDrop_.load(std::memory_order_acquire)) {
        // Resumed or reopened, and the callback hasn't run yet: no wait, however long it takes (see resumeDrop_). The
        // speed cap paces, and the stall watchdog reopens a stream that never starts.
        lastW_ = w_.load(std::memory_order_relaxed);
        steadyFill_.reset(); slowBuf_.settling = true; slowRoom_.clean = false; // the xruns of a pause and a start aren't the buffer's
        return;
    }
    ++stFrames_;
    // Waits only above target + one frame of audio: where vsync paces the frames (fill near the
    // target via rate control), audio then never delays a frame past its vsync.
    const size_t frameAudio = (size_t)dstRate_ / 60 * 2;
    size_t ceiling = target_ + frameAudio;
    // Samples written since the last call (one frame's audio).
    size_t w = w_.load(std::memory_order_relaxed);
    double wrote = (double)((w + cap_ - lastW_) % cap_);
    lastW_ = w;
    // A game that hands over its sound in lumps: Pokemon Puzzle League's intro gives 100 ms (4,410 frames) every
    // sixth frame and nothing between. Waiting down to target + a frame after a lump left too little for the empty
    // frames after it (Odin 3 Portal: 174 + 147 underruns in its first 10 s). The ceiling is raised by the largest
    // frame's audio lately above a normal frame's; it fades by 1% a frame (~3 s back to normal once the lumps stop).
    const size_t lump = (size_t)lump_.add(wrote, (double)frameAudio, smooth_); // lump_room.h
    // With the smoothed wait (fast panels) the fading excess below covers a lump, its waits spread over the empty
    // frames (this rule alone bunched them: one 38-50 ms wait after each lump), now the ring lets it reach 100 ms.
    // The excess fades 3% a frame, so it ends a little below zero by the next lump: two frames more while lumps come
    // (35 short underruns in Puzzle League's intro without them).
    if (!smooth_) ceiling += lump; else if (lump) ceiling += 2 * frameAudio;
    if (smooth_) {
        // Against their running average; a burst raises the ceiling by what it brought above the average, an empty
        // frame lowers it, so frames start evenly.
        if (frames_ > 0) {
            // Starts from the first frame's sound, but at most a normal frame's: a start that brought three frames' worth at once
            // left the average high for seconds, every later frame read as an empty one and the wait held the ring near zero
            // (RG 476H, Super Mario 64 at 1x: 49.5 fps and 187 gaps in the first 5 s).
            if (avgWrite_ < 0) avgWrite_ = std::min(wrote, 2.0 * dstRate_ / frameRate_);
            avgWrite_ += 0.02 * (wrote - avgWrite_);
            double lim = (double)cap_ / 4;
            excess_ = std::max(-lim, std::min(lim, 0.97 * excess_ + (wrote - avgWrite_)));
        }
        ceiling = (size_t)std::max(0.0, (double)ceiling + excess_);
    }
    // Waiting for a 20 ms mixer burst can miss a refresh and suppress the positive rate correction
    // below. After a load let that correction drain the surplus as the target steps down.
    // Withdraw the extra frame over the last five seconds at 60 Hz.
    if (loadFrames_ > 0) {
        if (smooth_ && !stActive_ && !keepDrain_ && stCarry_ <= 0 && !startFill_.waiting())
            ceiling += frameAudio * std::min(loadFrames_, 300) / 300;
        --loadFrames_;
    }
    if (stCarry_ > 0) { // after the time stretch: the rest of its sound drains by the rate control below, not by a wait
        stCarry_ = std::max(0.0, stCarry_ - 0.008 * (double)frameAudio);
        ceiling += (size_t)stCarry_;
    }
    // While the first sound waits for a full ring, the callback takes nothing below that: a wait down to less (after a lump,
    // smoothed) would last until it gives up.
    if (startFill_.waiting()) ceiling = std::max(ceiling, keep_.load(std::memory_order_relaxed));
    // On a fast timed panel the next 20 ms callback can straddle an entire
    // display frame. Allow one burst of phase error before sleeping. Keep
    // rate control aimed at the original target and retain the hard wait.
    if (slowpath::timedRoom(slowPath_, dstRate_, roomFrames_, panelRefreshNs_, displayPaces_) &&
            smooth_ && !stActive_ && !keepDrain_ && !startFill_.waiting() && ceiling < cap_ / 2) {
        ceiling += std::min(size_t(roomFrames_) * 2, cap_ / 2 - ceiling);
        if (!burstLogged_) {
            LOGI("audio: timed burst room %d frames", roomFrames_);
            burstLogged_ = true;
        }
    }
    bool waited = false;
    // Sleep for as long as the excess takes to play, then check again (the callback drains in bursts):
    // a few wake-ups per frame. Polling every 250 us was ~47 per frame, ~3.5% of the Duo's CPU samples.
    auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(100); // never deadlock
    for (size_t f; !stActive_ && !keepDrain_ && (f = fill()) > ceiling && !lost_ && std::chrono::steady_clock::now() < deadline;) {
        const int64_t budget = waitBudgetUs();
        if (budget <= 0) {
            if (resumeDropOn_) resumeDrop_.store(true, std::memory_order_release);
            steadyFill_.reset();
            return;
        }
        long us = (long)((double)(f - ceiling) * 1e6 / (dstRate_ * 2.0));
        const auto delay = std::min<int64_t>(budget, std::max(250L, us));
        hitch::PaceSleep sleep(hitch::SleepFor::Sound, delay * 1000);
        std::this_thread::sleep_for(std::chrono::microseconds(delay));
        waited = true;
    }
    // Fill right before the frame: target + a frame when audio paces the frames, ~target when vsync does.
    size_t f = fill();
    fillSum_ += f; ++fillCount_;
    // Dynamic rate control: resample up to 1% faster/slower (17 cents) to hold the fill at the
    // target when vsync, not audio, paces the frames: the clocks differ slightly and frames that
    // miss a vsync produce no audio (Retroid Flip menus: ~0.8% of frames). The integral part only
    // learns from moderate errors (not slowdowns). While audio paces (it waited), the correction
    // fades and never pulls the fill down, which would only speed the game up.
    ++frames_;
    // While the time stretch is on, its tempo steers the fill: the resampler stays at the plain rate, or the pitch moves.
    if (stActive_ || keepDrain_) { step_ = baseStep_; steadyFill_.reset(); return; }
    if (stCarry_ > 0) {
        // 1% faster until the fill is back at the target; the integral doesn't learn from it, or it would then overshoot.
        if (f > target_) { step_ = baseStep_ * 1.01; steadyFill_.reset(); return; }
    }
    const double steer = steady_ ? steadyFill_.add((double)f, (double)target_) : (double)f; // see rate_control.h
    double err = std::max(-1.0, std::min(1.0, (steer - (double)target_) / (double)target_));
    const double dead = steady_ ? ratectl::kDeadBand : 0.1;
    if (err > -dead && err < dead) err = 0; // within ~4 ms: the wait loop's own granularity
    // Timed pacing (2026-11-22, N64_AUDIO_DRAIN=0 off): the display grid paces the frames, so a wait here means the
    // audio clock is the slower one and has taken over the pacing: the fill sat at 2x the target (40/20 ms), every
    // frame waited ~13 ms for audio and timed pacing fell behind its grid for good (Odin 2 Portal: 100 of 300 slots
    // missed). There a full ring is drained by playing up to 1% faster, the integral learning from it too.
    static const bool drain = !(getenv("N64_AUDIO_DRAIN") && *getenv("N64_AUDIO_DRAIN") == '0');
    const bool displayPaces = drain && displayPaces_;
    // N64_AUDIO_DRIFT=<fraction> (dev, Run 2 Batch 1x idea (c), 2026-11-30): how far the resampler may move (0.01, 17 cents),
    // so the sound can follow a panel up to that far from the game's rate (RG 55G1: 1.4%) with N64_PACE60_NEAR.
    static const double drift = getenv("N64_AUDIO_DRIFT") && atof(getenv("N64_AUDIO_DRIFT")) > 0
        ? std::min(0.03, atof(getenv("N64_AUDIO_DRIFT"))) : 0.01;
    if (waited && !displayPaces) { drcI_ *= 0.95; err = std::min(err, 0.0); }
    else if (err > -0.75 && (err < 0.75 || displayPaces)) drcI_ = std::max(-drift, std::min(drift, drcI_ + 0.0001 * (steady_ ? steadyFill_.learn(err) : err)));
    step_ = baseStep_ * (1.0 + std::max(-drift, std::min(drift, (steady_ ? steadyFill_.pull(err) : 0.005 * err) + drcI_)));
}

double AudioOut::outputLatencyMs() {
    if (recovering_ || !stream_) return -1;
    int64_t pos = 0, ns = 0;
    if (AAudioStream_getTimestamp(stream_, CLOCK_MONOTONIC, &pos, &ns) != AAUDIO_OK) return -1;
    timespec ts; clock_gettime(CLOCK_MONOTONIC, &ts);
    int64_t now = ts.tv_sec * 1000000000LL + ts.tv_nsec;
    // The frame written now plays after the ones queued ahead of it.
    int64_t playedNow = pos + (now - ns) * dstRate_ / 1000000000LL;
    return (AAudioStream_getFramesWritten(stream_) - playedNow) * 1000.0 / dstRate_;
}

void AudioOut::takeStats(bool keepingUp, double& fillMs, double& targetMs, int& underruns, double emulatedSecs, bool tooSlow) {
    if (recovering_) {
        fillMs = targetMs = 0;
        underruns = underruns_.exchange(0);
        return;
    }
    if (stream_ && !(slowPath_ && slowBuf_.halves < 4)) { // slowBuffer reads the count until then
        int x = AAudioStream_getXRunCount(stream_);
        if (x > xruns_) {
            int32_t size = AAudioStream_getBufferSizeInFrames(stream_) + AAudioStream_getFramesPerBurst(stream_);
            if (size <= AAudioStream_getBufferCapacityInFrames(stream_)) {
                AAudioStream_setBufferSizeInFrames(stream_, size);
                LOGI("audio: %d xruns, buffer now %d frames", x - xruns_, size);
            }
            xruns_ = x;
        }
    }
    auto ms = [this](double samples) { return samples / 2 * 1000.0 / dstRate_; };
    if (!cap_buf_.empty() && !capWritten_ && capN_.load(std::memory_order_acquire) == cap_buf_.size()) {
        if (FILE* fp = fopen(capPath_.c_str(), "wb")) {
            fwrite(cap_buf_.data(), sizeof(float), cap_buf_.size(), fp);
            fclose(fp);
            LOGI("audio: capture written, %d Hz stereo float, %s", dstRate_, capPath_.c_str());
        } else LOGE("audio: can't write the capture to %s", capPath_.c_str());
        capWritten_ = true;
    }
    if (const double held = startFill_.takeHeldMs(); held >= 0) LOGI("audio: the first sound after the state waited %.0f ms for a full queue", held);
    fillMs = fillCount_ ? ms(fillSum_ / fillCount_) : 0;
    fillSum_ = 0; fillCount_ = 0;
    underruns = underruns_.exchange(0);
    // Source gaps (2026-12-17, Bust-A-Move 2 reports 2343/2559): a game that hands over less sound than the stream plays
    // (Bust-A-Move 2 starts one AI DMA per frame it draws and none while it stalls 1-3 s between scenes, so the N64's
    // own AI runs dry) empties the ring however much is queued. Those underruns are still counted and reported, but a
    // window whose source deficit (frames played minus the game's frames at the device rate) covers at least half of
    // the frames the ring couldn't fill doesn't grow the target (it grew 40 -> 145 ms in two minutes of the attract
    // loop, more lag for the rest of the play) and counts as quiet for the shrink. The deficit is against the window's
    // emulated time (VIs run / the game's rate, from the host), not what was played: a slow or late frame gives less
    // sound per real second but the full amount per emulated second, so it is no deficit and still grows the target
    // (Odin 3 F-Zero X 8x at 44 fps read as a source gap when measured against what was played; so would a window at
    // 97.5-100% speed, whose speed shortfall alone can exceed half of a late frame's starvation). Without a time from
    // the host, what was played. N64_AUDIO_SOURCE_GUARD=0: the old way.
    const long long srcW = srcWin_.exchange(0), outW = outWin_.exchange(0), shortW = shortWin_.exchange(0);
    const double wanted = emulatedSecs >= 0 ? emulatedSecs * dstRate_ : (double)outW;
    const double deficit = srcRate_ > 0 ? wanted - (double)srcW * dstRate_ / srcRate_ : 0.0;
    const bool sourceGap = sourceGuard_ && underruns && shortW > 0 && deficit >= 0.5 * (double)shortW &&
                           !(slowPath_ && slowpath::windowEdge(deficit, dstRate_));
    if (sourceGap)
        LOGI("audio: %d underruns, %lld frames short, the game %.0f frames short of its %s: %s", underruns, shortW,
             deficit, emulatedSecs >= 0 ? "emulated time" : "played time", sourceGap ? "source gaps, target kept" : "not a source gap");
    const int hostUnderruns = sourceGap ? 0 : underruns;
    size_t step = (size_t)dstRate_ / 100 * 2; // 10 ms
    const double before = ms((double)target_);
    // Not in the first window (450 frames): every start has gaps there, whatever is queued.
    const double shortMs = shortW * 1000.0 / dstRate_;
    // No stream (the output went away and couldn't be opened again yet): nothing to adjust, and AAudio must not be asked.
    if (stream_) {
        const int floorMs = slowPath_ && hostUnderruns && keepingUp && frames_ > 450 ? slowFloor_.gaps(hostUnderruns, shortMs, before, slowLongMs_) : 0;
        if (floorMs) {
            startTarget_ = (size_t)dstRate_ * floorMs / 1000 * 2;
            target_ = std::max(target_, startTarget_);
            LOGI("audio: shorter queue: %d gaps (%.1f ms) with %.0f ms, now at least %d ms for this play", hostUnderruns, shortMs, before, floorMs);
        } else if (grow_ && hostUnderruns && keepingUp && frames_ > 600 && ms((double)(target_ + step)) <= kMaxTargetMs)
            target_ += step;
        if (slowPath_ && slowBuf_.gameTooSlow(tooSlow && frames_ > 450, hostUnderruns)) {
            slowFloor_.ms = slowLongMs_; startTarget_ = (size_t)dstRate_ * slowLongMs_ / 1000 * 2;
            target_ = std::max(target_, startTarget_);
            const int size = AAudioStream_setBufferSizeInFrames(stream_, slowBuf_.halves * AAudioStream_getFramesPerBurst(stream_) / 2);
            LOGI("audio: shorter queue: the game is too slow for its sound (%d gaps, %.1f ms), back to %d ms and a buffer of %d frames for this play",
                 hostUnderruns, shortMs, slowLongMs_, size);
        }
        if (growOnceMs_ > 0 && !growOnceDone_ && keepingUp && frames_ > 600) {
            size_t add = (size_t)dstRate_ * growOnceMs_ / 1000 * 2;
            if (ms((double)(target_ + add)) <= kMaxTargetMs) target_ += add;
            growOnceDone_ = true;
            LOGI("audio: target grown to %.0f ms for the test (N64_AUDIO_GROW_ONCE)", ms((double)target_));
        }
        const int left = slowPath_ ? slowLeft_.exchange(INT_MAX) : INT_MAX;
        if (shrinkOn_ && slowPath_ && (int)(ms((double)target_) + 0.5) <= slowLongMs_) {
            bool stay;
            const int step5 = slowRoom_.step(ms(left), !underruns && keepingUp && left != INT_MAX, stay);
            const int now = (int)(ms((double)target_) + 0.5), next = std::min(slowLongMs_, std::max(slowFloor_.ms, now + step5));
            if (next != now) target_ = (size_t)dstRate_ * next / 1000 * 2;
            if (stay && next > slowFloor_.ms) {
                slowFloor_.ms = next; startTarget_ = target_;
                LOGI("audio: shorter queue: only %.1f ms left with %d ms, now at least %d ms for this play", ms(left), now, next);
            } else if (next < now) LOGI("audio: shorter queue: down to %d ms (%.1f ms left with %d)", next, ms(left), now);
            quietWindows_ = 0;
        } else if (shrinkOn_) {
            // N64_AUDIO_SHRINK: two quiet windows (10 s), then 5 ms back a window, never below where it started.
            quietWindows_ = hostUnderruns ? 0 : quietWindows_ + 1;
            if (quietWindows_ >= 2 && target_ > startTarget_) {
                size_t down = std::min(step / 4 * 2, target_ - startTarget_); // 5 ms, whole stereo frames
                target_ -= down;
                LOGI("audio: target back down to %.0f ms after %d s without an underrun", ms((double)target_), quietWindows_ * 5);
            }
        }
    }
    if (stTempoN_ && keepPitch_) LOGI("audio: keep pitch, tempo %.1f%% mean, CPU %.1f ms", stTempoSum_ * 100 / stTempoN_, stCpuMs_);
    if (keepPitch_) { stTempoSum_ = 0; stTempoN_ = 0; stCpuMs_ = 0; }
    if (stretchOn_ && !keepPitch_ && (stActive_ || stOns_ || stOffs_)) { // windows with any stretching only
        LOGI("audio: time stretch %s, sound at %.1f%%, frames at %.1f%%, tempo %.1f%% mean, on %d times, off %d, CPU %.1f ms", stActive_ ? "on" : "off",
             std::max(0.0, stSpeed_) * 100, stFrameSpeed_ * 100, stTempoN_ ? stTempoSum_ * 100 / stTempoN_ : 100.0, stOns_, stOffs_, stCpuMs_);
        stTempoSum_ = 0; stTempoN_ = 0; stCpuMs_ = 0; stOns_ = stOffs_ = 0;
    }
    if (conceal_)
        if (const long long cf = concealedFrames_.exchange(0, std::memory_order_relaxed); cf > 0)
            LOGI("audio: gap replay covered %.0f of %.0f ms short", cf * 1000.0 / dstRate_, shortW * 1000.0 / dstRate_);
    keep_.store(target_, std::memory_order_relaxed);
    targetMs = ms((double)target_);
}

// Returns false if the ring stayed full (paused / stalled consumer).

bool AudioOut::push(float left, float right) {
    // A whole stereo frame at a time: with one sample a time, a callback that ran dry between the two played the left one,
    // and every frame after it with left and right swapped.
    const size_t w = w_.load(std::memory_order_relaxed);
    const size_t next = (w + 2) % cap_;
    int spins = 0;
    for (size_t r; (r = r_.load(std::memory_order_acquire)) == next || r == (w + 1) % cap_;) { // full: wait for consumer
        // Once a wait gave up, drop samples without waiting until the consumer moves again: a stream that stalls
        // without reporting an error cost ~0.5 s on every write, so the game crawled.
        if (keepPitch_) return false; // fast-forward and slow motion never wait for room: what doesn't fit is dropped
        // Nothing takes sound until the stream has started: a wait here only held the game up (650 ms in one frame).
        if (resumeDrop_.load(std::memory_order_relaxed)) return false;
        if (lost_ || stalled_ || ++spins > 2000 || waitBudgetUs() <= 0) { stalled_ = true; return false; }
        hitch::Span span(hitch::AUDIO);
        std::this_thread::sleep_for(std::chrono::microseconds(250));
    }
    stalled_ = false;
    ring_[w] = left;
    ring_[(w + 1) % cap_] = right;
    w_.store(next, std::memory_order_release);
    fed_.store(true, std::memory_order_relaxed);
    return true;
}

void AudioOut::takeRates(double secs, double& inHz, double& outHz) {
    inHz = secs > 0 ? srcFrames_.exchange(0) / secs : 0;
    outHz = secs > 0 ? outFrames_.exchange(0) / secs : 0;
}

void AudioOut::write(const int16_t* frames, size_t frameCount) {
    if (recovering_ || !stream_ || !frameCount) return;
    startsOver(1);
    soundWritten(frames, frameCount);
    srcFrames_.fetch_add((long long)frameCount, std::memory_order_relaxed);
    srcWin_.fetch_add((long long)frameCount, std::memory_order_relaxed);
    if (keepPitch_) {
        if (drainKeepPitch(frames, frameCount)) return;
        endKeepPitch();
    }
    if (stretchOn_) { stretchWrite(frames, frameCount); return; }
    // Keep pitch needs the sound just played to start without a gap (stretchJoin), also with the time stretch off.
    if (keepPitchSet_.load(std::memory_order_relaxed)) keepRecent(frames, frameCount); else if (!stIn_.empty()) stretchReset();
    resample(frames, frameCount);
}

void AudioOut::resample(const int16_t* frames, size_t frameCount) {
    // Linear interpolation between prev_ and each new source frame.
    if (fresh_ && frameCount) { prev_[0] = frames[0]; prev_[1] = frames[1]; fresh_ = false; }
    for (size_t i = 0; i < frameCount; ++i) {
        const int16_t* cur = frames + i * 2;
        while (pos_ < 1.0) {
            const float t = (float)pos_, k = 1.0f / 32768;
            if (!push((prev_[0] + (cur[0] - prev_[0]) * t) * k, (prev_[1] + (cur[1] - prev_[1]) * t) * k)) return;
            pos_ += step_;
        }
        pos_ -= 1.0;
        prev_[0] = cur[0]; prev_[1] = cur[1];
    }
}

void AudioOut::stretchReset() {
    stIn_.clear(); stPos_ = 0; stSkipFrac_ = 0; stStart_ = 0;
    stTail_.clear(); stTailEnd_ = 0;
    stLastNs_ = 0; stWall_ = 0; stSrc_ = 0; stFrames_ = 0; stLow_ = stDryLow_ = stHigh_ = 0; stDry_ = totalUnderruns();
}

void AudioOut::stretchEmit(const float* frames, size_t frameCount) {
    stOut_.resize(frameCount * 2);
    const float slew = 1.0f / (float)std::max<size_t>(stOverlap_, 1); // a change of volume over 8 ms at most, not a click
    for (size_t i = 0; i < frameCount; ++i) {
        if (gainNow_ != fastGain_) gainNow_ = gainNow_ < fastGain_ ? std::min(fastGain_, gainNow_ + slew) : std::max(fastGain_, gainNow_ - slew);
        for (size_t j = i * 2; j < i * 2 + 2; ++j) stOut_[j] = (int16_t)std::lrintf(std::max(-32768.0f, std::min(32767.0f, frames[j] * gainNow_)));
    }
    resample(stOut_.data(), frameCount);
}

void AudioOut::keepRecent(const int16_t* frames, size_t frameCount) {
    stIn_.insert(stIn_.end(), frames, frames + frameCount * 2);
    const size_t need = stSeq_ + stSeek_;
    if (stIn_.size() / 2 > need + 8192) stIn_.erase(stIn_.begin(), stIn_.end() - (std::ptrdiff_t)(need * 2));
}

void AudioOut::stretchFlush() {
    size_t from = std::max(stPos_, stStart_);
    if (!stTail_.empty()) { stretchEmit(stTail_.data(), stTail_.size() / 2); from = stTailEnd_; }
    if (stIn_.size() / 2 > from) stretchEmit(stIn_.data() + from * 2, stIn_.size() / 2 - from);
}

// Turning on: whether the sound kept from before is joined yet.
bool AudioOut::stretchJoin() {
    const size_t need = stSeq_ + stSeek_;
    if (stStart_) {
        // The ring is dry when it turns on, so it doesn't wait for a whole sequence of new sound: the first one is read
        // back from what was just played and joins at the new sound's first 8 ms.
        const size_t end = stStart_ + stOverlap_;
        if (stIn_.size() / 2 < end) return false;
        if (end >= need) {
            stTail_.assign(stIn_.begin() + (std::ptrdiff_t)(stStart_ * 2), stIn_.begin() + (std::ptrdiff_t)(end * 2));
            stTailEnd_ = end; stPos_ = end - need;
        } else stPos_ = stStart_;
        stStart_ = 0;
    }
    return true;
}

// Normal speed again after Keep pitch, the ring still fuller than its target (slow motion holds it so): this sound goes through
// the stretch too, up to half as fast again at its own pitch, until the ring is back (within a second or so). The rate control's
// 1% took ten seconds, with the sound that much late. False once it is done.
bool AudioOut::drainKeepPitch(const int16_t* frames, size_t frameCount) {
    const size_t f = fill();
    keepSpeed_ = 1;
    if (!keepDrain_) { keepDrain_ = true; drainLeft_ = 2LL * srcRate_; } // two seconds at most
    if (f <= target_ * 3 / 4 || drainLeft_ <= 0) return false; // the end itself brings some 20 ms
    drainLeft_ -= (long long)frameCount;
    fastGain_ = 1.0f;
    stIn_.insert(stIn_.end(), frames, frames + frameCount * 2);
    if (stretchJoin()) stretchSequences(1.0 + 0.5 * std::max(0.2, std::min(1.0, ((double)f - (double)target_) / (double)target_ + 0.2)));
    return true;
}

// Keep pitch over (normal speed again): its end joins the newest sound as the time stretch's does, with only as much of it
// as the ring has room for, so the next frames don't wait for it to play.
void AudioOut::endKeepPitch() {
    fastGain_ = 1.0f; // the end goes from its volume (Quieter) back to full
    const double drc = stDrc_;
    stretchEnd(); // with keepPitch_ still on: push doesn't wait
    if (!stActive_) drcI_ = drc; // no slow stretch before it: the correction is the clocks' own
    keepPitch_ = keepDrain_ = false; gainNow_ = 1.0f;
    // The last 55 ms stay, all of it played by now: slow motion straight after fast-forward (a frame between them) joins on to it.
    std::vector<float> last(stIn_.end() - (std::ptrdiff_t)std::min(stIn_.size(), (stSeq_ + stSeek_) * 2), stIn_.end());
    stActive_ = false; stSpeed_ = -1; stretchReset();
    stIn_ = std::move(last);
}

void AudioOut::stretchEnd() {
    const size_t n = stIn_.size() / 2, O = stTail_.size() / 2, f = fill();
    const size_t room = f < target_ ? (size_t)((double)(target_ - f) / 2 * srcRate_ / dstRate_) : 0;
    const size_t keep = std::max(O + stSeek_, room); // source frames, from the newest back
    if (!O || n < keep || n - keep <= stTailEnd_) stretchFlush(); // it holds no more than there is room for
    else {
        // The best match for the kept end within the seek range, as in stretchSequences.
        const float* base = stIn_.data() + (n - keep) * 2;
        size_t off = 0;
        float best = -1e30f;
        for (size_t o = 0; o < stSeek_; o += 2) {
            float c = 0, e = 1e-3f;
            for (size_t k = 0; k < O; k += 2) {
                const float a = stTail_[k * 2] + stTail_[k * 2 + 1], b = base[(o + k) * 2] + base[(o + k) * 2 + 1];
                c += a * b; e += b * b;
            }
            if (const float s = c / std::sqrt(e); s > best) { best = s; off = o; }
        }
        for (size_t k = 0; k < O; ++k) {
            const float t = (float)(k + 1) / (float)(O + 1);
            for (int ch = 0; ch < 2; ++ch)
                stTail_[k * 2 + ch] = stTail_[k * 2 + ch] * (1.0f - t) + base[(off + k) * 2 + ch] * t;
        }
        stretchEmit(stTail_.data(), O);
        stretchEmit(base + (off + O) * 2, keep - off - O);
    }
    clocksBack();
    LOGI("audio: %s ends: fill %.0f -> %.0f ms, target %.0f", keepPitch_ ? "keep pitch" : "time stretch", f / 2 * 1000.0 / dstRate_, fill() / 2 * 1000.0 / dstRate_, target_ / 2 * 1000.0 / dstRate_);
}

void AudioOut::clocksBack() {
    const size_t after = fill();
    // Half a frame more than it holds: a game can give more of its sound in one of two frames.
    stCarry_ = (after > target_ ? (double)(after - target_) : 0) + dstRate_ / frameRate_;
    drcI_ = std::max(-0.003, std::min(0.003, stDrc_)); // the clocks' own difference, not what the slow stretch taught it
    // The smoothed wait goes on from the average it had before the stretch, not the stretch's lumps. It isn't learned again
    // from the next write: a game that gives two frames' sound every other frame then had double the average, the ceiling
    // fell to nothing, and frames waited 30 ms with the ring dry.
    lastW_ = w_.load(std::memory_order_relaxed); avgWrite_ = stAvg_ > 0 ? stAvg_ : 2.0 * dstRate_ / frameRate_; excess_ = 0; lump_.reset();
}

// What the stretch and Keep pitch hold isn't played: it belongs to a scene that is over, or to the far side of a long break.
// The clocks go back all the same: left at the stretch's own, frames waited up to 27 ms after it with the queue near empty.
void AudioOut::dropHeld() {
    if (stActive_ || keepPitch_) {
        const double drc = stDrc_;
        LOGI("audio: %s cut: %.0f ms held not played", keepPitch_ ? "keep pitch" : "time stretch",
             (stIn_.size() / 2 - std::min(stIn_.size() / 2, std::max(stTailEnd_ - stTail_.size() / 2, stStart_))) * 1000.0 / srcRate_);
        clocksBack();
        if (!stActive_) drcI_ = drc; // as endKeepPitch: no slow stretch before it, the correction is the clocks' own
        else ++stOffs_;
    }
    stActive_ = keepPitch_ = keepDrain_ = false; stSpeed_ = -1; keepSpeed_ = 1; fastGain_ = gainNow_ = 1.0f;
    stretchReset();
    fresh_ = true;
}

// A shorter break is a slow frame: what is held belongs before the sound that follows. Slow motion's sound comes that much
// further apart (a game that gives it every other frame: 133 ms at 25%), so its break is that much longer.
bool AudioOut::startsOver(double speed) {
    const long long now = nowNs();
    const double slow = std::clamp(std::min(speed, soundSpeed_), 0.1, 1.0);
    const bool gap = soundNs_ && (double)(now - soundNs_) >= 250e6 / slow;
    soundNs_ = now; soundSpeed_ = speed;
    if (!discard_.exchange(false, std::memory_order_acquire) && !gap) return false;
    dropHeld();
    return true;
}

void AudioOut::stretchWrite(const int16_t* frames, size_t frameCount) {
    const long long now = nowNs();
    if (stLastNs_ > 0 && now - stLastNs_ < 250000000LL) { stWall_ += (now - stLastNs_) / 1e9; stSrc_ += (long long)frameCount; }
    else { stWall_ = 0; stSrc_ = 0; stFrames_ = 0; stDry_ = totalUnderruns(); }
    stLastNs_ = now;
    if (stWall_ >= 0.5) {
        const double sound = (double)stSrc_ / srcRate_ / stWall_, ran = stFrames_ / frameRate_ / stWall_;
        const bool first = stSpeed_ < 0;
        stSpeed_ = first ? sound : stSpeed_ + 0.4 * (sound - stSpeed_);
        stFrameSpeed_ = first ? ran : stFrameSpeed_ + 0.4 * (ran - stFrameSpeed_);
        stWall_ = 0; stSrc_ = 0; stFrames_ = 0;
        const double speed = std::max(stSpeed_, stFrameSpeed_), raw = std::max(sound, ran);
        const unsigned dry = totalUnderruns();
        stLow_ = raw < kStretchOn ? stLow_ + 1 : 0;
        stDryLow_ = raw < kStretchDry && dry != stDry_ ? stDryLow_ + 1 : 0;
        stDry_ = dry;
        stHigh_ = speed > kStretchOff ? stHigh_ + 1 : 0;
        if (!stActive_ && (stLow_ >= 3 || stDryLow_ >= 4)) {
            stActive_ = true; stStart_ = stIn_.size() / 2; stCarry_ = 0; stDrc_ = drcI_; stAvg_ = avgWrite_; ++stOns_;
        }
        else if (stActive_ && stHigh_ >= 4) {
            stretchEnd(); stretchReset(); stLastNs_ = now; stActive_ = false; ++stOffs_;
        }
    }
    if (!stActive_) { keepRecent(frames, frameCount); resample(frames, frameCount); return; }
    stIn_.insert(stIn_.end(), frames, frames + frameCount * 2);
    if (!stretchJoin()) return;
    // The game's speed, steered by the ring's fill: a low ring stretches more, a full one less (at
    // twice the target half as fast again, so a game back at full speed isn't held at the old one).
    const double target = (double)std::max<size_t>(target_, 2);
    const double err = std::max(-1.0, std::min(1.0, ((double)fill() - target) / target));
    double tempo = std::max(kStretchMin, std::min(kStretchMax, stSpeed_ * (1.0 + 0.5 * err)));
    // Back at full speed after a deep slowdown the smoothed speed is still low for a second or two, and the ring filled to
    // 350 ms. Past twice the target it plays faster, up to half as fast again, whatever the speed says.
    const double over = ((double)fill() - 2 * target) / target;
    if (over > 0) tempo = std::max(tempo, std::min(1.5, 1.0 + 0.5 * over));
    stTempoSum_ += tempo; ++stTempoN_;
    stretchSequences(tempo);
}

void AudioOut::stretchSequences(double tempo) {
    const size_t S = stSeq_, O = stOverlap_, W = stSeek_;
    while (stIn_.size() / 2 >= stPos_ + S + W) {
        timespec c0; clock_gettime(CLOCK_THREAD_CPUTIME_ID, &c0);
        const float* base = stIn_.data() + stPos_ * 2;
        size_t off = 0;
        if (!stTail_.empty()) {
            // The best match of the kept end within the seek range: normalised cross-correlation in mono, coarse then fine.
            auto score = [&](size_t o) {
                const float* p = base + o * 2;
                float c = 0, e = 1e-3f;
                for (size_t k = 0; k < O; k += 2) {
                    const float a = stTail_[k * 2] + stTail_[k * 2 + 1], b = p[k * 2] + p[k * 2 + 1];
                    c += a * b; e += b * b;
                }
                return c / std::sqrt(e);
            };
            float best = score(0);
            auto take = [&](size_t o) { const float s = score(o); if (s > best) { best = s; off = o; } };
            for (size_t o = 4; o < W; o += 4) take(o);
            const size_t mid = off;
            for (size_t o = mid >= 3 ? mid - 3 : 0; o <= std::min(W - 1, mid + 3); ++o) if (o != mid) take(o);
            for (size_t k = 0; k < O; ++k) {
                const float t = (float)(k + 1) / (float)(O + 1);
                for (int ch = 0; ch < 2; ++ch)
                    stTail_[k * 2 + ch] = stTail_[k * 2 + ch] * (1.0f - t) + base[(off + k) * 2 + ch] * t;
            }
        }
        timespec c1; clock_gettime(CLOCK_THREAD_CPUTIME_ID, &c1);
        stCpuMs_ += (c1.tv_sec - c0.tv_sec) * 1e3 + (c1.tv_nsec - c0.tv_nsec) / 1e6;
        stretchEmit(stTail_.empty() ? base : stTail_.data(), O);
        stretchEmit(base + (off + O) * 2, S - 2 * O);
        stTail_.assign(base + (off + S - O) * 2, base + (off + S) * 2);
        stTailEnd_ = stPos_ + off + S;
        const double skip = tempo * (double)(S - O) + stSkipFrac_;
        stSkipFrac_ = skip - std::floor(skip);
        stPos_ += (size_t)skip;
    }
    if (stPos_ > 16384) {
        // In fast-forward the next read place can be past the sound there is, and the end before it.
        const size_t used = std::min(stPos_, stIn_.size() / 2);
        stIn_.erase(stIn_.begin(), stIn_.begin() + (std::ptrdiff_t)(used * 2));
        stTailEnd_ -= std::min(stTailEnd_, used);
        stPos_ -= used;
    }
}

void AudioOut::writeFast(const int16_t* frames, size_t frameCount, double speed, float gain, bool keepPitch) {
    if (recovering_ || !stream_ || !cap_ || !frameCount) return;
    if (startsOver(speed)) gainNow_ = gain;
    soundWritten(frames, frameCount);
    if (keepPitch_ && !keepPitch) endKeepPitch();
    if (!keepPitch && stretchOn_ && (stActive_ || stLastNs_)) dropHeld(); // starts over after it
    // Steer around the target: up to half again faster when the ring fills, slower when it empties.
    const size_t f = fill();
    fillSum_ += f; ++fillCount_; // the stats line's fill, as waitForRoom keeps it outside fast-forward
    double err = std::max(-1.0, std::min(1.0, ((double)f - (double)target_) / (double)target_));
    // Below 1: slow motion (2026-11-08), its sound slower and lower.
    if (keepPitch) {
        // Keep pitch: the time stretch at the game's speed, steered by the fill the same way. The sound just played is
        // still in stIn_ (write keeps it), so it joins on without a gap.
        if (!keepPitch_) {
            keepPitch_ = true;
            if (!stActive_) { stStart_ = stIn_.size() / 2; stDrc_ = drcI_; stAvg_ = avgWrite_; } // put back when it ends
            stCarry_ = 0;
        }
        keepDrain_ = false;
        fastGain_ = gain;
        step_ = baseStep_;
        stIn_.insert(stIn_.end(), frames, frames + frameCount * 2);
        if (!stretchJoin()) return;
        if (const size_t n = stIn_.size() / 2, need = stSeq_ + stSeek_; speed < 1 && keepSpeed_ >= 1 && n >= need && stPos_ + need > n)
            stPos_ = n - need; // straight from fast-forward, whose next read place is past the sound there is
        keepSpeed_ = speed;
        if (speed < 1) {
            // Slow motion brings its sound in pieces further apart (every 67 ms at 50% in a game that gives two frames' sound
            // every other frame), so the ring is held fuller: half as much again at 50%.
            const double aim = std::min((double)cap_ * 0.6, (double)target_ * (0.5 + 0.5 / std::max(0.1, speed)));
            err = std::max(-1.0, std::min(1.0, ((double)f - aim) / aim));
        }
        const double tempo = std::max(0.1, speed) * (1.0 + 0.5 * err);
        stTempoSum_ += tempo; ++stTempoN_;
        // The ring runs low while the next sequence still waits for its sound (fast-forward straight to slow motion, or a
        // very low speed): it is read a little further back, over sound already heard, rather than leaving a gap.
        const size_t n = stIn_.size() / 2, need = stSeq_ + stSeek_;
        if (f < target_ / 2 && n >= need && stPos_ + need > n) stPos_ = n - need;
        stretchSequences(tempo);
        return;
    }
    const float k = gain * (1.0f / 32768);
    const double step = baseStep_ * std::max(0.1, speed) * (1.0 + 0.5 * err);
    if (fresh_) { prev_[0] = frames[0]; prev_[1] = frames[1]; fresh_ = false; }
    for (size_t i = 0; i < frameCount; ++i) {
        const int16_t* cur = frames + i * 2;
        while (pos_ < 1.0) {
            size_t w = w_.load(std::memory_order_relaxed);
            size_t next = (w + 2) % cap_;
            // Full (fewer than 2 free samples): drop the rest of this batch.
            if ((w + 1) % cap_ == r_.load(std::memory_order_acquire) || next == r_.load(std::memory_order_acquire)) {
                prev_[0] = frames[(frameCount - 1) * 2]; prev_[1] = frames[(frameCount - 1) * 2 + 1];
                pos_ = 0; return;
            }
            ring_[w] = (prev_[0] + (cur[0] - prev_[0]) * (float)pos_) * k;
            ring_[(w + 1) % cap_] = (prev_[1] + (cur[1] - prev_[1]) * (float)pos_) * k;
            w_.store(next, std::memory_order_release);
            fed_.store(true, std::memory_order_relaxed);
            pos_ += step;
        }
        pos_ -= 1.0;
        prev_[0] = cur[0]; prev_[1] = cur[1];
    }
}

void AudioOut::setMix(int volumePct, bool mute, bool mono) {
    float v = std::max(0, std::min(200, volumePct)) / 100.0f;
    gain_ = mute ? 0.0f : v * v;
    mono_ = mono;
    LOGI("audio: volume %d%%%s%s", volumePct, mute ? ", muted" : "", mono ? ", mono" : "");
}

bool AudioOut::replayFrame(long long k, float* out) const {
    const size_t size = hist_.size();
    const long long h = (long long)(histN_ / 2) - 1; // the frame just played isn't repeated at once
    if (h <= 0 || k >= 4 * h) { out[0] = out[1] = 0.0f; return false; }
    const long long in = k % (2 * h), idx = in < h ? h - 1 - in : in - h; // back, then forth
    const float g = k < 2 * h ? 1.0f : 1.0f - (float)in / (float)(2 * h);
    const size_t at = (histW_ + size - histN_ + (size_t)idx * 2) % size;
    out[0] = hist_[at] * g; out[1] = hist_[at + 1] * g;
    return true;
}

aaudio_data_callback_result_t AudioOut::cb(AAudioStream*, void* user, void* data, int32_t frames) {
    auto* self = static_cast<AudioOut*>(user);
    auto* out = static_cast<float*>(data);
    size_t samples = (size_t)frames * 2;
    self->outFrames_.fetch_add(frames, std::memory_order_relaxed);
    self->outWin_.fetch_add(frames, std::memory_order_relaxed);
    const int64_t now = nowNs();
    self->cbNs_.store(now, std::memory_order_relaxed);
    if (self->stallTestS_ > 0 && (self->stallTestUntilNs_ ? now < self->stallTestUntilNs_
                                                       : !stallTestDone_.load(std::memory_order_relaxed))) {
        self->stallTestFrames_ += frames;
        if (self->stallTestFrames_ > self->stallTestS_ * self->dstRate_) {
            stallTestDone_.store(true, std::memory_order_relaxed);
            memset(data, 0, samples * sizeof(float));
            return AAUDIO_CALLBACK_RESULT_STOP;
        }
    }
    if (self->loseTestS_ > 0 && !loseTestDone_.load(std::memory_order_relaxed)) {
        self->loseTestFrames_ += frames;
        if (self->loseTestFrames_ > self->loseTestS_ * self->dstRate_) {
            loseTestDone_.store(true, std::memory_order_relaxed);
            self->lost_ = true;   // as an error callback does, the stream still started
        }
    }
    if (self->resumeDrop_.load(std::memory_order_acquire)) {
        // First run after a resume: drop the oldest samples down to the target (this thread owns r_), in whole
        // stereo frames.
        size_t r = self->r_.load(std::memory_order_relaxed), w = self->w_.load(std::memory_order_acquire);
        size_t f = (w + self->cap_ - r) % self->cap_, keep = self->keep_.load(std::memory_order_relaxed);
        if (f > keep) {
            if (self->xfadeOn_) {
                // What would have played next, from the old read position: faded out under the kept sound.
                int n = (int)std::min<size_t>(kXfadeFrames, f / 2);
                for (int j = 0; j < n * 2; ++j) self->xfade_[j] = self->ring_[(r + j) % self->cap_];
                self->xfadeN_ = n; self->xfadeAt_ = 0;
            }
            self->r_.store((r + ((f - keep) & ~(size_t)1)) % self->cap_, std::memory_order_release);
        }
        self->resumeDrop_.store(false, std::memory_order_release);
    }
    const size_t queued = (self->w_.load(std::memory_order_acquire) + self->cap_ - self->r_.load(std::memory_order_relaxed)) % self->cap_;
    bool began;
    const bool held = self->startFill_.hold(queued, self->keep_.load(std::memory_order_relaxed), frames, began);
    if (began) { // no replay or fade of what played before it, neither gone on with nor new
        self->concealing_ = false; self->xfadeN_ = self->xfadeAt_ = 0; self->histN_ = self->histW_ = 0;
        self->fadeIn_ = 0; self->last_[0] = self->last_[1] = 0.0f;
    }
    if (held) memset(out, 0, samples * sizeof(float));
    if (!held && self->concealing_ && ((self->w_.load(std::memory_order_acquire) + self->cap_ - self->r_.load(std::memory_order_relaxed)) % self->cap_) >= 2) {
        // Sound is back: it fades in under what the replay would have played next (silence once the replay has ended).
        for (int j = 0; j < kXfadeFrames; ++j) self->replayFrame(self->concealAt_ + j, self->xfade_ + j * 2);
        self->xfadeN_ = kXfadeFrames; self->xfadeAt_ = 0; self->concealing_ = false;
    }
    for (size_t i = held ? samples : 0; i < samples; ++i) {
        size_t r = self->r_.load(std::memory_order_relaxed);
        if (r == self->w_.load(std::memory_order_acquire)) { // underrun → silence
            if (self->fed_.load(std::memory_order_relaxed)) {
                self->underruns_.fetch_add(1, std::memory_order_relaxed);
                self->underrunsTotal_.fetch_add(1, std::memory_order_relaxed);
                if (self->silent_.load(std::memory_order_relaxed) || !self->heard_.load(std::memory_order_relaxed)) {
                    self->silentUnderruns_.fetch_add(1, std::memory_order_relaxed);
                } else {
                    self->heardTotal_.fetch_add(1, std::memory_order_relaxed);
                }
            }
            if (self->fed_.load(std::memory_order_relaxed))
                self->shortWin_.fetch_add((long long)((samples - i + 1) / 2), std::memory_order_relaxed);
            memset(out + i, 0, (samples - i) * sizeof(float));
            if (self->conceal_ && self->fed_.load(std::memory_order_relaxed)) {
                size_t j = i; // the ring holds whole frames, so this is a left sample
                if (!self->concealing_) { self->concealing_ = true; self->concealAt_ = 0; }
                long long made = 0;
                for (; j + 1 < samples && self->replayFrame(self->concealAt_, out + j); j += 2, ++self->concealAt_) ++made;
                self->concealedFrames_.fetch_add(made, std::memory_order_relaxed);
            } else if (self->fadeOn_) {
                // N64_AUDIO_FADE: from the last frame played down to zero over kFadeFrames, then the next sound fades in.
                size_t start = i & ~(size_t)1;
                if (start < i) out[start] = self->last_[0]; // a frame cut between its two samples: finish it
                size_t n = std::min((size_t)kFadeFrames, (samples - start) / 2);
                for (size_t j = 0; j < n; ++j) {
                    float g = 1.0f - (float)(j + 1) / (float)(kFadeFrames + 1);
                    out[start + j * 2] = self->last_[0] * g;
                    out[start + j * 2 + 1] = self->last_[1] * g;
                }
                self->fadeIn_ = kFadeFrames;
                self->last_[0] = self->last_[1] = 0.0f;
            }
            break;
        }
        float s = self->ring_[r];
        if (self->xfadeAt_ < self->xfadeN_) {
            float t = (float)(self->xfadeAt_ + 1) / (float)(self->xfadeN_ + 1);
            s = self->xfade_[self->xfadeAt_ * 2 + (i & 1)] * (1.0f - t) + s * t;
            if (i & 1) ++self->xfadeAt_;
        }
        if (self->fadeIn_ > 0) {
            s *= 1.0f - (float)self->fadeIn_ / (float)(kFadeFrames + 1);
            if (i & 1) --self->fadeIn_;
        }
        if (self->startFill_.fading()) {
            s *= self->startFill_.gain();
            if (i & 1) self->startFill_.played();
        }
        out[i] = s;
        if (self->fadeOn_) self->last_[i & 1] = s;
        if (self->conceal_ && !self->concealing_) {
            self->hist_[self->histW_] = s;
            self->histW_ = (self->histW_ + 1) % self->hist_.size();
            if (self->histN_ < self->hist_.size()) ++self->histN_;
        }
        self->r_.store((r + 1) % self->cap_, std::memory_order_release);
    }
    if (!held && self->slowPath_ && self->fed_.load(std::memory_order_relaxed)) {
        const int left = (int)((self->w_.load(std::memory_order_acquire) + self->cap_ - self->r_.load(std::memory_order_relaxed)) % self->cap_);
        if (left < self->slowLeft_.load(std::memory_order_relaxed)) self->slowLeft_.store(left, std::memory_order_relaxed);
    }
    const float g = self->gain_.load(std::memory_order_relaxed);
    const bool mono = self->mono_.load(std::memory_order_relaxed);
    if (self->limit_.on(g)) {
        if (mono) for (size_t i = 0; i + 1 < samples; i += 2) out[i] = out[i + 1] = (out[i] + out[i + 1]) * 0.5f;
        // What plays next, as far as the queue has it: the gain is down before a loud part starts.
        float next = 0;
        const size_t r = self->r_.load(std::memory_order_relaxed);
        const size_t n = std::min(softlimit::kBlock * 2, (self->w_.load(std::memory_order_acquire) + self->cap_ - r) % self->cap_);
        for (size_t i = 0; i + 1 < n; i += 2) {
            const float a = self->ring_[(r + i) % self->cap_], b = self->ring_[(r + i + 1) % self->cap_];
            next = std::max(next, mono ? std::fabs(a + b) * 0.5f : std::max(std::fabs(a), std::fabs(b)));
        }
        self->limit_.process(out, (size_t)frames, g, next);
    } else if (mono) {
        for (size_t i = 0; i + 1 < samples; i += 2) { float m = (out[i] + out[i + 1]) * 0.5f * g; out[i] = out[i + 1] = m; }
    } else if (g != 1.0f) {
        for (size_t i = 0; i < samples; ++i) out[i] *= g;
    }
    if (!self->cap_buf_.empty() && self->fed_.load(std::memory_order_relaxed)) {
        size_t n = self->capN_.load(std::memory_order_relaxed), room = self->cap_buf_.size() - n;
        if (room) {
            size_t c = std::min(room, samples);
            memcpy(self->cap_buf_.data() + n, out, c * sizeof(float));
            self->capN_.store(n + c, std::memory_order_release);
        }
    }
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}
