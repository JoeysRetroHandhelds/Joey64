#pragma once

// At 98% speed every five seconds loses about 100 ms. Adding 10 ms of latency
// per window cannot replace those samples. Allow 1% for window boundaries,
// clock drift and brief stalls (59.5/60), using the game's own rate for PAL.
// N64_AUDIO_REFILL=<fraction> (dev): another limit; 0.975 was the one before.
constexpr bool audioCanRefill(int runs, double seconds, double fps, double least = 0.99) {
    return seconds > 0 && fps > 0 && runs >= seconds * fps * least;
}
