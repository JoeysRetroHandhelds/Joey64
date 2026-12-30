"""Exercise actual present records, cadence and displayed-gap decisions. Run on a host with g++."""
from pathlib import Path
from tempfile import TemporaryDirectory
from subprocess import run
cpp = Path(__file__).resolve().parents[1] / 'app/src/main/cpp'
src = (cpp / 'hitch_monitor.cpp').read_text()
def section(start, stop):
    i = src.index(start)
    return src[i:src.index(stop, i)]


test = r"""
#include <algorithm>
#include <atomic>
#include <cassert>
#include <cmath>
#include <cstdio>
#include <cstdint>
#include <string>
#include "frame_starts.h"
FrameStarts g_starts;
#define LOGI(...) ((void)0)
constexpr bool t_emu = true;
constexpr int PACE = 0, RUN = 1;
std::atomic<bool> g_on{true}, g_winSkip{false};
std::atomic<double> g_frameMs{0}, g_refreshMs{0};
std::atomic<uint64_t> g_winId{0};
std::atomic<unsigned> g_stutters{0}, g_readyLate{0};
unsigned g_slips, g_gameRate, g_dropped;
struct Win { uint64_t id = ~0ull; double ms = 0, act[2] = {}; };
Win g_wins[256];
int64_t monoNs() { return 1; }
bool allowLine() { return false; }
std::string explain(const Win&) { return "slow"; }
std::string details(const Win&) { return ""; }
double recorded;
std::string reason;
void noteStutter(double ms, const std::string& why) {
    ++g_stutters;
    recorded = ms;
    reason = why;
}
""" + section('struct Rec {', '// The watchdog:') + section('void presented(', 'GpuFrames gpuFrames(') + r"""
int main() {
    for (int ratio : {1, 2}) {
        const int64_t refresh = ratio == 1 ? 16666667 : 8300000;
        g_frameMs = ratio * refresh / 1e6;
        for (int mode = 0; mode < 6; ++mode) {
            g_haveLastNew = false;
            g_nCad = g_lastCadence = g_cadAt = g_lastShownId = 0;
            g_gameRate = g_slips = g_stutters = g_dropped = g_readyLate = 0;
            unsigned id = 0;
            int64_t now = 0;
            auto emit = [&](bool fresh, int extra, int early) {
                g_winId = ++id;
                now += (ratio + extra) * refresh;
                presented(id, fresh, now, now);
                shown(id, now, now - early * refresh, refresh);
            };
            for (int i = 0; i < 22; ++i) emit(i % 2 == 1, 0, 0);
            const int hold = mode == 4 ? 2 : 93;
            for (int i = 1; i < hold; ++i) emit(false, 0, 0);
            int late = mode == 0 ? 0 : mode == 1 ? 1 : ratio;
            bool compositor = mode == 2;
            g_winSkip = mode == 5;
            emit(true, late, compositor ? late : 0);
            g_winSkip = false;
            assert(g_dropped == 0);
            if (mode == 0) { assert(g_gameRate == 1 && !g_stutters); continue; }
            if (mode == 5) { assert(!g_stutters); continue; }
            if (late < ratio) { assert(g_slips == 1 && !g_stutters); continue; }
            assert(g_stutters == 1);
            double expected = (2 * ratio + late) * refresh / 1e6;
            printf("ratio=%d mode=%d reported=%.2f expected=%.2f %s\n", ratio, mode, recorded, expected, reason.c_str());
            fflush(stdout);
            assert(std::abs(recorded - expected) < .001);
            assert((reason.find("compositor") != std::string::npos) == compositor);
            assert(readyLate() == (compositor ? 0u : 1u));
        }
    }
    puts("12 cases passed");
}
"""
with TemporaryDirectory() as tmp:
    exe = Path(tmp) / 'monitor'
    run(['g++', '-std=c++17', '-I', cpp, '-x', 'c++', '-', '-o', exe], input=test.encode(), check=True)
    run([exe], check=True, cwd=tmp)
