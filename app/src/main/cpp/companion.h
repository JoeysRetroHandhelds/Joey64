#pragma once
#include <array>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstring>
#include <mutex>
#include <memory>
#include <new>
#ifdef __linux__
#include <fcntl.h>
#include <sys/prctl.h>
#include <sys/uio.h>
#include <unistd.h>
#endif

// The page from the game (Settings > Video > Screens): a few checked numbers from the running game's memory, for a page on
// another screen. Only the game thread reads that memory, between frames; the app gets whole copies and never a pointer.
// Without a page the frame loop and every change of the game only look at one flag (active).
namespace companion {
constexpr size_t limit = 320;
constexpr int maxDepth = 5;            // as PagePlan.MAX_DEPTH
constexpr int stride = 9 + maxDepth;   // as PagePlan.STRIDE
constexpr int memory = 0x800000;
// Indexed pixels and 256 RGBX entries, copied in the same frame as the values.
constexpr size_t planeBytes = 4096, paletteBytes = 1024;
// The game's own small pictures (letters, icons, a map), copied once a scene.
constexpr size_t artLimit = 96 * 1024;
// A tiled title can include a 32-bit backdrop. It replaces, never joins, the scene request.
constexpr size_t titleLimit = 528 * 1024;

// What to read: rows of address, width, least, most, kind, index row, index base, index step, depth, offsets. Rows of width 0
// at the end are ranges of picture bytes: address, 0, length, step. Contiguous
// ranges may use the same depth and offsets as a value when a texture moves:
// the picture's checksum says whether they are the right ones.
struct Plan {
    std::array<int, limit * stride> fields{};
    size_t count = 0, ranges = 0, artBytes = 0;
    size_t titleRanges = 0, titleBytes = 0;
    int titleField = -1;
    int planeField = -1;
    jint session = 0;
};

static std::mutex lock;
// Under the lock.
static Plan next;
static bool ready = false, captured = false;
static unsigned generation = 0, publishedAt = 0;
static jint session = 0;
static size_t shownCount = 0, shownArt = 0;
static bool shownPlane = false;
static std::array<int, limit> published{};
static std::array<jint, (planeBytes + paletteBytes) / 4> indexed{};
static std::array<jbyte, titleLimit> artwork{};
static bool showingTitle = false;
static std::chrono::steady_clock::time_point stamp;
// The game thread's own.
static Plan plan;
static bool disabled = false, careful = false;
static unsigned samples = 0, good = 0;
static long long nanos = 0;

static std::atomic<bool> asked{false};     // next is waiting for the game thread
static std::atomic<bool> running{false};   // plan has rows
static std::atomic<bool> visible{false};
// A new number with every load, reset, rewind, pause or change of the picture: values from before it are never shown again.
static std::atomic<unsigned> timeline{1};

inline bool active() { return running.load(std::memory_order_relaxed); }
inline void clear() { if (active()) timeline.fetch_add(1); }
// How often the game went to another moment (a state, a reset): a page kept over a pause is not kept over that.
static std::atomic<unsigned> jumps{0};
inline void jumped() { clear(); jumps.fetch_add(1); }

static void giveUp(const char* why) {
    if (!active() || disabled) return;
    disabled = true;
    clear();
    LOGE("game page: stopped for this play: %s", why);
}

// The page that counts: the one waiting for the game thread, else the one it reads. Under the lock.
static jint current() { return asked ? next.session : session; }

static void show(jint owner, bool on) {
    std::lock_guard<std::mutex> guard(lock);
    if (!owner || owner != current()) return;
    timeline.fetch_add(1);
    visible = on;
}

static bool fresh(jint owner) {
    return owner && owner == session && visible && ready && publishedAt == timeline.load() &&
        std::chrono::steady_clock::now() - stamp < std::chrono::milliseconds(500);
}

// Every row checked before the first read, so sample() can't leave the game's memory.
static bool check(Plan& p, size_t rows) {
    for (size_t r = 0; r < rows; ++r) {
        const int* f = p.fields.data() + r * stride;
        const int width = f[1];
        if (!width) {
            const int length = f[2], step = f[3];
            if (f[4] == 7) {
                // A movable array of coordinate pairs, bounded by a live count.
                if (step <= 0 || f[8] < 1 || f[8] > maxDepth || f[5] <= 0 ||
                    size_t(f[5]) > r - p.ranges || f[5] - 1 == p.titleField) return false;
            } else if (f[8] && (f[8] < 0 || f[8] > maxDepth || step || f[4])) return false;
            if (f[4] == 5) {
                if (p.titleField < 0 || step || length <= 0 || length % 4 || f[0] < 0 || f[0] % 4 ||
                    length > int(titleLimit - p.titleBytes) || f[0] > memory - length || ++p.titleRanges > 96) return false;
                p.titleBytes += length;
                continue;
            }
            if (p.titleRanges) return false;
            if (length <= 0 || length % 4 || f[0] < 0 || f[0] % 4 || length > int(artLimit - p.artBytes) ||
                f[0] > memory - (f[8] ? 4 : length) || ++p.ranges > 48) return false;
            if (f[8] < 0 || f[8] > maxDepth || (f[8] && f[4] != 7 && (step || f[4] || f[5]))) return false;
            if (step && (step < 8 || step > 256 || step % 4 || length % 8 || f[0] + int64_t(length / 8 - 1) * step > memory - 8)) return false;
            p.artBytes += length;
            continue;
        }
        if (p.ranges || p.titleRanges || p.titleField >= 0) return false;
        // Final value: two or three aligned indicators. Other fields may not exist on the title.
        if (f[4] == 5) {
            if (!r || width != 4 || p.planeField >= 0 || f[0] == f[6]) return false;
            for (int addr : {f[0], f[6]}) if (addr < 0 || addr > memory - 4 || addr % 4) return false;
            if (f[10] && (f[10] != 1 || f[8] < 0 || f[8] > memory - 4 || f[8] % 4)) return false;
            p.titleField = int(r);
            continue;
        }
        if (f[4] == 6) {
            // A sparse board has a coordinate word and five attributes per occupied cell.
            if (p.planeField >= 0 || width != 4 || f[5] != -1 || f[8] ||
                f[6] <= 0 || size_t(f[6]) > r || f[7] < 4 || f[7] > 4096 || f[7] % 4) return false;
            for (int k = 9; k < stride; ++k) {
                const int link = uint32_t(f[k]) >> 16, offset = f[k] & 65535;
                if (link % 4 || link >= f[7] || offset % 4 || (!link && offset >= f[7])) return false;
            }
            p.planeField = int(r);
        }
        if (f[4] == 4) {
            if (p.planeField >= 0 || width != 4 || f[5] != -1 || f[8]) return false;
            for (int k : {6, 7, 9}) {
                const int length = k == 9 ? paletteBytes : planeBytes;
                if (f[k] < 0 || f[k] % 4 || f[k] > memory - length) return false;
            }
            p.planeField = int(r);
        }
        if (f[4] == 3) {
            const int run = f[6], step = f[7];
            if (width != 2 || f[5] != -1 || f[8] || run < 1 || run > 30 || step < 2 || step > 256 || step % 2 ||
                f[0] + int64_t(run - 1) * step > memory - 2 || f[9] <= 0 || f[9] > 65535 || (f[10] & ~f[9])) return false;
        }
        if ((width != 1 && width != 2 && width != 4) || f[0] < 0 || f[0] > memory - width || f[0] % width ||
            f[5] >= int(r) || f[5] < -1 || f[8] < 0 || f[8] > maxDepth) return false;
    }
    p.count = rows - p.ranges - p.titleRanges;
    if (p.planeField >= 0) {
        const int* f = p.fields.data() + p.planeField * stride;
        // One-based field numbers for the two dimension words and the world-to-map scale.
        if (f[4] == 4 && (f[10] || f[11] || f[12])) {
            if (f[6] < 16 || f[6] > f[7] || f[10] == f[11]) return false;
            for (int k : {10, 11}) {
                if (f[k] <= 0 || size_t(f[k]) > p.count || p.fields[(f[k]-1)*stride+1] != 4) return false;
            }
            if (f[12] <= 0 || size_t(f[12]) > p.count || p.fields[(f[12]-1)*stride+1] != 2) return false;
        }
    }
    return p.count > 0 && (p.titleField < 0 || p.titleRanges);
}

// The app's side: a page to read, or none (input null). False: a plan that doesn't hold.
static bool offer(JNIEnv* env, jint owner, jintArray input) {
    static Plan made; // too big for a stack; under the lock like next
    std::lock_guard<std::mutex> guard(lock);
    const int n = input ? env->GetArrayLength(input) : 0;
    if (!n) {
        if (owner != current()) return true; // another page's by now
        next = Plan{};
        visible = false;
        asked = true;
        return true;
    }
    if (!owner || n % stride || n > int(made.fields.size())) return false;
    made = Plan{};
    env->GetIntArrayRegion(input, 0, n, made.fields.data());
    if (env->ExceptionCheck()) { env->ExceptionClear(); return false; }
    if (!check(made, n / stride)) return false;
    made.session = owner;
    next = made;
    visible = false;
    asked = true;
    return true;
}

static void put(const Plan& p) { // under the lock, on the game thread or while there is none
    if (samples) LOGI("game page: ended, %u reads, %.1f us each", samples, nanos / 1000.0 / samples);
    plan = p;
    session = p.session;
    shownCount = p.count;
    shownArt = p.artBytes;
    showingTitle = false;
    shownPlane = p.planeField >= 0;
    ready = captured = disabled = careful = false;
    good = samples = 0;
    nanos = 0;
    ++generation;
    timeline.fetch_add(1);
    running = p.count > 0;
}

// The game thread, before a frame.
inline void take() {
    if (!asked.load(std::memory_order_relaxed)) return;
    std::lock_guard<std::mutex> guard(lock);
    asked = false;
    put(next);
}

// The game is over, or another one loads: its page goes with it.
static void end() {
    std::lock_guard<std::mutex> guard(lock);
    if (!asked && !active() && !session) return; // never one: nothing to clear
    asked = visible = false;
    next = Plan{};
    put(next);
}

static void again(jint owner, jint epoch) {
    std::lock_guard<std::mutex> guard(lock);
    if (owner == session && unsigned(epoch) == publishedAt) captured = false;
}

static jbyteArray pictureCopy(JNIEnv* env, jint owner, jint epoch) {
    std::unique_ptr<jbyte[]> local;
    size_t n;
    {
        std::lock_guard<std::mutex> guard(lock);
        if (!fresh(owner) || publishedAt != unsigned(epoch) || !captured || !shownArt) return nullptr;
        n = shownArt;
        local.reset(new (std::nothrow) jbyte[n]);
        if (!local) return nullptr;
        std::memcpy(local.get(), artwork.data(), n);
    }
    auto out = env->NewByteArray(n);
    if (out) env->SetByteArrayRegion(out, 0, n, local.get());
    return out;
}

// The values, the timeline's number, the map when there is one, and the number of the copy.
static jintArray copy(JNIEnv* env, jint owner) {
    std::array<jint, limit + 2 + (planeBytes + paletteBytes) / 4> local;
    size_t n;
    {
        std::lock_guard<std::mutex> guard(lock);
        if (!fresh(owner)) return nullptr;
        n = shownCount;
        std::memcpy(local.data(), published.data(), n * sizeof(jint));
        local[n++] = publishedAt;
        if (shownPlane) {
            std::memcpy(local.data() + n, indexed.data(), sizeof(indexed));
            n += indexed.size();
        }
        local[n++] = generation;
    }
    auto out = env->NewIntArray(n);
    if (out) env->SetIntArrayRegion(out, 0, n, local.data());
    return out;
}

// Memory the GPU draws to is closed to the CPU until the GPU is done, and touching it waits. It is closed a whole block at a
// time, and a game may keep its own numbers in the same block (Super Smash Bros., closed after every frame of a match). The
// process's memory file reads a closed block without waiting: the GPU never writes the game's own numbers, and a value out of
// its range is refused as ever. Where that file can't be had the kernel refuses such a block instead. One to two microseconds
// more a value, so only for a page that has met such memory.
#ifdef __linux__
// Android starts an app that can't be debugged (every release build) as not dumpable, and the file then belongs to root. The
// process may be dumpable just while it opens the file: what is open stays open.
static int openSelf() {
    const char* const path = "/proc/self/mem";
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0 && prctl(PR_GET_DUMPABLE) != 1 && prctl(PR_SET_DUMPABLE, 1) == 0) {
        fd = open(path, O_RDONLY | O_CLOEXEC);
        prctl(PR_SET_DUMPABLE, 0);
    }
    LOGI("game page: the process's memory file %s", fd >= 0 ? "is open" : "can't be opened, so memory the GPU uses can't be read");
    return fd;
}
#endif
static bool guardedCopy(void* out, const void* from, size_t n) {
#ifdef __linux__
    static const int self = openSelf();
    // Without the tag Android keeps in a pointer's top byte.
    const auto at64 = off64_t(uint64_t(reinterpret_cast<uintptr_t>(from)) & 0x00ffffffffffffffull);
    if (self >= 0 && pread64(self, out, n, at64) == ssize_t(n)) return true;
    const iovec to{out, n}, at{const_cast<void*>(from), n};
    return process_vm_readv(getpid(), &to, 1, &at, 1, 0) == ssize_t(n);
#else
    std::memcpy(out, from, n);
    return true;
#endif
}
static bool (*guarded)(void*, const void*, size_t) = guardedCopy;

static bool fetch(void* out, const void* from, size_t n) {
    if (careful) return guarded(out, from, n);
    std::memcpy(out, from, n);
    return true;
}

static bool follow(const uint8_t* mem, const int* row, int64_t& addr) {
    for (int k = 0; k < row[8]; ++k) {
        if (addr < 0 || addr > memory - 4 || addr % 4) return false;
        uint32_t ptr;
        if (!fetch(&ptr, mem + addr, 4)) return false;
        if (ptr < 0x80000000u || ptr >= 0x80800000u) return false;
        addr = int64_t(ptr - 0x80000000u) + row[9 + k];
    }
    return true;
}

static bool read(const uint8_t* mem, std::array<int, limit>& values) {
    if (plan.titleField >= 0) {
        const int* f = plan.fields.data() + plan.titleField * stride;
        int a, b, c = 0;
        if (!fetch(&a, mem + f[0], 4) || !fetch(&b, mem + f[6], 4)) return false;
        if (f[10] && !fetch(&c, mem + f[8], 4)) return false;
        if (a == f[2] && b == f[7] && (!f[10] || c == f[9])) {
            values[plan.titleField] = 1;
            return true;
        }
    }
    for (size_t i = 0; i < plan.count - (plan.titleField >= 0); i++) {
        const int* f = plan.fields.data() + i * stride;
        int64_t addr = f[0];
        // A counted pointer chain uses a zero step and a one-based minimum count.
        // Never follow a pointer beyond the live portion of the list.
        if (f[8] && f[5] >= 0 && !f[7] && values[f[5]] < f[6]) {
            values[i] = 0;
            continue;
        }
        if (f[5] >= 0) addr += (int64_t(values[f[5]]) - f[6]) * f[7];
        if (f[8] && !follow(mem, f, addr)) return false;
        if (addr < 0 || addr > memory - f[1] || addr % f[1]) return false;
        int& n = values[i];
        if (f[4] == 3) { // one flag of each of a row of structures, packed
            for (int k = 0; k < f[6]; ++k) {
                uint16_t flags;
                if (!fetch(&flags, mem + ((addr + k * f[7]) ^ 2), 2)) return false;
                if ((flags & f[9]) == f[10]) n |= 1 << k;
            }
            continue;
        }
        if (!fetch(&n, mem + (f[1] == 1 ? addr ^ 3 : f[1] == 2 ? addr ^ 2 : addr), f[1])) return false;
        bool valid;
        if (f[4] == 1) {
            float v;
            std::memcpy(&v, &n, 4);
            valid = std::isfinite(v) && v >= f[2] && v <= f[3];
        } else if (f[4] == 2) {
            if (f[1] == 1) n = int8_t(n);
            if (f[1] == 2) n = int16_t(n);
            valid = n >= f[2] && n <= f[3];
        } else valid = uint32_t(n) >= uint32_t(f[2]) && uint32_t(n) <= uint32_t(f[3]);
        if (!valid) return false;
    }
    return true;
}

// Sample the board and its optional occupants together. Each selector is a
// byte offset, optionally relative to the pointer at its high half's offset.
static bool board(const uint8_t* mem, const int* f, uint32_t source, int count) {
    constexpr size_t columns = stride - 8;
    if (count <= 0 || size_t(count) > indexed.size() / columns || source % 4 ||
        source > memory || uint64_t(count) * f[7] > memory - source) return false;
    indexed.fill(0);
    for (int i = 0; i < count; ++i, source += f[7]) {
        uint32_t last = 0, ptr = 0;
        for (int k = 8; k < stride; ++k) {
            const uint32_t link = uint32_t(f[k]) >> 16, offset = f[k] & 65535;
            uint32_t base = source;
            if (link) {
                if (link != last && !fetch(&ptr, mem + source + link, 4)) return false;
                last = link;
                if (!ptr) continue;
                base = ptr - 0x80000000u;
                if (base % 4 || base > memory - 4 - offset) return false;
            }
            if (!fetch(&indexed[i*columns + k-8], mem + base + offset, 4)) return false;
        }
    }
    return true;
}

// A read made the game wait for the GPU: once, and the page's memory is read carefully from then on. Again: no page.
static void waited(const char* what) {
    if (careful) { giveUp(what); return; }
    careful = true;
    clear();
    LOGI("game page: %s, so it reads around the GPU's memory from here on", what);
}

// After a frame. waits: how often the CPU had to wait for the GPU over memory both use, looked at whichever way a read ended.
static void sample(unsigned frameEpoch, const uint8_t* mem, size_t bytes, unsigned (*waits)(), int (*drawing)()) {
    if (disabled) return;
    if (!mem || bytes != size_t(memory) || !waits) { giveUp("no memory or no wait counter"); return; }
    const auto start = std::chrono::steady_clock::now();
    std::array<int, limit> values{};
    const unsigned before = waits();
    bool valid = read(mem, values);
    uint32_t source = 0;
    size_t pixels = planeBytes;
    const int* plane = plan.planeField < 0 ? nullptr : plan.fields.data() + plan.planeField * stride;
    if (valid && plane) {
        source = uint32_t(values[plan.planeField]) - 0x80000000u;
        if (plane[4] == 6) {
            valid = source < memory && source % 4 == 0;
        } else if (!plane[10]) {
            valid = source == uint32_t(plane[6]) || source == uint32_t(plane[7]);
        } else {
            const uint32_t dims = values[plane[10]-1], width = dims >> 16, height = dims & 65535;
            const uint32_t scale = values[plane[12]-1];
            const auto side = [](uint32_t n) { return n == 64 || n == 96 || n == 128 || n == 192; };
            pixels = width * height;
            uint32_t header[4];
            valid = dims == uint32_t(values[plane[11]-1]) && width <= 64 && height <= 64 &&
                (scale == 1 || scale == 2 || scale == 4) && side(width*scale) && side(height*scale) &&
                (scale == 1 || width > 32 || height > 32) &&
                source >= uint32_t(plane[6]) && source <= uint32_t(plane[7]) && source % 16 == 0 &&
                pixels <= memory - source && fetch(header, mem + source - 16, sizeof(header)) &&
                header[0] == pixels && header[1] == 0xbabeface && header[2] == header[1] && header[3] == header[1];
        }
    }
    if (waits() != before) { waited("reading it made the game wait for the GPU"); return; }
    std::unique_lock<std::mutex> guard(lock, std::try_to_lock);
    if (!guard) { // the app is copying the last ones: the next frame's, but a scene that ended is never carried over
        if (!valid) clear();
        return;
    }
    if (!visible || timeline.load() != frameEpoch) { ready = false; return; }
    const bool title = valid && plan.titleField >= 0 && values[plan.titleField];
    if (valid && title != showingTitle) {
        showingTitle = title;
        shownArt = title ? plan.titleBytes : plan.artBytes;
        ready = captured = false;
        good = 0;
        clear();
        return;
    }
    if (publishedAt != frameEpoch || !valid) {
        if (!valid && publishedAt == frameEpoch && good) clear();
        ready = captured = false;
        good = 0;
        publishedAt = frameEpoch;
    }
    // Pictures the GPU may still be drawing beside are left for a later frame.
    bool takeArt = valid && shownArt && !captured && good >= 1 && (!drawing || !drawing());
    if (takeArt) {
        size_t at = 0;
        const size_t first = plan.count + (title ? plan.ranges : 0);
        const size_t end = first + (title ? plan.titleRanges : plan.ranges);
        for (size_t i = first; takeArt && i < end; ++i) {
            const int* row = plan.fields.data() + stride * i;
            const size_t length = row[2];
            if (row[4] == 7) {
                const int count = values[row[5] - 1];
                int64_t addr = row[0];
                takeArt = count > 0 && count <= row[2] / 8 && follow(mem, row, addr) &&
                    addr >= 0 && !(addr % 4) && addr + int64_t(count - 1) * row[3] <= memory - 8;
                for (int j = 0; takeArt && j < count; ++j)
                    takeArt = fetch(artwork.data() + at + 8 * j, mem + addr + j * row[3], 8);
                // A shorter course must not retain bytes from the previous one.
                if (takeArt) std::memset(artwork.data() + at + count * 8, 0, length - count * 8);
            } else if (row[8]) {
                int64_t addr = row[0];
                takeArt = follow(mem, row, addr) && addr >= 0 && addr <= memory - row[2] && !(addr % 4)
                    && fetch(artwork.data() + at, mem + addr, length);
            } else if (row[3]) {
                for (size_t j = 0; takeArt && j < length / 8; ++j) takeArt = fetch(artwork.data() + at + 8 * j, mem + row[0] + j * row[3], 8);
            } else takeArt = fetch(artwork.data() + at, mem + row[0], length);
            at += length;
        }
    }
    if (valid && plane && plane[4] == 6) {
        const int n = plane[6] - 1;
        if (ready && published[plan.planeField] == values[plan.planeField] && published[n] == values[n] &&
            start - stamp < std::chrono::milliseconds(100)) return;
        valid = board(mem, plane, source, values[n]);
        if (!valid) { ready = false; good = 0; }
    } else if (valid && plane && (!plane[10] || good)) {
        // Publish the camera together with its pixels, four times a second on variable maps.
        if (plane[10] && ready && published[plan.planeField] == values[plan.planeField] &&
            published[plane[10]-1] == values[plane[10]-1] && start - stamp < std::chrono::milliseconds(250)) return;
        if (pixels < planeBytes) std::memset(indexed.data() + pixels / 4, 0, planeBytes - pixels);
        valid = fetch(indexed.data(), mem + source, pixels) &&
            fetch(indexed.data() + planeBytes / 4, mem + plane[9], paletteBytes);
        if (!valid) { ready = false; good = 0; }
    }
    if (waits() != before) { ready = false; guard.unlock(); waited("reading its pictures made the game wait for the GPU"); return; }
    if (takeArt) captured = true;
    if (valid && ++good >= 2) { published = values; ready = true; } // two in a row: never a half changed scene
    ++generation;
    stamp = std::chrono::steady_clock::now();
    guard.unlock();
    nanos += std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now() - start).count();
    if (++samples == 1) LOGI("game page: first read, %zu values, %zu picture bytes", plan.count, plan.artBytes);
}
}
