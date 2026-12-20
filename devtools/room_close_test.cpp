#include "room_close.h"
#include <cassert>
#include <cstdio>

int main() {
    using namespace std::chrono;
    const steady_clock::time_point start{};
    RoomClose c;
    assert(c.pollMs(100, start) == 100);
    c.sent(-1);
    c.begin(0b1110, start);
    c.sent(1);
    c.sent(2);
    c.sent(2);
    c.sent(2);
    c.left(3);
    assert(c.pollMs(100, start + milliseconds(15)) == 100);
    c.sent(1);
    assert(c.pollMs(100, start + milliseconds(16)) == 0);
    RoomClose silent;
    silent.begin(2, start);
    assert(silent.pollMs(1, start) == 1);
    assert(silent.pollMs(100, start + milliseconds(368)) == 32);
    assert(silent.pollMs(100, start + microseconds(399999)) == 1);
    assert(silent.pollMs(100, start + milliseconds(400)) == 0);
    RoomClose empty;
    empty.begin(0, start);
    assert(empty.pollMs(100, start) == 0);
    puts("Room close tests passed");
}
