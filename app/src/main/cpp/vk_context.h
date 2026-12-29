#pragma once
#define VK_USE_PLATFORM_ANDROID_KHR
#define VK_NO_PROTOTYPES // all calls go through pointers from the loaded driver (system or Turnip)
#include "framegen_hold.h"
#include "present_later_rule.h"
#include "screen_recover.h"
#include "pace_aside.h"
#include "pace_held.h"
#include "pace_lead.h"
#include <vulkan/vulkan.h>
#include <android/native_window.h>
#include <atomic>
#include <condition_variable>
#include <mutex>
#include <thread>
#include <string>
#include <vector>

#include "libretro.h"
#include "libretro_vulkan.h"
#include "vk_post.h"
#include "vk_look.h"
#include "vk_sharp.h"
#include "vk_hdr.h"
#include "libra.h"

// Vulkan frontend for libretro cores that render with RETRO_HW_CONTEXT_VULKAN (parallel-RDP).
// Owns the instance, surface and swapchain; the device comes from the core's negotiation
// interface when it offers one. Each frame the core's image is blitted (4:3 letterbox) into
// the acquired swapchain image. All calls except setWindow happen on the emulation thread.
namespace lsfg { class Session; }
class VkContext {
public:
    // Optional custom driver (e.g. Turnip) loaded through libadrenotools. Call before init.
    // Dirs end with '/'. Falls back to the system driver if loading fails.
    static void setCustomDriver(const char* driverDir, const char* libName, const char* hookDir,
                                const char* tmpDir);
    // Before init: create a throwaway instance with the system or the custom driver and report the
    // first GPU as "vendorID|apiMajor.minor|deviceName", or "" if there is none (a custom driver
    // that fails here is skipped by init, which then uses the system driver).
    static std::string probe(bool custom);
    // The driver a game start would use (the custom one set by setCustomDriver, else the system's): its
    // vkGetInstanceProcAddr, for the pipeline warm-up (NativeBridge.warmPipelines). Null when none loads.
    static PFN_vkGetInstanceProcAddr instanceProcAddr();
    static bool customDriver(); // the driver in use is a custom one (it loaded and probed)
    // Whether the driver init() will use has hostQueryReset (Vulkan 1.2 core or VK_EXT_host_query_reset), from the
    // probes: 1 yes, 0 no, -1 not probed. parallel-RDP's GPU timestamps need it (audit 0.2.13 S4).
    static int hostQueryReset();

    // Device + queue. negotiation may be null (frontend picks the device).
    bool init(const retro_hw_render_context_negotiation_interface_vulkan* negotiation);
    void attachWindow(ANativeWindow* win); // nullptr detaches (swapchain + surface destroyed)
    void resizeSwapchain();                // rebuild at the window's current size
    // The size Android's surfaceChanged gave (Fold 8 cover screen 2026-12-07: turned, the driver's currentExtent
    // sometimes still had the old orientation's size, so the swapchain was built at it and stretched to the screen).
    void wantSize(int w, int h) { wantW_ = w > 0 ? (uint32_t)w : 0; wantH_ = h > 0 ? (uint32_t)h : 0; }
    // A swapchain whose size isn't the one Android gave: the run loop rebuilds it.
    bool sizeOff() const {
        const uint32_t w = wantW_, h = wantH_;
        // Not again for a size already tried that came out different (outside the surface's min/max extent: release
        // audit 0.2.14, finding 5, it would be rebuilt every 100 ms for the whole play).
        return swapchain_ != VK_NULL_HANDLE && w && h && (fullExtent_.width != w || fullExtent_.height != h) &&
               !(triedW_ == w && triedH_ == h);
    }
    // Last displayed mode for THIS GAME. Black frames (-1) and interpolation (60/120) are exclusive.
    int videoStats() const { return videoStats_.load(std::memory_order_relaxed); }
    bool hasWindow() const { return swapchain_ != VK_NULL_HANDLE; }
    // A window without a swapchain (its create failed) or whose surface was lost: the run loop calls retrySwapchain
    // every 250 ms, or for a lost surface attaches the window again (code audit 3, p5 L1). Before, the screen stayed
    // black until the next surface change.
    bool needsSwapchain() const { return surface_ != VK_NULL_HANDLE && swapchain_ == VK_NULL_HANDLE && !lost_; }
    bool surfaceLost() const { return surfaceLost_; }
    void retrySwapchain();
    bool waitIdle();                       // vkDeviceWaitIdle under queueMutex_ (never call holding it); false: the GPU is lost
    uint32_t swapBuilds() const { return swapBuilds_; } // swapchains made
    uint64_t refreshNs() const { return refreshNs_; } // panel refresh period (display timing), 0 = unknown
#ifdef JOEY64_LS_PILOT
    unsigned beginInterpolation(bool show);
    using LsFeatures = int (*)(VkDevice, int);
    void setLsFeatures(LsFeatures query) { lsFeatures_ = query; }
    void invalidateGeneration() { lsReset_.store(true); }
    void stageInterpolation(const retro_vulkan_image* extra, unsigned mask);
    // N64_INTERP_NOHOLD=1: the next picture as soon as the game has drawn it, so the real ones are never held back.
    bool wantsNextPicture() const;
    void offerNextPicture(const retro_vulkan_image* next, unsigned state);
#endif
    // Timed pacing pacing frames: the display grid paces them, not audio. paceFrame's own test: at one refresh a frame
    // (a 60 Hz panel, PAL on 60/120 Hz) or uncapped it returns at once and audio paces (release audit 0.2.7: the drain
    // then ran the game and its sound 1% fast for the rest of the play)
    bool timedPacing() const { return swapMode_ == 2 && (swapInterval_ >= 2 || timed1_) && !unthrottled_ && refreshNs_; }

    // How long this frame waited for the audio and the speed cap before beginFrame (pace_held.h); 0 = nothing held it.
    void setHeldMs(double ms) { heldMs_ = ms; }

    // Around retro_run: acquire a swapchain image (= sync index) and present it afterwards.
    // endFrame re-presents the last image if the core produced no new one.
    // show = false (fast-forward frame skip): the core's work is submitted but nothing is presented.
    bool beginFrame(bool show = true);
    // Run-ahead (audit 2026-12-08, R1): timed pacing's sleep before the real frame, whose input poll is the one the shown
    // picture answers; the next shown beginFrame then doesn't pace again. dropPaceAhead: no shown frame came after it.
    void paceAhead();
    void dropPaceAhead() { pacedAhead_ = false; }
    // Timed pacing's sleeps since the last call (ms): beginFrame sleeps there, so the host takes them out of the frame's
    // work (2026-11-22: Smash on the Thor showed Frame 16.5 ms; every 120 Hz timed frame read about one frame).
    double takePacedMs() { double ms = pacedNs_ / 1e6; pacedNs_ = 0; return ms; }
    void endFrame();
    void videoRefresh(const void* data, unsigned w, unsigned h); // from retro_video_refresh
    // Paused: shows the last picture again (the in-game Picture panel changed how it is drawn).
    // False: it didn't get there (no window, or it went meanwhile).
    bool showAgain(bool paused = false);
    // A copy of the picture on screen, for frames run unseen while paused: each hands over its own picture (setImage) and the core
    // uses its images again. keptPictureBack: the copy is the last picture again, for showAgain and capture, until the core's next.
    bool keepPicture();
    bool keptPictureBack();
    void dropKeptPicture(); // lets go of the copy: now, or if it is the picture now, once the core's next is on screen
    void showBlack(); // one black picture: the game is about to leave this window
    void showPaused(); // with black frame insertion on: the picture again, with no black frame after it
    // Fast-forward: present without vsync. Applied (swapchain rebuilt) at the next beginFrame.
    void setUnthrottled(bool on) { wantUnthrottled_ = on; }
    // Netplay catch-up without a swapchain rebuild (N64_CATCHUP_KEEPSWAP=0: rebuild it): timed pacing steps aside,
    // the present mode stays FIFO, so the speed cap alone sets the pace.
    void setPaceOff(bool on) { paceOff_ = on; }
    // Rebuilds for setUnthrottled since the last call and what they took (the idle wait, the old one's end, the new one).
    int takeModeRebuilds(double* ms) { *ms = modeRebuildNs_ / 1e6; const int n = modeRebuilds_; modeRebuilds_ = 0; modeRebuildNs_ = 0; return n; }
    void setSlowed(bool on) { slowed_ = on; } // slow motion: no black frame insertion (endFrame)
    // The GPU stopped answering: a submit failed, VK_ERROR_DEVICE_LOST, or a frame's work wasn't done in 5 s (code audit
    // 3, M12: the next frame waited for its fence for good, then the main thread's stop for the emulation thread).
    // beginFrame then refuses every frame; the host stops the game.
    bool lost() const { return lost_; }
    // The core just handed over a picture (emulation thread, inside retro_run).
    void (*onImage)() = nullptr;
    // The core gave up on the GPU in one of its own waits or submits (joey64_rdp_gpu_lost): the same end.
    // For the note about a lost GPU: every submit of ours ('p' a picture to the screen, 's' a frame that isn't shown) told to
    // the core's ring (joey64_gpu_note_submit; null in an older core), what gave the GPU up, and the driver's name.
    void (*noteSubmit)(char kind, int result) = nullptr;
    const char* lostWhat() const { return lostWhat_; }
    int lostResult() const { return lostResult_; }
    const std::string& driverText() const { return driverText_; }
    // A call into the driver that shows a picture never came back (screen_call.h): the same end. Any thread.
    void screenLost(const char* what) { markLost(what, VK_TIMEOUT); }
    void coreLost(int why) { markLost(why == 1 ? "the core's submit was refused" : "the core's GPU work wasn't done in 5 s", VK_ERROR_DEVICE_LOST); }
    // The game's frame rate (60, or 50 for PAL), for the swap interval on fast screens.
    void setContentRate(double fps) { contentHz_ = fps; }
    // Sharp display: scale the core's image up by whole numbers with nearest filtering first, then
    // linearly to the screen (sharp-bilinear), instead of one linear scale. Pixels keep crisp edges
    // without the uneven widths of plain nearest. Can be switched while running.
    void setSharp(bool on) { sharp_ = on; }
    // Fast-forward below the chosen resolution draws with Sharp pixels' blit (2026-11-14), so the 1x or 2x
    // picture stays crisp instead of a soft stretch.
    void setFfSharp(bool on) { ffSharp_ = on; }
    // Android's compositor deadline in microseconds (MainActivity's PaceDeadline: the Choreographer frame timeline's
    // expected presentation minus its deadline on API 33+, else Display.getPresentationDeadlineNanos minus 1 ms); 0 not
    // known. Only N64_PACE_DEADLINE=1 uses it (paceFrame). Any thread.
    void setPaceDeadlineUs(int us) { paceDeadlineUs_ = us; }
    // The last picture the core handed over, at its own size, as top-down RGBA8 (screenshots, state
    // pictures). Between frames on the emulation thread only; waits for the GPU. False if there's none.
    bool capture(std::vector<uint8_t>& rgba, unsigned& w, unsigned& h, VkImage generated = VK_NULL_HANDLE);

    // Latency (VK_GOOGLE_display_timing, when the driver has it): notePoll() at each input poll;
    // takeLatency() returns the mean and max ms from the last poll before a present to that image
    // reaching the display, over the frames reported since the previous call. False if unknown.
    void notePoll(int64_t ns) { pollNs_ = ns; }
    // uneven: consecutive frames whose display times were not ~16.7 ms apart (judder).
    bool takeLatency(double& meanMs, double& maxMs, int& uneven);
    // Cadence since the last call: how many refreshes each frame stayed on screen (1/2/3/4+; 2 is
    // even at 60 fps on 120 Hz) and the mean/sd of the time between our present calls. "" if unknown.
    std::string takeCadence();

    const retro_hw_render_interface_vulkan* iface() const { return &iface_; }
    // All the time spent in waitFrameFence (our frame fences: the core's wait_sync_index and beginFrame), in ns;
    // the core's joey64_rdp_wait_ns doesn't count these, so the stats line adds it to "GPU".
    uint64_t fenceWaitNs() const { return fenceWaitNs_.load(std::memory_order_relaxed); }
    /** Interpolation in this play, for the game screen: bits 0-1 why it is off (0 on, 1 refreshes not filled, 2 the game fell behind, 3 the GPU can't run it),
     *  bits 4-5 why 120 became 60 (FramegenFill::Why), bit 8 it has run at 120,
     *  bit 9 the GPU was too busy for every picture at some time. */
    unsigned interpolationState() const { return interpState_.load(std::memory_order_relaxed); }
    // Game thread: generated pictures are wanted for this frame at normal speed; and what was seen of the game's speed so far doesn't count.
    bool framegenOn() const { return (interpEnabled_ || lsRequested_) && !unthrottled_ && !slowed_; }
    void framegenFresh() { fill_.late = fill_.frames = 0; fill_.last = 0; }
    void interpolationGpuFull() { gpuFull_ = true; }
    /** What the core runs at of the rate it was given: 60 of 120 in a game whose real pictures wait. */
    void interpolationRate(unsigned asked, unsigned used);
    /** maxComputeWorkGroupInvocations as the last probe of the system or the custom driver reported it (0: none). */
    static uint32_t computeGroupLimit(bool custom);
    /** Failed swapchain creates in a row, 0 once one is made. */
    uint32_t swapchainFails() const { return swapFails_.load(std::memory_order_relaxed); }
    // All the time in present()'s submit + vkQueuePresentKHR, in ns. The core presents from inside retro_run
    // (video_refresh), so the stats line moves this out of "emulation" into "present" (the RG 55G1 waits 10-13 ms here).
    uint64_t presentNs() const { return presentNs_.load(std::memory_order_relaxed); }
    // Emulation thread, before a frame's present: pictures go to the present thread from the next one on, or no longer (what is
    // still there is waited for at the next acquire).
    void setPairLater(bool on) { pairLater_ = on; }
    void setPresentLater(bool on) { laterOn_ = on; laterAhead_.reset(); }
    uint64_t laterWorkNs() const { return laterWorkNs_.load(std::memory_order_relaxed); } // the thread's waits for the GPU and its calls
    // At most this many frames in flight in this game (0 = no cap) where N64_FRAMES_IN_FLIGHT is unset. Set before the
    // emulation thread starts.
    void setGameFlightCap(int n) { gameFlightCap_ = n; }
    // N64_FRAMES_IN_FLIGHT or the game's own (beginFrame's cap): the value in force (0 = off) and, since the last call,
    // how many frame starts it held and for how long. Emulation thread only.
    int takeFlightCap(uint32_t& blocks, double& ms) {
        blocks = capBlocks_; ms = capNs_ / 1e6; capBlocks_ = 0; capNs_ = 0;
        return capN_;
    }
    void destroy();

private:
    void markLost(const char* what, VkResult r);
    const char* lostWhat_ = "";
    int lostResult_ = 0;
    std::string driverText_;
    bool waitFrameFence(uint32_t i);
    std::atomic<bool> lost_{false}, losing_{false};
    std::atomic<uint64_t> fenceWaitNs_{0};
    std::atomic<uint64_t> presentNs_{0};
    bool createSwapchain();
    void startSwapchain();
    void destroySwapchain();
    void loseSurface(const char* where);
    uint32_t swapBuilds_ = 0;
    bool rebuildSwapchain();
    void recoverScreen(const char* where, int r);
    screenrecover::Backoff recover_;
    std::atomic<int> laterFailed_{0};          // the present thread's result for presentlater::Result::Recover
    bool surfaceLost_ = false;
    // Failed creates in a row (their log lines are thinned out); read by the game screen (swapchainFails) to give up on
    // a picked driver whose swapchain never comes.
    std::atomic<uint32_t> swapFails_{0};
    void present(bool newImage);
    bool acquireImage();
    void submitSkipped(bool newImage);

    // retro_hw_render_interface_vulkan callbacks (handle = this)
    static void setImage(void*, const retro_vulkan_image*, uint32_t, const VkSemaphore*, uint32_t);
    static uint32_t getSyncIndex(void*);
    static uint32_t getSyncIndexMask(void*);
    static void setCommandBuffers(void*, uint32_t, const VkCommandBuffer*);
    static void waitSyncIndex(void*);
    static void lockQueue(void*);
    static void unlockQueue(void*);
    static void setSignalSemaphore(void*, VkSemaphore);

    bool loadLibrary();
    void* lib_ = nullptr;
    PFN_vkGetInstanceProcAddr gipa_ = nullptr;
    retro_hw_render_interface_vulkan iface_{};
    const retro_hw_render_context_negotiation_interface_vulkan* negotiation_ = nullptr;

    VkInstance instance_ = VK_NULL_HANDLE;
    VkPhysicalDevice gpu_ = VK_NULL_HANDLE;
    VkDevice device_ = VK_NULL_HANDLE;
    bool ownDevice_ = false;
    VkQueue queue_ = VK_NULL_HANDLE;
    uint32_t queueFamily_ = 0;
    std::mutex queueMutex_;
    // setPresentLater: vkQueuePresentKHR is called by a thread of its own once the picture's fence has signalled,
    // so a driver that keeps the caller until the GPU is done (Mali) doesn't hold the emulation. One picture at most.
    struct LaterPresent { uint32_t image = 0, fence = 0, id = 0; uint64_t desired = 0; };
    void presentLater(const LaterPresent& p);
    void laterLoop();
    bool laterDone();       // waits until the picture handed over has been presented; false: the GPU is lost
    bool laterLost();       // the GPU is lost, as far as is known without waiting
    static presentlater::Result laterResult(VkResult r);
    void laterStop();
    bool pairLater_ = false; // only the second picture of a 120 Hz pair
    bool laterOn_ = false; // emulation thread, like the next two
    presentlater::Ahead laterAhead_;
    int64_t laterWaited_ = 0; // before a frame, for the picture handed over last
    void laterWaitAhead();
    std::atomic<uint64_t> laterWorkNs_{0};
    std::thread laterThread_;
    std::mutex laterMutex_;
    std::condition_variable laterCv_;
    LaterPresent later_;
    bool laterBusy_ = false, laterQuit_ = false;
    presentlater::Results laterResults_; // under laterMutex_, like the next two
    const char* laterWhat_ = "";
    VkResult laterLostResult_ = VK_SUCCESS;
    int laterN_ = 0;
    int64_t laterHeldNs_ = 0, laterFrontNs_ = 0, laterGpuNs_ = 0, laterCallNs_ = 0;
    VkCommandPool pool_ = VK_NULL_HANDLE;

    ANativeWindow* window_ = nullptr;
    VkSurfaceKHR surface_ = VK_NULL_HANDLE;
    VkSwapchainKHR swapchain_ = VK_NULL_HANDLE;
    VkExtent2D extent_{};
    VkExtent2D fullExtent_{}; // the window's size; extent_ is smaller only with the dev switch N64_SWAP_SCALE
    std::atomic<uint32_t> wantW_{0}, wantH_{0}; // wantSize's, 0 = not known
    std::atomic<uint32_t> triedW_{0}, triedH_{0}; // a wanted size built once and clamped to another
    std::vector<VkImage> images_;
    // Frames in flight = the core's sync indices. Fixed for the device's lifetime, since the core
    // sizes per-frame resources from the mask: swapchain rebuilds (fast-forward switches to
    // mailbox, which can return a different image count) must not change it.
    static constexpr uint32_t kSyncFrames = 3;
    VkCommandBuffer frameCmds_[kSyncFrames] = {};
#ifdef JOEY64_LS_PILOT
    VkCommandBuffer lsCmds_[kSyncFrames] = {};   // the next generated picture, submitted after the frame's own work
#endif
    VkFence frameFences_[kSyncFrames] = {};
    uint32_t sync_ = 0;
    int prevPresentSync_ = -1; // the sync index present() last submitted (N64_PRESENT_PREWAIT)
    int gameFlightCap_ = 0;    // setGameFlightCap
    int capN_ = 0;             // the cap in force (1-3), 0 = off
    uint32_t capBlocks_ = 0;   // frame starts the cap held since takeFlightCap
    uint64_t capNs_ = 0;       // and the time they waited
    // Per swapchain image: render-done semaphore (waited on by present).
    std::vector<VkSemaphore> renderDone_;
    // Acquire semaphores rotate independently of the image index.
    std::vector<VkSemaphore> acquireSems_;
    uint32_t acquireSlot_ = 0;
    VkSemaphore currentAcquire_ = VK_NULL_HANDLE;
    uint32_t index_ = 0;
    bool acquired_ = false, presented_ = false, skip_ = false;
    // Default (N64_SKIP_DUPES=0 turns it off): frames start without a swapchain image; present acquires one only for a new frame
    // (or repaint_: the last image must go on a new swapchain), so repeat frames aren't presented.
    bool skipDupes_ = false, needAcquire_ = false, repaint_ = true;
    // skipDupesWanted_: N64_SKIP_DUPES; bfiOn_: black frame insertion as the frames last saw it. BFI presents every
    // refresh, so skipDupes_ = skipDupesWanted_ && !bfiOn_, followed at each frame start (Game settings turns it on and off live).
    bool skipDupesWanted_ = false, bfiOn_ = false;
    bool slowed_ = false;
    bool pausedShow_ = false; // showAgain(true): the paused picture, no black frames after it
    bool timedSent_ = false; // a present carried a desired time: later ones without one send AUTO (present())
    bool black_ = false; // this present is black frame insertion's black refresh
    uint32_t bfiRepeat_ = 0; // black frame insertion with timed pacing: the k-th black refresh after the picture (paceFrame)
    uint64_t picTargetNs_ = 0; // this frame's picture slot (paceFrame), 0 when it had none
    // N64_EARLY_ACQUIRE=<n> (default 30 on Mali, set by MainActivity; off elsewhere): with skipDupes_, once n frames in a row were new images the next one acquires
    // at frame start like the plain path, so a blocking acquire waits before the input poll (games that draw every
    // refresh, e.g. Smash on the Flip: poll->display 58 ms skipping vs 40 ms not). A repeat ends the streak.
    int earlyAcquire_ = 0;
    int newStreak_ = 0;
    std::atomic<bool> wantUnthrottled_{false};
    bool unthrottled_ = false;

    // Display timing: poll time per present ID (ring), sums since the last takeLatency().
    PFN_vkGetPastPresentationTimingGOOGLE getPastTiming_ = nullptr;
    // Swap interval: presents per game frame, so each frame stays up the same number of refreshes
    // (2 on a 120 Hz screen). Vulkan has no swap interval; like RetroArch, we present the frame again.
    PFN_vkGetRefreshCycleDurationGOOGLE getRefreshCycle_ = nullptr;
    double contentHz_ = 60.0;
    // N64_PACE_FRAC=1 (dev, Run 3 row 3): timed pacing on a screen that isn't a whole multiple of the game's rate (PAL 50 fps
    // on 120 Hz): each frame aims at the refresh nearest an ideal clock of the game's frame period (2,2,3,2,3 at 120 Hz).
    bool fracTimed_ = false;
    int modeRebuilds_ = 0;
    int64_t modeRebuildNs_ = 0;
    bool paceOff_ = false;
    uint64_t fracIdealNs_ = 0;
    uint32_t swapInterval_ = 1;
    void updateSwapInterval();
    // N64_SWAP_INTERVAL: 1 = present each frame swapInterval_ times; 2 = timed pacing: present
    // once, asking for a display time (VK_GOOGLE_display_timing) on a fixed grid of every
    // swapInterval_-th refresh, and start each frame just early enough to make its slot.
    int swapMode_ = 0;
    // 60 Hz timed pacing (the default since 2026-11-30, N64_PACE60=0 off): timed pacing at swap interval 1 (a screen within
    // 1% of the game's rate, repeats skipped); see updateSwapInterval. Stepped aside while the game runs behind (paceFrame).
    bool timed1_ = false;
    std::atomic<int> paceDeadlineUs_{0}; // setPaceDeadlineUs
    int paceDeadlineLogged_ = -1;        // paceFrame: the floor last logged with N64_PACE_DEADLINE=1
    int paceAdaptiveLogged_ = 0;         // paceFrame: -2 once "N64_PACE_ADAPTIVE on, but the screen is 65 Hz or more" is logged
    std::atomic<bool> paceAdaptiveOn_{false}; // N64_PACE_ADAPTIVE=1 in effect (paceFrame sets it, collectTiming reads it)
    pacelead::Adaptive adapt_;           // its extra lead, hold and counts (timingMutex_)
    pacelead::LateTally adaptLate_;      // missed frames by the late test's reason, for the 5 s line (timingMutex_)
    std::atomic<bool> paceCadence_{false}; // N64_PACE_ADAPTIVE=2: slips against the cadence slot can grow the lead too
    pacelead::CadenceSlip cadSlip_;      // its cadence and slip counts (timingMutex_)
    int64_t adaptLogNs_ = 0;             // paceFrame: the last 5 s adaptive lead line
    bool pace60Want_ = false;
    paceaside::Rule pace60Rule_; // 60 Hz timed pacing: aside while the game runs behind
    uint64_t refreshNs_ = 0;
    int64_t frameStartNs_ = 0;   // when the current frame's work began (after the pacing sleep)
    double extraLeadNs_ = 0;     // timed pacing: lead added after missed slots (timingMutex_)
    double marginTrimNs_ = 0;    // N64_PACE_MARGIN: lead taken off while the compositor has frames early (timingMutex_)
    double marginMinNs_ = 1e18;  // its window's smallest presentMargin (timingMutex_)
    int marginN_ = 0, marginLate_ = 0;
    double workMaxNs_ = 12e6;    // decaying peak of frame start -> present call
    bool fastPace_ = true; int fastN_ = 0, fastLate_ = 0; // fast pacing (paceFrame); fastLate_ under timingMutex_
    // The fast window's first missed slots, for the log when the window turns fast pacing off (timingMutex_; 2026-11-30,
    // queue: chase the 60 Hz longer-lead fallback). fastWin_ counts windows since load, fastT0_ is when the first frame paced.
    struct MissNote { uint32_t id; float t, lateMs, earlyMs, marginMs; bool dropped; };
    MissNote missNotes_[8]; int missN_ = 0, fastWin_ = 0; int64_t fastT0_ = 0;
    double qSumNs_ = 0; int qN_ = 0, lateN_ = 0; // pace log: present call -> display, slots missed (timingMutex_)
    uint64_t lastTargetNs_ = 0, desiredNs_ = 0;
    int64_t desiredShiftNs_ = 0; // N64_PACE_DESIRED_US: the desired time this much earlier than half a refresh
    int64_t pacedNs_ = 0; // timed pacing's sleeps, for takePacedMs
    bool pacedAhead_ = false; // paceAhead paced this frame already (run-ahead)
    std::atomic<int> videoStats_{0};
    bool bfiIdle_ = false;    // black frame insertion is on but the screen has no spare refresh (updateSwapInterval's log)
    double heldMs_ = 0;       // setHeldMs, used up by paceFrame
    pace::Held held_;
    bool late_ = false;       // timed pacing: this frame began over half a refresh late for its slot, and the one before didn't sleep
    int noSleepRun_ = 0, reanchorN_ = 0; // timed pacing: frames in a row that started past their sleep; re-anchors made
    // N64_PACE_LOG=1 (dev): every 300 paced frames, the budget's parts and the acquire waits inside frames
    int64_t acqSumNs_ = 0, acqMaxNs_ = 0, sleepSumNs_ = 0; int acqN_ = 0, paceN_ = 0, noSleepN_ = 0; double budgetSum_ = 0, stepSumNs_ = 0;
    // Auto pacing (N64_SWAP_INTERVAL=3): Steady until the queue backs up, then timed pacing with the learned grid step.
    bool autoPace_ = false, autoTimed_ = false, autoBack_ = false; // autoBack_: timed pacing didn't pay, Steady for good
    double autoP2dSum_ = 0, steadyP2d_ = 0;
    int autoP2dN_ = 0, timedSeen_ = 0;
    double autoSum_ = 0, autoLogSum_ = 0;
    int autoN_ = 0, autoLogN_ = 0;
    int64_t autoFrom_ = 0; // auto pacing judges Steady only from this display time (10 s after the first picture)
    uint64_t stepNs_ = 0;
    int stepAge_ = 0, aimNext_ = -1, oddAims_ = 0, oddLate_ = 0, probeLeft_ = 0, sinceProbe_ = 0;
    bool oddDead_ = false;
    void paceFrame();
    static constexpr uint32_t kTimingRing = 64;
    int64_t pollNs_ = 0, presentPollNs_[kTimingRing] = {};
    int64_t presentCallNs_[kTimingRing] = {};
    uint8_t aimOdd_[kTimingRing] = {}; // 0 unknown, 1 aimed even, 2 aimed odd
    uint8_t bfiPicAt_[kTimingRing] = {}; uint32_t lastSeenId_ = 0; // timed pictures whose loss counts (1 black frame insertion or interpolation, 2 a new one every refresh), the last present reported
    int pacedStreak_ = 0;                      // new pictures in a row while 60 Hz timed pacing was at work
    void forgetLost();                         // no picture before now counts as lost
    int lostGrows_ = 0;                        // lead steps for the second kind, for the log
    bool genLead() const;                       // generated pictures: every refresh has its own, so each missed one counts
    uint8_t behindAt_[kTimingRing] = {}; bool behind_ = false; // catch-up: the frame started behind its slot (no lead for its lateness)
    uint32_t presentId_ = 0, leadHoldId_ = 0; // leadHoldId_: late reports up to this present add no more lead
    double latSumMs_ = 0, latMaxMs_ = 0;
    uint32_t latCount_ = 0;
    uint64_t lastActual_ = 0; uint32_t lastId_ = 0; int uneven_ = 0;
    int shownFor_[4] = {};
    // N64_TIMING_DEBUG=1 (dev): collectTiming calls, entries returned, dropped as too old / no poll or not shown /
    // out of range, and not following the last one
    int dbgCalls_ = 0, dbgEntries_ = 0, dbgOld_ = 0, dbgNoPoll_ = 0, dbgRange_ = 0, dbgGap_ = 0;
    int64_t lastCallNs_ = 0; double callSum_ = 0, callSq_ = 0; int callN_ = 0;
    void collectTiming();
    std::mutex timingMutex_;

    VkFormat format_ = VK_FORMAT_UNDEFINED;
    // Sharp display: the whole-number prescale target, made (or remade) when the size or format changes.
    std::atomic<bool> sharp_{false};
    std::atomic<bool> ffSharp_{false};
    VkImage sharpImage_ = VK_NULL_HANDLE;
    VkDeviceMemory sharpMem_ = VK_NULL_HANDLE;
    uint32_t sharpW_ = 0, sharpH_ = 0;
    VkFormat sharpFormat_ = VK_FORMAT_UNDEFINED;
    bool ensureSharpImage(uint32_t w, uint32_t h, VkFormat format);
    void destroySharpImage();
    // Settings › Video's colour and sharpening (vk_post.h), only while one of them is changed.
    VkPost post_;
    // Settings › Video's Shader, Sides of the picture, Overlay and colour-blind help (vk_look.h).
    VkLook look_;
    // Sharp pixels at a size that is no whole multiple, in one pass (vk_sharp.h).
    VkSharp sharpDraw_;
    // Dev N64_PRESENT_GPU=1: the GPU time of present()'s own commands.
    VkQueryPool gpuTimes_ = VK_NULL_HANDLE;
    bool gpuTimed_[kSyncFrames] = {};
    double gpuTickNs_ = 0, gpuSumMs_ = 0, gpuWorstMs_ = 0;
    int gpuTimedN_ = 0;
    void gpuTimeBegin(VkCommandBuffer cmd);
    void gpuTimeEnd(VkCommandBuffer cmd);
    VkHdr hdr_; // Settings > Video > HDR
    // Your own RetroArch preset through librashader (libra.h), drawn into libraImage_ at the picture's shown
    // size, then blitted in or drawn by the Picture pass (Sides, Overlay).
    LibraVk libra_;
    VkImage libraImage_ = VK_NULL_HANDLE;
    VkDeviceMemory libraMem_ = VK_NULL_HANDLE;
    VkImageView libraView_ = VK_NULL_HANDLE;
    uint32_t libraW_ = 0, libraH_ = 0;
    bool ensureLibraImage(uint32_t w, uint32_t h);
    void destroyLibraImage();
    // Crop edges: the kept part of the core's picture, copied out each present; everything after reads it.
    VkImage cropImage_ = VK_NULL_HANDLE;
    VkDeviceMemory cropMem_ = VK_NULL_HANDLE;
    VkImageView cropView_ = VK_NULL_HANDLE;
    uint32_t cropW_ = 0, cropH_ = 0;
    VkFormat cropFormat_ = VK_FORMAT_UNDEFINED;
    bool ensureCropImage(uint32_t w, uint32_t h, VkFormat format);
    void destroyCropImage();
    // keepPicture's copy.
    VkImage keptImage_ = VK_NULL_HANDLE;
    VkDeviceMemory keptMem_ = VK_NULL_HANDLE;
    VkImageView keptView_ = VK_NULL_HANDLE;
    uint32_t keptW_ = 0, keptH_ = 0;
    VkFormat keptFormat_ = VK_FORMAT_UNDEFINED;
    bool keptValid_ = false;
    bool keptDone_ = false;  // not needed any more: goes with the first shown frame that has another picture
    bool wentOut_ = false;   // a present since showAgain cleared it was taken
    void destroyKeptImage();
    // N64_CLEAR_BARS (on; 0 = off): an 8x8 black image blitted into the bars around the
    // picture, instead of clearing the whole swapchain image before every picture.
    VkImage barsImage_ = VK_NULL_HANDLE;
    VkDeviceMemory barsMem_ = VK_NULL_HANDLE;
    bool ensureBarsImage();
    void clearBars(VkCommandBuffer cmd, VkImage dst, int32_t winW, int32_t winH, int32_t x, int32_t y, int32_t w, int32_t h);

    // The shaders' result for the picture on screen, still in the pass's own image, and everything it was drawn from: a
    // repeat of that picture is copied from here and the shaders don't run again. Dev N64_KEEP_DRAWN=0 draws it again.
    struct DrawnFrom {
        VkImage src;
        uint32_t picture[2], images[2];
        int32_t cut[4], rect[4], win[2], colour[6];
        uint32_t passes, sharpK, edits; // edits: Display::Opts::edits, odd while one is being made
        Display::LookPush look;
    };
    struct {
        VkImage image = VK_NULL_HANDLE; // none: nothing kept
        VkImageLayout layout = VK_IMAGE_LAYOUT_UNDEFINED;
        bool whole = false;             // the whole window, else only the picture's rectangle
        DrawnFrom from;
        unsigned again = 0, drawn = 0;
    } kept_;

    // State handed over by the core for the next video_refresh.
    retro_vulkan_image image_{};
#ifdef JOEY64_LS_PILOT
    retro_vulkan_image interpExtra_{};
    retro_vulkan_image lsNext_{};
    bool lsNextStaged_ = false, lsNextIn_ = false, lsNextKnown_ = false, lsNextNew_ = false;
    unsigned lsNextVi_ = 0, lsNextHold_ = 0, lsNextN_ = 0, lsNextSlots_ = 0;
    FramegenHold holdChoice_;
    FramegenFill fill_;
    std::atomic<unsigned> interpState_{0};
    bool ran120_ = false, gpuFull_ = false;
    bool prepareLs();
    lsfg::Session* ls_ = nullptr;
    lsfg::Session* lsOther_[2] = {};            // at the picture sizes used before
    std::thread lsMaker_;                       // makes lsNew_, then sets lsMade_
    std::atomic<bool> lsMade_{false};
    lsfg::Session* lsNew_ = nullptr;
    VkExtent2D lsWant_{};
    unsigned lsWantN_ = 0;
    LsFeatures lsFeatures_ = nullptr;
    std::atomic<bool> lsReset_{false};
    unsigned lsPending_=0, lsIndex_=0, lsGap_=0;
    int64_t lsSourcePoll_=0, lsRealPoll_[kTimingRing]={}, lsFirstPoll_[kTimingRing]={};
    int64_t lsRealSum_=0, lsFirstSum_=0;
    int64_t p2SourcePoll_=0, realQueueSum_=0, realWorkSum_=0;
    unsigned realParts_=0;
    uint64_t fgLastTime_=0;
    uint32_t fgLastId_=0, fgIntervals_=0, fgOne_=0, fgTwo_=0, fgLong_=0, fgMissing_=0;
    unsigned lsRealN_=0, lsFirstN_=0;
    unsigned lsVideoN_=0;
    bool lsFailed_=false, lsRequested_=false, lsDouble_=false;
    bool interpTimedPair_ = false;
    unsigned interpMask_ = 0, interpReal_ = 0, interpGenerated_ = 0, interpRepeat_ = 0;
    bool interpPair_ = false, interpEnabled_ = false, interpSecond_ = false, interpDouble_ = false;
    bool interpIdle_ = false;     // the 60 fps setting is on and there is no second picture a refresh: nothing is made (beginInterpolation)
#endif
    bool haveImage_ = false;
    unsigned imageW_ = 0, imageH_ = 0;
    uint32_t srcQueueFamily_ = VK_QUEUE_FAMILY_IGNORED;
    std::vector<VkSemaphore> waitSems_;
    std::vector<VkCommandBuffer> coreCmds_;
    VkSemaphore signalSem_ = VK_NULL_HANDLE;
};
