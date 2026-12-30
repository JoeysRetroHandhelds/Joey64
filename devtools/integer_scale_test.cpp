// g++ -std=c++17 -I app/src/main/cpp devtools/integer_scale_test.cpp -o integer_test (zig c++ works too)
// Integer scaling's Fit, Fill and Smart (display_opts.h) for the pictures and screens games really have.
#undef NDEBUG
#include "display_opts.h"
#include <cassert>
using namespace Display;

struct R { int x, y, w, h; Cut c; double step; };
static R run(int mode, int winW, int winH, int imgW, int imgH, int up = 1, int aw = 4, int ah = 3) {
    Opts& o = opts();
    o.integer = mode; o.upscale = up; o.aspW = aw; o.aspH = ah;
    R r{};
    const bool crop = cutOf(imgW, imgH, r.c, nullptr, winW, winH);
    const double shape = crop ? cutShape(imgW, imgH, r.c) : 1.0;
    fit(winW, winH, imgW - r.c.l - r.c.r, imgH - r.c.t - r.c.b, r.x, r.y, r.w, r.h, shape);
    r.step = (double)r.h / (imgH - r.c.t - r.c.b) * up;
    printf("mode %d %dx%d in %dx%d up %d: cut %d %d %d %d, at %d,%d %dx%d, step %.3f\n", mode, imgW, imgH, winW, winH, up, r.c.l, r.c.t, r.c.r, r.c.b, r.x, r.y, r.w, r.h, r.step);
    assert(r.x >= 0 && r.y >= 0 && r.x + r.w <= winW && r.y + r.h <= winH);
    return r;
}
static bool none(const Cut& c) { return !(c.l || c.t || c.r || c.b); }

int main() {
    // Imported presets render to the chosen size before placement. Auto and Screen
    // retain even an odd-sized viewport. Portrait uses the picture, not the window.
    for (int scale : {0, 4}) {
        auto size = presetSize(973, 729, scale);
        assert(size.w == 973 && size.h == 729);
    }
    for (int scale = 1; scale <= 3; ++scale) {
        auto size = presetSize(1440, 1080, scale);
        assert(size.w == 320 * scale && size.h == 240 * scale);
    }
    auto wide = presetSize(1920, 1080, 2);
    assert(wide.w == 853 && wide.h == 480);
    auto placed = presetSize(1080, 810, 3);
    assert(placed.w == 960 && placed.h == 720);
    auto small = presetSize(320, 240, 3);
    assert(small.w == 960 && small.h == 720);
    assert(presetSize(0, 0, 2).h == 0);

    // 240 lines on 1080: 4.5x. Fit 4x, Fill 5x with 12 lines off the top and the bottom, Smart the same (90% stays).
    assert(run(0, 1920, 1080, 320, 240).h == 1080);
    R r = run(1, 1920, 1080, 320, 240); assert(none(r.c) && r.h == 960 && r.w == 1280);
    for (int m = 2; m <= 3; ++m) { r = run(m, 1920, 1080, 320, 240); assert(r.c.t == 12 && r.c.b == 12 && r.c.l == 0 && r.h == 1080 && r.w == 1600 && r.step == 5); }
    // The same steps at every Resolution.
    for (int up : {2, 4, 8}) { r = run(2, 1920, 1080, 320 * up, 240 * up, up); assert(r.c.t == 12 * up && r.h == 1080 && r.w == 1600 && std::fabs(r.step - 5) < 1e-9); }
    for (int up : {3, 5, 6, 9}) { r = run(2, 1920, 1080, 320 * up, 240 * up, up); assert(r.c.t == 12 * up && r.h == 1080 && r.w == 1600 && std::fabs(r.step - 5) < 1e-9); }
    // Fit at the steps between: a picture that fits goes up by whole times, a taller one takes the most whole lines that fit.
    r = run(1, 1920, 1080, 960, 720, 3); assert(r.h == 720 && r.w == 960);
    for (int up : {4, 5, 6, 8, 9}) { r = run(1, 1920, 1080, 320 * up, 240 * up, up); assert(r.h == 960 && r.w == 1280); }
    r = run(1, 1280, 720, 1600, 1200, 5); assert(r.h == 720 && r.w == 960);
    r = run(1, 1920, 1080, 3200, 2400, 5); assert(r.h == 960); // 480 lines of its own
    // Half steps: 1.5x is 320x480, 2.5x 640x720, 3.5x 960x960.
    r = run(1, 1920, 1080, 320, 480, 2); assert(r.h == 960 && r.w == 1280);
    r = run(1, 1920, 1080, 640, 720, 3); assert(r.h == 720 && r.w == 960);
    r = run(1, 640, 480, 960, 960, 4); assert(r.h == 480 && r.w == 640);
    r = run(2, 1920, 1080, 320, 480, 2); assert(r.c.t == 24 && r.h == 1080 && r.w == 1600 && r.step == 5);
    // Supersampled: 6x averaged to 3x.
    opts().downscale = 2; r = run(1, 1280, 600, 960, 720, 6); assert(r.h == 480); opts().downscale = 1;
    // The scale goes with the picture (notePicture): one drawn at 2x keeps its cut and size while 3x, asked for already, waits
    // for its shaders; read as a 3x one, Fill would cut it less and show it smaller.
    for (int m = 2; m <= 3; ++m) {
        notePicture(2, 2, 0);
        const R shown = run(m, 1920, 1080, 640, 480, opts().upscale);
        assert(shown.c.t == 24 && shown.h == 1080 && shown.w == 1600);
        assert(run(m, 1920, 1080, 640, 480, 3).c.t != shown.c.t);
        notePicture(3, 3, 0);
        const R next = run(m, 1920, 1080, 960, 720, opts().upscale);
        assert(next.x == shown.x && next.y == shown.y && next.w == shown.w && next.h == shown.h);
    }
    // Supersampling halves a factor that is even both ways, as often as asked and it can.
    notePicture(4, 4, 1); assert(opts().upscale == 4 && opts().downscale == 2);
    notePicture(4, 4, 3); assert(opts().downscale == 4);
    notePicture(3, 3, 1); assert(opts().downscale == 1);
    notePicture(1, 2, 1); assert(opts().upscale == 2 && opts().downscale == 1);
    // A game's own 480 lines: 1.5x on 720. Fill 2x (a quarter goes), Smart neither (75%, 67%).
    r = run(2, 1280, 720, 640, 480); assert(r.c.t == 60 && r.c.b == 60 && r.h == 720 && r.w == 1280 && r.step == 2);
    r = run(3, 1280, 720, 640, 480); assert(none(r.c) && r.h == 720 && r.w == 960);
    // Whole already: every mode the same, nothing cut.
    for (int m = 0; m <= 3; ++m) { r = run(m, 1280, 960, 320, 240); assert(none(r.c) && r.h == 960 && r.w == 1280); r = run(m, 1280, 720, 320, 240); assert(none(r.c) && r.h == 720); }
    // 3.2x (1024x768): Fill 4x cuts a fifth off both ways, Smart too (80%).
    r = run(2, 1024, 768, 320, 240); assert(r.c.t == 24 && r.c.l == 32 && r.h == 768 && r.w == 1024 && r.step == 4);
    // 2.2x: Fill's step keeps 73%, Fit's covers 91%: Smart takes Fit's.
    r = run(3, 960, 528, 320, 240); assert(none(r.c) && r.h == 480);
    // 1.4x: neither, so as Off.
    r = run(3, 640, 336, 320, 240); assert(none(r.c) && r.h == 336);
    // Upright: the width runs over, the sides go.
    r = run(2, 1080, 2400, 320, 240); assert(r.c.t == 0 && r.c.l > 20 && r.h == 960 && r.w == 1080 && r.step == 4);
    // Upright with room for the touch controls: as tall as the 4:3 picture at most, at the same step, at every Resolution.
    opts().portraitTop = 48;
    for (int m = 2; m <= 3; ++m) for (int up : {1, 2, 4}) {
        r = run(m, 1080, 1920, 320 * up, 240 * up, up); assert(r.c.t > 0 && r.c.l > 0 && r.h <= 811 && r.h >= 806 && r.w == 1080 && r.y == 92 && std::fabs(r.step - 4) < 0.02);
    }
    r = run(1, 1080, 1920, 320, 240); assert(none(r.c) && r.h == 720 && r.y == 92);
    opts().portraitTop = -1;
    // Automatic widescreen: 16:9 fills the width at 5x; a picture drawn for 4:3 (flat43) goes as 4:3 does, its sides uncut.
    r = run(2, 1920, 1080, 320, 240, 1, 16, 9); assert(r.c.t == 12 && r.c.l == 16 && r.h == 1080 && r.w == 1920 && r.step == 5);
    opts().flat43 = true;
    r = run(2, 1920, 1080, 320, 240, 1, 16, 9); assert(r.c.t == 12 && r.c.l == 0 && r.c.r == 0 && r.h == 1080 && r.w == 1600 && r.step == 5);
    opts().flat43 = false;
    // Stretch keeps the whole width.
    r = run(2, 1920, 1080, 320, 240, 1, 0, 0); assert(r.c.t == 12 && r.c.l == 0 && r.w == 1920 && r.h == 1080);
    // GLideN64's native size: 480 rows of 240 lines, 474 with the border off; PAL's 576 of 288.
    for (int m = 2; m <= 3; ++m) { r = run(m, 1920, 1080, 640, 480, 0); assert(r.c.t == 24 && r.c.b == 24 && r.h == 1080 && r.w == 1600); }
    r = run(1, 1920, 1080, 640, 480, 0); assert(none(r.c) && r.h == 960);
    r = run(2, 1920, 1080, 640, 576, 0); assert(r.c.t + r.c.b == 36 && r.h == 1080);
    r = run(2, 1920, 1080, 1280, 960, 0); assert(r.c.t == 48 && r.h == 1080);
    // PAL's 288 lines, and 237.
    r = run(2, 1920, 1080, 320, 288); assert(r.step == 4 && r.h == 1080);
    run(2, 1920, 1080, 320, 237); run(3, 1920, 1200, 320, 237);
    r = run(2, 1200, 720, 640, 237); assert(none(r.c) && r.h == 711); // 3.04x: 9 lines of bars, nothing cut
    r = run(2, 1200, 720, 640, 224); assert(r.c.t > 0 && r.step == 4);
    // A step that doesn't divide the screen (7x on 1080+): a few black lines, never a wrong step.
    r = run(2, 2560, 1600, 320, 240); assert(r.step == 7 && r.h == 1596 && r.y == 2);
    // With the game's border trimmed (8 lines off the top and bottom): 224 lines, 4.8x; 5x keeps 216.
    viTrim()[1] = 333; viTrim()[3] = 333;
    r = run(2, 1920, 1080, 320, 240); assert(r.c.t == 12 && r.c.b == 12 && r.step == 5);
    for (int i = 0; i < 4; ++i) viTrim()[i] = 0;
    // The in-game panel shows the whole picture; Zoom below 100 too.
    opts().panelRight = 300; r = run(2, 1920, 1080, 320, 240); assert(none(r.c)); opts().panelRight = 0;
    // Every size: inside the window, the step whole for Fill, the picture's shape kept within a line.
    for (int w = 480; w <= 3200; w += 160) for (int h = 320; h <= 2400; h += 80) for (int up : {1, 2, 4}) for (int src : {237, 240, 288, 480}) {
        r = run(2, w, h, 320 * up, src * up, up);
        const double full = std::min((double)h, w * 0.75) / src;
        if (full >= 1) assert(std::fabs(r.step - std::lround(r.step)) < 0.02);
        const double kw = 320.0 * up - r.c.l - r.c.r, kh = (double)src * up - r.c.t - r.c.b;
        const double seen = (r.w / kw * 320 * up) / (r.h / kh * src * up);
        assert(std::fabs(seen / (4.0 / 3) - 1) < 0.03);
    }
    puts("ok");
}
