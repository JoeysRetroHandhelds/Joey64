// RetroAchievements (plan Phase 7): rcheevos rc_client in the native host. Softcore only until
// RetroAchievements approves Joey64. The Kotlin side is com.joeysretro.joey64.achievements.RaBridge:
// it does the HTTP calls (rc_client hands it each request) and gets events as JSON.
#pragma once
#include <cstddef>
#include <cstdint>
#include <vector>

namespace Cheevos {
// After retro_load_game: the ROM as loaded (any byte order) for the RetroAchievements hash, and the
// core's RDRAM for the memory reads. Starts identifying the game if the user is signed in (or a
// sign-in is under way; rc_client waits for it).
// knownHash: a 64DD disk's hash (the whole file's MD5, from the library), used in place of hashing rom.
void gameLoaded(const uint8_t* rom, size_t romSize, uint8_t* ram, size_t ramSize, const char* knownHash = nullptr);
// mupen64plus-next has no RDRAM until its first retro_run: while waitingForRam(), the host gives it
// with ramReady after each frame, and the set loads then.
bool waitingForRam();
void ramReady(uint8_t* ram, size_t ramSize);
// When the game stops.
void gameUnloaded();
// On the emulation thread: after each retro_run, and about once a second while paused.
void doFrame();
void idle();
// After the core's retro_reset (the pause menu's Reset).
void reset();
// RetroAchievements Hardcore is on for this play (RaHardcore): no state loads, rewind, slow motion, frame
// advance or cheats.
bool hardcore();
// Hardcore was turned on mid-game: true once, and the host then restarts the game (core reset, then reset()).
bool takeReset();
// With a save state (on the emulation thread, after the core's serialize): the achievements'
// progress, RetroArch's ACHV block. Keeps pending state bytes until a set loads.
void captureProgress(std::vector<uint8_t>& out);
// After a save state loads: achievements carry on from the progress saved with it ([size] 0: a
// state without one, so they start over).
void stateLoaded(const uint8_t* progress, size_t size);
// The RetroAchievements hash of the last game loaded (32 hex digits), for logs and tests.
const char* lastHash();
}
