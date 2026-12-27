// Run-ahead's extra frames are taken back, but what they write to a disk or a Game Boy save stays, in memory and in its file,
// and so does what they tell the Voice Recognition Unit (its words, the microphone): such a game runs without. Only the loaded
// core knows it for certain, so what the app would have set had run-ahead been off (interpolation) is set here then.
#pragma once
#include <cstdlib>
#include <string>
#include <utility>
#include <vector>

using EnvList = std::vector<std::pair<std::string, std::string>>;

// Whether run-ahead was on and is off now. Before anything reads the switches: the frame loop, the sound's start, the picture's.
inline bool runAheadGate(bool ownFiles, bool voice, const EnvList& without) {
    if ((!ownFiles && !voice) || !getenv("N64_RUNAHEAD")) return false;
    unsetenv("N64_RUNAHEAD");
    for (const auto& [key, value] : without) setenv(key.c_str(), value.c_str(), 1);
    return true;
}
