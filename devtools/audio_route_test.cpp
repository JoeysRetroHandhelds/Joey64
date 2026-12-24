// Checks app/src/main/cpp/audio_route.h (an output device that goes away while the game is paused). Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/audio_route_test.cpp -o audio_route_test && ./audio_route_test
// Exit code 0 when every check passes.
#include "audio_route.h"
#include <cstdio>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (!ok) ++fails;
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", name);
}

int main() {
    using namespace audioroute;
    constexpr int kPausing = 5, kPaused = 6, kStopped = 10, kInvalidState = -895, kGone = -899;
    check(!lostAtStart(kOk, kStarting), "a normal resume keeps the stream");
    check(!lostAtStart(kOk, kStarted), "a resume already playing keeps it");
    check(lostAtStart(kGone, kDisconnected), "a stream whose device went is lost");
    check(lostAtStart(kOk, kDisconnected), "also when the start itself said ok");
    check(lostAtStart(kInvalidState, kPaused), "a start refused while paused is lost");
    check(lostAtStart(kInvalidState, kStopped), "a start refused while stopped is lost");
    check(!lostAtStart(kInvalidState, kStarted), "a second resume of a playing stream keeps it");
    check(!lostAtStart(kInvalidState, kStarting), "a second resume of a starting stream keeps it");

    check(reopenWhilePaused(true, true, false, false, kDisconnected, 0), "paused, device gone: reopened");
    check(reopenWhilePaused(true, true, true, false, kPaused, 0), "paused, error callback came: reopened");
    check(!reopenWhilePaused(true, true, false, false, kPaused, 0), "paused, nothing changed: left alone");
    check(!reopenWhilePaused(true, true, false, false, kPausing, 0), "still pausing: left alone");
    check(!reopenWhilePaused(true, true, false, false, kOpen, 0), "already reopened, not started: left alone");
    check(reopenWhilePaused(true, true, false, true, kPaused, 0), "paused, a sound device came or went: reopened");
    check(!reopenWhilePaused(false, true, false, true, kStarted, 0), "the same while playing: left to the error callback");
    check(!reopenWhilePaused(false, true, true, false, kDisconnected, 0), "playing: the frame loop's job");
    check(!reopenWhilePaused(true, true, true, false, kDisconnected, 5), "opening failed before: waits for the resume");
    check(!reopenWhilePaused(true, false, true, false, kDisconnected, 0), "no stream: nothing to reopen");

    check(stopBeforeClose(false, kStarted), "a playing stream is stopped before closing");
    check(!stopBeforeClose(false, kOpen), "one never started isn't");
    check(!stopBeforeClose(true, kStarted), "a lost one isn't");
    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
