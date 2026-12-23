#pragma once
// Thermal fallback's rule: the highest fast-forward speed for what the device says about its heat. Plain arithmetic with no
// Android in it, so devtools/thermal_rule_test.cpp can check it on a PC. Used by Thermal::update (thermal.cpp).
#include <cmath>
#include <cstdint>

namespace thermalrule {

constexpr int kMaxSpeed = 4;
constexpr int kModerate = 2; // Android's status from which it limits the device
// Without a headroom reading (Android 11 has none, and several Android 12+ devices only ever answer NaN) only the status
// says that the device has cooled, and it can turn moderate again as soon as the load is back. So each step up waits for a
// minute below moderate: 2x to 4x takes two minutes, and a device that keeps heating up changes at most once a minute.
constexpr int64_t kCalmMs = 60000;
constexpr int64_t kGapMs = 15000; // the state is read every 5 s; a longer gap (a pause) proves no calm

inline int targetSpeed(int status, float headroom) {
    if (status >= kModerate || (!std::isnan(headroom) && headroom >= 0.9f)) return 2;
    if (!std::isnan(headroom) && headroom >= 0.8f) return 3;
    return kMaxSpeed;
}

class Rule {
public:
    // One reading at ms (any steady clock). status is -1 when unknown, headroom NaN. Returns the speed to use now.
    int read(int64_t ms, int status, float headroom) {
        const bool reading = !std::isnan(headroom);
        hadReading_ |= reading;
        const bool calm = status >= 0 && status < kModerate;
        if (!calm || calmFrom_ < 0 || ms - last_ > kGapMs) calmFrom_ = calm ? ms : -1;
        last_ = ms;
        const int want = targetSpeed(status, headroom);
        if (want < speed_) {
            speed_ = want; // heating: straight to the level asked for
        } else if (want > speed_) {
            // A device that has given a reading goes by its readings alone: one that is missing now holds the speed.
            const bool cooled = hadReading_ ? reading && status < kModerate && headroom < 0.7f
                                            : calmFrom_ >= 0 && ms - calmFrom_ >= kCalmMs;
            if (cooled) { ++speed_; calmFrom_ = calm ? ms : -1; } // one step, and the next one waits again
        }
        return speed_;
    }
    int speed() const { return speed_; }

private:
    int speed_ = kMaxSpeed;
    bool hadReading_ = false;
    int64_t calmFrom_ = -1, last_ = 0;
};

} // namespace thermalrule
