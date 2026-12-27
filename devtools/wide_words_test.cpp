// PC test for app/src/main/cpp/wide_words.h. Build and run: zig c++ -std=c++17 -O2 devtools/wide_words_test.cpp -o t && ./t
#include "../app/src/main/cpp/wide_words.h"
#include <chrono>
#include <cstdio>

static int fails = 0, checks = 0;
#define CHECK(e) do { ++checks; if (!(e)) { ++fails; printf("FAIL line %d: %s\n", __LINE__, #e); } } while (0)

// A play with a code that changes part of a word, saved, then loaded with widescreen and cheats off: the words in memory then.
// The core's side as in its cheat.c: a word's first write keeps what was there, undoing puts those bytes back.
// [aside]: the host sets the words aside for such a code (WideAside). [early]: the code is there from the start. [busy]:
// frames the game stands in the words.
static std::vector<uint32_t> codedPlay(const std::vector<WideWord>& words, uint32_t addr, uint16_t value, bool aside, bool early, int busy) {
    struct { uint32_t orig = 0, last = 0, mask = 0; } kept;
    std::vector<uint32_t> m(0x400, 7);
    for (const auto& w : words) m[w.addr >> 2] = w.own;
    WideSet set; set.set(words);
    WideAside a; ChangeWait wait;
    char line[32]; snprintf(line, sizeof line, "81%06X %04X", addr, value);
    const bool coded = wideCoded(words, {line});
    bool given = false;
    for (int f = 0; f < 100; ++f) {
        const bool asked = early || f >= 5;
        if (asked && !given) {
            const bool ours = set.anyOurs(m.data());
            given = aside ? a.take(coded, ours, f == 0) : true;
            if (given && aside) CHECK(!set.anyOurs(m.data()));
        }
        if (!a.aside && !wait.hold(false, f >= 5 && f < 5 + busy)) { set.write(m.data(), set.pick(m.data(), a.back), a.back); wait = {}; }
        if (given) {
            uint32_t& w = m[addr >> 2];
            const uint32_t mask = addr & 2 ? 0xFFFF : 0xFFFF0000, v = (uint32_t)value << (addr & 2 ? 0 : 16);
            if ((w & mask) != v) {
                if (!kept.mask) kept.orig = kept.last = w;
                kept.last = (kept.last & ~mask) | v; kept.mask = mask;
                w = (w & ~mask) | v;
            }
        }
    }
    CHECK(given && kept.mask);
    const auto live = m;
    if (!a.aside) set.write(m.data(), set.pick(m.data(), true), true); // the state (serializeOwn)
    if (aside) CHECK(m == live);
    uint32_t& w = m[addr >> 2];
    if (!((w ^ kept.last) & kept.mask)) w = (w & ~kept.mask) | (kept.orig & kept.mask);
    return m;
}

int main() {
    // Rogue Squadron (USA): a float on its own, and the same two instructions in two places.
    const std::vector<WideWord> rogue = {{0x3A51C, 1, 2}, {0x1DE98, 1, 2}, {0x1DE9C, 1, 2}, {0x1E160, 1, 2}, {0x1E164, 1, 2}};
    auto s = wideSpans(rogue);
    CHECK(s.size() == 2);
    CHECK(s[0].first == 0x1DE98 && s[0].last == 0x1DE9C);
    CHECK(s[1].first == 0x1E160 && s[1].last == 0x1E164);
    // Doom 64: 0x48 bytes between two words of one group.
    s = wideSpans({{0x242DC, 1, 2}, {0x24284, 1, 2}, {0x24294, 1, 2}, {0x24680, 1, 2}, {0x24684, 1, 2}});
    CHECK(s.size() == 2 && s[0].first == 0x24284 && s[0].last == 0x242DC);
    CHECK(wideSpans({}).empty());
    CHECK(wideSpans({{0x59E48, 1, 2}}).empty());

    std::vector<uint32_t> ram(0x200000, 0x12345678);
    s = wideSpans(rogue);
    const uint32_t away[3] = {0x80001000, 0x8001DE94, 0x8001DEA0};
    CHECK(!wideBetween(ram.data(), ram.size(), s, away, 3));
    for (uint32_t pc : {0x8001DE98u, 0x8001DE9Cu, 0x8001E160u, 0x8001E164u}) {
        CHECK(wideBetween(ram.data(), ram.size(), s, &pc, 1));
        for (size_t at : {(size_t)0, (size_t)0x12347, ram.size() - 1}) {
            const uint32_t old = ram[at];
            ram[at] = pc;
            CHECK(wideBetween(ram.data(), ram.size(), s, away, 3));
            ram[at] = old;
        }
    }
    ram[5] = 0x0001DE9C; // not an address the CPU runs from
    ram[6] = 0x8001E15C; // just before the second pair
    ram[7] = 0x8001E168; // just after it
    for (uint32_t k = 1; k < 4; ++k) ram[8 + k] = 0x8001DE98 + k; // no place in code
    CHECK(!wideBetween(ram.data(), ram.size(), s, away, 3));
    CHECK(!wideBetween(ram.data(), ram.size(), {}, away, 3));
    // Perfect Dark: its code runs from 0x7F000000 on, at 0x220000 in memory.
    {
        const uint32_t base = 0x7F000000u - 0x220000u;
        const auto pd = wideSpans({{0x2D4D78, 1, 2}, {0x2D4D9C, 1, 2}, {0x37CCF4, 1, 2}, {0x37CD14, 1, 2}});
        CHECK(pd.size() == 2);
        for (uint32_t pc : {0x7F0B4D78u, 0x7F0B4D9Cu, 0x7F15CD00u}) {
            CHECK(wideBetween(ram.data(), ram.size(), pd, &pc, 1, base));
            CHECK(!wideBetween(ram.data(), ram.size(), pd, &pc, 1));
            ram[70] = pc;
            CHECK(wideBetween(ram.data(), ram.size(), pd, away, 3, base));
            ram[70] = 0x7F0B5000; // between the groups, in neither
            CHECK(!wideBetween(ram.data(), ram.size(), pd, away, 3, base));
        }
    }
    auto t = std::chrono::steady_clock::now();
    volatile int n = 0;
    for (int i = 0; i < 50; ++i) n = n + wideBetween(ram.data(), ram.size(), s, away, 3);
    printf("%.2f ms a look, 2 groups\n", std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t).count() / 50);
    // SaveWait: looks until the save goes. [step]: a frame of the game runs every so many looks (0: none).
    auto looks = [](int step, int clearAt, bool still, long long msALook) {
        SaveWait w;
        uint32_t frame = 100;
        for (int look = 1; look < 2000; ++look) {
            if (!w.hold(!clearAt || look < clearAt, still, frame, (look - 1) * msALook)) return look;
            if (step && look % step == 0) ++frame;
        }
        return 0;
    };
    CHECK(looks(1, 2, false, 16) == 2);   // the game is out of the group a frame later
    CHECK(looks(1, 0, false, 16) == 11);  // never out: 10 frames
    CHECK(looks(2, 0, false, 16) == 21);  // Rewind, a frame every other look: 10 frames still
    CHECK(looks(4, 5, false, 16) == 5);
    CHECK(looks(0, 0, true, 16) == 1);    // paused, Rewind at its oldest moment, no window: at once
    CHECK(looks(0, 0, false, 16) == 64);  // no frame for any other reason: a second
    CHECK(looks(4, 0, false, 40) == 26);  // slow frames: a second too
    CHECK(looks(1, 1, false, 16) == 1);   // not in a group: no wait
    { SaveWait timedOut; for (int i = 0; i < 9; ++i) CHECK(timedOut.hold(true, false, 7 + i, i)); }
    CHECK(looks(1, 0, false, 16) == 11);  // a request after one that timed out has its own 10
    // ChangeWait: a leftover address holds a change 60 frames, the CPU itself as long as it stands there.
    { ChangeWait w; int f = 0; while (w.hold(false, true)) ++f; CHECK(f == 60); }
    { ChangeWait w; for (int i = 0; i < 1000; ++i) CHECK(w.hold(true, true)); CHECK(!w.hold(false, false)); }
    { ChangeWait w; CHECK(!w.hold(false, false)); CHECK(w.frames == 0); }
    // The CPU's own frames don't use up the leftover address's 60.
    { ChangeWait w; for (int i = 0; i < 130; ++i) CHECK(w.hold(true, true)); int f = 0; while (w.hold(false, true)) ++f; CHECK(f == 60); CHECK(w.frames == 190); }
    { ChangeWait w; int f = 0; for (int i = 0; i < 120; ++i) { const bool live = i & 1; CHECK(w.hold(live, true)); f += !live; } CHECK(f == 60); CHECK(!w.hold(false, true)); CHECK(w.hold(true, true)); }
    // PauseSteps: a pause outside a group runs nothing, one inside goes on until it is out, 3 frames at most, and never again.
    { PauseSteps p; CHECK(!p.step(false)); CHECK(!p.step(true)); }
    for (int out = 1; out <= 6; ++out) {
        PauseSteps p; int f = 0;
        while (p.step(f < out)) ++f;
        CHECK(f == (out < 3 ? out : 3));
        CHECK(p.left == 0 && !p.step(true));
    }
    CHECK(wideLive(wideSpans(rogue), 0x8001DE9Cu, 0, 0));
    CHECK(!wideLive(wideSpans(rogue), 0x80001000u, 0x8001DE9Cu, 0xFF01)); // no exception: an old place
    CHECK(wideLive(wideSpans(rogue), 0x80000180u, 0x8001DE9Cu, 0xFF03));
    CHECK(wideLive(wideSpans({{0x2D4D78, 1, 2}, {0x2D4D9C, 1, 2}}), 0x7F0B4D9Cu, 0, 0, 0x7F000000u - 0x220000u));

    // WideSet: a save gives the game's own values whatever the game changed since, and puts back only what it took.
    {
        const std::vector<WideWord> words = {{0x100, 11, 21}, {0x104, 12, 0}, {0x108, 13, 0}, {0x10C, 14, 14}, {0x400, 15, 25}, {0x900, 16, 26}};
        const size_t bytes = 0x1000;
        auto fresh = [&] { std::vector<uint32_t> m(bytes / 4, 7); for (const auto& w : words) m[w.addr >> 2] = w.own; return m; };
        auto save = [&](WideSet& set, std::vector<uint32_t>& m) { // serializeOwn's three steps
            const auto took = set.pick(m.data(), true);
            set.write(m.data(), took, true);
            const std::vector<uint32_t> state = m;
            set.write(m.data(), took, false);
            return state;
        };
        const auto own = fresh();
        for (size_t hit = 0; hit <= words.size(); ++hit)
            for (uint32_t with : {0xDEADBEEFu, 0u, words[hit % words.size()].own}) {
                WideSet set; set.set(words);
                auto m = fresh();
                CHECK(set.fits(bytes));
                CHECK(!set.anyOurs(m.data()));
                set.write(m.data(), set.pick(m.data(), false), false);
                CHECK(set.allWide(m.data()));
                CHECK(set.pick(m.data(), false).empty());
                auto want = own;
                if (hit < words.size()) m[words[hit].addr >> 2] = want[words[hit].addr >> 2] = with;
                // The game writing 0 where ours is 0 can't be told from ours: its own instruction goes in the state.
                if (hit < words.size() && with == 0 && words[hit].wide == 0) want[words[hit].addr >> 2] = words[hit].own;
                const auto before = m;
                CHECK(save(set, m) == want);
                CHECK(m == before);
                // Back for good (the game's own wide mode): the same words, once
                set.write(m.data(), set.pick(m.data(), true), true);
                CHECK(m == want);
                CHECK(set.pick(m.data(), true).empty());
            }
        // Memory the game cleared: nothing of ours in it, the words changed to 0 included
        WideSet set; set.set(words);
        auto m = fresh();
        set.write(m.data(), set.pick(m.data(), false), false);
        for (auto& w : m) w = 0;
        CHECK(save(set, m) == std::vector<uint32_t>(bytes / 4, 0));
        // The game loads its code again around the two words changed to 0: the state gets its instructions there too, and the
        // words it loads or changes otherwise stay as they are. Rogue Squadron (USA) (Rev 1), whose ten words have two such.
        {
            const std::vector<WideWord> rev1 = {{0x17A5C, 0xC4820008, 0x3C013FE4}, {0x17A60, 0x46020102, 0x44811000}, {0x17A70, 0x3C018000, 0x46020102},
                {0x17CF0, 0x04410004, 0x46002103}, {0x17CF4, 0x46002103, 0x3C013FE4}, {0x17CF8, 0x3C018000, 0x44816000}, {0x17CFC, 0xD42008A8, 0},
                {0x17D00, 0x46203180, 0}, {0x17D34, 0x46020002, 0x460C0002}, {0x3161C, 0xC0800000, 0xC0AAAAAB}};
            std::vector<uint32_t> game(0x40000 / 4, 7);
            for (const auto& w : rev1) game[w.addr >> 2] = w.own;
            for (unsigned loaded = 0; loaded < 1024; ++loaded) { // every set of the ten loaded again
                WideSet rs; rs.set(rev1);
                auto r = game;
                rs.write(r.data(), rs.pick(r.data(), false), false);
                for (size_t i = 0; i < rev1.size(); ++i) if (loaded >> i & 1) r[rev1[i].addr >> 2] = rev1[i].own;
                const auto live = r;
                CHECK(save(rs, r) == game);
                CHECK(r == live);
            }
            // Cleared around them, or other code there: not told as ours
            for (uint32_t with : {0u, 0xDEADBEEFu}) {
                WideSet rs; rs.set(rev1);
                auto r = game;
                rs.write(r.data(), rs.pick(r.data(), false), false);
                for (size_t i = 3; i < 9; ++i) if (rev1[i].wide) r[rev1[i].addr >> 2] = with;
                auto want = game;
                for (size_t i = 3; i < 9; ++i) want[rev1[i].addr >> 2] = rev1[i].wide ? with : 0;
                CHECK(save(rs, r) == want);
            }
        }
        // One word that isn't the game's own: none is written
        for (const auto& w : words) { m = fresh(); m[w.addr >> 2] ^= 1; CHECK(set.pick(m.data(), false).empty()); }
        // Rewind's moment from a play, loaded where nothing was written yet: whole, so it is told
        WideSet later; later.set(words);
        m = fresh();
        for (const auto& w : words) m[w.addr >> 2] = w.wide;
        CHECK(save(later, m) == own);
        CHECK(!later.fits(0x900) && later.fits(0x904));
        WideSet odd; odd.set({{0x102, 1, 2}});
        CHECK(!odd.fits(bytes));
        WideSet none; none.set({});
        CHECK(!none.fits(bytes));
    }
    // A single changed word: the first half of a double (the wrestling games' ring posts) with its second half looked at, and an instruction (Turok 2)
    for (const uint32_t at : {0x03B0A8u, 0x04A808u, 0x0558C8u, 0x055828u, 0x055728u, 0x0A99C0u, 0x0ABC70u, 0x0ACBB8u}) {
        const bool ring = at < 0x80000;
        const uint32_t was = ring ? 0x3FF80000 : 0x3C0EFA36, now = ring ? 0x40000000 : 0x3C3EA2F3;
        std::vector<WideWord> w = {{at, was, now}};
        if (ring) w.push_back({at + 4, 0, 0});
        WideSet s; s.set(w);
        std::vector<uint32_t> m(0x100000, 7);
        const size_t i = at / 4;
        CHECK(s.fits(0x400000) && !s.fits(at + 3) && s.spans.empty());
        m[i] = was; m[i + 1] = 0x12345678; // another low half: another number, nothing is written
        CHECK(s.pick(m.data(), false).empty() == ring);
        m[i + 1] = 0; m[i] = now; // the wide value in a play that hasn't written it: the game's own
        CHECK(!s.anyOurs(m.data()) && s.pick(m.data(), true).empty() && s.pick(m.data(), false).empty());
        m[i] = was;
        s.write(m.data(), s.pick(m.data(), false), false);
        CHECK(m[i] == now && m[i + 1] == 0 && s.anyOurs(m.data()));
        const auto live = m; // a save, and on
        const auto took = s.pick(m.data(), true);
        s.write(m.data(), took, true);
        CHECK(m[i] == was && m[i + 1] == 0 && took.size() == 1);
        s.write(m.data(), took, false);
        CHECK(m == live);
        m[i + 1] = 0x12345678; // other data there since that has the same first half
        CHECK(s.anyOurs(m.data()) == !ring && s.pick(m.data(), true).empty() == ring);
        m[i] = m[i + 1] = 0;
        CHECK(!s.anyOurs(m.data()) && s.pick(m.data(), true).empty() && s.pick(m.data(), false).empty());
    }
    // Codes that write one of the words
    {
        const std::vector<WideWord> w = {{0x381C0, 1, 2}, {0x381C4, 1, 2}};
        for (const char* c : {"810381C0 0001", "810381C2 0001", "800381C7 0001", "810381c4+0001", "890381C4 0001", "D1000000 0001 810381C0 0001",
                              "F10381C0 0001", "A00381C5 0001", "810381BF 0001\n800381C0 0001", "50001004 0000 81038188 0001", "50000204 0000 810381BE 0001"})
            CHECK(wideCoded(w, {"80000000 0001", c}));
        for (const char* c : {"810381BE 0001", "810381C8 0001", "D10381C0 0001", "80100000 0001", "0381C0 0001", "810381C0", "50000E04 0000 81038188 0001",
                              "80100000 810381C0", "50001004 0000", "EE000000 0000"})
            CHECK(!wideCoded(w, {c}));
        CHECK(!wideCoded({}, {"810381C0 0001"}) && !wideCoded(w, {}));
        CHECK(wideCoded({{0x318, 1, 2}}, {"EE000000 0000"}));
    }
    // One that changes half of a word: after a state with it, loaded with both off, the game has its own words
    {
        const std::vector<std::vector<WideWord>> games = {{{0x1C0, 0x8E420050, 0x3C02C356}, {0x1C4, 0x8E430054, 0x44826000}},
            {{0x20C, 0x4234AC8F, 0x4270E614}, {0x210, 0x4234AC8F, 0x4270E614}}, {{0x59C, 0x3C013FAA, 0x3C013FE4}}};
        int left = 0;
        for (const auto& g : games) {
            std::vector<uint32_t> own(0x400, 7);
            for (const auto& w : g) own[w.addr >> 2] = w.own;
            for (const auto& w : g)
                for (uint32_t half : {0u, 2u})
                    for (int busy : {0, 1, 30, 90}) {
                        CHECK(codedPlay(g, w.addr + half, 0x1234, true, false, busy) == own);
                        CHECK(codedPlay(g, w.addr + half, 0x1234, true, true, busy) == own);
                        left += codedPlay(g, w.addr + half, 0x1234, false, false, busy) != own;
                    }
        }
        CHECK(left > 0); // (without it one stays wide)
    }
    printf("%d checks, %d failed\n", checks, fails);
    return fails != 0;
}
