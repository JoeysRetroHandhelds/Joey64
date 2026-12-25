#include "../../main/cpp/audio_refill.h"
static_assert(!audioCanRefill(294, 5, 60), "NTSC 98%");
static_assert(!audioCanRefill(245, 5, 50), "PAL 98%");
static_assert(audioCanRefill(300, 5, 60), "NTSC full");
static_assert(audioCanRefill(250, 5, 50), "PAL full");
static_assert(audioCanRefill(297, 5, 60), "99% boundary");
static_assert(!audioCanRefill(296, 5, 60), "below 99%");
static_assert(audioCanRefill(595, 10, 60), "59.5 stutter");
static_assert(audioCanRefill(299, 5, 59.94), "fractional NTSC");
static_assert(!audioCanRefill(300, 5.11, 60), "long window");
static_assert(!audioCanRefill(300, 0, 60), "invalid duration");
static_assert(!audioCanRefill(300, 5, 0), "unknown rate");
