#pragma once
// Things the app waits on, as a count per kind (2026-11-29, Joey: no timed waits): the host bumps a kind when it
// happens and the app blocks in wait() until the count reaches what it wants, instead of reading the state every
// 100-250 ms. NativeBridge.hostEvent / waitHostEvent.
#include <cstdint>

namespace HostEvents {
enum Kind : int {
    Slang = 0,      // a RetroArch preset's chain was made or failed (Libra status set)
    Upnp = 1,       // the router's answer for the room changed (Upnp::state)
    RoomServer = 2, // the game's room server opened or closed (NetplayServer::running)
    Frame = 3,      // one emulated frame ran (g_framesRun)
    Count
};
void bump(Kind k);
uint64_t seq(Kind k);
// Blocks until seq(k) >= until or timeoutMs passes; returns seq(k).
uint64_t wait(Kind k, uint64_t until, int timeoutMs);
}
