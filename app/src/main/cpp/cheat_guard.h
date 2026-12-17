// Enhancement framework step 3 (2026-12-16): a guarded code is held off until RDRAM shows the words it was made
// against, so a code reaches only the build (and the overlay) it was written for. Pure logic, tested on a PC by
// devtools/cheat_guard_test.cpp; libretro_host.cpp reads RDRAM and turns the core's cheat on or off.
//
// Guard text, one per cheat: "ADDR=VAL[,ADDR=VAL...]" in hex. ADDR is the N64 address (8xxxxxxx or a plain offset),
// VAL is 2 hex digits for a byte or 4 for a halfword. At an address the cheat itself writes (80/81/A0/A1 lines),
// either the guard value (the original) or the cheat's own value passes, since the core rewrites it every VI once on;
// any other address must hold exactly the guard value (context words around the patch).
#pragma once
#include <cstdint>
#include <cstdlib>
#include <string>
#include <vector>

namespace cheatguard {

struct Word { uint32_t addr; int size; uint32_t want; bool written; uint32_t cheatVal; };

inline bool hexField(const std::string& s, size_t b, size_t e, uint32_t& out) {
    if (b >= e || e - b > 8) return false;
    out = 0;
    for (size_t i = b; i < e; ++i) {
        char c = s[i]; int v;
        if (c >= '0' && c <= '9') v = c - '0';
        else if (c >= 'a' && c <= 'f') v = c - 'a' + 10;
        else if (c >= 'A' && c <= 'F') v = c - 'A' + 10;
        else return false;
        out = out << 4 | (uint32_t)v;
    }
    return true;
}

inline std::vector<uint32_t> hexParts(const std::string& s) {
    std::vector<uint32_t> out;
    size_t i = 0;
    while (i < s.size()) {
        while (i < s.size() && !isxdigit((unsigned char)s[i])) ++i;
        size_t b = i;
        while (i < s.size() && isxdigit((unsigned char)s[i])) ++i;
        uint32_t v;
        if (i > b && hexField(s, b, i, v)) out.push_back(v);
    }
    return out;
}

// Parses a guard against its cheat's code line. Empty result = the guard text is empty or malformed (no guard).
inline std::vector<Word> parse(const std::string& guard, const std::string& cheat) {
    std::vector<Word> words;
    std::vector<uint32_t> parts = hexParts(cheat);
    size_t i = 0;
    while (i < guard.size()) {
        size_t end = guard.find(',', i);
        if (end == std::string::npos) end = guard.size();
        size_t eq = guard.find('=', i);
        uint32_t a, v;
        if (eq == std::string::npos || eq > end || !hexField(guard, i, eq, a) || !hexField(guard, eq + 1, end, v)) return {};
        size_t digits = end - eq - 1;
        if (digits != 2 && digits != 4) return {};
        Word w{a & 0x00FFFFFF, (int)digits / 2, v, false, 0};
        if (w.size == 2 && (w.addr & 1)) return {};
        for (size_t p = 0; p + 1 < parts.size(); p += 2) {
            uint32_t t = parts[p] >> 24, ca = parts[p] & 0x00FFFFFF;
            int cs = (t == 0x80 || t == 0xA0) ? 1 : (t == 0x81 || t == 0xA1) ? 2 : 0;
            if (cs == w.size && ca == w.addr) { w.written = true; w.cheatVal = parts[p + 1] & (cs == 1 ? 0xFF : 0xFFFF); }
        }
        words.push_back(w);
        i = end + 1;
    }
    return words;
}

// RDRAM as mupen64plus keeps it: native 32-bit words (big-endian N64 bytes on a little-endian host).
inline bool read(const uint8_t* ram, size_t size, uint32_t addr, int bytes, uint32_t& out) {
    if (!ram || (size_t)addr + bytes > size) return false;
    if (bytes == 1) { out = ram[addr ^ 3]; return true; }
    out = (uint32_t)ram[(addr ^ 2) + 1] << 8 | ram[addr ^ 2];
    return true;
}

// True when every word passes. On a failure, *bad is the first failing word and *seen what RDRAM held.
inline bool check(const std::vector<Word>& words, const uint8_t* ram, size_t size, const Word** bad = nullptr, uint32_t* seen = nullptr) {
    for (const Word& w : words) {
        uint32_t v = 0;
        bool ok = read(ram, size, w.addr, w.size, v) && (v == w.want || (w.written && v == w.cheatVal));
        if (!ok) { if (bad) *bad = &w; if (seen) *seen = v; return false; }
    }
    return !words.empty();
}

} // namespace cheatguard
