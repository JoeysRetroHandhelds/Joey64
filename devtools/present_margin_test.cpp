// g++ -std=c++17 -I app/src/main/cpp devtools/present_margin_test.cpp -o margin_test
#include "present_margin_stats.h"
#include <cassert>

int main() {
    PresentMarginStats s;
    for (int i = 0; i < 299; ++i) assert(!s.add(2000000));
    assert(s.low == 2 && s.high == 2 && !s.negative);
    assert(s.add(static_cast<std::uint64_t>(-1000000)));
    assert(s.low == -1 && s.high == 2 && s.negative == 1 && s.sum == 597);
    s = {};
    assert(!s.add(UINT64_MAX) && s.high == -0.000001);
    assert(!s.add(std::uint64_t{1} << 63) && s.low == INT64_MIN / 1e6);
    assert(!s.add(0) && s.high == 0 && s.negative == 2);
}
