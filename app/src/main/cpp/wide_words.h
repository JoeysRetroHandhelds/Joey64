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
// word of memory (a stopped thread's PC and return address, return addresses on the stacks). Addresses the game runs from,
// [base] being that of the memory's first byte (KSEG0, or where the game's TLB puts its code: Perfect Dark), and multiples
// of 4: other data passes through the same range (a value of Rogue Squadron's, in a quarter of its frames). Reads all of
// the memory once, so only asked when the words are about to change.
inline bool wideBetween(const uint32_t* ram, size_t words, const std::vector<WideSpan>& spans, const uint32_t* regs, size_t nregs,
                        uint32_t base = 0x80000000u) {
    if (spans.empty()) return false;
    const auto in = [&](uint32_t v) {
        for (const auto& s : spans) {
            const uint32_t d = v - base - s.first;
            if (!(d & 3) && d <= s.last - s.first) return true;
        }
        return false;
    };
    for (size_t i = 0; i < nregs; ++i)
        if (in(regs[i])) return true;
    const uint32_t lo = base + spans.front().first, len = spans.back().last - spans.front().first; // (in order: wideSpans)
    for (size_t i = 0; i < words; i += 64) {
        const size_t end = i + 64 < words ? i + 64 : words;
        uint32_t near = 0;
        for (size_t k = i; k < end; ++k) near |= (uint32_t)(ram[k] - lo <= len);
        if (near)
            for (size_t k = i; k < end; ++k)
                if (in(ram[k])) return true;
    }
    return false;
}

// How long a save state waits for the game to leave a group: 10 frames of the game at most, counted for this request alone
// and only when a frame ran since the last look (going back in Rewind holds a picture for several looks). [still]: no frame
// is coming (paused, Rewind at its oldest moment, no window), so it doesn't wait. [ms]: since the save was asked for; a
// second ends the wait whatever the frames did, so a save is late, never refused.
struct SaveWait {
    int frames = 0;
    bool looked = false;
    uint32_t at = 0;
    bool hold(bool between, bool still, uint32_t framesRun, long long ms) {
        if (!between || still || ms >= 1000) return false;
        if (looked && framesRun != at && ++frames >= 10) return false;
        looked = true;
        at = framesRun;
        return true;
    }
};
