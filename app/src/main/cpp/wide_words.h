#pragma once
// Automatic widescreen's changes to a game's memory (NativeBridge.setWideCamera): words that belong together, and whether
// the game is between them. An instruction pair changed while a thread stands between its halves would run the first of
// one set and the second of the other: a wrong number, or a load from a wrong address.
#include <cstddef>
#include <cstdint>
#include <cstdlib>
#include <string>
#include <utility>
#include <vector>

struct WideWord { uint32_t addr, own, wide; };          // offset in RDRAM, the game's own word, the wide one
struct WideSpan { uint32_t first, last; };              // offsets of a group's first and last word

// Words up to 0x60 bytes apart are one group; a word on its own can't be half changed, and one that is only looked at (own and
// wide the same) isn't changed at all. [words] in any order.
inline std::vector<WideSpan> wideSpans(const std::vector<WideWord>& words) {
    std::vector<uint32_t> a;
    for (const auto& w : words) {
        if (w.own == w.wide) continue;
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

// The words of a set that are ours to put back: written here ([written], one flag a word) and still holding what was
// written. A game that loads its code again, or writes one of the words itself, changes some of a set and leaves the rest,
// so each word is told on its own; what the game wrote stays. A word changed to 0 is only ours beside a changed word that
// holds our value or the game's own (its code loaded again around ours, which has no 0 there): memory the game cleared
// holds 0 too. A set that changes a single word has nothing beside it to tell by: that word is only ours when it was written
// here and the words looked at with it still hold what they should. [ram]: words in the host's order, [bytes] of them.
struct WideSet {
    std::vector<WideWord> words;
    std::vector<WideSpan> spans;   // the ones among them that belong together
    std::vector<uint8_t> written;
    bool lone = false;             // one word is changed, the others are only looked at

    void set(std::vector<WideWord> w) {
        words = std::move(w);
        size_t changed = 0;
        for (const auto& x : words) changed += x.own != x.wide;
        lone = changed == 1;
        spans = wideSpans(words);
        written.assign(words.size(), 0);
    }
    bool fits(size_t bytes) const {
        for (const auto& w : words)
            if ((w.addr & 3) || (size_t)w.addr + 4 > bytes) return false;
        return !words.empty();
    }
    // Every word holds the game's own value: the only memory the wide ones are written to.
    bool allOwn(const uint32_t* ram) const {
        for (const auto& w : words)
            if (ram[w.addr >> 2] != w.own) return false;
        return true;
    }
    bool allWide(const uint32_t* ram) const {
        for (const auto& w : words)
            if (ram[w.addr >> 2] != w.wide) return false;
        return true;
    }
    bool ours(const uint32_t* ram, size_t i, bool whole) const {
        const WideWord& w = words[i];
        if (w.own == w.wide || ram[w.addr >> 2] != w.wide) return false;
        if (lone) return whole && written[i];
        if (whole) return true;    // a state taken with the wide words in (Rewind's), loaded before they were written here
        if (!written[i]) return false;
        if (w.wide) return true;
        for (size_t k = 0; k < words.size(); ++k) {
            const uint32_t far = words[k].addr > w.addr ? words[k].addr - w.addr : w.addr - words[k].addr;
            const uint32_t now = ram[words[k].addr >> 2];
            if (far && far <= 0x60 && written[k] && now && (now == words[k].wide || now == words[k].own)) return true;
        }
        return false;
    }
    bool anyOurs(const uint32_t* ram) const {
        const bool whole = allWide(ram);
        for (size_t i = 0; i < words.size(); ++i)
            if (ours(ram, i, whole)) return true;
        return false;
    }
    // The words' indices that [own] would change: all of them to the wide values, or ours back to the game's.
    std::vector<size_t> pick(const uint32_t* ram, bool own) const {
        std::vector<size_t> out;
        if (!own && !allOwn(ram)) return out;
        const bool whole = own && allWide(ram);
        for (size_t i = 0; i < words.size(); ++i)
            if (own ? ours(ram, i, whole) : true) out.push_back(i);
        return out;
    }
    void write(uint32_t* ram, const std::vector<size_t>& which, bool own) {
        for (size_t i : which) {
            ram[words[i].addr >> 2] = own ? words[i].own : words[i].wide;
            if (!own) written[i] = 1;
        }
    }
};

inline bool wideIn(uint32_t v, const std::vector<WideSpan>& spans, uint32_t base) {
    for (const auto& s : spans) {
        const uint32_t d = v - base - s.first;
        if (!(d & 3) && d <= s.last - s.first) return true;
    }
    return false;
}

// The CPU stands in a group: its PC, or the place an exception being handled goes back to ([status]: the CP0 Status
// register, EXL in bit 1; without an exception EPC is an old one). Never a leftover, so nothing is changed while it holds.
inline bool wideLive(const std::vector<WideSpan>& spans, uint32_t pc, uint32_t epc, uint32_t status, uint32_t base = 0x80000000u) {
    return wideIn(pc, spans, base) || ((status & 2) && wideIn(epc, spans, base));
}

// True when a place to go on from lies in a group: [regs] (the CPU's PC, return address and exception address), or any
// word of memory (a stopped thread's PC and return address, return addresses on the stacks). Addresses the game runs from,
// [base] being that of the memory's first byte (KSEG0, or where the game's TLB puts its code: Perfect Dark), and multiples
// of 4: other data passes through the same range (a value of Rogue Squadron's, in a quarter of its frames). Reads all of
// the memory once, so only asked when the words are about to change.
inline bool wideBetween(const uint32_t* ram, size_t words, const std::vector<WideSpan>& spans, const uint32_t* regs, size_t nregs,
                        uint32_t base = 0x80000000u) {
    if (spans.empty()) return false;
    for (size_t i = 0; i < nregs; ++i)
        if (wideIn(regs[i], spans, base)) return true;
    const uint32_t lo = base + spans.front().first, len = spans.back().last - spans.front().first; // (in order: wideSpans)
    for (size_t i = 0; i < words; i += 64) {
        const size_t end = i + 64 < words ? i + 64 : words;
        uint32_t near = 0;
        for (size_t k = i; k < end; ++k) near |= (uint32_t)(ram[k] - lo <= len);
        if (near)
            for (size_t k = i; k < end; ++k)
                if (wideIn(ram[k], spans, base)) return true;
    }
    return false;
}

// How long a change in play waits for the game to leave a group: 60 frames when only an address in memory or the return
// address says so, which may be an old one on a stack (a thread that hasn't moved by then isn't one that draws); as long
// as it takes while the CPU itself stands there ([live]), which doesn't count towards the 60. The words to the wide values and
// back to the game's own wait their own time. All of it in one value, so that frames run unseen can be undone in it too.
struct ChangeWait {
    int frames = 0;   // waited in all
    int old = 0;      // of them, those on such an address alone
    bool own = false; // the game's own words (wide camera or a pending code), or the wide ones
    int said = -1;    // what the signal said when a state was taken that went back since; -1: ask the core

    // Before each frame, with the core's signal: which words this frame is for.
    bool towards(bool signal, bool back = false) {
        if (said >= 0) { signal = said; said = -1; }
        // Only the camera signal comes from the saved frame. A code can be added or cancelled while paused.
        signal = signal || back;
        if (signal != own) { frames = old = 0; own = signal; }
        return own;
    }
    // To go back with a state taken now. The core's signal isn't in the state: the next frame gets the one from here.
    ChangeWait kept(bool signal) const {
        ChangeWait k = *this;
        if (k.said < 0) k.said = signal;
        return k;
    }
    void done() { frames = old = 0; }
    bool hold(bool live, bool between) {
        if (!live && (!between || old >= 60)) return false;
        if (!live) ++old;
        ++frames;
        return true;
    }
};

// A pause that lands in a group: up to 3 frames more run first, so a state saved while paused has its registers and its
// code from the same side. The game's thread has gone on by then; an old address on a stack still says so, hence the limit.
struct PauseSteps {
    int left = 3;
    bool step(bool between) {
        if (!between || !left) { left = 0; return false; }
        --left;
        return true;
    }
};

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

// True when one of [codes] (GameShark codes, "81234567 0001" with any separators, read as the core reads them) writes a byte
// of one of [words], whether its button is held or its condition true or not.
inline bool wideCoded(const std::vector<WideWord>& words, const std::vector<std::string>& codes) {
    auto hit = [&](uint32_t a) {
        for (const auto& w : words)
            if (w.addr >> 2 == (a & 0xFFFFFF) >> 2) return true;
        return false;
    };
    auto writes = [&](uint32_t a) {
        switch (a >> 24) {
            case 0x80: case 0x88: case 0xA0: case 0xA8: case 0xF0: return hit(a);
            case 0x81: case 0x89: case 0xA1: case 0xA9: case 0xF1: return hit(a ^ 2) || hit((a ^ 2) + 1);
            case 0xEE: return hit(0x318);
            default: return false;
        }
    };
    if (words.empty()) return false;
    for (const auto& line : codes) {
        std::vector<uint32_t> parts;
        for (size_t i = 0; i < line.size();) {
            const size_t end = line.find_first_not_of("0123456789abcdefABCDEF", i), n = (end == std::string::npos ? line.size() : end) - i;
            if (n) parts.push_back((uint32_t)strtoul(line.substr(i, n).c_str(), nullptr, 16));
            i += n ? n : 1;
        }
        const size_t codesIn = parts.size() / 2;
        for (size_t c = 0; c < codesIn; ++c) {
            const uint32_t a = parts[2 * c];
            if ((a & 0xFFFF0000) == 0x50000000 && c + 1 < codesIn) { // the next one, so many times, so far apart
                const uint32_t next = parts[2 * ++c];
                for (uint32_t k = 0; k < (a >> 8 & 0xFF); ++k)
                    if (writes(next + k * (a & 0xFF))) return true;
            } else if (writes(a)) return true;
        }
    }
    return false;
}

// A code that writes one of the words has them to itself. The core keeps what a code replaced and puts it back when the code
// is off, also in a state: that has to be the game's own value, never a wide one. So the words go back before the core gets
// the code, and stay the game's while it has it.
struct WideAside {
    bool aside = false; // the core has such a code: nothing is widened
    bool back = false;  // one waits: ours go back
    // New codes, [coded] with such a one among them, [ours]: words of ours are in. True when the core may have them; false:
    // ask again after the next frame. [now]: they can't wait (the game isn't running yet).
    bool take(bool coded, bool ours, bool now) {
        back = coded && ours && !now;
        if (back) return false;
        aside = coded;
        return true;
    }
};
