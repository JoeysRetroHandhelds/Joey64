#pragma once
// Settings › Video's picture options (2026-11-07), shared by the Vulkan and GLES presents.
// Set from the UI thread (NativeBridge.setDisplay / setColour / setSharpen), read at each present.
#include <atomic>
#include <algorithm>
#include <cstdlib>
#include <cstdio>
#include <cstdint>
#include <cmath>
#include <mutex>
#include <vector>

namespace Display {

// Imported presets use the placed picture's aspect ratio, including custom placement.
// Auto and Screen keep the entire viewport. Explicit scales count 240-line steps.
struct PresetSize { int w, h; };
inline PresetSize presetSize(int w, int h, int scale) {
    if (scale < 1 || scale > 3 || w <= 0 || h <= 0) return {w, h};
    const int lines = 240 * scale;
    return {std::max(1, int((int64_t(w) * lines + h / 2) / h)), lines};
}

struct Opts {
    std::atomic<int> aspW{4}, aspH{3};   // the picture's shape; 0:0 = stretch to the window
    // Integer scaling: 0 off, 1 Fit (the largest whole step that fits), 2 Fill (the next whole step, what runs off the
    // window cut), 3 Smart (Fill's step when at least 80% of the picture stays, else Fit's when it covers at least 88%
    // of the ordinary size, else off).
    std::atomic<int> integer{0};
    // What the core draws one N64 line with (Resolution over Supersampling, as it last asked for them): lineScale.
    // Upscale 0: not known. GLideN64 hands over 480 rows for 240 lines at its own native size, and a held picture is
    // placed before the core has asked.
    // upscale counts the picture's rows for each N64 line, so 1.5x (1 across, 2 down) is 2.
    std::atomic<int> upscale{0}, downscale{1};
    // Automatic widescreen: the picture on screen is one the core drew for 4:3 (a title screen, a menu: joey64_wide_shape),
    // shown at 4:3 with black sides whatever the shape above says. Set with each picture the core gives.
    std::atomic<bool> flat43{false};
    std::atomic<bool> bfi{false};         // black frame between pictures (screens at twice the game's rate)
    // Up by one as Colour, Sharpening or the look's rows begin to change and once more when they have (odd: in between), so a draw
    // knows that none of them changed under it, also when one went there and back.
    std::atomic<uint32_t> edits{0};
    struct Edit {
        std::atomic<uint32_t>& n;
        explicit Edit(std::atomic<uint32_t>& e) : n(e) { ++n; }
        ~Edit() { ++n; }
    };
    std::atomic<int> brightness{0}, contrast{0}, saturation{0}; // percent, -50..50
    std::atomic<int> gamma{100};          // hundredths, 50..200
    std::atomic<int> sharpen{0};          // 0 off, 1 CAS, 2 FSR, 3 SGSR (Vulkan)
    std::atomic<int> strength{50};        // percent
    bool colourOn() const { return brightness || contrast || saturation || gamma != 100; }
    bool postOn() const { return colourOn() || sharpen != 0; }

    // Settings › Video's Picture rows (mockup 2026-11-08; shaders/look.glsl): the shader stack
    // (ids, 0 = none; each shader's settings as bytes: 0..3 in pa, 4..7 in pb), Shader scale (0 Auto,
    // 1 the game's size, 2 2x, 3 3x, 4 the screen's), Sides of the picture (0 none, 1 blurred game,
    // 2 Joey64 frame, 3 your image), colour-blind help (0 off, 1 red-, 2 green-, 3 blue-weak), the
    // overlay's opacity (percent, 0 = off) and Place the game (tenths of a percent of the window; w 0 = centred).
    std::atomic<uint32_t> ids[4] = {}, pa[4] = {}, pb[4] = {};
    std::atomic<int> scale{0}, sides{0}, colourBlind{0}, overlay{0};
    std::atomic<int> placeX{0}, placeY{0}, placeW{0};
    std::atomic<int> portraitTop{-1};
    // The game window's lower edge in millionths of its height, including the cutout.
    // Only published for a companion below the picture (portraitTop == 0).
    std::atomic<int> pageEdge{0};
    // A panel down the right over the paused game (the in-game Crop edges panel, 2026-11-12):
    // per mille of the window's width it covers; the whole picture fits the space left of it (0 = none).
    std::atomic<int> panelRight{0};
    // Fill the camera cutout Off (Fold 8, 2026-12-07): the cutout's safe insets, left, top, right, bottom, in px
    // of a refW x refH window (Android 15+ lays a non-floating window behind the cutout whatever it asks, so the
    // picture keeps out of it here). All 0 = none (On, or no cutout).
    std::atomic<int> safe[4] = {}, safeRefW{0}, safeRefH{0};
    // Crop edges › Trim the game's border (2026-11-12: a setting, on by default): off shows the game's border.
    std::atomic<bool> trim{true};
    // Crop edges (mockup 2026-11-09): lines of the N64's 240 cut off every edge, the same share of the
    // width and the height, so the picture keeps its shape (0 = off): cropWord's lines, below.
    // A game's own crop for each edge (2026-11-28, for borders thicker at the top and bottom
    // than at the sides: Wave Race 64, Chameleon Twist 2): left, top, right, bottom in tenths of a line of 240 of the
    // whole picture (a share of the width for the sides, of the height for the top and bottom). Used instead of
    // [crop] while any is set; each edge loses the larger of the game's border (Trim) and its amount, and the kept
    // part is shown at its own shape.
    // Crop edges › Zoom (zoom mockup 2026-12-11, issue 25): the picture made [zoom] percent bigger (100 = off,
    // up to 150), and only what then runs off the window is cut, so on a screen wider than the picture the sides stay
    // (cutOf with the window's size). Used instead of [crop] and [edges] while over 100. Below 100 (down to 70, zoomout
    // mockup 2026-12-11) the whole picture is shown smaller (fitWhole), nothing cut but the game's border, the
    // rest a border all round that Sides of the picture fills (else black); [crop] and [edges] are set aside then too.
    // All three (the lines, the edges, the zoom) live in one word (audit 0.2.9 low: read as five atomics, a frame could
    // mix the old and the new crop): bits 0-9 [crop] in tenths of a line (0-640; Exact goes in 1% steps, 2.4 lines),
    // then left, top, right, bottom 10 bits each (0-640), then the zoom less 100 (-30..50) in 7 bits, two's complement, so
    // 0 is still 100. One load is a whole crop.
    std::atomic<uint64_t> cropWord{0};
    struct Crop {
        int tenths = 0; int edges[4] = {}; int zoom = 100;
        bool edgesOn() const { return zoom == 100 && (edges[0] > 0 || edges[1] > 0 || edges[2] > 0 || edges[3] > 0); }
        bool zoomOn() const { return zoom > 100; }
        bool shrinkOn() const { return zoom < 100; }
    };
    Crop cropNow() const {
        const uint64_t w = cropWord.load(std::memory_order_acquire);
        Crop c; c.tenths = (int)(w & 0x3ff);
        for (int i = 0; i < 4; ++i) c.edges[i] = (int)((w >> (10 + 10 * i)) & 0x3ff);
        const int z = (int)((w >> 50) & 0x7f);
        c.zoom = 100 + (z >= 64 ? z - 128 : z);
        return c;
    }
    static uint64_t cropPack(int tenths, const int e[4], int zoom) {
        uint64_t w = (uint64_t)(tenths & 0x3ff);
        for (int i = 0; i < 4; ++i) w |= (uint64_t)(e[i] & 0x3ff) << (10 + 10 * i);
        w |= (uint64_t)(std::max(-30, std::min(50, zoom - 100)) & 0x7f) << 50;
        return w;
    }
    bool shaderOn() const { for (auto& i : ids) if (i) return true; return false; }
    // sharpBlit: the renderer draws Sharp pixels on its own with its blit (Vulkan's two-step blit, or its
    // colour pass), so Sharp pixels alone needs no Picture pass there.
    bool lookOn(bool sharpBlit = false) const {
        bool shader = false;
        for (auto& i : ids) if (i && !(sharpBlit && i == 1)) shader = true;
        return shader || sides != 0 || colourBlind != 0 || overlay != 0;
    }
    bool has(uint32_t id) const { for (auto& i : ids) if (i == id) return true; return false; }
};

inline Opts& opts() { static Opts o; return o; }

// The game's own border (2026-11-12): the black a
// game leaves around its picture by drawing in only part of the N64's screen (its VI H_START/V_START; Banjo-Kazooie),
// the game's measured row in assets/gametrim.tsv for the whole play (libretro_host.cpp readViTrim): left, top, right,
// bottom in ten thousandths of the picture. All 0 for a game not in the table, or with the dev switch N64_VI_TRIM=0.
inline std::atomic<int>* viTrim() { static std::atomic<int> t[4] = {}; return t; }

// What goes off a w x h picture: the game's border, then Crop edges (lines of the N64's 240 off every edge, the same
// share of the width and the height), or Zoom (what runs off a winW x winH window). Nothing when it would leave less
// than half the picture either way.
struct Cut { int l = 0, t = 0, r = 0, b = 0; };
inline void zoomCut(int w, int h, int winW, int winH, int zoom, Cut& c);
inline void fillCut(int w, int h, int winW, int winH, Cut& c);
// [given]: a border to use instead of the core's (the state's picture held over a start, saved with that picture).
// winW x winH: the window the picture goes in, for Zoom (0: none, Zoom does nothing).
inline bool cutOf(int w, int h, Cut& c, const int* given = nullptr, int winW = 0, int winH = 0) {
    c = {};
    if (w <= 0 || h <= 0) return false;
    int v[4];
    for (int i = 0; i < 4; ++i) v[i] = given ? given[i] : viTrim()[i].load();
    // To the nearest pixel: the core's ten thousandths round down (13 of 240 lines comes as 541, 12.98 lines).
    if (opts().trim) {
        c.l = (int)std::lround(w * (v[0] / 10000.0)); c.r = (int)std::lround(w * (v[2] / 10000.0));
        c.t = (int)std::lround(h * (v[1] / 10000.0)); c.b = (int)std::lround(h * (v[3] / 10000.0));
    }
    const Opts::Crop cr = opts().cropNow();
    const int n = cr.tenths;
    if (cr.zoomOn()) {
        zoomCut(w, h, winW, winH, cr.zoom, c);
    } else if (cr.shrinkOn()) { // Zoom below 100: nothing more cut, the picture is made smaller in fitWhole
    } else if (cr.edgesOn()) { // of the whole picture, so each edge loses the larger of the game's border and its amount
        const int* e = cr.edges;
        c.l = std::max(c.l, (int)std::lround(w * e[0] / 2400.0)); c.t = std::max(c.t, (int)std::lround(h * e[1] / 2400.0));
        c.r = std::max(c.r, (int)std::lround(w * e[2] / 2400.0)); c.b = std::max(c.b, (int)std::lround(h * e[3] / 2400.0));
    } else if (n > 0) {
        int kw = w - c.l - c.r, kh = h - c.t - c.b;
        int cx = (int)std::lround(kw * n / 2400.0), cy = (int)std::lround(kh * n / 2400.0);
        c.l += cx; c.r += cx; c.t += cy; c.b += cy;
    }
    if (opts().integer >= 2 && !cr.shrinkOn()) fillCut(w, h, winW, winH, c);
    if ((c.l + c.r) * 2 >= w || (c.t + c.b) * 2 >= h) { c = {}; return false; }
    return c.l || c.r || c.t || c.b;
}

// The kept part's shape next to the whole picture's, for fit(): the game's border goes, so a 4:3 picture whose
// border is wider than it is tall is shown a little narrower than 4:3 (Crop edges keeps the shape on its own).
// A game's own crop for each edge changes the shape the same way.
inline double cutShape(int w, int h, const Cut& c, const int* given = nullptr) {
    if (w <= 0 || h <= 0 || (c.l + c.r) * 2 >= w) return 1.0;
    double kw, kh;
    const Opts::Crop cr = opts().cropNow();
    if (cr.edgesOn() || cr.zoomOn() || opts().integer >= 2) { // what cutOf kept: the larger of the border and the amount on each edge, Zoom's or Fill's
        kw = (double)(w - c.l - c.r) / w; kh = (double)(h - c.t - c.b) / h;
    } else {
        if (!opts().trim) return 1.0;
        int v[4];
        for (int i = 0; i < 4; ++i) v[i] = given ? given[i] : viTrim()[i].load();
        kw = 1.0 - (v[0] + v[2]) / 10000.0; kh = 1.0 - (v[1] + v[3]) / 10000.0;
    }
    if (kw <= 0.5 || kh <= 0.5) return 1.0;
    return kw / kh;
}

// The sides and overlay images (RGBA8, top row first), handed over from the UI thread; gen counts
// changes so each renderer uploads a new one once.
struct Image {
    std::mutex m;
    std::vector<uint8_t> rgba;
    int w = 0, h = 0;
    std::atomic<uint32_t> gen{0};
    void set(const uint8_t* p, int iw, int ih) {
        std::lock_guard<std::mutex> l(m);
        if (p && iw > 0 && ih > 0) { rgba.assign(p, p + (size_t)iw * ih * 4); w = iw; h = ih; } else { rgba.clear(); w = h = 0; }
        gen++;
    }
};
inline Image& sidesImage() { static Image i; return i; }
inline Image& overlayImage() { static Image i; return i; }

// Settings › Video › HDR (vk_hdr.h). [screen]: Android says this one takes HDR10; read when Vulkan starts. The numbers are
// this screen's from the calibration, in nits; [sun] above 0 shows the calibration's first step instead of the picture.
struct Hdr {
    enum State { Off = 0, Running = 1, Failed = 2 };
    std::atomic<bool> screen{false}, on{false};
    std::atomic<int> paper{200}, peak{400}, sun{0}, state{Off};
};
inline Hdr& hdr() { static Hdr h; return h; }

// The values look.glsl reads (both renderers fill them the same way).
struct LookPush {
    int32_t rect[4];
    float src[4];
    float misc[4];
    uint32_t ids[4], pa[4], pb[4], mode[4];
};
static_assert(sizeof(LookPush) == 112, "look push block");

// LCD grid's Ghosting mixes in the last drawn picture (look.glsl ghosting(): shader 5, its second setting).
inline bool lookGhosts() {
    Opts& o = opts();
    for (int i = 0; i < 4; ++i) if (o.ids[i] == 5u) return ((o.pa[i] >> 8) & 255u) != 0;
    return false;
}

// imgW x imgH: the picture in the pixels it is read at; rect: where it is in the winW x winH window (y from the top).
inline LookPush lookPush(int winW, int winH, int imgW, int imgH, int coreH, int x, int y, int w, int h, float uvScale) {
    Opts& o = opts();
    LookPush p{};
    p.rect[0] = x; p.rect[1] = y; p.rect[2] = w; p.rect[3] = h;
    p.src[0] = (float)imgW; p.src[1] = (float)imgH; p.src[2] = (float)winW; p.src[3] = (float)winH;
    // The N64's own lines: an upscaled picture is a whole number of times 240 (or 480) lines.
    // coreH: the core's picture height (imgH is the colour/sharpening pass's when that runs first).
    int k = std::max(1, (int)std::lround(coreH / 240.0));
    float lines = (float)coreH / (float)k;
    switch (o.scale.load()) {
        case 2: lines *= 2; break;
        case 3: lines *= 3; break;
        case 4: lines = (float)h; break;
        default: break;
    }
    p.misc[0] = lines;
    p.misc[1] = imgH > 0 ? (float)std::max(1, (h + imgH - 1) / imgH) : 1.0f; // sharp pixels' whole-number step
    p.misc[2] = o.overlay / 100.0f;
    p.misc[3] = uvScale;
    for (int i = 0; i < 4; ++i) { p.ids[i] = o.ids[i]; p.pa[i] = o.pa[i]; p.pb[i] = o.pb[i]; }
    p.mode[0] = (uint32_t)o.sides.load();
    p.mode[1] = (uint32_t)o.colourBlind.load();
    p.mode[2] = o.overlay > 0 ? 1u : 0u;
    return p;
}


// Dev switch N64_ASPECT=W:H (from before the menu): wins over the setting while it's set.
inline bool envAspect(int& w, int& h) {
    const char* a = getenv("N64_ASPECT");
    return a && sscanf(a, "%d:%d", &w, &h) == 2 && w > 0 && h > 0;
}

// The shape the picture on screen is shown at: Settings › Video's (or N64_ASPECT's), 4:3 for a 4:3 picture of a game
// with automatic widescreen on.
// heldFlat(): this thread places another picture than the game's (the state's picture held over a start): 1 a 4:3 one, 0 not, -1 the game's.
inline int& heldFlat() { static thread_local int v = -1; return v; }
inline void shapeNow(int& w, int& h) {
    w = opts().aspW; h = opts().aspH;
    int ew, eh;
    if (envAspect(ew, eh)) { w = ew; h = eh; }
    if ((heldFlat() < 0 ? (bool)opts().flat43 : heldFlat() == 1) && (w <= 0 || h <= 0 || w * 3 > h * 4)) { w = 4; h = 3; }
}

// Zoom (Opts::cropWord): the kept part (c so far: the game's border) fitted to the window at the picture's shape,
// made [zoom] percent bigger; whatever then runs past the window (beside the in-game panel: the space left of it) is
// cut, the same share off both ends. A 4:3 game on a 16:9 screen loses only its top and bottom; on a 4:3 screen every
// edge. fit() then shows the rest at its own shape (cutShape), which fills the window on the side that ran over.
inline void zoomCut(int w, int h, int winW, int winH, int zoom, Cut& c) {
    if (winW <= 0 || winH <= 0 || zoom <= 100) return;
    const Opts& o = opts();
    int aw, ah;
    shapeNow(aw, ah);
    const int panel = std::max(0, std::min(800, (int)o.panelRight));
    const double availW = winW - (double)winW * panel / 1000, availH = winH;
    const int kw = w - c.l - c.r, kh = h - c.t - c.b;
    if (kw <= 0 || kh <= 0) return;
    double fw, fh; // the kept part as fit() would place it, before the zoom
    if (aw <= 0 || ah <= 0) { fw = availW; fh = availH; } // Stretch: the whole window
    else {
        const double ratio = (double)aw / ah * ((double)kw / w) / ((double)kh / h);
        fh = availH; fw = availH * ratio;
        if (fw > availW) { fw = availW; fh = availW / ratio; }
    }
    const double z = zoom / 100.0, zw = fw * z, zh = fh * z;
    const double sx = zw > availW ? (zw - availW) / zw / 2 : 0.0, sy = zh > availH ? (zh - availH) / zh / 2 : 0.0;
    const int cx = (int)std::lround(kw * sx), cy = (int)std::lround(kh * sy);
    c.l += cx; c.r += cx; c.t += cy; c.b += cy;
}

// The scale the picture on screen was drawn at, and how often Supersampling halves it: only a factor that is even both ways.
inline void notePicture(int across, int down, int superSteps) {
    int halves = 0;
    while (halves < superSteps && across % (2 << halves) == 0 && down % (2 << halves) == 0) halves++;
    opts().upscale = down;
    opts().downscale = 1 << halves;
}

// The picture's rows for one of the N64's lines. Not known, or a value that can't be it: the nearest whole number of
// times 240.
inline double lineScale(int h) {
    if (opts().upscale <= 0) return std::max(1, (int)std::lround(h / 240.0));
    const double k = std::max(1.0, (double)opts().upscale / std::max(1, (int)opts().downscale)), lines = h / k;
    return lines >= 100 && lines <= 620 ? k : (double)std::max(1, (int)std::lround(h / 240.0));
}

// Fill's and Smart's crop: the kept part (c so far) is made the next whole step of the N64's lines, and what then runs
// off the window is cut, the same off both ends; nothing when the picture fits a whole step
// already (bars under 3% count as that: Mario Kart 64's 237 lines on 720), for Smart when
// under 80% of it would stay, and never half of it. The rows left are a whole number at that step, so fit() finds the
// same step again.
inline void fillCut(int w, int h, int winW, int winH, Cut& c) {
    const Opts& o = opts();
    if (winW <= 0 || winH <= 0 || o.panelRight > 0 || ((o.sides == 3 || o.sides == 4) && o.placeW > 0)) return;
    int aw, ah;
    shapeNow(aw, ah);
    const int kw = w - c.l - c.r, kh = h - c.t - c.b;
    if (kw <= 0 || kh <= 0) return;
    const bool shaped = aw > 0 && ah > 0;
    const double ratio = shaped ? (double)aw / ah * ((double)kw / w) / ((double)kh / h) : 0.0;
    const double fh = shaped ? std::min((double)winH, winW / ratio) : winH; // its height without integer scaling
    const double rows = lineScale(h), lines = kh / rows, s = fh / lines;
    const int step = (int)std::ceil(s - 0.03);
    if (std::floor(s) >= 1 && std::floor(s) >= s * 0.97) return; // bars under 3% are left, not a whole step cut for them
    if (step < 1 || step <= s || s * 2 <= step || (o.integer == 3 && s / step < 0.8)) return;
    // Upright, with room kept for the touch controls: no taller than the 4:3 picture they are placed under (TouchLayouts.fit).
    const int roomH = shaped && o.portraitTop >= 0 && winH >= winW ? std::min(winH, winW * 3 / 4) : winH;
    const int keepH = std::min(kh, (int)(roomH / (double)step * rows + 1e-6));
    int keepW = kw;
    if (shaped) keepW = std::min(kw, (int)std::lround(kw * std::min(1.0, winW / (lines * step * ratio))));
    const int cx = kw - keepW, cy = kh - keepH;
    c.l += cx / 2; c.r += cx - cx / 2; c.t += cy / 2; c.b += cy - cy / 2;
}

// Integer scaling's unit: the picture's height, or, when an upscaled picture is taller than [room] (8x = 1920 lines on a
// 1080 screen, 4x = 960 on 720), that height halved until it fits: a lower upscale's lines (8x drawn at 4x, 2:1), so the
// picture is still a whole number of the N64's lines (settings audit 2026-12-10, V3; it filled the height at 4.5x before).
// Never below ~180 lines: a 1x picture taller than the room scales down as usual.
inline int wholeUnit(int imgH, int room) {
    int u = imgH;
    // Halving 3x, 5x, 6x, 9x or a half step can miss the N64's lines (5x: 1200, 600), so those take the most whole times
    // that fit.
    const int k = opts().upscale > 0 ? (int)std::lround(lineScale(imgH)) : 1; // rows a line, after Supersampling
    if (k > 2 && (k & (k - 1)) && u > room) {
        const double lines = imgH / lineScale(imgH);
        const int n = lines > 0 ? (int)(room / lines + 1e-6) : 0;
        if (n >= 1) return (int)std::lround(lines * n);
    }
    while (u > room && u >= 360) u /= 2;
    return u;
}

// Integer scaling's height for an imgH-row picture that would be [h] high: Fit's largest step, Fill's after fillCut,
// or Smart's; [h] as it was when none fits. stepped: a whole step was found (Fit: On, whatever it found, as before).
inline int wholeHeight(int imgH, int h, bool& stepped) {
    stepped = opts().integer == 1;
    const int mode = opts().integer;
    if (mode <= 0 || imgH <= 0) return h;
    if (mode == 1) { const int u = wholeUnit(imgH, h); return h >= u ? h / u * u : h; }
    const double lines = imgH / lineScale(imgH), s = h / lines;
    const int step = (int)(s + 0.03);
    if (step < 1 || (mode == 3 && step / s < 0.88)) return h;
    stepped = true;
    return std::min(h, (int)std::lround(lines * step));
}

// Where an imgW x imgH picture goes in a winW x winH window: centred at the chosen shape, or the
// whole window for stretch. Integer scaling makes the height a whole multiple of the image's
// (the width follows the shape), unless even 1x doesn't fit (then it scales down as usual).
// shape: the kept part's shape next to the whole picture's (cutShape), 1 when nothing or only Crop edges went.
inline void fitWhole(int winW, int winH, int imgW, int imgH, int& x, int& y, int& w, int& h, double shape) {
    const Opts& o = opts();
    int aw, ah;
    shapeNow(aw, ah);
    const double ratio = aw > 0 && ah > 0 ? (double)aw / ah * shape : 0.0; // width over height
    // Beside a panel: the picture at its shape in the space left of it (Place the game and portrait's top don't apply).
    int panel = std::max(0, std::min(800, (int)o.panelRight));
    int availW = winW - (int)((long long)winW * panel / 1000);
    // Place the game (your own sides image, or a RetroArch overlay's hole): there, at the picture's shape.
    if (panel == 0 && (o.sides == 3 || o.sides == 4) && o.placeW > 0 && aw > 0 && ah > 0) {
        w = std::max(16, (int)((long long)winW * o.placeW / 1000));
        h = (int)std::lround(w / ratio);
        x = (int)((long long)winW * o.placeX / 1000);
        y = (int)((long long)winH * o.placeY / 1000);
        return;
    }
    if (aw <= 0 || ah <= 0) {
        w = availW; h = winH;
        bool stepped;
        h = wholeHeight(imgH, winH, stepped);
    } else {
        h = winH; w = (int)std::lround(winH * ratio);
        if (w > availW) { w = availW; h = (int)std::lround(availW / ratio); }
        bool stepped;
        const int whole = wholeHeight(imgH, h, stepped);
        // A picture Fill cut at the sides fills the width: a rounded column isn't a bar.
        if (whole != h) { h = whole; w = std::min(availW, (int)std::lround(h * ratio)); }
        if (stepped && o.integer >= 2 && availW - w <= 4) w = availW;
        // Fill a sliver (2026-11-16): bars under 3% of the screen
        // on one side get filled, a stretch too small to see. Trim the game's border alone leaves ~1% (Paper Mario's
        // VI border is wider than it is tall: 10 + 11 px of 1920 at 16:9). Not with integer scaling.
        if (!stepped) {
            if (w < availW && availW - w <= availW * 3 / 100) w = availW;
            if (h < winH && winH - h <= winH * 3 / 100) h = winH;
        }
    }
    // Zoom below 100 (zoomout mockup 2026-12-11): the whole picture that much smaller, centred.
    const Opts::Crop cr = o.cropNow();
    if (cr.shrinkOn()) {
        w = std::max(16, (int)std::lround(w * cr.zoom / 100.0)); h = std::max(16, (int)std::lround(h * cr.zoom / 100.0));
    }
    x = (availW - w) / 2; y = (winH - h) / 2;
    if (panel > 0) return;
    // Touch controls in portrait (mockup 2026-11-09, screen 6): the game on top, the controls below.
    int top = o.portraitTop;
    if (top >= 0 && winH >= winW) y = std::min(y, (int)((long long)winH * top / 1000));
}

// fitWhole, kept out of the camera cutout when Fill the camera cutout is Off (Opts::safe): a picture that would cover
// part of the cutout's strip is fitted again in the space inside it. One that clears it (a 4:3 game whose bar holds
// the cutout) stays where it was. Place the game and a panel beside the picture place it on the whole window as before.
inline void fitSafe(int winW, int winH, int imgW, int imgH, int& x, int& y, int& w, int& h, double shape = 1.0) {
    fitWhole(winW, winH, imgW, imgH, x, y, w, h, shape);
    const Opts& o = opts();
    if (o.panelRight > 0 || ((o.sides == 3 || o.sides == 4) && o.placeW > 0)) return;
    const int rw = o.safeRefW, rh = o.safeRefH;
    if (rw <= 0 || rh <= 0 || winW <= 0 || winH <= 0) return;
    // The insets were measured on the window; scale them to this size (a smaller swapchain).
    const int sl = (int)((long long)o.safe[0] * winW / rw), st = (int)((long long)o.safe[1] * winH / rh);
    const int sr = (int)((long long)o.safe[2] * winW / rw), sb = (int)((long long)o.safe[3] * winH / rh);
    if (!(sl || st || sr || sb)) return;
    if (x >= sl && y >= st && x + w <= winW - sr && y + h <= winH - sb) return;
    const int iw = winW - sl - sr, ih = winH - st - sb;
    if (iw < winW / 2 || ih < winH / 2) return; // nonsense insets: leave the picture as it was
    // Slid clear first, at its size (portrait's picture at the top moves just under a top cutout, Fold 8 cover screen);
    // fitted again in the space inside only when it doesn't fit there (Stretch, a full-width picture).
    if (w <= iw && h <= ih) {
        x = std::max(sl, std::min(x, winW - sr - w));
        y = std::max(st, std::min(y, winH - sb - h));
        return;
    }
    fitWhole(iw, ih, imgW, imgH, x, y, w, h, shape);
    x += sl; y += st;
}

inline void fit(int winW, int winH, int imgW, int imgH, int& x, int& y, int& w, int& h, double shape = 1.0) {
    fitSafe(winW, winH, imgW, imgH, x, y, w, h, shape);
    // Never use the held save-state preview or a layout query as a rendered frame.
    if (winH >= winW && winW > 0 && opts().portraitTop == 0 && heldFlat() < 0) {
        const int bottom = std::clamp(y + h, 0, winH);
        opts().pageEdge = (int)((1000000LL * bottom + winH - 1) / winH);
    }
}

} // namespace Display
