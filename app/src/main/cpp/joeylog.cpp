#include "joeylog.h"
#include <algorithm>
#include <atomic>
#include <cerrno>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <fcntl.h>
#include <mutex>
#include <pthread.h>
#include <semaphore.h>
#include <sys/time.h>
#include <unistd.h>

namespace {
std::mutex g_mutex;
int g_fd = -1;         // the session log; changed by joeyLogOpen only, as the drainer
bool g_direct = false; // no writer thread: every line is written by its caller

// Read on every line, not cached: the first lines (LogFiles' header) are logged before MainActivity sets the
// intent's --es env, and a cached answer kept N64_LOG_ERR off for the whole run (Duo bench lost its stats, 2026-11-06)
bool raiseInfo() {
    const char* e = getenv("N64_LOG_ERR");
    return e && *e == '1';
}

char prioChar(int prio) {
    switch (prio) {
        case ANDROID_LOG_VERBOSE: return 'V';
        case ANDROID_LOG_DEBUG: return 'D';
        case ANDROID_LOG_INFO: return 'I';
        case ANDROID_LOG_WARN: return 'W';
        case ANDROID_LOG_ERROR: return 'E';
        case ANDROID_LOG_FATAL: return 'F';
        default: return '?';
    }
}
bool isDigit(char c) { return c >= '0' && c <= '9'; }
bool isWord(char c) { return isDigit(c) || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_'; }

bool notPublic(const int b[4]) {
    return b[0] == 0 || b[0] == 10 || b[0] == 127 || (b[0] == 172 && b[1] >= 16 && b[1] <= 31) ||
           (b[0] == 192 && b[1] == 168) || (b[0] == 169 && b[1] == 254) || (b[0] == 100 && b[1] >= 64 && b[1] <= 127);
}

// [in] with every public IPv4 address as "<public address>", into [out] (Kotlin's LogMask.addresses, same rules):
// Share logs sends the session logs, and the router's outside address (upnp.cpp) or a room's host address (the
// core's "Netplay: connected to") would go with them. Addresses on this Wi-Fi or the carrier's network stay.
void maskAddresses(const char* in, char* out, size_t cap) {
    size_t o = 0;
    for (size_t i = 0; in[i] && o + 1 < cap;) {
        // not right after a letter, digit or _ (a version such as the Adreno compiler's "E031.41.03.44"), and no octet
        // with a leading zero (addresses are never written that way)
        bool start = isDigit(in[i]) && !(i > 0 && (isWord(in[i - 1]))) && !(i > 1 && in[i - 1] == '.' && isDigit(in[i - 2]));
        if (start) {
            int b[4]; size_t j = i; bool ok = true;
            for (int k = 0; k < 4 && ok; ++k) {
                int n = 0, d = 0;
                while (isDigit(in[j]) && d < 4) { n = n * 10 + (in[j] - '0'); ++j; ++d; }
                if (d == 0 || d > 3 || n > 255 || (d > 1 && in[j - d] == '0')) ok = false;
                b[k] = n;
                if (ok && k < 3) { if (in[j] == '.') ++j; else ok = false; }
            }
            if (ok && !isDigit(in[j]) && !(in[j] == '.' && isDigit(in[j + 1])) && !notPublic(b)) {
                static const char kMask[] = "<public address>";
                for (const char* m = kMask; *m && o + 1 < cap; ++m) out[o++] = *m;
                i = j;
                continue;
            }
            // Not a public address: copy the whole run of digits so its tail isn't read as a new start.
            while (isDigit(in[i]) && o + 1 < cap) out[o++] = in[i++];
            continue;
        }
        out[o++] = in[i++];
    }
    out[o] = 0;
}
} // namespace

namespace {
// Lines wait here for the writer thread: a write to a busy storage takes tens of ms (85 ms sampled in ext4's journal,
// on the emulation thread), and it held up every thread that logged meanwhile. Producers fill it under g_mutex; one
// drainer at a time (g_drainer, its thread id) writes it out. Nothing here allocates or needs g_mutex to drain, so a
// signal handler can empty it.
constexpr size_t kRing = 1 << 18;
char g_ring[kRing];
std::atomic<uint64_t> g_head{0}, g_tail{0}; // bytes ever put in, bytes ever written
std::atomic<int> g_drainer{0};
sem_t g_wake;

void nap() { timespec ts{0, 1000000}; nanosleep(&ts, nullptr); }

// Everything waiting goes to the file; the caller is the drainer.
void drain() {
    for (;;) {
        const uint64_t t = g_tail.load(std::memory_order_relaxed), h = g_head.load(std::memory_order_acquire);
        if (t == h) return;
        const size_t off = t % kRing, n = std::min<uint64_t>(h - t, kRing - off);
        const ssize_t w = g_fd < 0 ? -1 : write(g_fd, g_ring + off, n);
        if (w < 0 && g_fd >= 0 && errno == EINTR) continue;
        g_tail.store(w > 0 ? t + (uint64_t)w : h, std::memory_order_release); // no file or a full storage: they are lost
    }
}

bool tryDrain() {
    int none = 0;
    if (!g_drainer.compare_exchange_strong(none, gettid(), std::memory_order_acquire)) return false;
    drain();
    g_drainer.store(0, std::memory_order_release);
    return true;
}

void put(const char* s, size_t n) {
    while (kRing - (g_head.load(std::memory_order_relaxed) - g_tail.load(std::memory_order_acquire)) < n)
        if (!tryDrain()) nap(); // full: wait for the storage, as every line did before
    const uint64_t h = g_head.load(std::memory_order_relaxed);
    const size_t off = h % kRing, a = std::min(n, kRing - off);
    memcpy(g_ring + off, s, a);
    memcpy(g_ring, s + a, n - a);
    g_head.store(h + n, std::memory_order_release);
}

void* writer(void*) {
    pthread_setname_np(pthread_self(), "j64-log");
    for (;;) {
        while (sem_wait(&g_wake) != 0) {}
        while (!tryDrain()) nap(); // a flush is at it; look again for what came after it
    }
}
} // namespace

bool joeyLogFlush(int ms) {
    if (g_drainer.load() == gettid()) { drain(); return true; } // a signal inside a drain: at worst a line twice
    for (int i = 0; !tryDrain(); ++i) { if (i >= ms) return false; nap(); }
    return true;
}

void joeyLogOpen(const char* path) {
    std::lock_guard<std::mutex> lock(g_mutex);
    static bool started = false;
    if (path && !started) {
        started = true;
        sem_init(&g_wake, 0, 0);
        pthread_t t;
        if (pthread_create(&t, nullptr, writer, nullptr) == 0) pthread_detach(t); else g_direct = true;
    }
    int none = 0;
    while (!g_drainer.compare_exchange_strong(none, gettid(), std::memory_order_acquire)) { none = 0; nap(); }
    drain(); // these belong to the old file
    if (g_fd >= 0) close(g_fd);
    g_fd = path ? open(path, O_WRONLY | O_CREAT | O_APPEND | O_CLOEXEC, 0600) : -1;
    g_drainer.store(0, std::memory_order_release);
}

void joeyLogRaw(const char* line) {
    __android_log_write(ANDROID_LOG_ERROR, "joey64host", line);
    joeyLogFlush(500); // the lines before a crash, then this one
    int fd = g_fd;
    if (fd < 0) return;
    size_t n = strlen(line);
    while (n > 0) { ssize_t w = write(fd, line, n); if (w <= 0) break; line += w; n -= (size_t)w; }
}

void joeyLogV(int prio, const char* tag, const char* fmt, va_list ap) {
    char raw[2048];
    va_list copy;
    va_copy(copy, ap);
    vsnprintf(raw, sizeof raw, fmt, copy);
    va_end(copy);
    char msg[2048 + 64];
    maskAddresses(raw, msg, sizeof msg);
    __android_log_write(prio < ANDROID_LOG_WARN && raiseInfo() ? ANDROID_LOG_ERROR : prio, tag, msg);
    size_t n = strlen(msg);
    while (n && (msg[n - 1] == '\n' || msg[n - 1] == '\r')) msg[--n] = 0;   // the core ends its lines with \n
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_fd < 0) return;
    timeval tv; gettimeofday(&tv, nullptr);
    tm t; localtime_r(&tv.tv_sec, &t);
    // Same layout as logcat -v threadtime, so both files read alike
    char line[2048 + 64 + 256];
    int len = snprintf(line, sizeof line, "%02d-%02d %02d:%02d:%02d.%03d %5d %5d %c %s: %s\n", t.tm_mon + 1, t.tm_mday,
                       t.tm_hour, t.tm_min, t.tm_sec, (int)(tv.tv_usec / 1000), getpid(), gettid(), prioChar(prio), tag, msg);
    if (len <= 0) return;
    if (len >= (int)sizeof line) { len = (int)sizeof line - 1; line[len - 1] = '\n'; }
    put(line, (size_t)len);
    // Dev: N64_LOG_DIRECT=1 writes on the calling thread, as before 2026-12-27
    const char* d = getenv("N64_LOG_DIRECT");
    if (g_direct || (d && *d == '1')) while (!tryDrain()) nap();
    else sem_post(&g_wake);
}

void joeyLog(int prio, const char* tag, const char* fmt, ...) {
    va_list ap; va_start(ap, fmt);
    joeyLogV(prio, tag, fmt, ap);
    va_end(ap);
}
