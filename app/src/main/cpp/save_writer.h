// Save RAM writer (2026-12-17): the save RAM used to go to disk on the emulation thread (open, write, fflush, fsync,
// rename), a held frame each time the game saved (F-Zero X at VI 120 on the RG353P: 52 ms against 23 ms). The 2 s check
// now copies the changed save RAM and hands the copy to this writer's thread, which writes it the same way. Rules:
// - The newest copy wins: a copy handed over while an older one waits replaces it; copies go out in the order given.
// - drain() returns once nothing waits or is being written; writeNow() drains first, then writes on the caller's
//   thread (pause, stop, exit), so nothing older can land after it.
// - The destructor writes a copy still waiting before the thread ends.
// - The file is always a whole copy: temp file, fsync, rename (writeDurable).
// - A crash flush (signal handler) and the writer never both rename: crashEnter() stops the writer's renames and
//   waits for one already under way, so the crash's copy (the newest) is the last one renamed.
// Plain C++ and POSIX, no Android: devtools/save_writer_test.cpp runs the rules on a device or any Linux.
#pragma once
#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <ctime>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include <fcntl.h>
#include <stdio.h>
#include <unistd.h>

namespace savewriter {

inline std::atomic<bool> g_crashing{false};
inline std::atomic<bool> g_renaming{false};

// Writer side: rename unless a crash flush has begun. Returns false when it didn't rename.
inline bool gatedRename(const char* from, const char* to) {
    g_renaming.store(true);
    if (g_crashing.load()) { g_renaming.store(false); return false; }
    const bool ok = rename(from, to) == 0;
    g_renaming.store(false);
    return ok;
}

// Crash side, async-signal-safe: after this no writer rename starts, and one under way has finished (up to ~1 s).
inline void crashEnter() {
    g_crashing.store(true);
    for (int i = 0; i < 1000 && g_renaming.load(); ++i) { timespec ts{0, 1000000}; nanosleep(&ts, nullptr); }
}

// Writes data to path through tmp (open, write, fsync, rename): path ends up holding the old file or all of the new one.
inline bool writeDurable(const std::string& path, const std::string& tmp, const uint8_t* data, size_t size) {
    int fd = open(tmp.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600);
    if (fd < 0) return false;
    const uint8_t* p = data; size_t left = size; bool ok = true;
    while (left > 0) { ssize_t w = write(fd, p, left); if (w <= 0) { ok = false; break; } p += w; left -= (size_t)w; }
    ok = fsync(fd) == 0 && ok;
    ok = close(fd) == 0 && ok;
    if (!ok || !gatedRename(tmp.c_str(), path.c_str())) { unlink(tmp.c_str()); return false; }
    return true;
}

class Writer {
public:
    using WriteFn = std::function<bool(const std::string& path, const uint8_t* data, size_t size)>;
    explicit Writer(WriteFn fn) : fn_(std::move(fn)) {}
    ~Writer() {
        { std::lock_guard<std::mutex> lk(m_); stop_ = true; }
        cv_.notify_all();
        if (th_.joinable()) th_.join();
    }
    Writer(const Writer&) = delete;
    Writer& operator=(const Writer&) = delete;

    // Hands a copy over (replacing one that waits); the thread starts at the first.
    void submit(const std::string& path, const uint8_t* data, size_t size) {
        {
            std::lock_guard<std::mutex> lk(m_);
            job_.assign(data, data + size);
            path_ = path;
            ready_ = true;
            if (!th_.joinable()) th_ = std::thread(&Writer::loop, this);
        }
        cv_.notify_all();
    }
    void drain() {
        std::unique_lock<std::mutex> lk(m_);
        cv_.wait(lk, [this] { return !ready_ && !busy_; });
    }
    bool writeNow(const std::string& path, const uint8_t* data, size_t size) {
        drain();
        std::lock_guard<std::mutex> io(io_);
        return fn_(path, data, size);
    }
    // True once after a write on the thread failed (the caller hands the save over again).
    bool takeFailed() { return failed_.exchange(false); }

private:
    void loop() {
        std::vector<uint8_t> job;
        std::string path;
        for (;;) {
            {
                std::unique_lock<std::mutex> lk(m_);
                cv_.wait(lk, [this] { return ready_ || stop_; });
                if (!ready_) return; // stopping, nothing waits
                job.swap(job_); path = path_;
                ready_ = false; busy_ = true;
            }
            bool ok;
            { std::lock_guard<std::mutex> io(io_); ok = fn_(path, job.data(), job.size()); }
            if (!ok) failed_ = true;
            { std::lock_guard<std::mutex> lk(m_); busy_ = false; }
            cv_.notify_all();
        }
    }
    WriteFn fn_;
    std::mutex m_, io_;
    std::condition_variable cv_;
    std::vector<uint8_t> job_;
    std::string path_;
    bool ready_ = false, busy_ = false, stop_ = false;
    std::atomic<bool> failed_{false};
    std::thread th_;
};

} // namespace savewriter
