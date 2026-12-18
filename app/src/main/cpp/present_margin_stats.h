#pragma once
#include <cstdint>

// Diagnostic only. Some drivers return a negative margin wrapped into an unsigned field.
struct PresentMarginStats {
    double sum = 0, low = 0, high = 0;
    int count = 0, negative = 0;

    bool add(std::uint64_t raw) {
        // Decode two's complement without an out-of-range signed cast, including INT64_MIN.
        const auto ns = raw <= INT64_MAX ? static_cast<std::int64_t>(raw)
                                          : -1 - static_cast<std::int64_t>(~raw);
        const double ms = ns / 1e6;
        if (ns < 0) ++negative;
        if (!count || ms < low) low = ms;
        if (!count || ms > high) high = ms;
        sum += ms;
        return ++count == 300;
    }
};
