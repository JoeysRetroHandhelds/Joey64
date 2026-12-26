// g++ -std=c++17 -static -o border_test devtools/framegen_border_test.cpp && ./border_test
#include "../app/src/main/cpp/framegen/border.h"
#include <cassert>
#include <cstdio>
#include <vector>
using namespace lsfg;
static std::vector<uint8_t> samples(int w, int h, int l, int t, int r, int b, uint8_t light) {
    std::vector<uint8_t> v;
    const auto put = [&](int x, int y) { const bool in = x >= l && x < w - r && y >= t && y < h - b; for (int c = 0; c < 3; ++c) v.push_back(in ? light : 0); v.push_back(255); };
    for (int n = 0; n < kBorderLines; ++n) for (int y = 0; y < h; ++y) put((2 * n + 1) * w / (2 * kBorderLines), y);
    for (int n = 0; n < kBorderLines; ++n) for (int x = 0; x < w; ++x) put(x, (2 * n + 1) * h / (2 * kBorderLines));
    return v;
}
int main() {
    int m[4];
    assert(borderOf(samples(640, 240, 8, 10, 7, 12, 90).data(), 640, 240, m) && m[0] == 8 && m[1] == 10 && m[2] == 7 && m[3] == 12);
    assert(borderOf(samples(640, 240, 0, 0, 0, 0, 90).data(), 640, 240, m) && !m[0] && !m[1] && !m[2] && !m[3]);
    assert(borderOf(samples(640, 240, 152, 68, 152, 44, 90).data(), 640, 240, m) && m[0] == 152 && m[1] == 68 && m[3] == 44);
    assert(!borderOf(samples(640, 240, 8, 10, 7, 12, 5).data(), 640, 240, m));             // a fade
    BorderWatch w;
    const int a[4] = {8, 10, 7, 10}, none[4] = {0, 0, 0, 0}, dark[4] = {8, 200, 7, 10}, some[4] = {8, 12, 7, 10};
    for (int i = 0; i < 7; ++i) w.add(a, 640, 240);
    assert(!w.now[1]);
    w.add(a, 640, 240); assert(w.now[0] == 8 && w.now[1] == 10 && w.now[2] == 7 && w.now[3] == 10);
    w.add(none, 640, 240); assert(!w.now[0] && !w.now[1]);                                  // picture in it: gone at once
    for (int i = 0; i < 29; ++i) w.add(a, 640, 240);
    assert(!w.now[1]);                                                                      // the first of the thirty was the one without
    for (int i = 0; i < 30; ++i) w.add(a, 640, 240);
    assert(w.now[1] == 10);
    for (int i = 0; i < 70; ++i) w.add(i & 1 ? dark : some, 640, 240);
    assert(w.now[1] == 12);                                                                 // the smallest of a while, never the darkest
    for (int i = 0; i < 70; ++i) w.add(dark, 640, 240);
    assert(w.now[1] == 72);                                                                 // at most three tenths
    puts("ok");
}
