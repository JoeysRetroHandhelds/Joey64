#include "joeylog.h"
#include "thermal.h"
#include "thermal_rule.h"
#include "kernel_thermal.h"

#include <android/log.h>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <dlfcn.h>

#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64host", __VA_ARGS__)

namespace {
struct AThermalManager;
using AcquireFn = AThermalManager* (*)();
using StatusFn = int (*)(AThermalManager*);
using HeadroomFn = float (*)(AThermalManager*, int);

struct State {
    bool tried = false;
    AThermalManager* mgr = nullptr;
    StatusFn status = nullptr;
    HeadroomFn headroom = nullptr;
    int lastStatus = -1;
    float lastHeadroom = NAN;
    std::chrono::steady_clock::time_point lastRead{};
    bool governor = false;
    thermalrule::Rule rule;
    std::atomic<int> speed{thermalrule::kMaxSpeed};
    int drops = 0;
    // Android's reading said something this run (a headroom, or a status above 0): it is the one to go by.
    bool androidReports = false;
    bool kernelTried = false;
    std::vector<kernelthermal::Device> kernel;
    int kernelStatus = -1; // the kernel's own throttling, read only while Android's says nothing; -1 unknown
};
State s;

void init() {
    s.tried = true;
    s.governor = getenv("N64_THERMAL_GOV") && *getenv("N64_THERMAL_GOV") == '1';
    void* lib = dlopen("libandroid.so", RTLD_NOW | RTLD_LOCAL);
    if (!lib) return;
    auto acquire = reinterpret_cast<AcquireFn>(dlsym(lib, "AThermal_acquireManager"));
    s.status = reinterpret_cast<StatusFn>(dlsym(lib, "AThermal_getCurrentThermalStatus"));
    s.headroom = reinterpret_cast<HeadroomFn>(dlsym(lib, "AThermal_getThermalHeadroom"));
    if (acquire) s.mgr = acquire();
    if (!s.mgr) s.status = nullptr, s.headroom = nullptr;
    LOGI("thermal: status %s, headroom %s, governor %s", s.status ? "yes" : "no", s.headroom ? "yes" : "no",
         s.governor ? "on" : "off");
}

/** The kernel's throttling as a status, while Android's reading says nothing. */
void readKernel() {
    if (s.androidReports) { s.kernelStatus = -1; return; }
    if (!s.kernelTried) {
        s.kernelTried = true;
        // A test folder in place of the kernel's: cooling_device<n>/type, max_state, cur_state.
        const char* root = getenv("N64_THERMAL_ROOT");
        s.kernel = kernelthermal::find(root && *root ? root : "/sys/class/thermal");
        std::string list;
        for (const auto& d : s.kernel) list += (list.empty() ? "" : ", ") + d.type + " " + std::to_string(d.cur) + "/" + std::to_string(d.max);
        LOGI("thermal: Android's reading says nothing so far; the kernel's cooling devices: %s", list.empty() ? "none readable" : list.c_str());
    }
    const auto t0 = std::chrono::steady_clock::now();
    const int was = s.kernelStatus;
    s.kernelStatus = kernelthermal::read(s.kernel);
    if (s.kernelStatus != was) {
        std::string busy;
        for (const auto& d : s.kernel) if (d.cur > 0) busy += " " + d.type + " " + std::to_string(d.cur) + "/" + std::to_string(d.max);
        LOGI("thermal: the kernel's throttling %d -> %d%s (read in %.2f ms)", was, s.kernelStatus, busy.c_str(),
             std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count());
    }
}
} // namespace

namespace Thermal {
void update() {
    if (!s.tried) init();
    if (!s.status) return;
    auto now = std::chrono::steady_clock::now();
    if (now - s.lastRead < std::chrono::seconds(1)) return;
    s.lastRead = now;
    s.lastStatus = s.status(s.mgr);
    s.lastHeadroom = s.headroom ? s.headroom(s.mgr, 10) : NAN;
    if (s.lastStatus > 0 || !std::isnan(s.lastHeadroom)) s.androidReports = true;
    readKernel();
    if (!s.governor) return;
    const int cur = s.speed.load();
    const int64_t ms = std::chrono::duration_cast<std::chrono::milliseconds>(now.time_since_epoch()).count();
    const int next = s.rule.read(ms, status(), s.lastHeadroom);
    if (next != cur) {
        s.speed = next;
        if (next < cur) ++s.drops;
        LOGI("thermal governor: fast-forward %dx -> %dx (status %d%s, headroom %.2f)", cur, next, status(),
             s.kernelStatus >= 0 ? " from the kernel" : "", s.lastHeadroom);
    }
}

std::string text() {
    if (!s.status) return "";
    char buf[80];
    int n = snprintf(buf, sizeof buf, ", thermal %d%s", status(), s.kernelStatus >= 0 ? " (kernel)" : "");
    if (s.headroom) n += snprintf(buf + n, sizeof buf - n, ", headroom %.2f", s.lastHeadroom);
    if (s.governor) snprintf(buf + n, sizeof buf - n, ", ff %dx", s.speed.load());
    return buf;
}

int fastForwardSpeed() { return s.speed.load(); }
int status() { return !s.status ? -1 : s.kernelStatus >= 0 ? s.kernelStatus : s.lastStatus; }
float headroom() { return s.headroom ? s.lastHeadroom : NAN; }
int governorDrops() { return s.drops; }
} // namespace Thermal
