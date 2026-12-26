#pragma once
#include "lsfg_shaders.hpp"
#include "lsfg_chain.hpp"
#include "border.h"
#include <memory>

namespace lsfg {
// Owned by one Vulkan context. Release after waiting for its outstanding queue work.
class Session {
    Device device;
    std::unique_ptr<LsfgShaders> shaders;
    std::array<std::unique_ptr<LsfgImage>,LSFG_MAX_GENERATIONS> targets;
    std::unique_ptr<LsfgChain> chain;
    VkExtent2D size{};
    uint64_t frame = 0, pair = 0;           // pair: the newer picture of the two generated between
    unsigned known = 0, idle = 0;           // pictures in a row the chain has looked at; those in a row nothing was asked for
    unsigned planned = 0, made = 0;         // made: a bit for each generated picture recorded
    bool shared = false;
    std::unique_ptr<LsfgImage> rim;         // the newest picture's own border
    int edge[4] = {};                       // left, top, right, bottom pixels of it
    bool rimmed = false;
    unsigned strips(VkImageCopy* out) const;
    static constexpr unsigned kSlots = 3;
    std::array<Buffer,kSlots> looks;        // rows and columns of the pictures, read back when their frame is done
    bool taken[kSlots] = {};
    bool given = false;                     // border() from outside: nothing is looked for
    BorderWatch watch;
public:
    Session(VkDevice logical, VkPhysicalDevice physical) : device(logical,physical) {}
    // The sizes one is made for, up to 2560 x 1920: 4x of a 480-line picture, 8x of a 240-line one.
    static bool fits(VkExtent2D e) { return e.width >= 128 && e.height >= 128 && uint64_t(e.width) * e.height <= 2560u * 1920u; }
    bool init(ModuleSet modules, VkExtent2D extent, const char*& stage);
    bool matches(VkExtent2D e) const { return chain && chain->Valid() && e.width==size.width && e.height==size.height; }
    // The border round the game's picture. The motion search sees the picture's edge carried on into it, and generated pictures get
    // the real border back: with the black left in, moving edges smeared into it and dark bulges reached into the picture.
    void border(int l, int t, int r, int b);
    // Looks for that border itself: reads what this frame slot (0-2) brought the last time, its fence was waited for, and records the
    // next look at src, in TRANSFER_SRC_OPTIMAL. Once a command buffer. True when the border changed.
    bool measure(VkCommandBuffer cmd, VkImage src, unsigned slot);
    const int* borderNow() const { return edge; }
    void reset() { frame = 0; planned = known = 0; }
    // A new picture of the game goes into the history; the source is in TRANSFER_SRC_OPTIMAL and stays so. How many pictures
    // can be made between it and the one before: count, or 0 until the two before it were looked at too.
    unsigned input(VkCommandBuffer cmd, VkImage src, unsigned count);
    void look(VkCommandBuffer cmd);
    // Records generated picture i of them, once, on the same queue as input() and after it. Outputs are GENERAL.
    void make(VkCommandBuffer cmd, unsigned i);
    const LsfgImage& output(unsigned i) const { return *targets.at(i); }
};
}
