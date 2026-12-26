// Per-game ROM word patches (2026-11-29). A cartridge whose code has a race the console's timing never shows, but an
// emulator's does, gets the words that close it, in the host's copy of the ROM handed to the core only: the user's file
// is never written, and the host's buffer gets its own words back right after the core copied it, so the
// RetroAchievements hash and the per-game rules see the ROM as dumped. A game is matched by its header CRCs and every
// word's original value, in any byte order (.z64, .v64, .n64); another dump doesn't match and is left alone, logged.
// The header checksum is left as dumped (the core's boot doesn't check it, and its ini finds the game by CRC).
//
// The words come from gopher64 (GPL-3.0, github.com/gopher64/gopher64, src/device/cart/patches.rs, which lists the
// issue each fixes); the original values were read from the No-Intro dumps. Add a game only with a failure seen here.
#pragma once
#include <cstdint>
#include <cstddef>
#include <vector>

namespace RomPatches {

struct Word { uint32_t offset, was, now; };
// countPerOp: the core's per-game list finds a ROM by the MD5 of the data it got, which the words change, and doesn't
// choose between several entries with one CRC, so the game's own timing from that list has to come along (null: none).
struct Game { uint32_t crc1, crc2; const char* countPerOp; size_t count; Word words[24]; };

// Pro Mahjong Kiwame 64: gopher64 1452 (ares issue 2321): with a Controller Pak in, the Pak menu after the title
// builds display lists that overlap, and the game stops on a bare blue background (Joey64: both revisions, every GPU,
// 2026-11-29 kiw1; with no pak it plays and saves nothing). The patch lets the Pak thread run before the frame loop,
// then submits and waits for the RSP to finish reading before flipping buffers.
// With them the next frame's list starts before the last one is drawn, so at the default CountPerOp 2 the CPU never
// idles and the thread that reads the buttons (priority 20) never runs: the menus show and ignore every press.
static const Game kGames[] = {
    // Pro Mahjong Kiwame 64 (Japan) (MD5 7995d76f4ce236b0f0289f47ae523d32)
    {0x9BA10C4E, 0x0408ABD3, "1", 16, {
        {0x0014A0, 0x11000005, 0x110067D4},
        {0x0014A4, 0x00000000, 0x3C098005},
        {0x0014CC, 0x0C002CBD, 0x06112A89},
        {0x00C150, 0x00000000, 0xAD180004},
        {0x01B3F4, 0x00000000, 0x8D29242C},
        {0x01B3F8, 0x00000000, 0x3C0A8016},
        {0x01B3FC, 0x00000000, 0x354A18C0},
        {0x01B400, 0x00000000, 0x152A982D},
        {0x01B404, 0x00000000, 0x00008025},
        {0x01B414, 0x00000000, 0x0C002CBD},
        {0x01B418, 0x00000000, 0x2410FFFF},
        {0x01B41C, 0x00000000, 0x8C2A347C},
        {0x01B420, 0x00000000, 0x314A0002},
        {0x01B424, 0x00000000, 0x1540FFFD},
        {0x01B42C, 0x00000000, 0x0800022E},
        {0x1F5A10, 0x2418003C, 0x24180051},
    }},
    // Pro Mahjong Kiwame 64 (Japan) (Rev 1) (MD5 b42f62483f7ca2aac5af911175463db8)
    {0x0AE2B37C, 0xFBC174F0, "1", 16, {
        {0x0014A0, 0x11000005, 0x110067D4},
        {0x0014A4, 0x00000000, 0x3C098005},
        {0x0014CC, 0x0C002CBD, 0x06112A89},
        {0x00C150, 0x00000000, 0xAD180004},
        {0x01B3F4, 0x00000000, 0x8D29244C},
        {0x01B3F8, 0x00000000, 0x3C0A8016},
        {0x01B3FC, 0x00000000, 0x354A30E0},
        {0x01B400, 0x00000000, 0x152A982D},
        {0x01B404, 0x00000000, 0x00008025},
        {0x01B414, 0x00000000, 0x0C002CBD},
        {0x01B418, 0x00000000, 0x2410FFFF},
        {0x01B41C, 0x00000000, 0x8C2A349C},
        {0x01B420, 0x00000000, 0x314A0002},
        {0x01B424, 0x00000000, 0x1540FFFD},
        {0x01B42C, 0x00000000, 0x0800022E},
        {0x1F5B40, 0x2418003C, 0x24180051},
    }},
};

// Byte i of the big-endian ROM, wherever the file's byte order put it.
inline size_t at(const std::vector<uint8_t>& r, size_t i) { return r[0] == 0x37 ? (i ^ 1) : r[0] == 0x40 ? (i ^ 3) : i; }
inline uint32_t read(const std::vector<uint8_t>& r, size_t o) {
    return (uint32_t)r[at(r, o)] << 24 | (uint32_t)r[at(r, o + 1)] << 16 | (uint32_t)r[at(r, o + 2)] << 8 | r[at(r, o + 3)];
}
inline void write(std::vector<uint8_t>& r, size_t o, uint32_t v) {
    for (int k = 0; k < 4; k++) r[at(r, o + k)] = (uint8_t)(v >> (24 - 8 * k));
}

// The game this ROM is, by its header CRCs, or null.
inline const Game* find(const std::vector<uint8_t>& r) {
    if (r.size() < 0x40) return nullptr;
    for (const Game& g : kGames)
        if (read(r, 16) == g.crc1 && read(r, 20) == g.crc2) return &g;
    return nullptr;
}

// Puts the game's words in (now = true) or back (false). In: only when every word still has its original value
// (false otherwise, nothing changed). Back: only words that hold what was put in.
inline bool apply(std::vector<uint8_t>& r, const Game& g, bool now) {
    for (size_t i = 0; i < g.count; i++) {
        const Word& w = g.words[i];
        if (w.offset + 4 > r.size()) return false;
        if (now && read(r, w.offset) != w.was) return false;
    }
    for (size_t i = 0; i < g.count; i++) {
        const Word& w = g.words[i];
        if (now) write(r, w.offset, w.now);
        else if (read(r, w.offset) == w.now) write(r, w.offset, w.was);
    }
    return true;
}

} // namespace RomPatches
