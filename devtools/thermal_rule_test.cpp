// Checks app/src/main/cpp/thermal_rule.h (Thermal fallback's fast-forward speed). Runs on a PC:
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/thermal_rule_test.cpp -o thermal_rule_test && ./thermal_rule_test
// Exit code 0 when every check passes.
#include "thermal_rule.h"
#include <cstdio>
#include <random>

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (!ok) ++fails;
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", name);
}

static const float kNone = NAN;

struct Device {
    thermalrule::Rule r;
    int64_t ms = 1000000;
    int changes = 0;
    int speed() const { return r.speed(); }
    void one(int status, float headroom, int64_t step = 5000) {
        ms += step;
        const int before = r.speed();
        if (r.read(ms, status, headroom) != before) ++changes;
    }
    void run(int seconds, int status, float headroom) { for (int t = 0; t < seconds; t += 5) one(status, headroom); }
    // Seconds of this state until the speed is n, at most limit; -1 when it never is.
    int until(int n, int status, float headroom, int limit = 600) {
        for (int t = 5; t <= limit; t += 5) { one(status, headroom); if (speed() == n) return t; }
        return -1;
    }
};

// The rule up to 0.2.18.1, for devices with a reading.
struct Before {
    int cur = 4;
    int read(int status, float h) {
        const int want = thermalrule::targetSpeed(status, h);
        if (want < cur) cur = want;
        else if (want > cur && status < 2 && !std::isnan(h) && h < 0.7f) ++cur;
        return cur;
    }
};

int main() {
    { Device d; d.run(3600, 0, kNone); check(d.speed() == 4 && d.changes == 0, "no reading, cool for an hour: 4x"); }
    { Device d; d.run(60, 0, kNone); d.one(2, kNone); check(d.speed() == 2, "no reading: moderate goes straight to 2x"); }
    { Device d; d.run(30, 3, kNone); const int a = d.until(3, 0, kNone), b = d.until(4, 0, kNone);
      check(a == 65 && b == 60, "no reading: 3x after a minute below moderate, 4x after another"); }
    { Device d; d.run(30, 2, kNone); check(d.until(3, 1, kNone) == 65, "light heat counts as below moderate"); }
    { Device d; d.run(30, 2, kNone); d.run(1800, 2, kNone); check(d.speed() == 2, "no reading: stays at 2x while moderate"); }
    { Device d; d.run(30, 2, kNone); d.run(1800, -1, kNone); check(d.speed() == 2, "an unknown status is no proof of cooling"); }
    { Device d; d.run(5, 2, kNone); for (int i = 0; i < 100; ++i) { d.run(50, 0, kNone); d.run(5, 2, kNone); }
      check(d.speed() == 2 && d.changes == 1, "status swinging within a minute: one change in 90 minutes"); }
    { Device d; int most = 0; d.run(5, 2, kNone);
      for (int i = 0; i < 60; ++i) { d.changes = 0; while (d.speed() == 2) d.one(0, kNone); d.one(2, kNone); if (d.changes > most) most = d.changes; }
      check(most == 2 && d.ms - 1000000 >= 60 * 60000, "hot again at every step up: never more than one swing a minute"); }
    { Device d; d.run(5, 2, kNone); d.run(30, 0, kNone); d.one(0, kNone, 600000); check(d.speed() == 2, "ten minutes paused aren't a minute of calm");
      check(d.until(3, 0, kNone) == 60, "after the pause: a minute as usual"); }

    { Device d; d.run(5, 2, 0.5f); d.one(0, 0.5f); const int a = d.speed(); d.one(0, 0.5f); check(a == 3 && d.speed() == 4, "with a reading: a step each time, no wait"); }
    { Device d; d.run(60, 0, 0.5f); d.run(5, 2, kNone); d.run(1800, 0, kNone); check(d.speed() == 2, "had a reading, now missing: holds");
      d.one(0, 0.5f); check(d.speed() == 3, "and steps up with the next one"); }
    { Device d; d.run(5, 0, 0.95f); d.run(1800, 0, 0.75f); check(d.speed() == 2, "with a reading: 0.75 is not cool enough, however long"); }
    { Device d; d.run(5, 2, kNone); d.run(30, 0, kNone); d.one(0, 0.75f); d.run(1800, 0, kNone); check(d.speed() == 2, "a first reading that comes late counts from then on"); }

    // A device that gives readings, some of them missing: the same speed as before at every step.
    std::mt19937 rnd(1223);
    bool same = true;
    for (int play = 0; play < 2000 && same; ++play) {
        Device d; Before b;
        const float miss = (play % 5) * 0.2f;
        float h = 0.6f;
        for (int i = 0; i < 400 && same; ++i) {
            h += std::uniform_real_distribution<float>(-0.06f, 0.06f)(rnd);
            h = h < 0.3f ? 0.3f : h > 1.1f ? 1.1f : h;
            const float got = i && std::uniform_real_distribution<float>(0, 1)(rnd) < miss ? kNone : h;
            const int st = h > 1.0f ? 2 : (int)(rnd() % 40) - 1 < 0 ? -1 : (rnd() % 30 == 0 ? 2 : 0);
            d.one(st, got);
            same = d.speed() == b.read(st, got);
        }
    }
    check(same, "with readings: 800,000 random steps, the same as before");

    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
