#include "joeylog.h"
#include "thermal.h"
#include "thermal_rule.h"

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
    if (!s.governor) return;
    const int cur = s.speed.load();
    const int64_t ms = std::chrono::duration_cast<std::chrono::milliseconds>(now.time_since_epoch()).count();
    const int next = s.rule.read(ms, s.lastStatus, s.lastHeadroom);
    if (next != cur) {
        s.speed = next;
        if (next < cur) ++s.drops;
        LOGI("thermal governor: fast-forward %dx -> %dx (status %d, headroom %.2f)", cur, next, s.lastStatus,
             s.lastHeadroom);
    }
}

std::string text() {
    if (!s.status) return "";
    char buf[80];
    int n = snprintf(buf, sizeof buf, ", thermal %d", s.lastStatus);
    if (s.headroom) n += snprintf(buf + n, sizeof buf - n, ", headroom %.2f", s.lastHeadroom);
    if (s.governor) snprintf(buf + n, sizeof buf - n, ", ff %dx", s.speed.load());
    return buf;
}

int fastForwardSpeed() { return s.speed.load(); }
int status() { return s.status ? s.lastStatus : -1; }
float headroom() { return s.headroom ? s.lastHeadroom : NAN; }
int governorDrops() { return s.drops; }
} // namespace Thermal
