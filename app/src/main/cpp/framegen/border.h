#pragma once
#include <algorithm>
#include <cstdint>

// The black border a game leaves round its picture, found from a few of the picture's own columns and rows (session.cpp reads them back).
namespace lsfg {
constexpr int kBorderLines = 16;            // columns, and rows, looked at
constexpr int kBorderLit = 12;              // a pixel over this in any colour is picture

// px: kBorderLines columns of h pixels, evenly spread, then as many rows of w pixels, RGBA8. out: left, top, right, bottom in pixels.
// False when nothing is lit (a fade): that says nothing about the border.
inline bool borderOf(const uint8_t* px, int w, int h, int out[4]) {
    const auto lit = [&](size_t i) { const uint8_t* p = px + i * 4; return p[0] > kBorderLit || p[1] > kBorderLit || p[2] > kBorderLit; };
    const auto edges = [&](size_t base, int len, int& low, int& high) {
        low = high = len;
        for (int n = 0; n < kBorderLines; ++n) {
            const size_t at = base + size_t(n) * len;
            for (int i = 0; i < low; ++i) if (lit(at + i)) low = i;
            for (int i = 0; i < high; ++i) if (lit(at + len - 1 - i)) high = i;
        }
        return low < len;
    };
    const bool a = edges(0, h, out[1], out[3]), b = edges(size_t(kBorderLines) * h, w, out[0], out[2]);
    return a && b;
}

// A border counts once it was there for a while; picture seen in it takes it back at once.
struct BorderWatch {
    static constexpr int kFirst = 8, kLater = 30;
    int now[4] = {}, least[4] = {};
    int seen = 0;
    bool found = false;
    void add(const int m[4], int w, int h) {
        bool less = false;
        int v[4];
        for (int i = 0; i < 4; ++i) {
            v[i] = std::min(m[i], (i & 1 ? h : w) * 3 / 10);
            if (v[i] < now[i]) { now[i] = v[i]; less = true; }
        }
        if (less) seen = 0;
        for (int i = 0; i < 4; ++i) least[i] = seen ? std::min(least[i], v[i]) : v[i];
        if (++seen < (found ? kLater : kFirst)) return;
        for (int i = 0; i < 4; ++i) now[i] = least[i];
        seen = 0;
        found = true;
    }
};
}
