#pragma once
// Sharp pixels in one render pass, for a picture shown at a size that is no whole multiple of the game's (Trim's 625x237 on
// 1280x960): the same picture as the two blits (nearest to the next whole multiple, then linear down), without the image
// in between. Draws the core's picture straight into the swapchain image, the crop too. Made on first use.
#define VK_NO_PROTOTYPES
#include <vulkan/vulkan.h>
#include <vector>

class VkSharp {
public:
    static constexpr uint32_t kFrames = 3; // VkContext's frames in flight

    // Where the picture goes and what part of it: the blits' numbers.
    struct Draw {
        int32_t x, y, w, h;         // on the screen; may reach past its edges
        uint32_t cropX, cropY, cropW, cropH; // the kept part of the picture
        uint32_t imageW, imageH;    // the whole picture
        uint32_t kx, ky;            // the whole multiple the first blit enlarges to
    };

    void setDevice(VkDevice device, PFN_vkGetDeviceProcAddr gdpa);
    // The pipeline (first time) and [image]'s framebuffer. False if the pass can't run here: use the blits.
    bool prepare(VkImage image, VkFormat format, uint32_t w, uint32_t h);
    // Records the pass (after prepare). The whole image is written, black outside the picture; its old contents go.
    // It is left in TRANSFER_DST_OPTIMAL for the caller's barrier to present.
    void record(VkCommandBuffer cmd, uint32_t frame, VkImageView picture, VkImageLayout layout, const Draw& d);
    // The swapchain's images are going (the GPU is done with them).
    void dropTargets();
    void destroy();

private:
    struct Target { VkImage image; VkImageView view; VkFramebuffer fb; };
    bool ensurePipeline(VkFormat format);
    void dropPipeline();

    VkDevice device_ = VK_NULL_HANDLE;
    bool failed_ = false;
    VkFormat format_ = VK_FORMAT_UNDEFINED;
    uint32_t w_ = 0, h_ = 0;
    std::vector<Target> targets_;
    VkFramebuffer fb_ = VK_NULL_HANDLE; // prepare's image
    VkSampler sampler_ = VK_NULL_HANDLE;
    VkDescriptorSetLayout setLayout_ = VK_NULL_HANDLE;
    VkPipelineLayout layout_ = VK_NULL_HANDLE;
    VkDescriptorPool pool_ = VK_NULL_HANDLE;
    VkDescriptorSet sets_[kFrames] = {};
    VkRenderPass pass_ = VK_NULL_HANDLE;
    VkPipeline pipe_ = VK_NULL_HANDLE;

#define VKSHARP_FUNCS(X) X(vkCreateSampler) X(vkDestroySampler) X(vkCreateDescriptorSetLayout) \
    X(vkDestroyDescriptorSetLayout) X(vkCreatePipelineLayout) X(vkDestroyPipelineLayout) X(vkCreateDescriptorPool) \
    X(vkDestroyDescriptorPool) X(vkAllocateDescriptorSets) X(vkUpdateDescriptorSets) X(vkCreateShaderModule) \
    X(vkDestroyShaderModule) X(vkCreateGraphicsPipelines) X(vkDestroyPipeline) X(vkCreateRenderPass) X(vkDestroyRenderPass) \
    X(vkCreateFramebuffer) X(vkDestroyFramebuffer) X(vkCreateImageView) X(vkDestroyImageView) X(vkCmdBeginRenderPass) \
    X(vkCmdEndRenderPass) X(vkCmdBindPipeline) X(vkCmdBindDescriptorSets) X(vkCmdPushConstants) X(vkCmdSetViewport) \
    X(vkCmdSetScissor) X(vkCmdDraw)
#define VKSHARP_MEMBER(name) PFN_##name name = nullptr;
    VKSHARP_FUNCS(VKSHARP_MEMBER)
#undef VKSHARP_MEMBER
};
