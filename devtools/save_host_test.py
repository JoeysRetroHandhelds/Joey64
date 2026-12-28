"""Runs the host's save decisions (libretro_host.cpp's save RAM and crash flush sections, as they are) against
schedules that race the writer thread, with synthetic 4-byte saves in a temporary folder. Linux or WSL with g++:

    python3 devtools/save_host_test.py            (from the repository)
    python3 devtools/save_host_test.py --emit t.cpp   (the C++ alone, to build with the NDK and run each case on a device)

Ported from Codex's devtools/rg353-review-saves.py (2026-12-17 review). The host code is
taken whole from "// ---- save RAM" to the end of crashArm(), and standard run-ahead's part of the frame loop from the
state it takes to the state it puts back (the ahead-* cases), and runUnseen() and redrawPaused() (the unseen-* and
redraw-* cases), so nothing here copies it. The writer thread is held at
SAVE_TEST_HOOK(n) points: 0 before it writes, 1 after its rename and before it publishes what is on disk, 2 after,
3 (save_writer.h) after the crash gate and before rename(); 9 is the crash flush's own temp file open (test_open),
10 is in the crash flush too, between choosing which save RAM counts and copying it.
A host or header without the hooks gets them put in by text (as at cand-1217 ff890f85 and 9eff54e1); the header is
built from a copy beside the test file. Cases in RESTART then run a fresh process that loads the save. Failures come from
open(): a ".tmp" open fails once or every time. Each case runs in its own process (the crash flush runs once a process).
"""
from pathlib import Path
import subprocess, sys, tempfile

root = Path(__file__).resolve().parent.parent
src = root / 'app/src/main/cpp'
host = (src / 'libretro_host.cpp').read_text()
a = host.index('// ---- save RAM')
b = host.index('\n}\n', host.index('static void crashArm()')) + 3
block = host[a:b]
# Standard run-ahead's frame, from after the real one: its state taken, the extra frames, the state put back.
a = host.index('            size_t n = core.serialize_size();\n            sizeState(raState, n);')
ahead = host[a:host.index('            raLoadMs += ', a)]
# A Continue's unseen frames, and the paused picture drawn again with another texture pack.
unseen = ''.join(host[host.index(f):host.index('\n}\n', host.index(g)) + 3] for f, g in (('bool runUnseen(',) * 2, ('struct PausedHost {', 'bool redrawPaused(')))
if 'SAVE_TEST_HOOK(' not in block:  # the host from before the hooks
    def put(old, new):
        global block
        assert block.count(old) == 1, old
        block = block.replace(old, new)
    put('static bool writeSaveFile(const std::string& path, const uint8_t* mem, size_t size) {\n',
        'static bool writeSaveFile(const std::string& path, const uint8_t* mem, size_t size) {\n    SAVE_TEST_HOOK(0);\n')
    put('    g_saveFailedBytes = 0;\n', '    SAVE_TEST_HOOK(1);\n    g_saveFailedBytes = 0;\n')
    put('    else g_lastSave.assign(mem, mem + size);\n    return true;\n',
        '    else g_lastSave.assign(mem, mem + size);\n    SAVE_TEST_HOOK(2);\n    return true;\n')

header = (src / 'save_writer.h').read_text()
if 'SAVE_TEST_HOOK(' not in header:  # the header from before its hook (cand-1217 9eff54e1)
    old = '    ok = rename(tmp.c_str(), path.c_str()) == 0;\n'
    assert header.count(old) == 1
    header = header.replace(old, '    SAVE_TEST_HOOK(3);\n' + old)

head = r'''
#include "rumble_ahead.h"
namespace companion { static void giveUp(const char*) {} }  // no page here
#include <algorithm>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <condition_variable>
#include <csignal>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include <fcntl.h>
#include <pthread.h>
#include <signal.h>
#include <sys/stat.h>
#include <unistd.h>

// open() with failures: g_failTmp > 0 fails that many ".tmp" opens, -1 every one. Counts ".tmp" and ".crash" opens.
static std::atomic<int> g_failTmp{0}, g_tmpOpens{0}, g_crashOpens{0};
static std::atomic<bool> g_holdCrashOpen{false};   // hold (hook 9) the first crash flush's open of its temp file
// Reading the save: that many opens fail with g_loadErr (-1: every one), and reads fail past g_readTo bytes (-1: none).
static int g_failLoad = 0, g_loadErr = EIO, g_loadOpens = 0; static long g_readTo = -1, g_readGot = 0;
static ssize_t test_read(int fd, void* p, size_t n) {
    if (g_readTo >= 0) { if (g_readGot >= g_readTo) { g_readGot = 0; errno = EIO; return -1; } n = std::min(n, (size_t)(g_readTo - g_readGot)); }
    const ssize_t r = ::read(fd, p, n); if (r > 0) g_readGot += r;
    return r;
}
#define SAVE_TEST_READ test_read
static void testHook(int n);
static int test_open(const char* p, int flags, ...) {
    va_list ap; va_start(ap, flags); int mode = va_arg(ap, int); va_end(ap);
    size_t n = strlen(p);
    if (n > 4 && !strcmp(p + n - 4, ".tmp")) {
        g_tmpOpens++;
        int k = g_failTmp.load();
        if (k == -1 || (k > 0 && g_failTmp.compare_exchange_strong(k, k - 1))) { errno = ENOSPC; return -1; }
    }
    if (!strcmp(p, "save")) { g_loadOpens++; if (g_failLoad) { if (g_failLoad > 0) g_failLoad--; errno = g_loadErr; return -1; } }
    if (n > 6 && !strcmp(p + n - 6, ".crash")) { g_crashOpens++; if (g_holdCrashOpen) testHook(9); }
    return ::open(p, flags, mode);
}
#define open test_open
#define SAVE_TEST_HOOK(n) testHook(n)
#include "save_writer.h"   // the copy beside this file (with its hook)

#define LOGI(...) ((void)0)
#define LOGE(...) ((void)0)
#define RETRO_MEMORY_SAVE_RAM 0
namespace hitch { enum { SAVE }; struct Span { explicit Span(int) {} }; }
static uint8_t live[4];
static void setLive(int v) { memset(live, v, sizeof live); }
static void (*g_atLoad)() = nullptr;   // runs inside the core's state load
static bool g_noState = false;         // the core gives no state (an RSP task still runs)
struct Core {
    void* get_memory_data(int) { return live; } size_t get_memory_size(int) { return sizeof live; }
    size_t serialize_size() { return 8; } bool serialize(void*, size_t) { return !g_noState; }
    bool unserialize(const void*, size_t) { if (g_atLoad) g_atLoad(); return true; }   // the state holds no save RAM
} core;
static void joeyLogRaw(const char* s) { ssize_t r = write(2, s, strlen(s)); (void)r; }

// Holds the writer thread (never another) at one hook point until released; runs a case's action there.
static pid_t g_mainTid;
static int g_holdAt = -1;
static void (*g_atHook)(int) = nullptr;
static std::mutex hm; static std::condition_variable hcv; static bool entered = false, released = false;
static void testHook(int n) {
    if (gettid() == g_mainTid) return;
    if (g_atHook) g_atHook(n);
    if (n == 9) n = g_holdAt;   // the crash flush's open: hold there when asked
    if (n != g_holdAt) return;
    std::unique_lock<std::mutex> lk(hm);
    if (entered) return;
    entered = true; hcv.notify_all();
    hcv.wait(lk, [] { return released; });
}
static void waitHeld() { std::unique_lock<std::mutex> lk(hm); hcv.wait(lk, [] { return entered; }); }
static void release() { std::lock_guard<std::mutex> lk(hm); released = true; hcv.notify_all(); }
'''

# The names that part of the loop uses.
ahead = r'''
static bool g_raState, g_raReplay, g_raMute, g_raHide, g_raFresh, g_raPrevShown;
static const bool g_vulkan = true;
static RumbleAhead g_rumbleAhead;   // no motor here: what a frame taken back asked for only has to compile
static void rumbleWaits() { const uint16_t now[4][2] = {}; g_rumbleAhead.begin(now); }
static void giveRumble(int, int, uint16_t) {}
static unsigned g_lastW, g_lastH;
static struct { bool bottom_left_origin; } g_hw;
static struct {
    bool showAgain(bool = false) { return true; } void dropPaceAhead() {} bool lost() { return false; }
    bool beginFrame(bool) { return true; } void endFrame() {} bool hasWindow() { return true; }
    bool keepPicture() { return true; } bool keptPictureBack() { return true; } void dropKeptPicture() {}
    bool capture(std::vector<uint8_t>& d, unsigned& w, unsigned& h) { d.assign(4, 0); w = h = 1; return true; }
} g_vk;
static struct { bool hasWindow() { return false; } void present(int, int, bool) {} } g_egl;
enum { RunAheadLoad };
static void sizeState(std::vector<uint8_t>& v, size_t n) { v.resize(n); }
static void takeCheatOriginals(std::vector<uint8_t>&) {}
static void giveCheatOriginals(const std::vector<uint8_t>&, int) {}
template <class RunOne> static int aheadFrames(int runAhead, RunOne runOne) {   // how often the save RAM was put back
    using clk = std::chrono::steady_clock;
    static std::vector<uint8_t> raState, raCheats;
    double raSaveMs = 0; int raRefused = 0, raSaveRamPutBack = 0;
    (void)raRefused;
    auto s0 = clk::now();
''' + ahead + r'''
    (void)l0; (void)l1; (void)extra; (void)raSaveMs;
    return raSaveRamPutBack;
}
'''

# The names those two use. The core's frame is the case's own (g_frame).
unseen = r'''
#include "paused_redraw.h"
#include "start_run.h"
#include "wide_words.h"
static bool g_unseen, g_netplay, g_ownFiles, g_vruGame, g_bench, g_rewindHeld, g_rewindActive, g_statePending, g_surfaceChanged;
static bool g_running = true, g_paused = false;
static std::atomic<bool> g_coreShutDown{false};
static int g_stepFrames = 0, g_stateAsking = 0;
static uint32_t g_framesRun = 100;
static uint64_t g_stateTicket = 1;
static bool gpuLost() { return false; }
static bool stateReady() { return true; }
static ChangeWait g_wideWait; static bool (*g_wideDown)() = nullptr;
namespace Display { struct Opts { int upscale = 1, downscale = 1; }; static Opts& opts() { static Opts o; return o; } }
static std::atomic<bool> g_lookRedraw{false}, g_packRedraw{false}, g_liveOptionsChanged{false}, g_optionsDirty{false};
enum LookRedraw { LookNone = 0, LookWaits = 1, LookShown = 2, LookCant = 3 };
static std::atomic<int> g_lookDrawn{LookNone};
static struct PausedShot { std::vector<uint8_t> data; unsigned w = 0, h = 0; bool aside() const { return !data.empty(); } } g_pausedShot;
static std::atomic<uint32_t> g_pausesOver{0};
static void (*g_rdpSwitchWait)(int) = nullptr; static bool (*g_rdpSwitchPending)() = nullptr;
static struct { bool atOnce() { return false; } } g_ffUpscale;
static struct { void arm() {} } g_soundJoin;
static void settleResolution() {} static void applyLiveOptions() {}
static double unseenMostMs() { return 50; }
static struct { struct { double fps = 60; } timing; } g_av;
static struct { void whilePaused() {} void frameRan() {} } g_audio;
namespace Cheevos { static void idle() {} }
namespace freeze { static std::atomic<int> disturbed{0}, changes{0}; }
static std::mutex g_pauseMutex; static std::condition_variable g_pauseCv;
static std::atomic<uint32_t> g_packAsked{1};
static int g_packBusy = 0;   // that many more redraws: a draw still waits for its texture
static void packState(uint32_t* s) { s[0] = 0; s[1] = 1; s[4] = g_packBusy; }
static void (*g_packState)(uint32_t*) = packState;
static void (*g_frame)(int) = nullptr; static int g_frames = 0;
static bool runCoreFrame() { g_frame(g_frames++); g_raFresh = true; return true; }
''' + unseen + r'''
// The one a case names: "redraw" or "unseen". False: the game can't go on.
static bool unseenFrames(const std::string& which) {
    if (which == "unseen") return runUnseen(1);
    g_paused = true; const bool ok = redrawPaused(which == "look", 0); g_paused = false; return ok;
}
'''

main = r'''
static int disk() {  // the file's value, -1 when it isn't one whole save
    uint8_t b[8]; FILE* f = fopen("save", "rb"); if (!f) return -1;
    size_t n = fread(b, 1, sizeof b, f); fclose(f);
    if (n != sizeof live) return -1;
    for (size_t i = 1; i < n; ++i) if (b[i] != b[0]) return -1;
    return b[0];
}
static int fails = 0;
static void check(bool ok, const char* what) { if (!ok) { printf("    FAIL %s\n", what); ++fails; } }
static void onSignal(int sig) { crashWriteSave(sig); }

// A synchronous flush (pause, exit, GPU lost) while the writer is mid-write of the same bytes, and that write fails.
static void syncFlushRace(const std::string& stop, bool persistent) {
    setLive(2);
    flushSave(true);
    waitHeld();
    g_failTmp = persistent ? -1 : 1;
    std::thread t([&] {
        flushSave();                        // pause, exit and GPU lost all call flushSave()
        if (stop == "pause") flushSave();   // the pause loop flushes again while paused
        if (stop == "exit") g_crashArmed = false;
    });
    std::this_thread::sleep_for(std::chrono::milliseconds(100));
    release();
    t.join();
    if (!persistent) {
        check(disk() == 2, "the sync flush returned with the old save on disk");
        check(g_saveFailedBytes.load() == 0, "a failure is still reported after the save was written");
    } else {
        check(disk() == 1, "the old save stays whole");
        check(g_saveFailedBytes.load() == (int64_t)sizeof live, "the failure is reported (Not enough space to save)");
        check(g_tmpOpens.load() >= 2, "the sync flush tried the latest bytes itself");
        g_failTmp = 0;
        flushSave();
        check(disk() == 2, "the next flush after the failure clears writes the save");
        check(g_saveFailedBytes.load() == 0, "the failure is cleared once written");
    }
}

int main(int argc, char** argv) {
    const std::string c = argv[1];
    g_mainTid = gettid();
    unsetenv("N64_SAVE_ASYNC");
    if (c == "restart") {  // a fresh process after a case: the save it finds, and no temp file left
        g_savePath = "save"; loadSave();
        const int want = atoi(argv[2]);
        bool same = true; for (uint8_t v : live) same &= v == want;
        check(same, "the restarted game loads the newest save");
        check(access("save.tmp", F_OK) != 0 && access("save.crash", F_OK) != 0, "no temp file left");
        return fails ? 1 : 0;
    }
    { FILE* f = fopen("save", "wb"); uint8_t one[4] = {1, 1, 1, 1}; fwrite(one, 1, 4, f); fclose(f); }
    g_savePath = "save";
    if (c == "load-open-once") g_failLoad = 1;
    if (c == "load-open-always" || c == "load-fallback") g_failLoad = -1;
    if (c == "load-denied") { g_failLoad = -1; g_loadErr = EACCES; }
    if (c == "load-read-error") g_readTo = 2;
    if (c == "load-none") unlink("save");
    if (c == "load-fallback") { g_savePath = "named"; g_saveFallbackPath = "save"; }
    setLive(7);   // what the core starts a new save with
    loadSave();
    crashArm();
    signal(SIGUSR1, onSignal);
    const auto t0 = std::chrono::steady_clock::now();
    auto ms = [&] { return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count(); };

    if (c == "exit-once" || c == "pause-once" || c == "gpulost-once") {
        g_holdAt = 0; syncFlushRace(c.substr(0, c.find('-')), false);
    } else if (c == "exit-always" || c == "pause-always" || c == "gpulost-always") {
        g_holdAt = 0; syncFlushRace(c.substr(0, c.find('-')), true);
    } else if (c == "crash-before") {          // signal before the writer renames: the newest bytes win
        g_holdAt = 0; setLive(2); flushSave(true); waitHeld();
        setLive(3); raise(SIGUSR1); release(); saveWriter().drain();
        check(disk() == 3, "the crash's copy is the last one on disk");
    } else if (c == "crash-before-same") {     // live back to what is on disk: nothing to write
        g_holdAt = 0; setLive(2); flushSave(true); waitHeld();
        setLive(1); raise(SIGUSR1); release(); saveWriter().drain();
        check(disk() == 1, "the save on disk is the live one");
    } else if (c == "crash-renamed") {         // Codex 2: signal after rename B, before the writer publishes it
        g_holdAt = 1; setLive(2); flushSave(true); waitHeld();
        setLive(1); raise(SIGUSR1); release(); saveWriter().drain();
        check(disk() == 1, "the live save replaced the stale one");
    } else if (c == "crash-renamed-self") {    // the signal lands on the writer thread itself mid-publication
        g_atHook = [](int n) { if (n == 1) { setLive(1); pthread_kill(pthread_self(), SIGUSR1); } };
        setLive(2); flushSave(true); saveWriter().drain();
        check(disk() == 1, "the live save replaced the stale one");
        check(ms() < 500, "the writer's own crash didn't wait for itself");
    } else if (c == "crash-published") {       // signal after the writer published B; live moved on
        g_holdAt = 2; setLive(2); flushSave(true); waitHeld();
        setLive(3); raise(SIGUSR1); release(); saveWriter().drain();
        check(disk() == 3, "the live save is on disk");
    } else if (c == "crash-published-same") {  // signal after publication, live equals disk: no write
        g_holdAt = 2; setLive(2); flushSave(true); waitHeld();
        raise(SIGUSR1); release(); saveWriter().drain();
        check(disk() == 2, "the save on disk is the live one");
        check(g_crashOpens.load() == 0, "an unchanged save isn't written again");
    } else if (c == "java-renamed") {          // an uncaught Java exception: crashFlush from another thread
        g_holdAt = 1; setLive(2); flushSave(true); waitHeld();
        setLive(1);
        std::thread j([] { crashWriteSave(0); }); j.join();
        release(); saveWriter().drain();
        check(disk() == 1, "the live save replaced the stale one");
    } else if (c == "crash-stalled-rename") {  // Codex 17:57: the writer passed the gate and stalls before rename();
        g_holdAt = 3; setLive(2); flushSave(true); waitHeld();      // the crash's wait gives up and writes its copy
        setLive(3);
        std::thread j([] { crashWriteSave(0); }); j.join();
        check(disk() == 3, "the crash's copy is on disk");
        release(); saveWriter().drain();
        check(disk() == 3, "the stalled writer's rename didn't land over the crash's copy");
        check(access("save.tmp", F_OK) != 0, "no writer temp file left");
    } else if (c == "crash-second") {          // a second crash on another thread while the first is still writing
        g_holdAt = 9; g_holdCrashOpen = true; setLive(2);
        std::thread first([] { crashWriteSave(0); });
        waitHeld();
        std::thread rel([] { std::this_thread::sleep_for(std::chrono::milliseconds(300)); release(); });
        crashWriteSave(SIGABRT);
        check(disk() == 2, "the second crash returned only once the first had written");
        first.join(); rel.join();
    } else if (c == "crash-second-stuck") {    // the first never finishes: the second still returns (bounded)
        g_holdAt = 9; g_holdCrashOpen = true; setLive(2);
        std::thread first([] { crashWriteSave(0); });
        waitHeld();
        const auto s0 = std::chrono::steady_clock::now();
        crashWriteSave(SIGABRT);
        check(std::chrono::steady_clock::now() - s0 < std::chrono::milliseconds(2500), "the second crash didn't wait for good");
        release(); first.join();
        check(disk() == 2, "the first crash then wrote");
    } else if (c == "load-open-once") {        // the storage came back: the save loads and is written as always
        check(live[0] == 1 && live[3] == 1 && !g_saveHeld, "the save loaded at the second try");
        setLive(2); flushSave(); check(disk() == 2, "the save is written");
    } else if (c == "load-none") {             // no file: a new game
        check(live[0] == 7 && !g_saveHeld && g_loadOpens == 1 && ms() < 40, "a new game starts at once");
        setLive(2); flushSave(); check(disk() == 2, "its save is written");
    } else if (c == "load-open-always" || c == "load-denied" || c == "load-read-error" || c == "load-fallback") {
        check(g_saveHeld, "the save counts as not read");
        check(live[0] == 7 && live[3] == 7, "the game starts on a new save, not on part of the old one");
        setLive(2); flushSave(true); flushSave(); saveWriter().drain(); raise(SIGUSR1);
        g_failLoad = 0; check(disk() == 1, "the old save is left as it was");
        check(g_tmpOpens == 0 && g_crashOpens == 0 && access("named", F_OK) != 0, "nothing written");
        check(g_saveFailedBytes == 0, "not reported as a full storage");
        g_readTo = -1; loadSave(); check(live[0] == 1 && !g_saveHeld, "the next start reads it");
    } else if (c == "back-crash") {            // a crash while frames run again: never the older save RAM they start from
        setLive(2); flushSave(); check(disk() == 2, "the newer save is on disk");
        saveGoesBack(); setLive(1); raise(SIGUSR1);
        check(disk() == 2, "the newer save stays"); check(g_crashOpens.load() == 0, "nothing written");
    } else if (c == "back-crash-unsaved") {    // the newer save wasn't on disk yet: it is what goes out
        setLive(3); saveGoesBack(); setLive(1); raise(SIGUSR1);
        check(disk() == 3, "the save from before going back is on disk");
    } else if (c == "back-done") {             // run again to the end: the live save counts as always
        setLive(2); flushSave(); saveGoesBack(); setLive(1); setLive(4); saveIsBack(true);
        check(live[0] == 4, "the live save is left alone"); raise(SIGUSR1);
        check(disk() == 4, "the live save is on disk");
    } else if (c == "back-gpulost") {          // the GPU lost half way: the last write has the newer save
        setLive(3); saveGoesBack(); setLive(1); saveIsBack(false); flushSave();
        check(disk() == 3, "the newer save is on disk");
    } else if (c.rfind("ahead-stuck-", 0) == 0) {   // 1-4 extra frames that save; the driver hangs showing the last one
        static int n; n = c.back() - '0';
        setLive(3);                            // the real frame saved: not on disk yet
        const int back = aheadFrames(n, [&](bool shown) {
            setLive(live[0] + 1);
            if (shown) { std::thread t([] { crashWriteSave(-1); }); t.join(); check(disk() == 3, "the real frame's save is on disk, not one from the extra frames"); }
            return 1.0;
        });
        check(back == 1 && live[0] == 3, "the real frame's save RAM is back");
    } else if (c == "ahead-same") {      // the real frame's save is on disk already: nothing to write
        aheadFrames(1, [&](bool) { setLive(5); std::thread t([] { crashWriteSave(-1); }); t.join(); return 1.0; });
        check(disk() == 1 && g_crashOpens.load() == 0, "the save on disk is left as it was");
    } else if (c == "ahead-crash") {           // a crash in an extra frame
        setLive(3); aheadFrames(2, [&](bool) { setLive(5); raise(SIGUSR1); return 1.0; });
        check(disk() == 3, "the real frame's save is on disk");
    } else if (c == "ahead-crash-load") {      // a crash while the state goes back
        setLive(3); g_atLoad = [] { raise(SIGUSR1); }; aheadFrames(1, [&](bool) { setLive(5); return 1.0; });
        check(disk() == 3, "the real frame's save is on disk");
    } else if (c.rfind("ahead-other-", 0) == 0) {   // a crash or a stuck driver on another thread as the extra frame starts:
        static std::thread w; static int sig;       // it chose the live save RAM, and writes once that is an extra frame's
        sig = c == "ahead-other-signal" ? SIGUSR1 : c == "ahead-other-java" ? 0 : -1;
        setLive(3); g_holdAt = 9; g_holdCrashOpen = true;
        w = std::thread([] { if (sig > 0) pthread_kill(pthread_self(), sig); else crashWriteSave(sig); });
        waitHeld();
        aheadFrames(1, [&](bool) { setLive(9); release(); w.join(); return 1.0; });
        check(disk() == 3, "the real frame's save is on disk, not the extra frame's"); check(live[0] == 3, "the real frame's save RAM is back");
    } else if (c == "ahead-reused") {          // it writes the kept copy while the next frame's copy is taken
        static std::thread w; setLive(3); g_holdAt = 9; g_holdCrashOpen = true;
        aheadFrames(1, [&](bool) { setLive(9); w = std::thread([] { crashWriteSave(-1); }); waitHeld(); return 1.0; });
        setLive(4);
        aheadFrames(1, [&](bool) { setLive(10); release(); w.join(); return 1.0; });
        check(disk() == 3, "the copy it began with is on disk, whole");
    } else if (c == "ahead-copy-live") {       // the extra frame starts between its choice of the live save RAM and the copy
        static std::thread w; setLive(3); g_holdAt = 10;
        w = std::thread([] { crashWriteSave(-1); }); waitHeld();
        aheadFrames(1, [&](bool) { setLive(9); release(); w.join(); return 1.0; });
        check(disk() == 3, "the real frame's save is on disk");
    } else if (c == "ahead-copy-kept") {       // the kept copy is let go and taken again between its choice and the copy
        static std::thread w; setLive(3); g_holdAt = 10;
        aheadFrames(1, [&](bool) { setLive(9); w = std::thread([] { crashWriteSave(-1); }); waitHeld(); return 1.0; });
        setLive(4);
        aheadFrames(1, [&](bool) { setLive(10); release(); w.join(); return 1.0; });
        check(disk() == 4, "the newer real frame's save is on disk");
    } else if (c == "ahead-newer-saved") {     // an ordinary save goes out before its gate shuts: never an older copy over it
        static std::thread w; g_holdAt = 1; setLive(2); flushSave(true); waitHeld();   // the writer is between rename and publishing
        w = std::thread([] { crashWriteSave(-1); }); std::this_thread::sleep_for(std::chrono::milliseconds(20));
        setLive(3); release(); w.join(); saveWriter().drain();
        check(disk() == 3, "the newest save is on disk");
    } else if (c == "ahead-race") {            // over and over on two threads: real frames save even values, extra ones odd
        setLive(2); flushSave(); std::atomic<bool> end{false}; std::atomic<int> odd{0}, wrote{0};
        std::thread w([&] { while (!end) { g_crashOnce.clear(); const int k = g_crashOpens; crashWriteSave(-1); wrote += g_crashOpens - k; odd += disk() < 0 || disk() % 2; } });
        for (int i = 0; ms() < 1500; ++i) { setLive(2 + i % 100 * 2); aheadFrames(1 + i % 4, [&](bool) { setLive(3 + i % 100 * 2); return 1.0; }); }
        end = true; w.join();
        check(!odd, "only real frames' saves reach the disk"); check(wrote > 50, "it wrote many times");
    } else if (c.rfind("redraw-", 0) == 0 || c.rfind("look-", 0) == 0 || c.rfind("unseen-", 0) == 0) {   // frames nobody sees, whose saves are taken back
        const std::string which = c.substr(0, c.find('-')), how = c.substr(which.size() + 1);
        static std::thread w; static int sig; sig = how == "signal" ? SIGUSR1 : how == "stuck" ? -1 : 0;
        setLive(3);
        if (how == "crash") {                  // a crash in such a frame: the real save wasn't on disk yet and goes out
            g_frame = [](int) { setLive(9); raise(SIGUSR1); };
            check(unseenFrames(which), "the game goes on");
        } else if (how == "during") {          // a stuck driver's save, from start to end during them
            g_frame = [](int i) { setLive(9); if (!i) { std::thread t([] { crashWriteSave(-1); }); t.join(); } };
            check(unseenFrames(which), "the game goes on");
        } else if (how == "again") {           // drawn again and again, and a crash after it: what is live counts
            g_packBusy = 1; g_frame = [](int i) { setLive(9 + i); if (i == 2) g_packBusy = 0; };
            check(unseenFrames(which), "the game goes on"); check(live[0] == 3 && live[3] == 3, "the save RAM is back each time");
            check(g_frames >= 3, "drawn more than once"); setLive(4); raise(SIGUSR1); check(disk() == 4, "the live save is on disk");
            return fails ? 1 : 0;
        } else {                               // Codex C 003: a crash save chose what to copy just before they start
            flushSave(); g_holdAt = 10;
            w = std::thread([] { if (sig > 0) raise(sig); else crashWriteSave(sig); }); waitHeld();
            g_frame = [](int i) { setLive(9); if (!i) { release(); w.join(); } };
            check(unseenFrames(which), "the game goes on");
        }
        check(live[0] == 3 && live[3] == 3, "the save RAM is back"); check(disk() == 3, "the real save is on disk, not theirs");
    } else if (c == "ahead-done") {            // frame after frame: every ordinary save goes out as always
        for (int v = 2; v < 6; ++v) {
            setLive(v); const int back = aheadFrames(1, [&](bool) { if (v & 1) setLive(9); return 1.0; });
            check(back == (v & 1) && live[0] == v, "the real frame's save RAM is back, put back only when changed");
            flushSave(v < 5); saveWriter().drain(); check(disk() == v, "the save is on disk");
        }
        setLive(6); std::thread t([] { crashWriteSave(-1); }); t.join();   // the next real frame: the live save counts
        check(disk() == 6, "the live save is on disk");
    } else if (c == "ahead-refused") {         // no state, so no extra frame
        setLive(3); g_noState = true; aheadFrames(1, [&](bool) { setLive(5); return 1.0; });
        check(live[0] == 3, "no extra frame ran"); raise(SIGUSR1); check(disk() == 3, "the live save is on disk");
    } else if (c == "netplay") {               // a joiner plays on the room's save: this device's stays
        setLive(2); g_npRoomSave = true; raise(SIGUSR1);
        check(disk() == 1, "the device's own save is left as it was");
        check(g_crashOpens.load() == 0, "nothing written");
    } else if (c == "unarmed") {               // before arm (or after exit): nothing is written
        g_crashArmed = false; setLive(2); raise(SIGUSR1);
        check(disk() == 1, "nothing written");
        check(g_crashOpens.load() == 0, "nothing opened");
    } else { printf("no case %s\n", c.c_str()); return 2; }
    return fails ? 1 : 0;
}
'''

CASES = ['exit-once', 'pause-once', 'gpulost-once', 'exit-always', 'pause-always', 'gpulost-always',
         'crash-before', 'crash-before-same', 'crash-renamed', 'crash-renamed-self', 'crash-published',
         'crash-published-same', 'java-renamed', 'crash-stalled-rename', 'crash-second', 'crash-second-stuck',
         'netplay', 'unarmed', 'load-none', 'load-open-once', 'load-open-always', 'load-denied', 'load-read-error', 'load-fallback',
         'back-crash', 'back-crash-unsaved', 'back-done', 'back-gpulost',
         'ahead-stuck-1', 'ahead-stuck-2', 'ahead-stuck-3', 'ahead-stuck-4', 'ahead-same', 'ahead-crash',
         'ahead-crash-load', 'ahead-other-signal', 'ahead-other-java', 'ahead-other-stuck', 'ahead-reused', 'ahead-copy-live',
         'ahead-copy-kept', 'ahead-newer-saved', 'ahead-race', 'ahead-done', 'ahead-refused',
         *(f'{w}-{h}' for w in ('redraw', 'look', 'unseen') for h in ('signal', 'java', 'stuck', 'crash', 'during')), 'redraw-again', 'look-again']
RESTART = {'crash-renamed': 1, 'crash-renamed-self': 1, 'java-renamed': 1, 'crash-stalled-rename': 3, 'crash-before': 3}

if len(sys.argv) > 2 and sys.argv[1] == '--emit':  # the C++ alone, for a device build (cases as CASES, one a process)
    Path(sys.argv[2]).write_text(head + block + ahead + unseen + main)
    (Path(sys.argv[2]).parent / 'save_writer.h').write_text(header)
    print(' '.join(CASES))
    print(' '.join(f'{c}:{v}' for c, v in RESTART.items()))
    sys.exit(0)

with tempfile.TemporaryDirectory() as d:
    (Path(d) / 't.cpp').write_text(head + block + ahead + unseen + main)
    (Path(d) / 'save_writer.h').write_text(header)
    subprocess.run(['g++', '-std=c++17', '-O1', '-pthread', '-Wno-unused-function', '-I', str(src), 't.cpp', '-o', 'trial'],
                   cwd=d, check=True)
    bad = 0
    for case in CASES:
        run = Path(d) / case
        run.mkdir()
        try:
            r = subprocess.run([str(Path(d) / 'trial'), case], cwd=run, timeout=10, capture_output=True, text=True)
            ok, out = r.returncode == 0, r.stdout
            if case in RESTART:
                r = subprocess.run([str(Path(d) / 'trial'), 'restart', str(RESTART[case])], cwd=run, timeout=10,
                                   capture_output=True, text=True)
                if r.returncode: ok, out = False, out + '    (restart)\n' + r.stdout
        except subprocess.TimeoutExpired:
            ok, out = False, '    FAIL timed out\n'
        print(('ok   ' if ok else 'FAIL ') + case)
        if not ok: print(out, end='')
        bad += not ok
    print(f'{len(CASES) - bad}/{len(CASES)} passed')
    sys.exit(1 if bad else 0)
