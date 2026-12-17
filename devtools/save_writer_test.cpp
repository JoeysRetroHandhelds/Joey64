// Checks app/src/main/cpp/save_writer.h: order, newest copy wins, exit flush, failure, whole files, crash gate, publish
// window. The host's decisions around it (flushSave, the crash flush) are devtools/save_host_test.py's.
// Build for arm64 and run on a device:
//   <ndk>/toolchains/llvm/prebuilt/windows-x86_64/bin/aarch64-linux-android29-clang++ -std=c++17 -static-libstdc++ -O1
//     -I app/src/main/cpp devtools/save_writer_test.cpp -o save_writer_test
//   adb push save_writer_test /data/local/tmp/ && adb shell /data/local/tmp/save_writer_test /data/local/tmp
// or on Linux: g++ -std=c++17 -O1 -pthread -I app/src/main/cpp devtools/save_writer_test.cpp -o swt && ./swt /tmp
#include "save_writer.h"
#include <chrono>
#include <cstdio>
#include <cstring>
#include <random>

using namespace savewriter;
static int fails = 0;
static void check(bool ok, const char* name) {
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", name);
    if (!ok) ++fails;
}
static void sleepMs(int ms) { std::this_thread::sleep_for(std::chrono::milliseconds(ms)); }

// A write that records the copy's sequence number (its first 4 bytes) and takes ms.
struct Log {
    std::mutex m;
    std::vector<uint32_t> seq;
    int ms = 0;
    Writer::WriteFn fn() {
        return [this](const std::string&, const uint8_t* d, size_t n) {
            sleepMs(ms);
            uint32_t s = 0; std::memcpy(&s, d, n < 4 ? n : 4);
            std::lock_guard<std::mutex> lk(m); seq.push_back(s); return true;
        };
    }
};
static std::vector<uint8_t> copyOf(uint32_t s, size_t n = 296960) {
    std::vector<uint8_t> v(n, uint8_t(s * 37)); std::memcpy(v.data(), &s, 4); return v;
}
static bool increasing(const std::vector<uint32_t>& v) {
    for (size_t i = 1; i < v.size(); ++i) if (v[i] <= v[i - 1]) return false;
    return true;
}
static std::vector<uint8_t> readFile(const std::string& p) {
    std::vector<uint8_t> v; FILE* f = fopen(p.c_str(), "rb"); if (!f) return v;
    uint8_t b[65536]; size_t n; while ((n = fread(b, 1, sizeof b, f)) > 0) v.insert(v.end(), b, b + n);
    fclose(f); return v;
}

int main(int argc, char** argv) {
    const std::string dir = argc > 1 ? argv[1] : "/tmp";

    { // copies handed over while one is written: the newest replaces the waiting one, order kept, the last one lands
        Log log; log.ms = 20;
        { Writer w(log.fn());
          for (uint32_t s = 1; s <= 10; ++s) { auto c = copyOf(s); w.submit("x", c.data(), c.size()); sleepMs(3); }
          w.drain();
          check(!log.seq.empty() && log.seq.back() == 10, "the newest copy is the last written");
          check(increasing(log.seq), "copies are written in the order given, none twice");
          check(log.seq.size() < 10, "waiting copies are replaced, not queued"); }
    }
    { // drain waits for the copy in progress
        Log log; log.ms = 50;
        Writer w(log.fn()); auto c = copyOf(1); w.submit("x", c.data(), c.size());
        sleepMs(5); w.drain();
        check(log.seq.size() == 1, "drain returns after the write in progress");
    }
    { // pause/exit: writeNow after a submit lands last
        Log log; log.ms = 30;
        Writer w(log.fn());
        auto a = copyOf(1), b = copyOf(2), c = copyOf(3);
        w.submit("x", a.data(), a.size()); sleepMs(5); w.submit("x", b.data(), b.size());
        w.writeNow("x", c.data(), c.size());
        sleepMs(80);
        check(!log.seq.empty() && log.seq.back() == 3, "writeNow (pause/exit) is the last write");
        check(increasing(log.seq), "nothing older lands after writeNow");
    }
    { // exit without a pause: the destructor writes the waiting copy
        Log log; log.ms = 30;
        { Writer w(log.fn()); auto a = copyOf(1), b = copyOf(2);
          w.submit("x", a.data(), a.size()); sleepMs(5); w.submit("x", b.data(), b.size()); }
        check(!log.seq.empty() && log.seq.back() == 2, "the destructor writes a waiting copy before the thread ends");
    }
    { // a failed write is reported once
        int calls = 0;
        Writer w([&](const std::string&, const uint8_t*, size_t) { return ++calls > 1; });
        auto a = copyOf(1); w.submit("x", a.data(), a.size()); w.drain();
        check(w.takeFailed(), "a failed write is reported");
        check(!w.takeFailed(), "and only once");
        w.submit("x", a.data(), a.size()); w.drain();
        check(!w.takeFailed() && calls == 2, "the copy handed over again is written");
    }
    { // random submits from one thread: the order holds
        Log log; log.ms = 0;
        std::mt19937 rng(7);
        { Writer w(log.fn());
          for (uint32_t s = 1; s <= 2000; ++s) { auto c = copyOf(s, 64); w.submit("x", c.data(), c.size());
                                                 if (rng() % 8 == 0) std::this_thread::sleep_for(std::chrono::microseconds(rng() % 300)); }
          w.drain(); }
        check(!log.seq.empty() && log.seq.back() == 2000 && increasing(log.seq), "2000 copies: increasing, the last one lands");
    }
    const std::string path = dir + "/save_writer_test.srm", tmp = path + ".tmp";
    { // whole files through the real write
        unlink(path.c_str());
        auto a = copyOf(11), b = copyOf(12);
        Writer w([&](const std::string& p, const uint8_t* d, size_t n) { return writeDurable(p, tmp, d, n); });
        w.submit(path, a.data(), a.size()); w.drain();
        check(readFile(path) == a, "writeDurable: the file holds the copy");
        w.writeNow(path, b.data(), b.size());
        check(readFile(path) == b, "writeDurable: a second copy replaces it whole");
        check(access(tmp.c_str(), F_OK) != 0, "no temp file left");
    }
    { // a reader never sees part of a copy while copies are written
        auto a = copyOf(21), b = copyOf(22);
        writeDurable(path, tmp, a.data(), a.size());
        std::atomic<bool> done{false}; int torn = 0, reads = 0;
        std::thread rd([&] { while (!done) { auto v = readFile(path); ++reads; if (v != a && v != b) ++torn; } });
        { Writer w([&](const std::string& p, const uint8_t* d, size_t n) { return writeDurable(p, tmp, d, n); });
          for (int i = 0; i < 40; ++i) { auto& c = (i & 1) ? a : b; w.submit(path, c.data(), c.size()); sleepMs(2); }
          w.drain(); }
        done = true; rd.join();
        std::printf("     (%d reads)\n", reads);
        check(torn == 0, "every read is a whole copy");
    }
    { // crash gate: after crashEnter the writer renames nothing, so the crash's copy stays
        auto older = copyOf(31), crash = copyOf(32);
        Writer w([&](const std::string& p, const uint8_t* d, size_t n) { return writeDurable(p, tmp, d, n); });
        crashEnter();
        { FILE* f = fopen((path + ".crash").c_str(), "wb"); fwrite(crash.data(), 1, crash.size(), f); fclose(f);
          rename((path + ".crash").c_str(), path.c_str()); } // as the crash flush does (its own temp file, plain rename)
        w.submit(path, older.data(), older.size()); w.drain();
        check(w.takeFailed(), "a writer rename after crashEnter is refused");
        check(readFile(path) == crash, "the crash flush's copy is the file");
        g_crashing = false;
    }
    { // publish window: crashEnter says whether a rename + publish is under way
        check(crashEnter(), "crashEnter with no window open: settled");
        g_crashing = false;
        check(publishBegin(), "a window opens before a crash");
        auto t0 = std::chrono::steady_clock::now();
        check(!crashEnter(), "a crash inside its own thread's window: not settled");
        check(std::chrono::steady_clock::now() - t0 < std::chrono::milliseconds(100), "and it doesn't wait for itself");
        publishEnd();
        check(!publishBegin(), "no window opens after a crash");
        g_crashing = false;
        std::atomic<bool> in{false}, out{false};
        std::thread wr([&] { publishBegin(); in = true; sleepMs(50); publishEnd(); out = true; });
        while (!in) sleepMs(1);
        check(crashEnter() && out, "a crash waits for another thread's window to close");
        wr.join();
        g_crashing = false;
    }
    unlink(path.c_str());
    std::printf(fails ? "%d FAILED\n" : "all passed\n", fails);
    return fails ? 1 : 0;
}
