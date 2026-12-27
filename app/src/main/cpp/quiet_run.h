// Joey64: the stretch in which a game makes neither sound nor a new picture and doesn't look at the controllers.
//
// Super Mario 64 unpacks a level on the emulated processor and starts no sound for about 8 refreshes of it (0.13 s), Last
// Impact the same twice after a load. Paced to real time, those frames are waited for one by one while the sound queue
// (40 to 60 ms) runs dry: a break in the music that isn't the device's. Nobody can see or hear them, so the wait is left
// out: the frames take only their own work, the sound comes back that much sooner and the queue covers most of it. M64Plus
// FZ does the same by pacing on the sound alone.
//
// A game that shows a still picture for a while, or until a button is pressed, reads the controllers meanwhile, and nearly
// always goes on handing over sound, silent or not: it isn't hurried. One busy unpacking does neither.
//
// Two such frames in a row start it (a game at 30 fps may hand over two frames' sound at every other frame, with no picture
// in the frame between). At most `most` frames each time, and only after a good second with sound: a silent screen that is
// meant to stay up loses 0.2 s at the most, once.
#pragma once

struct QuietRun {
    int most = 12;      // frames without a wait at a time
    int silent = 0;     // frames in a row with no sound, no new picture and no controller read
    int sounding = 0;   // frames with sound since the last run
    int left = 0;       // frames without a wait this run may still have
    int runs = 0, skipped = 0;

    // After every frame at normal speed: true when the next one starts without a wait. awake: it made sound or read a controller.
    bool next(bool awake, bool sound, bool picture) {
        if (sound && sounding < 1000) ++sounding;
        if (awake || picture) { silent = 0; left = 0; return false; }
        if (++silent < 2) return false;
        if (silent == 2) {
            if (sounding < 60) return false;
            sounding = 0; left = most; ++runs;
        }
        if (left <= 0) return false;
        --left; ++skipped;
        return true;
    }
    void reset() { silent = 0; left = 0; }
};
