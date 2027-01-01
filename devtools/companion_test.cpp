// Checks app/src/main/cpp/companion.h (the page from the game: what is read from its memory, and when it may be shown).
//   g++ -std=c++17 -O1 -I app/src/main/cpp devtools/companion_test.cpp -o companion_test && ./companion_test
// (MSYS2's C:/msys64/mingw64/bin/g++ on Windows, or any host compiler.) Exit code 0 when every check passes.
#include <cstdint>
#include <cstdio>
#include <memory>
#include <string>
#include <thread>
#include <vector>

// As much of JNI as the header uses.
typedef int32_t jint;
typedef signed char jbyte;
typedef std::vector<jint>* jintArray;
typedef std::vector<jbyte>* jbyteArray;
struct JNIEnv {
    int GetArrayLength(jintArray a) { return int(a->size()); }
    void GetIntArrayRegion(jintArray a, int at, int n, jint* out) { std::copy(a->begin() + at, a->begin() + at + n, out); }
    bool ExceptionCheck() { return false; }
    void ExceptionClear() {}
    jintArray NewIntArray(size_t n) { return new std::vector<jint>(n); }
    jbyteArray NewByteArray(size_t n) { return new std::vector<jbyte>(n); }
    void SetIntArrayRegion(jintArray a, int at, size_t n, const jint* in) { std::copy(in, in + n, a->begin() + at); }
    void SetByteArrayRegion(jbyteArray a, int at, size_t n, const jbyte* in) { std::copy(in, in + n, a->begin() + at); }
};
#define LOGI(...) ((void)0)
#define LOGE(...) ((void)0)
#include "companion.h"

static int fails = 0, checks = 0;
static void check(bool ok, const char* name) {
    ++checks;
    if (!ok) ++fails;
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", name);
}

static JNIEnv env;
static std::vector<uint8_t> ram(companion::memory);
static unsigned waitCount = 0, waitAdds = 0;
static unsigned waits() { const unsigned n = waitCount; waitCount += waitAdds; return n; }
static int busy = 0;
static int drawing() { return busy; }
static void word(int at, int v) { std::memcpy(ram.data() + at, &v, 4); }

static std::vector<jint> row(std::vector<jint> r) { r.resize(companion::stride); return r; }
static std::vector<jint> value(int at, int least = 0, int most = 99) { return row({at, 4, least, most, 0, -1}); }
static std::vector<jint> plan(std::vector<std::vector<jint>> rows) {
    std::vector<jint> all;
    for (auto& r : rows) all.insert(all.end(), r.begin(), r.end());
    return all;
}
static bool offer(int token, std::vector<jint> p) { return companion::offer(&env, token, &p); }

// One pass of the frame loop: the epoch before the frame, something that happens in it, the read after it.
template <class F> static void frame(F during) {
    companion::take();
    const unsigned epoch = companion::active() ? companion::timeline.load() : 0;
    during();
    if (companion::active() && companion::visible) companion::sample(epoch, ram.data(), ram.size(), waits, drawing);
}
static void frame() { frame([] {}); }
static int shown(int token, size_t i = 0) { // -1: nothing to show
    std::unique_ptr<std::vector<jint>> v(companion::copy(&env, token));
    return v ? v->at(i) : -1;
}

int main() {
    // Off: nothing asked for, nothing counted, nothing read.
    const unsigned before = companion::timeline;
    companion::clear(); frame(); frame();
    check(!companion::active() && companion::timeline == before && companion::samples == 0, "off: no reads and no counting");
    check(shown(1) == -1, "off: nothing to show");

    word(0x100, 7);
    check(offer(1, value(0x100)), "a plan is taken");
    check(!companion::active(), "only by the game thread, at a frame");
    frame();
    check(companion::active() && companion::samples == 0, "not visible: not read");
    companion::show(1, true);
    frame(); check(shown(1) == -1, "one good read isn't shown");
    frame(); check(shown(1) == 7, "two are");
    check(shown(2) == -1, "another page's number gets nothing");

    // A load, a reset, a rewind, a pause and a new surface all call clear().
    companion::clear();
    check(shown(1) == -1, "after a load or reset nothing old is shown");
    word(0x100, 8);
    frame(); check(shown(1) == -1, "nor after one frame");
    frame(); check(shown(1) == 8, "then the new values");
    frame([] { companion::clear(); word(0x100, 9); });
    check(shown(1) == -1, "a load during the frame drops that frame");
    frame(); frame(); check(shown(1) == 9, "and it comes back");
    std::this_thread::sleep_for(std::chrono::milliseconds(550));
    check(shown(1) == -1, "a game that stands still isn't shown as if it ran");
    frame(); check(shown(1) == 9, "it goes on without a new start");

    word(0x100, 100);
    frame(); check(shown(1) == -1, "a value outside its range");
    word(0x100, 5); frame(); frame(); check(shown(1) == 5, "and back in it");

    // The other screen goes and comes back.
    companion::show(1, false);
    const unsigned reads = companion::samples;
    frame(); check(shown(1) == -1 && companion::samples == reads, "no window: not read");
    companion::show(1, true); frame(); frame(); check(shown(1) == 5, "the window is back");
    companion::show(3, false); check(shown(1) == 5, "a stranger can't hide it");

    // Given up, and another page in its place.
    word(0x200, 3);
    check(offer(2, value(0x200)), "another plan");
    companion::show(2, true);
    check(shown(2) == -1, "not before its first reads");
    frame(); frame(); check(shown(2) == 3 && shown(1) == -1, "the new page's values, the old one's no more");
    companion::offer(&env, 1, nullptr); frame(); check(shown(2) == 3, "the old page's end doesn't end the new one");
    companion::offer(&env, 2, nullptr); frame(); check(!companion::active() && shown(2) == -1, "its own does");

    // The game ends with its page up; the next one starts without.
    offer(3, value(0x100)); companion::show(3, true); frame(); frame();
    check(shown(3) == 5, "a page");
    companion::end();
    check(!companion::active() && !companion::visible && shown(3) == -1, "the game's end takes it");
    offer(4, value(0x100)); companion::end(); frame();
    check(!companion::active(), "a plan that came too late isn't the next game's");

    // The page before hands back late: the new one stays.
    offer(41, value(0x100)); companion::show(41, true); frame(); frame();
    offer(42, value(0x100)); companion::show(42, true);
    companion::show(41, false); companion::offer(&env, 41, nullptr);
    word(0x100, 5); frame(); frame();
    check(shown(42) == 5, "a page handed back late leaves the next one alone");

    // A scene that ended while the app was copying: the values start over, even when the next frame is right again.
    {
        const unsigned before = companion::timeline;
        word(0x100, 1000);
        std::unique_lock<std::mutex> held(companion::lock);
        std::thread([] { companion::sample(companion::timeline, ram.data(), ram.size(), waits, drawing); }).join();
        check(companion::timeline != before, "an ended scene behind the lock starts a new count");
    }
    word(0x100, 5); frame();
    check(shown(42) == -1, "one right frame after it isn't enough");
    frame(); check(shown(42) == 5, "two are");
    companion::end(); { const unsigned g = companion::generation; companion::end(); check(companion::generation == g, "no page: the end does nothing"); }

    // A read that made the CPU wait for the GPU, also when the read itself ends early or the app holds the lock: read
    // carefully from then on, which never touches closed memory. A wait even then ends the page for the play.
    static bool closed = false; static int carefulReads = 0;
    companion::guarded = [](void* out, const void* from, size_t n) { ++carefulReads; if (closed) return false; std::memcpy(out, from, n); return true; };
    for (int way = 0; way < 3; ++way) {
        offer(5 + way, value(0x100)); companion::show(5 + way, true); frame(); frame();
        check(carefulReads == 0 || way, "no careful read before a wait");
        const auto wait = [&] {
            waitAdds = 1;
            if (way == 2) {
                std::unique_lock<std::mutex> held(companion::lock);
                std::thread([] { if (companion::visible) companion::sample(companion::timeline, ram.data(), ram.size(), waits, drawing); }).join();
            } else frame();
            waitAdds = 0;
        };
        if (way == 1) word(0x100, 1000);
        wait();
        word(0x100, 5);
        check(!companion::disabled && companion::careful && shown(5 + way) == -1, way == 0 ? "a read that waits: nothing shown, careful from here" : way == 1 ? "also one that fails" : "also behind the lock");
        closed = true; frame(); frame(); frame();
        check(shown(5 + way) == -1, "closed memory: nothing");
        closed = false; frame(); frame();
        check(shown(5 + way) == 5, "open again: the page is back");
        closed = true; frame();
        check(shown(5 + way) == -1, "closed again: gone at once");
        closed = false; frame(); frame();
        wait(); frame(); frame();
        check(companion::disabled && shown(5 + way) == -1, "a wait all the same ends the page");
    }
    carefulReads = 0;
    offer(8, value(0x100)); companion::show(8, true); frame(); frame();
    check(shown(8) == 5, "the next page starts anew");
    check(carefulReads == 0, "and reads as usual");
    companion::giveUp("test"); frame(); frame();
    check(shown(8) == -1, "a state that didn't load ends it");

    // Pointers: followed only inside the game's memory.
    auto ptr = row({0x300, 4, 0, 99, 0, -1, 0, 0, 1, 0x10});
    for (auto [p, want, name] : {std::tuple<unsigned, int, const char*>{0x80000400u, 42, "a pointer"}, {0x807ffff8u, -1, "one past the end"},
             {0x00000400u, -1, "a null one"}, {0xffffffffu, -1, "a wild one"}, {0x80000401u, -1, "a crooked one"}}) {
        word(0x300, int(p)); word(0x410, 42);
        offer(9, ptr); companion::show(9, true); frame(); frame();
        check(shown(9) == want, name);
    }
    // A row that depends on another value stays inside it too, however wrong that value is.
    word(0x100, 0x7fffffff);
    offer(10, plan({row({0x100, 4, 0, int(0x7fffffff), 0, -1}), row({0x200, 4, 0, 99, 0, 0, 0, 0x7ffffffc})}));
    companion::show(10, true); frame(); frame();
    check(shown(10) == -1, "a huge index");

    // Plans that would leave the memory.
    check(!offer(11, value(companion::memory)), "past the end");
    check(!offer(11, value(-4)), "before the start");
    check(!offer(11, value(0x101)), "crooked");
    check(!offer(11, row({0x100, 3, 0, 1, 0, -1})), "a width of 3");
    check(!offer(11, row({0x100, 4, 0, 1, 0, 0, 0, 4})), "a row that depends on itself");
    check(!offer(11, plan({value(0x100), row({companion::memory - 4, 0, 8})})), "pictures past the end");
    check(offer(11, plan({value(0x100), row({0, 0, 96 * 1024})})), "picture bytes at the limit");
    check(!offer(11, plan({value(0x100), row({0, 0, 96 * 1024}), row({0, 0, 4})})), "too many pictures");
    check(!offer(11, plan({row({0, 0, 64})})), "pictures without a value");
    check(!offer(11, std::vector<jint>(companion::stride - 1)), "half a row");
    check(!offer(0, value(0x100)), "no number");

    // Pictures: once a scene, never while the GPU draws, and again when asked.
    word(0x100, 5); for (int i = 0; i < 64; ++i) ram[0x1000 + i] = uint8_t(i);
    offer(12, plan({value(0x100), row({0x1000, 0, 64})})); companion::show(12, true);
    busy = 1; frame(); frame();
    unsigned at = unsigned(shown(12, 1));
    std::unique_ptr<std::vector<jbyte>> art(companion::pictureCopy(&env, 12, at));
    check(shown(12) == 5 && !art, "none while the GPU draws");
    busy = 0; frame(); art.reset(companion::pictureCopy(&env, 12, at));
    check(art && art->size() == 64 && (*art)[63] == 63, "then the scene's");
    ram[0x1000] = 99; frame(); art.reset(companion::pictureCopy(&env, 12, at));
    check(art && (*art)[0] == 0, "copied once");
    companion::again(12, at); frame(); art.reset(companion::pictureCopy(&env, 12, at));
    check(art && (*art)[0] == 99, "again when asked");
    waitAdds = 1; frame(); waitAdds = 0; closed = true;
    frame(); frame(); at = unsigned(shown(12, 1)); check(shown(12) == -1, "pictures: nothing from closed memory");
    closed = false; frame(); frame(); frame(); at = unsigned(shown(12, 1)); art.reset(companion::pictureCopy(&env, 12, at));
    check(art && (*art)[63] == 63, "then the scene's, read carefully");
    companion::clear(); frame(); frame();
    art.reset(companion::pictureCopy(&env, 12, at)); check(!art, "not for a scene that is over");
    auto texture = row({0x200,0,64,0,0,0,0,0,2,24,-16});
    word(0x200,0x80000300u); word(0x318,0x80001010u);
    check(offer(12,plan({value(0x100),texture})), "relocatable texture");
    companion::show(12,true); frame(); frame(); frame();
    at = unsigned(shown(12,1)); art.reset(companion::pictureCopy(&env,12,at));
    check(art && (*art)[0] == 99 && (*art)[63] == 63, "texture follows two offsets");
    for (uint32_t ptr : {0u,0x80000008u,0x807ffff0u,0x80001011u}) {
        word(0x318,ptr); companion::again(12,at); frame();
        art.reset(companion::pictureCopy(&env,12,at));
        check(!art, "missing, unaligned or truncated texture");
    }
    texture[3] = 8;
    check(!offer(12,plan({value(0x100),texture})), "no stride with texture pointer");
    texture[3] = 0; texture[8] = companion::maxDepth + 1;
    check(!offer(12,plan({value(0x100),texture})), "texture depth limit");
    auto pairs = row({0x200,0,24,16,7,1,0,0,2,24,0});
    word(0x100,2); word(0x318,0x80001000u);
    check(offer(12,plan({value(0x100),pairs})), "counted coordinate pairs");
    companion::show(12,true); frame(); frame(); frame();
    at = unsigned(shown(12,1)); art.reset(companion::pictureCopy(&env,12,at));
    check(art && art->size()==24 && art->front()==99 && (*art)[15]==23 && (*art)[16]==0 && !art->back(),
          "strided pairs with zero padding");
    for (int count : {0,4,2}) {
        word(0x100,count);
        if (count==2) word(0x318,0x807ffff0u);
        companion::again(12,at); frame();
        art.reset(companion::pictureCopy(&env,12,at));
        check(!art, "empty, oversized or truncated array");
    }
    pairs[5]=2;
    check(!offer(12,plan({value(0x100),pairs})), "missing count field");
    pairs[5]=1; pairs[3]=0;
    check(!offer(12,plan({value(0x100),pairs})), "missing pair stride");
    // Pictures behind a pointer: wherever the game loaded them, and none for a pointer that leads out of its memory.
    const auto moved = [](int at, int length, int offset) { return row({at, 0, length, 0, 0, 0, 0, 0, 1, offset}); };
    word(0x100, 5); word(0x200, int(0x80003000u)); for (int i = 0; i < 16; ++i) { ram[0x3008 + i] = uint8_t(40 + i); ram[0x5008 + i] = uint8_t(80 + i); }
    check(offer(14, plan({value(0x100), moved(0x200, 16, 8)})), "pictures behind a pointer");
    companion::show(14, true); frame(); frame(); frame();
    art.reset(companion::pictureCopy(&env, 14, unsigned(shown(14, 1))));
    check(art && art->size() == 16 && (*art)[0] == 40 && (*art)[15] == 55, "pictures: where the pointer leads");
    word(0x200, int(0x80005000u)); companion::again(14, unsigned(shown(14, 1))); frame();
    art.reset(companion::pictureCopy(&env, 14, unsigned(shown(14, 1))));
    check(art && (*art)[0] == 80, "pictures: moved with the pointer");
    for (unsigned bad : {0u, 0x12345678u, 0x80800000u, 0x807ffff8u, 0x80003002u}) {
        word(0x200, int(bad)); companion::again(14, unsigned(shown(14, 1))); frame(); frame();
        art.reset(companion::pictureCopy(&env, 14, unsigned(shown(14, 1))));
        check(!art && shown(14) == 5, "pictures: none behind a bad pointer");
    }
    check(offer(14, plan({value(0x100), moved(companion::memory - 4, 64, 0)})), "a pointer at the end");
    check(!offer(14, plan({value(0x100), moved(companion::memory, 64, 0)})), "a pointer past the end");
    check(!offer(14, plan({value(0x100), row({0x200, 0, 64, 16, 0, 0, 0, 0, 1, 8})})), "no pointer with a step");
    check(!offer(14, plan({value(0x100), row({0x200, 0, 64, 0, 0, 0, 0, 0, companion::maxDepth + 1})})), "no endless pointers");
    auto flag = row({0x400,4,17,0,5,-1,0x404,23});
    auto tiles = row({0x800,0,131072,0,5});
    auto scene = row({0x200,0,4});
    check(!offer(13, plan({value(0x100),flag,row({0x800,0,540676,0,5})})), "title rejects oversized range");
    check(!offer(13, plan({value(0x100),flag,row({0x7ffffc,0,8,0,5})})), "title rejects range outside memory");
    check(!offer(13, plan({value(0x100),row({1,4,17,0,5,-1,0x404,23}),tiles})), "title rejects misaligned indicator");
    check(offer(13, plan({value(0x100),flag,scene,tiles})), "title and gameplay ranges accepted");
    word(0x400,17); word(0x404,23); word(0x100,150); word(0x800,35);
    companion::show(13,true);
    frame(); frame(); frame();
    at = unsigned(shown(13,2));
    art.reset(companion::pictureCopy(&env,13,at));
    check(shown(13,1)==1 && art && art->size()==131072 && art->front()==35, "title independent of absent gameplay");
    word(0x404,0); word(0x100,22); word(0x200,77);
    frame(); frame(); frame();
    art.reset(companion::pictureCopy(&env,13,at));
    check(!art, "no stale title on exit");
    art.reset(companion::pictureCopy(&env,13,shown(13,2)));
    check(shown(13)==22 && shown(13,1)==0 && art && art->size()==4 && art->front()==77, "gameplay range alone on exit");
    // A fixed plane still accepts only its two original addresses and publishes
    // exactly 4096 bytes followed by 1024 palette bytes on every frame.
    auto fixed = row({0x400,4,0,-1,4,-1,0x2000,0x4000,0,0x8000});
    check(offer(14,fixed), "fixed plane accepted");
    companion::show(14,true);
    for (int address : {0x2000,0x4000}) {
        word(0x400, int(0x80000000u + address));
        for (int i=0; i<4096; ++i) ram[address+i] = uint8_t(i*37+address/256);
        for (int i=0; i<1024; ++i) ram[0x8000+i] = uint8_t(i*5);
        frame(); frame();
        std::unique_ptr<std::vector<jint>> v(companion::copy(&env,14));
        check(v && v->size()==1283 && !std::memcmp(v->data()+2,ram.data()+address,4096) &&
            !std::memcmp(v->data()+1026,ram.data()+0x8000,1024), "fixed pixels and palette unchanged");
    }
    word(0x400,int(0x80003000u)); frame(); frame();
    check(shown(14)==-1, "fixed plane rejects intervening address");

    auto variable = fixed;
    variable[10]=2; variable[11]=3; variable[12]=4;
    auto dims = value(0x404,0,0x400040);
    auto other = value(0x408,0,0x400040);
    auto scale = row({0x40c,2,1,4,0,-1});
    check(!offer(15,plan({variable,dims,other})), "missing scale field rejected");
    check(offer(15,plan({variable,dims,other,scale})), "variable plane accepted");
    companion::show(15,true);
    word(0x404,0x300040); word(0x408,0x300040); word(0x40c,2<<16);
    word(0x2ff0,3072);
    for (int a=0x2ff4; a<0x3000; a+=4) word(a,int(0xbabefaceu));
    word(0x3000,42); word(0x3bfc,73); word(0x3c00,99);
    frame(); frame();
    check(shown(15,5)==42 && shown(15,772)==73 && shown(15,773)==0, "only the allocated pixels are copied");
    word(0x3000,41); frame();
    check(shown(15,5)==42, "variable plane rate limited");
    companion::stamp -= std::chrono::milliseconds(251);
    frame(); check(shown(15,5)==41, "next variable sample");
    word(0x408,0x400030); frame(); frame();
    check(shown(15)==-1, "inconsistent dimensions rejected");
    word(0x408,0x300040); word(0x2ff0,4096); frame(); frame();
    check(shown(15)==-1, "wrong allocation size rejected");
    word(0x2ff0,3072); word(0x40c,3<<16); frame(); frame();
    check(shown(15)==-1, "unknown scale rejected");
    word(0x40c,2<<16); word(0x400,int(0x80003004u)); frame(); frame();
    check(shown(15)==-1, "misaligned variable plane rejected");
    auto cells = row({0x400,4,int(0x80000000u),int(0x807fffffu),6,-1,1,16,0,4,8<<16,(8<<16)|4,12<<16,0});
    auto count = value(0x404,1,300);
    auto bad = cells;
    bad[6]=2;
    check(!offer(16,plan({count,bad})), "board count has to come first");
    bad = cells; bad[10]=16<<16;
    check(!offer(16,plan({count,bad})), "board link outside record");
    bad = cells; bad[11]++;
    check(!offer(16,plan({count,bad})), "unaligned board attribute");
    check(!offer(16,plan({count,cells,fixed})), "one plane only");
    check(offer(16,plan({count,cells})), "board accepted");
    companion::show(16,true);
    word(0x400,int(0x80001200u)); word(0x404,2);
    word(0x1200,11); word(0x1204,12); word(0x1208,int(0x80001500u)); word(0x120c,0);
    word(0x1210,21); word(0x1218,0); word(0x121c,0);
    word(0x1500,35); word(0x1504,36);
    frame(); frame();
    check(shown(16,3)==11 && shown(16,4)==12 && shown(16,5)==35 && shown(16,6)==36 &&
          shown(16,7)==0 && shown(16,9)==21, "board holds positions, empty cells and linked attributes");
    word(0x1208,0); frame();
    check(shown(16,5)==35, "board rate limited");
    companion::stamp -= std::chrono::milliseconds(101);
    frame(); check(shown(16,5)==0, "cleared occupant");
    word(0x404,1); frame();
    check(shown(16,9)==0, "shorter board clears its tail immediately");
    word(0x404,214); frame(); frame();
    check(shown(16)==-1, "oversized board rejected");
    word(0x404,1); word(0x1208,int(0x807ffffcu)); frame(); frame();
    check(shown(16)==-1, "linked attributes may not cross the end of memory");
    word(0x400,int(0x807ffffcu)); frame(); frame();
    check(shown(16)==-1, "board span bounded");
    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
