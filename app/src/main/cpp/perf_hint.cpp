#include "joeylog.h"
#include "perf_hint.h"
#include <android/log.h>
#include <cstdlib>
#include <dlfcn.h>
#include <time.h>
#include <unistd.h>

#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64host", __VA_ARGS__)

struct APerformanceHintManager;

namespace {
// Half a 60 Hz frame: the work should finish well before the next vsync
constexpr int64_t kTargetNs = 1000000000LL / 60 / 2;

struct Api {
    APerformanceHintManager* (*getManager)();
    APerformanceHintSession* (*createSession)(APerformanceHintManager*, const int32_t*, size_t, int64_t);
    int (*reportActual)(APerformanceHintSession*, int64_t);
    void (*closeSession)(APerformanceHintSession*);
    int (*updateTarget)(APerformanceHintSession*, int64_t);
    int (*setPreferPowerEfficiency)(APerformanceHintSession*, bool); // API 35

    bool load() {
        void* lib = dlopen("libandroid.so", RTLD_NOW);
        if (!lib) return false;
        getManager = (decltype(getManager))dlsym(lib, "APerformanceHint_getManager");
        createSession = (decltype(createSession))dlsym(lib, "APerformanceHint_createSession");
        reportActual = (decltype(reportActual))dlsym(lib, "APerformanceHint_reportActualWorkDuration");
        closeSession = (decltype(closeSession))dlsym(lib, "APerformanceHint_closeSession");
        updateTarget = (decltype(updateTarget))dlsym(lib, "APerformanceHint_updateTargetWorkDuration");
        setPreferPowerEfficiency = (decltype(setPreferPowerEfficiency))dlsym(lib, "APerformanceHint_setPreferPowerEfficiency");
        return getManager && createSession && reportActual && closeSession;
    }
};

const Api* api() {
    static Api a{};
    static const bool ok = a.load();
    return ok ? &a : nullptr;
}

int64_t threadCpuNs() {
    timespec ts;
    if (clock_gettime(CLOCK_THREAD_CPUTIME_ID, &ts) != 0) return -1;
    return ts.tv_sec * 1000000000LL + ts.tv_nsec;
}
}

PerfHint::~PerfHint() {
    if (session_) api()->closeSession(session_);
}

bool PerfHint::ensureSession() {
    if (failed_) return false;
    if (!session_) {
        const Api* a = api();
        APerformanceHintManager* m = a ? a->getManager() : nullptr;
        const int32_t tid = gettid();
        if (!targetNs_) targetNs_ = kTargetNs;
        session_ = m ? a->createSession(m, &tid, 1, targetNs_) : nullptr;
        if (!session_) { LOGI("performance hint: not available"); failed_ = true; return false; }
        LOGI("performance hint: session for thread %d, target %lld us", tid, (long long)(targetNs_ / 1000));
    }
    return true;
}

void PerfHint::reportWorkNs(int64_t ns) {
    if (!ensureSession() || ns <= 0) return;
    api()->reportActual(session_, ns);
}

void PerfHint::preferPowerEfficiency() {
    if (!ensureSession()) return;
    const Api* a = api();
    if (!a->setPreferPowerEfficiency) { LOGI("performance hint: no power-efficiency preference before Android 15"); return; }
    const int r = a->setPreferPowerEfficiency(session_, true);
    LOGI("performance hint: prefer power efficiency %s (%d)", r == 0 ? "on" : "refused", r);
}

void PerfHint::reportFrame() {
    if (!ensureSession()) return;
    const int64_t now = threadCpuNs();
    if (lastCpuNs_ >= 0 && now > lastCpuNs_) api()->reportActual(session_, now - lastCpuNs_);
    lastCpuNs_ = now;
}

void PerfHint::addThreads(const std::vector<int32_t>& others) {
    if (failed_ || !session_ || others.empty()) return;
    const Api* a = api();
    std::vector<int32_t> tids{(int32_t)gettid()};
    tids.insert(tids.end(), others.begin(), others.end());
    APerformanceHintSession* s = a->createSession(a->getManager(), tids.data(), tids.size(), targetNs_);
    if (!s) { LOGI("performance hint: session with %zu threads refused, keeping the emu thread only", tids.size()); return; }
    a->closeSession(session_);
    session_ = s;
    LOGI("performance hint: session now covers %zu threads", tids.size());
}

void PerfHint::setTargetNs(int64_t ns) {
    if (ns <= 0 || ns == targetNs_) return;
    targetNs_ = ns;
    const Api* a = api();
    if (session_ && a && a->updateTarget) a->updateTarget(session_, ns);
    LOGI("performance hint: target %lld us", (long long)(ns / 1000));
}
