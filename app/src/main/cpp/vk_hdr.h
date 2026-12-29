#pragma once
// Settings > Video > HDR: the picture in HDR10 on a screen that takes it. VkContext draws the window into source() as it
// always draws the swapchain image, record() turns that into light (shaders/post_hdr.comp), and the result goes to a
// swapchain made in the HDR10 colour space. What the player set is in Display::hdr() (display_opts.h); off, nothing here
// is made and the swapchain is the normal one.
#define VK_NO_PROTOTYPES
#include <vulkan/vulkan.h>
#include "display_opts.h"
#include <functional>
#include <vector>

class VkHdr {
public:
    static constexpr uint32_t kFrames = 3; // VkContext's frames in flight
    // The screen takes HDR10 (Android says so), so the Vulkan extensions for it are asked for.
    static bool possible() { return Display::hdr().screen.load(std::memory_order_relaxed); }
    // A rejected 10-bit format belongs to the old surface, not to a newly connected display.
    void newSurface() { broken_ = false; Display::hdr().state.store(Display::Hdr::Off, std::memory_order_release); }
    // On or off since pick(): the swapchain has to be made again.
    bool flipped() const { return device_ && (remake_ || (!broken_ && Display::hdr().on.load(std::memory_order_acquire)) != on_); }
    // The surface format to use, false when HDR isn't on (the swapchain stays as it is).
    bool pick(const std::vector<VkSurfaceFormatKHR>& formats, VkSurfaceFormatKHR& out);
    // HDR couldn't be started: the normal picture for this play, and Settings says so.
    void failed(const char* why);
    bool on() const { return on_; }
    // The swapchain just made; record() sends it the picture's light (VK_EXT_hdr_metadata), again when it changes.
    void madeSwapchain(VkSwapchainKHR swapchain);
    void setDevice(VkDevice device, const VkPhysicalDeviceMemoryProperties& mem, PFN_vkGetDeviceProcAddr gdpa, bool colourSpace,
                   bool metadata, std::function<void()> idle);
    // Makes the pass and its images. Called before an HDR10 swapchain is made, so one that can't be filled never is; the
    // presents after it find everything there.
    bool prepare(uint32_t w, uint32_t h);
    VkImage source() const { return in_.image; }
    // source() in TRANSFER_DST_OPTIMAL (written by copies) -> the HDR picture on [dst], also TRANSFER_DST_OPTIMAL.
    void record(VkCommandBuffer cmd, uint32_t frame, VkImage dst);
    void destroy();

private:
    struct Img { VkImage image = VK_NULL_HANDLE; VkDeviceMemory mem = VK_NULL_HANDLE; VkImageView view = VK_NULL_HANDLE; };
    struct Push { float paper, peak, sun; };
    void sendMetadata(float paper, float peak);
    bool asked() const;
    bool ensurePipeline();
    bool ensureImages(uint32_t w, uint32_t h);
    bool makeImage(uint32_t w, uint32_t h, VkFormat format, VkImageUsageFlags usage, Img& img);
    void freeImage(Img& img);

    bool on_ = false, broken_ = false, colourSpace_ = false, remake_ = false;
    PFN_vkSetHdrMetadataEXT setMetadata_ = nullptr;
    VkSwapchainKHR swapchain_ = VK_NULL_HANDLE;
    float sentPeak_ = 0, sentPaper_ = 0;
    VkDevice device_ = VK_NULL_HANDLE;
    VkPhysicalDeviceMemoryProperties mem_{};
    std::function<void()> idle_;
    VkSampler sampler_ = VK_NULL_HANDLE;
    VkDescriptorSetLayout setLayout_ = VK_NULL_HANDLE;
    VkPipelineLayout layout_ = VK_NULL_HANDLE;
    VkDescriptorPool pool_ = VK_NULL_HANDLE;
    VkDescriptorSet sets_[kFrames] = {};
    VkShaderModule module_ = VK_NULL_HANDLE;
    VkPipeline pipe_ = VK_NULL_HANDLE;
    uint32_t w_ = 0, h_ = 0;
    Img in_, out_;

#define VKHDR_FUNCS(X) X(vkCreateSampler) X(vkDestroySampler) X(vkCreateDescriptorSetLayout) \
    X(vkDestroyDescriptorSetLayout) X(vkCreatePipelineLayout) X(vkDestroyPipelineLayout) \
    X(vkCreateDescriptorPool) X(vkDestroyDescriptorPool) X(vkAllocateDescriptorSets) X(vkUpdateDescriptorSets) \
    X(vkCreateShaderModule) X(vkDestroyShaderModule) X(vkCreateComputePipelines) X(vkDestroyPipeline) \
    X(vkCreateImage) X(vkDestroyImage) X(vkGetImageMemoryRequirements) X(vkAllocateMemory) X(vkFreeMemory) \
    X(vkBindImageMemory) X(vkCreateImageView) X(vkDestroyImageView) X(vkCmdBindPipeline) \
    X(vkCmdBindDescriptorSets) X(vkCmdPushConstants) X(vkCmdDispatch) X(vkCmdPipelineBarrier) X(vkCmdBlitImage)
#define VKHDR_MEMBER(name) PFN_##name name = nullptr;
    VKHDR_FUNCS(VKHDR_MEMBER)
#undef VKHDR_MEMBER
};
