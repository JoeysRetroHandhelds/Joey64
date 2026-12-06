#include "joeylog.h"
#include "perf_hint.h"
#include <android/log.h>
#include <cstdlib>
#include <dlfcn.h>
#include <time.h>
#include <unistd.h>

#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64host", __VA_ARGS__)

struct APerformanceHintManager;
struct AWorkDuration;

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
    // API 35: a frame's split into CPU and GPU time.
    AWorkDuration* (*wdCreate)();
    void (*wdRelease)(AWorkDuration*);
    void (*wdStart)(AWorkDuration*, int64_t);
    void (*wdTotal)(AWorkDuration*, int64_t);
    void (*wdCpu)(AWorkDuration*, int64_t);
    void (*wdGpu)(AWorkDuration*, int64_t);
    int (*reportActual2)(APerformanceHintSession*, AWorkDuration*);

    bool load() {
        void* lib = dlopen("libandroid.so", RTLD_NOW);
        if (!lib) return false;
        getManager = (decltype(getManager))dlsym(lib, "APerformanceHint_getManager");
        createSession = (decltype(createSession))dlsym(lib, "APerformanceHint_createSession");
        reportActual = (decltype(reportActual))dlsym(lib, "APerformanceHint_reportActualWorkDuration");
        closeSession = (decltype(closeSession))dlsym(lib, "APerformanceHint_closeSession");
        updateTarget = (decltype(updateTarget))dlsym(lib, "APerformanceHint_updateTargetWorkDuration");
        setPreferPowerEfficiency = (decltype(setPreferPowerEfficiency))dlsym(lib, "APerformanceHint_setPreferPowerEfficiency");
        wdCreate = (decltype(wdCreate))dlsym(lib, "AWorkDuration_create");
        wdRelease = (decltype(wdRelease))dlsym(lib, "AWorkDuration_release");
        wdStart = (decltype(wdStart))dlsym(lib, "AWorkDuration_setWorkPeriodStartTimestampNanos");
        wdTotal = (decltype(wdTotal))dlsym(lib, "AWorkDuration_setActualTotalDurationNanos");
        wdCpu = (decltype(wdCpu))dlsym(lib, "AWorkDuration_setActualCpuDurationNanos");
        wdGpu = (decltype(wdGpu))dlsym(lib, "AWorkDuration_setActualGpuDurationNanos");
        reportActual2 = (decltype(reportActual2))dlsym(lib, "APerformanceHint_reportActualWorkDuration2");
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
    powerPref_ = true;
    const int r = a->setPreferPowerEfficiency(session_, true);
    LOGI("performance hint: prefer power efficiency %s (%d)", r == 0 ? "on" : "refused", r);
}

void PerfHint::reportFrameWithGpu(int64_t totalNs, int64_t gpuNs) {
    if (!ensureSession()) return;
    const Api* a = api();
    const int64_t cpuNow = threadCpuNs();
    const int64_t cpuNs = lastCpuNs_ >= 0 && cpuNow > lastCpuNs_ ? cpuNow - lastCpuNs_ : 0;
    lastCpuNs_ = cpuNow;
    if (totalNs <= 0) return;
    static bool said = false;
    const bool split = a->wdCreate && a->wdRelease && a->wdStart && a->wdTotal && a->wdCpu && a->wdGpu && a->reportActual2;
    if (!said) {
        said = true;
        LOGI("performance hint: %s", split ? "reporting CPU and GPU time each frame" : "no CPU/GPU split before Android 15: wall time only");
    }
    if (!split) { a->reportActual(session_, totalNs); return; }
    AWorkDuration* w = a->wdCreate();
    if (!w) { a->reportActual(session_, totalNs); return; }
    timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    const int64_t now = ts.tv_sec * 1000000000LL + ts.tv_nsec;
    // ADPF wants a CPU time of at least 1 ns, and every value positive.
    a->wdStart(w, now - totalNs > 0 ? now - totalNs : 1);
    a->wdTotal(w, totalNs);
    a->wdCpu(w, cpuNs > 0 ? cpuNs : 1);
    a->wdGpu(w, gpuNs > 0 ? gpuNs : 0);
    a->reportActual2(session_, w);
    a->wdRelease(w);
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
    // The new session starts without the old one's power preference (review 2026-12-05).
    if (powerPref_ && a->setPreferPowerEfficiency) a->setPreferPowerEfficiency(session_, true);
    LOGI("performance hint: session now covers %zu threads", tids.size());
}

void PerfHint::setTargetNs(int64_t ns) {
    if (ns <= 0 || ns == targetNs_) return;
    targetNs_ = ns;
    const Api* a = api();
    if (session_ && a && a->updateTarget) a->updateTarget(session_, ns);
    LOGI("performance hint: target %lld us", (long long)(ns / 1000));
}
