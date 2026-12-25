// kernel_thermal.h and the fallback's rule on a PC: clang++ -std=c++17 devtools/kernel_thermal_test.cpp -o t && ./t <empty folder>
#include "../app/src/main/cpp/kernel_thermal.h"
#include "../app/src/main/cpp/thermal_rule.h"
#include <filesystem>
#include <fstream>
using namespace kernelthermal;
static int bad = 0, ok = 0;
#define CK(e) do { if (e) ok++; else { bad++; printf("FAIL line %d: %s\n", __LINE__, #e); } } while (0)
static Device dev(const char* t, int cur, int max) { Device d; d.type = t; d.kind = kindOf(t); d.cur = cur; d.max = max; return d; }
static int one(const char* t, int cur, int max) { return statusOf({dev(t, cur, max)}); }
static void put(const std::string& at, const std::string& s) { std::filesystem::create_directories(std::filesystem::path(at).parent_path()); std::ofstream(at) << s << "\n"; }
int main(int argc, char** argv) {
    for (const char* t : {"cpufreq-cpu0", "thermal-cpufreq-1", "cpu-cluster0", "thermal-cluster-1-2", "gpu", "GPU", "devfreq-3d00000.qcom,kgsl-3d0", "thermal-devfreq-gpu"}) CK(kindOf(t) == Kind::Clock);
    for (const char* t : {"thermal-pause-F8", "pause-cpu4", "cpu-hotplug1", "cpu-isolate0"}) CK(kindOf(t) == Kind::CoresOff);
    for (const char* t : {"panel0-backlight", "battery", "display-fps", "ufs", "ddr-cdev", "modem_lte_dsc", "thermal-devfreq-0", ""}) CK(kindOf(t) == Kind::None);
    CK(one("cpufreq-cpu7", 0, 20) == 0); CK(one("cpufreq-cpu7", 1, 20) == 1); CK(one("cpufreq-cpu7", 3, 20) == 1); CK(one("cpufreq-cpu7", 4, 20) == 2);
    CK(one("cpufreq-cpu7", 9, 20) == 2); CK(one("cpufreq-cpu7", 10, 20) == 3); CK(one("gpu", 12, 8) == 3); CK(one("gpu", -1, 8) == 0);
    CK(one("pause-cpu4", 1, 1) == 3); CK(one("pause-cpu4", 0, 1) == 0);
    CK(statusOf({}) == -1); CK(one("panel0-backlight", 255, 255) == -1); CK(one("cpufreq-cpu0", 0, 0) == -1);
    CK(statusOf({dev("cpufreq-cpu0", 0, 20), dev("gpu", 5, 8), dev("battery", 9, 9)}) == 3);
    if (argc > 1) {
        const std::string r = argv[1];
        put(r + "/cooling_device0/type", "cpufreq-cpu0"); put(r + "/cooling_device0/max_state", "20"); put(r + "/cooling_device0/cur_state", "5");
        put(r + "/cooling_device1/type", "panel0-backlight"); put(r + "/cooling_device1/max_state", "255"); put(r + "/cooling_device1/cur_state", "255");
        put(r + "/cooling_device2/type", "gpu"); put(r + "/cooling_device2/max_state", "8"); // no state to read
        put(r + "/thermal_zone0/type", "cpu"); put(r + "/cooling_device3/type", "cpufreq-cpu4"); put(r + "/cooling_device3/max_state", "x"); put(r + "/cooling_device3/cur_state", "3");
        auto d = find(r); CK(d.size() == 1); CK(read(d) == 2);
        put(r + "/cooling_device0/cur_state", "0"); CK(read(d) == 0);
        std::filesystem::remove(r + "/cooling_device0/cur_state"); CK(read(d) == -1);
        CK(find(r + "/none").empty());
    }
    // The rule on a kernel status: down at once at moderate, up a step after each calm minute
    thermalrule::Rule rule; int64_t t = 0; CK(rule.read(t, 1, NAN) == 4); CK(rule.read(t += 5000, 2, NAN) == 2);
    for (int i = 0; i < 12; i++) rule.read(t += 5000, 0, NAN); CK(rule.speed() == 2); CK(rule.read(t += 5000, 0, NAN) == 3);
    printf("%d right, %d wrong\n", ok, bad); return bad != 0;
}
