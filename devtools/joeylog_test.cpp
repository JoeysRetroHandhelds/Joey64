// The session log's writer thread (app/src/main/cpp/joeylog.cpp) on a PC:
//   g++ -std=c++17 -O1 -g -fsanitize=thread -Idevtools/audio_stub -Iapp/src/main/cpp devtools/joeylog_test.cpp \
//       app/src/main/cpp/joeylog.cpp -pthread -o /tmp/joeylog_test && /tmp/joeylog_test /tmp
#include "joeylog.h"
#include <csignal>
#include <fcntl.h>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <map>
#include <string>
#include <sys/wait.h>
#include <thread>
#include <unistd.h>
#include <vector>

static int fails;
static void check(bool ok, const char* what) { printf("%s %s\n", ok ? "ok  " : "FAIL", what); fails += !ok; }
static std::vector<std::string> lines(const std::string& p) {
    std::ifstream f(p); std::vector<std::string> v; std::string l; while (std::getline(f, l)) v.push_back(l); return v;
}
static void onCrash(int) { joeyLogFlush(500); joeyLogRaw("crash line\n"); _exit(9); }

// Four threads log [each] lines as fast as they can: every line there once, whole, each thread's own in order.
static void many(const std::string& p, int each, const char* what) {
    unlink(p.c_str()); joeyLogOpen(p.c_str());
    std::vector<std::thread> t;
    for (int k = 0; k < 4; ++k) t.emplace_back([=] { for (int i = 0; i < each; ++i) joeyLog(4, "t", "w%d n%d %0*d", k, i, i % 900 + 1, 7); });
    for (auto& x : t) x.join();
    joeyLogOpen(nullptr);
    std::map<int, int> next; bool ok = true; auto v = lines(p);
    for (auto& l : v) { int k, n; auto at = l.find("t: w"); if (at == l.npos || sscanf(l.c_str() + at, "t: w%d n%d", &k, &n) != 2 || next[k]++ != n || l.back() != '7') { ok = false; break; } }
    check(ok && v.size() == size_t(4 * each), what);
}

int main(int argc, char** argv) {
    const std::string d = argc > 1 ? argv[1] : "/tmp", a = d + "/jl-a.log", b = d + "/jl-b.log";
    many(a, 20000, "80000 lines from four threads, many times the queue");
    setenv("N64_LOG_DIRECT", "1", 1); many(a, 2000, "the same, written by the caller"); unsetenv("N64_LOG_DIRECT");
    unlink(a.c_str()); unlink(b.c_str());
    joeyLogOpen(a.c_str()); for (int i = 0; i < 500; ++i) joeyLog(4, "t", "first %d", i);
    joeyLogOpen(b.c_str()); joeyLog(4, "t", "second\n"); joeyLogFlush(1000);
    check(lines(a).size() == 500 && lines(b).size() == 1, "a new file: the lines before it are in the old one");
    joeyLogOpen(nullptr);
    int lost = 0, last = 0;
#if defined(__SANITIZE_THREAD__) // it lets no thread start after a fork
    const int rounds = 0;
#else
    const int rounds = 200;
#endif
    for (int r = 0; r < rounds; ++r) { // the queue is emptied by the handler, then its own line
        unlink(a.c_str());
        if (fork() == 0) {
            signal(SIGSEGV, onCrash); joeyLogOpen(a.c_str());
            std::thread([] { for (;;) joeyLog(4, "t", "other"); }).detach();
            for (int i = 0; i < 300; ++i) joeyLog(4, "t", "mine %d", i);
            raise(SIGSEGV);
        }
        int st; wait(&st); int n = 0; bool c = false;
        for (auto& l : lines(a)) { if (l.find("mine") != l.npos) { ++n; if (c) ++last; } c |= l.find("crash line") != l.npos; }
        lost += n != 300 || !c;
    }
    if (rounds) check(!lost && !last, "200 crashes: every line before the crash is there, ahead of the crash's own");
    const int full = open("/dev/full", 1); if (full >= 0) { close(full); joeyLogOpen("/dev/full"); for (int i = 0; i < 9000; ++i) joeyLog(4, "t", "%0500d", i); check(joeyLogFlush(1000), "a full storage: nobody waits"); joeyLogOpen(nullptr); }
    unlink(a.c_str()); unlink(b.c_str());
    printf("%d failed\n", fails); return fails != 0;
}
