#pragma once
// How far the kernel itself has throttled the CPU and GPU, from /sys/class/thermal/cooling_device*: for devices whose
// Android heat reading says nothing (AYN Thor, Retroid Pocket 6: status 0 and headroom NaN whatever the heat). Which
// cooling devices count and the shares that make moderate and severe follow GameNative's KernelThermal.kt (GPL-3.0,
// github.com/utkarshdalal/GameNative, 55debbb8). No Android in it: devtools/kernel_thermal_test.cpp checks it on a PC.
#include <algorithm>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dirent.h>
#include <string>
#include <vector>

namespace kernelthermal {

enum class Kind { None, Clock, CoresOff };

struct Device {
    std::string type, state; // state: the path of its cur_state
    Kind kind = Kind::None;
    int max = 0, cur = 0;
};

inline Kind kindOf(std::string t) {
    for (char& c : t) c = (char)tolower((unsigned char)c);
    auto starts = [&](const char* p) { return t.compare(0, strlen(p), p) == 0; };
    auto has = [&](const char* p) { return t.find(p) != std::string::npos; };
    if (starts("thermal-pause") || starts("pause-cpu") || starts("cpu-hotplug") || starts("cpu-isolate")) return Kind::CoresOff;
    if (starts("cpufreq") || starts("thermal-cpufreq") || starts("cpu-cluster") || starts("thermal-cluster") || t == "gpu" ||
        has("kgsl") || (has("devfreq") && has("gpu"))) return Kind::Clock;
    return Kind::None; // the screen's light, the battery, storage, memory: none of them limits the game's clocks
}

/** Android's status for these: 0 none, 1 light, 2 moderate, 3 severe; -1 when none of them says anything. */
inline int statusOf(const std::vector<Device>& devices) {
    int status = -1;
    for (const Device& d : devices) {
        if (d.kind == Kind::None || d.max <= 0) continue;
        const int cur = std::max(0, std::min(d.cur, d.max));
        int s = 0;
        if (d.kind == Kind::CoresOff) s = cur > 0 ? 3 : 0;
        else s = cur * 2 >= d.max ? 3 : cur * 5 >= d.max ? 2 : cur > 0 ? 1 : 0;
        status = std::max(status, s);
    }
    return status;
}

inline bool readLine(const std::string& path, char* buf, int size) {
    FILE* f = fopen(path.c_str(), "re");
    if (!f) f = fopen(path.c_str(), "r");
    if (!f) return false;
    const bool ok = fgets(buf, size, f) != nullptr;
    fclose(f);
    if (ok) buf[strcspn(buf, "\r\n")] = 0;
    return ok;
}
inline bool readInt(const std::string& path, int& out) {
    char buf[32], *end = nullptr;
    if (!readLine(path, buf, sizeof buf)) return false;
    const long v = strtol(buf, &end, 10);
    if (end == buf) return false;
    out = (int)v;
    return true;
}

/** The CPU's and GPU's cooling devices under [root] this process may read. */
inline std::vector<Device> find(const std::string& root = "/sys/class/thermal") {
    std::vector<Device> out;
    DIR* dir = opendir(root.c_str());
    if (!dir) return out;
    while (dirent* e = readdir(dir)) {
        if (strncmp(e->d_name, "cooling_device", 14) != 0) continue;
        const std::string at = root + "/" + e->d_name;
        char type[96];
        Device d;
        if (!readLine(at + "/type", type, sizeof type)) continue;
        d.type = type;
        d.kind = kindOf(d.type);
        d.state = at + "/cur_state";
        if (d.kind != Kind::None && readInt(at + "/max_state", d.max) && readInt(d.state, d.cur)) out.push_back(d);
    }
    closedir(dir);
    return out;
}

/** Their states now; one that can't be read says nothing this time. */
inline int read(std::vector<Device>& devices) {
    std::vector<Device> now;
    for (Device& d : devices) if (readInt(d.state, d.cur)) now.push_back(d);
    return statusOf(now);
}

} // namespace kernelthermal
