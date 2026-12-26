#pragma once
// Automatic widescreen's changes to a game's memory (NativeBridge.setWideCamera): words that belong together, and whether
// the game is between them. An instruction pair changed while a thread stands between its halves would run the first of
// one set and the second of the other: a wrong number, or a load from a wrong address.
#include <cstddef>
#include <cstdint>
#include <vector>

struct WideWord { uint32_t addr, own, wide; };          // offset in RDRAM, the game's own word, the wide one
struct WideSpan { uint32_t first, last; };              // offsets of a group's first and last word

// Words up to 0x60 bytes apart are one group; a word on its own can't be half changed. [words] in any order.
inline std::vector<WideSpan> wideSpans(const std::vector<WideWord>& words) {
    std::vector<uint32_t> a;
    for (const auto& w : words) {
        size_t i = a.size();
        a.push_back(w.addr);
        for (; i > 0 && a[i - 1] > w.addr; --i) a[i] = a[i - 1];
        a[i] = w.addr;
    }
    std::vector<WideSpan> out;
    for (size_t i = 0; i < a.size();) {
        size_t j = i;
        while (j + 1 < a.size() && a[j + 1] - a[j] <= 0x60) ++j;
        if (a[j] != a[i]) out.push_back({a[i], a[j]});
        i = j + 1;
    }
    return out;
}

// True when a place to go on from lies in a group: [regs] (the CPU's PC, return address and exception address), or any
// word of memory (a stopped thread's PC and return address, return addresses on the stacks). KSEG0 addresses, multiples of
// 4: other data passes through the same range (a value of Rogue Squadron's, in a quarter of its frames). Reads all of the
// memory, so only asked when the words are about to change.
inline bool wideBetween(const uint32_t* ram, size_t words, const std::vector<WideSpan>& spans, const uint32_t* regs, size_t nregs) {
    for (const auto& s : spans) {
        const uint32_t lo = 0x80000000u + s.first, len = (s.last - s.first) >> 2;
        const auto in = [lo, len](uint32_t v) { v -= lo; return (v >> 2 | v << 30) <= len; }; // (not a multiple of 4: past any length)
        for (size_t i = 0; i < nregs; ++i)
            if (in(regs[i])) return true;
        uint32_t hit = 0;
        for (size_t i = 0; i < words; ++i) hit |= (uint32_t)in(ram[i]);
        if (hit) return true;
    }
    return false;
}
