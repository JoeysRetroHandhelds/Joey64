"""PC regression. Run python devtools/no_first_frame_228.py with a C++17 compiler on PATH."""
import os
from pathlib import Path
import subprocess
import tempfile

host = (Path(__file__).resolve().parents[1] / "app/src/main/cpp/libretro_host.cpp").read_text(encoding="utf8")


def section(start, end):
    i = host.index(start)
    return host[i:host.index(end, i)]


# Use the host's decisions directly. Stub rendering, the clock and the core.
assert "g_coreRan = false;" in section("resetSessionStats();", "g_coreShutDown = false;")
assert "if (ms < 0) continue;" in section("} else if (!ahead) {", "noteFrameTime(ms);")
assert section("const bool ahead = runAhead", "if (!ahead && rb)").count("stateReady()") == 2
cpp = r"""
#include <atomic>
#include <initializer_list>
#include <cassert>
#include <cstdint>
#include <cstdlib>
bool g_coreRan, g_gpuLost, g_ddIplMissing, g_ddIplDev, g_netplayLost;
std::atomic<bool> g_coreShutDown;
std::atomic<int> g_netplayJoinFailed, g_netplayHostLeftMs;
int steadyMs() { return 1; }
int g_framesRun = 900, g_runSince, probes, ended, calls, why;
struct { void endFrame() { ++ended; } } g_vk;
struct { void run() { ++calls; g_coreShutDown = why != 0; } } core;
bool rg353p = false;
void rg353pLaunch(int) {}
struct { struct { bool empty() { return false; } } spans; } g_wideCamera;
""" + section("bool stateReady() {", "\n}") + """
}
int message() {
""" + section("    if (!g_coreShutDown) return 0;", "\n}") + """
}
bool probe() {
""" + section("    if (!g_coreRan ||", "    const uint32_t* ram = wideRam();") + """
    ++probes;
    return true;
}
bool runCoreFrame() {
    probe();
    g_runSince = 1;
""" + section("    core.run();", "    // Dev (2026-12-06") + """
    return true;
}
double runOne(bool vk) {
    if (vk) {
""" + section("                if (!runCoreFrame()) {", "                auto t3") + """
        return 1;
    }
""" + section("            if (!runCoreFrame()) return -1;", "            double ms =") + """
    return 1;
}
bool parked(bool shutRun) {
""" + section("        if (g_coreShutDown && (!g_coreRan", "            restClocks();") + """
        return true;
    }
    return false;
}
int main() {
    for (int vk=0; vk<2; ++vk) {
        for (int reason : {1,2,9,4,5,6,0}) {
            why = reason;
            g_coreRan = g_coreShutDown = false;
            probes = ended = calls = 0;
            g_ddIplMissing = why == 2 || why == 9;
            g_ddIplDev = why == 9;
            g_netplayJoinFailed = why >= 4 && why <= 6 ? why : 0;
            assert(!stateReady() && !probe());
            double ms = runOne(vk);
            assert(calls == 1 && !g_runSince && probes == 0 && message() == why);
            if (why) {
                assert(ms < 0 && !stateReady() && !probe() && ended == vk);
                assert(parked(false) && parked(true));
            } else {
                assert(ms > 0 && stateReady() && !parked(false));
                assert(runOne(vk) > 0 && probes == 1);
                g_coreShutDown = true;
                assert(parked(false) && !parked(true) && !probe());
            }
        }
    }
}
"""
with tempfile.TemporaryDirectory() as tmp:
    out = Path(tmp) / "check.exe"
    subprocess.run([os.getenv("CXX", "g++"), "-std=c++17", "-x", "c++", "-", "-o", out],
                   input=cpp, text=True, check=True)
    for setting in ("0", "1"):
        subprocess.run([out], env=dict(os.environ, N64_STATE_READY=setting), check=True)
print("Passed both render paths, stale counters, state thresholds 0/1, six failure reasons and normal play.")
