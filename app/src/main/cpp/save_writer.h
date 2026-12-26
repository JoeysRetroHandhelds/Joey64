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
// - A write's rename and what the caller publishes about it (the host's fingerprint of what is on disk) happen in one
//   window (writeDurable's `published`). crashEnter() says whether that window is closed: only then may the crash
//   read what was published. Still open means the crash landed inside it (on the writing thread itself, or another
//   thread held it past the wait), and the crash flush writes without comparing. It also unlinks the writer's temp
//   file after its own fsync and before its rename: the window's rename may still come (a thread descheduled
//   between the gate and rename()), and with its source gone it fails, so the crash's copy stays the last one.
// - A save that is there but can't be read is never taken for no save (readSave): the game would start without its
//   progress and its next save would go over the good file.
// Plain C++ and POSIX, no Android: devtools/save_writer_test.cpp runs the rules on a device or any Linux.
#pragma once
#include <atomic>
#include <cerrno>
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
#include <sys/stat.h>
#include <sys/types.h>
#include <unistd.h>

#ifndef SAVE_TEST_READ
#define SAVE_TEST_READ read
#endif
#ifndef SAVE_TEST_HOOK
#define SAVE_TEST_HOOK(n) ((void)0) // devtools/save_host_test.py holds the writer here: 0 before a write (host), 3 after
                                    // the crash gate before rename(), 1 after it before publishing (host), 2 after
#endif

namespace savewriter {

inline std::atomic<bool> g_crashing{false};
inline std::atomic<pid_t> g_publisher{0};   // the thread inside a rename + publish window, 0 for none

// Writer side: opens the window unless a crash flush has begun; false when it didn't (then nothing is renamed). The
// window's store and the crash's store are both seq_cst, so one of the two always sees the other.
inline bool publishBegin() {
    g_publisher.store(gettid());
    if (g_crashing.load()) { g_publisher.store(0); return false; }
    return true;
}
inline void publishEnd() { g_publisher.store(0); }

// Crash side, async-signal-safe: after this no writer window opens, and one open on another thread has closed (up to
// ~1 s). True when no window is open, so what the writer published is whole and final; false when the crash is inside
// one (its own thread's, or one still open after the wait).
inline bool crashEnter() {
    g_crashing.store(true);
    const pid_t me = gettid();
    for (int i = 0; i < 1000; ++i) {
        const pid_t p = g_publisher.load();
        if (p == 0) return true;
        if (p == me) return false;
        timespec ts{0, 1000000}; nanosleep(&ts, nullptr);
    }
    return g_publisher.load() == 0;
}

// Writes data to path through tmp (open, write, fsync, rename): path ends up holding the old file or all of the new one.
// published (optional) runs after a good rename, inside the same window as the rename.
inline bool writeDurable(const std::string& path, const std::string& tmp, const uint8_t* data, size_t size,
                         const std::function<void()>& published = {}) {
    int fd = open(tmp.c_str(), O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0600);
    if (fd < 0) return false;
    const uint8_t* p = data; size_t left = size; bool ok = true;
    while (left > 0) { ssize_t w = write(fd, p, left); if (w <= 0) { ok = false; break; } p += w; left -= (size_t)w; }
    ok = fsync(fd) == 0 && ok;
    ok = close(fd) == 0 && ok;
    if (!ok || !publishBegin()) { unlink(tmp.c_str()); return false; }
    SAVE_TEST_HOOK(3);
    // A crash that gave up waiting for this window unlinks tmp before its own rename, so this rename, if it comes after
    // that, fails (ENOENT) instead of putting an older copy over the crash's.
    ok = rename(tmp.c_str(), path.c_str()) == 0;
    if (ok && published) published();
    publishEnd();
    if (!ok) { unlink(tmp.c_str()); return false; }
    return true;
}

enum class SaveRead { None, Whole, Failed };

// The save at path into out (its first `most` bytes at the most). None only when the system says there is no such file;
// a file that can't be opened, or whose bytes can't all be read, is Failed and out is empty.
inline SaveRead readSave(const std::string& path, size_t most, std::vector<uint8_t>& out) {
    out.clear();
    const int fd = open(path.c_str(), O_RDONLY | O_CLOEXEC, 0);
    if (fd < 0) return errno == ENOENT ? SaveRead::None : SaveRead::Failed;
    struct stat st{};
    bool ok = fstat(fd, &st) == 0 && S_ISREG(st.st_mode);
    if (ok) {
        out.resize((uint64_t)st.st_size < most ? (size_t)st.st_size : most);
        for (size_t at = 0; ok && at < out.size();) {
            const ssize_t r = SAVE_TEST_READ(fd, out.data() + at, out.size() - at);
            if (r > 0) at += (size_t)r;
            else if (r == 0 || errno != EINTR) ok = false;
        }
    }
    const int why = errno;
    close(fd);
    if (ok) return SaveRead::Whole;
    out.clear(); errno = why;
    return SaveRead::Failed;
}

// readSave, tried again for about half a second while it fails.
inline SaveRead readSaveAgain(const std::string& path, size_t most, std::vector<uint8_t>& out) {
    for (int waitMs = 50;; waitMs *= 2) {
        const SaveRead r = readSave(path, most, out);
        if (r != SaveRead::Failed || waitMs > 300) return r;
        timespec ts{0, waitMs * 1000000L}; nanosleep(&ts, nullptr);
    }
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
