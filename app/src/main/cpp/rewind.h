// Rewind (Slow motion and Rewind mockup, 2026-11-08; Controls › Hotkeys › Rewind).
// While on, the emulation thread takes the core's state every [every] frames (3 ms on the Thor since core
// state-return 92e7fba) and hands it to a worker, which keeps the newest state whole ("base") and, for each
// older moment, the difference to the next one: the XOR of the two, as runs of equal 8-byte words and the
// words that differ, deflated at level 1. Going back undoes the newest difference into base and loads it.
// Each moment also keeps the achievements' progress, so they carry on from where rewind stops, and what the game had
// where cheats changed its memory, so one turned off after going back is undone right.
#pragma once
#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <cstring>
#include <deque>
#include "state_pad.h"
#include <mutex>
#include <thread>
#include <vector>

class Rewind {
public:
    /**
     * The core's GPU, for when a moment is taken: a state waits until the game's last drawing is in RDRAM, and that is queued
     * behind the last picture's shader. A moment due while the GPU still draws is taken one frame later, when it is mostly done,
     * and the next one is due when it was before, so they stay [every] frames apart on average (not with a moment every
     * frame). Either may be null.
     */
    struct Gpu { int (*drawing)() = nullptr; uint64_t (*waitedNs)() = nullptr; };
    void setGpu(Gpu gpu) { gpu_ = gpu; }
    ~Rewind();
    /** Recording on or off, a moment every [every] frames, at most [maxMoments] kept. Starts over. */
    void configure(bool on, int every, int maxMoments);
    bool on() const { return on_; }
    int every() const { return every_; }
    /** Emulation thread, after each frame while not rewinding: every [every] frames, a moment. */
    template <class Size, class Ser, class Progress>
    void record(Size sizeFn, Ser serFn, Progress progressFn);
    /** Emulation thread: back one moment, loaded with [unser](data, size, cheats). False at the oldest. */
    template <class Unser>
    bool stepBack(Unser unser);
    /** Forgets every moment (a state was loaded, the game reset). */
    void clear();
    /** Moments that can still be gone back to. */
    int moments() const { return count_.load(); }
    int maxMoments() const { return max_; }
    /** Emulation thread: the achievements' progress of the moment last gone back to. */
    const std::vector<uint8_t>& baseProgress() const { return progress_; }
private:
    // progress: the moment's achievements' progress, its cheats' list and that list's size (4 bytes), whole or (progXor) packed as the XOR to the next newer one's.
    struct Moment { std::vector<uint8_t> packed; std::vector<uint8_t> progress; bool progXor = false; };
    void work();
    void drain();
    /** base_ and baseProg_ (the newer moment) become [m]. */
    bool unpackInto(Moment& m);
    /** [dst] = [older] as the deflated runs of older ^ newer ([n] bytes each). */
    bool pack(const uint8_t* older, const uint8_t* newer, size_t n, std::vector<uint8_t>& dst);
    /** XORs a [pack]ed difference into [dst]. */
    bool unpack(const std::vector<uint8_t>& packed, uint8_t* dst, size_t n);
    Gpu gpu_;
    bool on_ = false;
    int every_ = 2, max_ = 1800, tick_ = 0;
    // The packed moments' memory, at most an eighth of the device's memory and 1 GB (code audit 3, M15: 5 minutes at
    // every frame was up to ~1.4 GB, past what a 4 GB handheld keeps a game alive with). Past it the oldest go.
    uint64_t capBytes_ = 256ull << 20; // set by configure
    bool capHit_ = false;
    std::atomic<int> count_{0};
    // The worker's (and, once drained, the emulation thread's).
    std::vector<uint8_t> base_, baseProg_;
    // The emulation thread's: the two parts of the moment last gone back to, and the list to be recorded.
    std::vector<uint8_t> progress_, cheats_, snapCheats_;
    bool hasBase_ = false;
    std::deque<Moment> moments_;
    // Handed from the emulation thread to the worker.
    std::vector<uint8_t> snap_, snapProg_, pending_, pendingProg_, spare_;
    std::vector<uint8_t> rle_, out_;
    bool has_ = false, busy_ = false, stop_ = false;
    std::thread worker_;
    int tid_ = 0, niceLow_ = 0, niceHigh_ = 0; // the worker's id (0 when it keeps one priority) and its two priorities, under m_
    bool ready_ = false, raised_ = false;
    void startWorker(std::unique_lock<std::mutex>& lk);
    void raise(bool up); // with m_ held
    std::mutex m_;
    std::condition_variable cv_, idle_;
    // Stats, logged every 10 s while recording.
    int statSnaps_ = 0, statSkipped_ = 0, statPacked_ = 0, statLater_ = 0;
    double statSnapMs_ = 0, statPackMs_ = 0, statWaitMs_ = 0;
    uint64_t statBytes_ = 0, heldBytes_ = 0;
    std::chrono::steady_clock::time_point statAt_ = std::chrono::steady_clock::now();
    void logStats();
};

template <class Size, class Ser, class Progress>
void Rewind::record(Size sizeFn, Ser serFn, Progress progressFn) {
    if (!on_) return;
    if (++tick_ < every_) return;
    if (tick_ == every_ && every_ > 1 && gpu_.drawing && gpu_.drawing()) { statLater_++; return; }
    tick_ -= every_;
    {
        std::lock_guard<std::mutex> lk(m_);
        if (has_) { statSkipped_++; return; } // the worker is behind: this moment is skipped
    }
    auto t0 = std::chrono::steady_clock::now();
    const uint64_t waited = gpu_.waitedNs ? gpu_.waitedNs() : 0;
    size_t n = sizeFn();
    sizeState(snap_, n);
    if (n == 0 || !serFn(snap_.data(), n)) return;
    progressFn(snapProg_, snapCheats_);
    const uint32_t cheatBytes = (uint32_t)snapCheats_.size();
    snapProg_.insert(snapProg_.end(), snapCheats_.begin(), snapCheats_.end());
    snapProg_.insert(snapProg_.end(), reinterpret_cast<const uint8_t*>(&cheatBytes), reinterpret_cast<const uint8_t*>(&cheatBytes) + 4);
    double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
    {
        std::unique_lock<std::mutex> lk(m_);
        startWorker(lk);
        raise(false); // the first time, or should the last one have failed
        statSnaps_++; statSnapMs_ += ms;
        if (gpu_.waitedNs) statWaitMs_ += (gpu_.waitedNs() - waited) / 1e6;
        pending_.swap(snap_); pendingProg_.swap(snapProg_);
        has_ = true;
    }
    cv_.notify_one();
    logStats();
}

template <class Unser>
bool Rewind::stepBack(Unser unser) {
    drain();
    std::lock_guard<std::mutex> lk(m_);
    if (moments_.empty() || !hasBase_) return false;
    const size_t held = moments_.back().packed.size() + moments_.back().progress.size();
    // A failed unpack has XORed part of the moment into base_, which every newer moment is the difference from: start
    // the recording over (code audit 3, p5 L4).
    // Its bytes go too: the core leaves what a buffer already has of a moment where it is (its TLB tables).
    if (!unpackInto(moments_.back())) { moments_.clear(); count_ = 0; heldBytes_ = 0; hasBase_ = false; base_.clear(); return false; }
    heldBytes_ -= held;
    moments_.pop_back();
    count_ = (int)moments_.size();
    tick_ = 0;
    uint32_t cheatBytes = 0;
    if (baseProg_.size() >= 4) memcpy(&cheatBytes, baseProg_.data() + baseProg_.size() - 4, 4);
    const auto cheatsAt = baseProg_.end() - std::min<size_t>(baseProg_.size(), 4 + (size_t)cheatBytes);
    progress_.assign(baseProg_.begin(), cheatsAt);
    cheats_.assign(cheatsAt, cheatsAt + cheatBytes);
    unser(base_.data(), base_.size(), cheats_);
    return true;
}
