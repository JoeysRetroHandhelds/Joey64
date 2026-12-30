"""Run the ARM64 hang logger against inaccessible sample addresses on a host with g++."""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

source = (Path(__file__).resolve().parents[1] / 'app/src/main/cpp/hitch_monitor.cpp').read_text()
start = source.index('static void logJitCode(uint64_t id) {')
logger = source[start:source.index('\n}', start) + 2]
test = r"""
#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <mutex>
#include <string>
#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#else
#include <sys/mman.h>
#include <unistd.h>
#endif
#ifndef __aarch64__
#define __aarch64__ 1
#endif

std::mutex g_sm;
uint64_t g_smpId = 42, g_jitLo, g_jitHi, g_jitRegs[31];
std::string output;
template<class... Args> void LOGI(const char* fmt, Args... args) {
    char line[1024];
    snprintf(line, sizeof line, fmt, args...);
    output += line;
    output += '\n';
}
""" + logger + r"""
int main() {
#ifdef _WIN32
    SYSTEM_INFO info;
    GetSystemInfo(&info);
    const size_t page = info.dwPageSize;
    void* p = VirtualAlloc(nullptr, page, MEM_COMMIT | MEM_RESERVE, PAGE_NOACCESS);
    if (!p) return 1;
#else
    const size_t page = sysconf(_SC_PAGESIZE);
    void* p = mmap(nullptr, page, PROT_NONE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (p == MAP_FAILED) return 1;
#endif
    logJitCode(42);
    g_jitLo = reinterpret_cast<uintptr_t>(p);
    g_jitHi = g_jitLo + page - 4;
    std::fill_n(g_jitRegs, 31, UINT64_MAX);
    logJitCode(41);
    if (!output.empty()) return 2;
    logJitCode(42);
    if (output.find("HANG code: samples between ") != 0 ||
        output.find("HANG registers: x0=ffffffffffffffff") == std::string::npos ||
        output.find(" x30=ffffffffffffffff") == std::string::npos ||
        std::count(output.begin(), output.end(), '\n') != 2) return 3;
#ifdef _WIN32
    if (!VirtualFree(p, 0, MEM_RELEASE)) return 4;
#else
    if (munmap(p, page)) return 4;
#endif
    const auto first = output;
    output.clear();
    logJitCode(42);
    return output == first ? 0 : 5;
}
"""
with TemporaryDirectory() as tmp:
    exe = Path(tmp) / 'hitch_jit.exe'
    run(['g++', '-std=c++17', '-x', 'c++', '-', '-o', exe], input=test.encode(), check=True)
    run([exe], check=True, cwd=tmp)
