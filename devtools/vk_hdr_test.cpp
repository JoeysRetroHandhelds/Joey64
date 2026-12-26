// Checks app/src/main/cpp/vk_hdr.cpp's start: whatever can't be made, HDR is off again and nothing is left behind. Runs on
// a PC with the NDK's Vulkan headers and a stand-in for android/log.h and joeylog.h in <stubs>:
//   g++ -std=c++17 -O1 -I <stubs> -I <vulkan headers> -I app/src/main/cpp -iquote <stubs> devtools/vk_hdr_test.cpp <copy of vk_hdr.cpp> -o vk_hdr_test && ./vk_hdr_test
// Exit code 0 when every check passes.
#include "display_opts.h"
#include <cstdio>
#include <cstring>
#include <functional>
#include <vector>
#define private public
#include "vk_hdr.h"
#undef private

static int fails = 0, checks = 0;
static void check(bool ok, const char* name, int at) {
    ++checks;
    if (!ok) { ++fails; std::printf("FAIL %s, failing call %d\n", name, at); }
}

// Every call that can fail, in order; the failAt-th one does.
static int calls, failAt, images, memories, views;
static VkResult step() { return ++calls == failAt ? VK_ERROR_OUT_OF_DEVICE_MEMORY : VK_SUCCESS; }
template <class T> static VkResult make(T* out, int* count = nullptr) {
    if (VkResult r = step(); r != VK_SUCCESS) return r;
    *out = (T)(uintptr_t)(100 + calls);
    if (count) ++*count;
    return VK_SUCCESS;
}

static void load(VkHdr& h) {
    h.device_ = (VkDevice)1; h.colourSpace_ = true;
    h.mem_.memoryTypeCount = 1; h.mem_.memoryTypes[0].propertyFlags = VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT;
    h.vkCreateSampler = [](VkDevice, const VkSamplerCreateInfo*, const VkAllocationCallbacks*, VkSampler* o) { return make(o); };
    h.vkCreateDescriptorSetLayout = [](VkDevice, const VkDescriptorSetLayoutCreateInfo*, const VkAllocationCallbacks*, VkDescriptorSetLayout* o) { return make(o); };
    h.vkCreatePipelineLayout = [](VkDevice, const VkPipelineLayoutCreateInfo*, const VkAllocationCallbacks*, VkPipelineLayout* o) { return make(o); };
    h.vkCreateDescriptorPool = [](VkDevice, const VkDescriptorPoolCreateInfo*, const VkAllocationCallbacks*, VkDescriptorPool* o) { return make(o); };
    h.vkAllocateDescriptorSets = [](VkDevice, const VkDescriptorSetAllocateInfo*, VkDescriptorSet*) { return step(); };
    h.vkCreateShaderModule = [](VkDevice, const VkShaderModuleCreateInfo*, const VkAllocationCallbacks*, VkShaderModule* o) { return make(o); };
    h.vkCreateComputePipelines = [](VkDevice, VkPipelineCache, uint32_t, const VkComputePipelineCreateInfo*, const VkAllocationCallbacks*, VkPipeline* o) { return make(o); };
    h.vkCreateImage = [](VkDevice, const VkImageCreateInfo*, const VkAllocationCallbacks*, VkImage* o) { return make(o, &images); };
    h.vkGetImageMemoryRequirements = [](VkDevice, VkImage, VkMemoryRequirements* r) { *r = {4096, 64, 1}; };
    h.vkAllocateMemory = [](VkDevice, const VkMemoryAllocateInfo*, const VkAllocationCallbacks*, VkDeviceMemory* o) { return make(o, &memories); };
    h.vkBindImageMemory = [](VkDevice, VkImage, VkDeviceMemory, VkDeviceSize) { return step(); };
    h.vkCreateImageView = [](VkDevice, const VkImageViewCreateInfo*, const VkAllocationCallbacks*, VkImageView* o) { return make(o, &views); };
    h.vkDestroyImage = [](VkDevice, VkImage, const VkAllocationCallbacks*) { --images; };
    h.vkFreeMemory = [](VkDevice, VkDeviceMemory, const VkAllocationCallbacks*) { --memories; };
    h.vkDestroyImageView = [](VkDevice, VkImageView, const VkAllocationCallbacks*) { --views; };
}

int main() {
    const std::vector<VkSurfaceFormatKHR> formats{{VK_FORMAT_R8G8B8A8_UNORM, VK_COLOR_SPACE_SRGB_NONLINEAR_KHR},
                                                  {VK_FORMAT_A2B10G10R10_UNORM_PACK32, VK_COLOR_SPACE_HDR10_ST2084_EXT}};
    Display::hdr().on = true;
    constexpr int kCalls = 15; // 7 for the pass, 4 for each image
    for (failAt = 0; failAt <= kCalls; ++failAt) {
        calls = images = memories = views = 0;
        VkHdr h;
        load(h);
        VkSurfaceFormatKHR out{};
        check(h.pick(formats, out) && h.on(), "HDR10 picked", failAt);
        const bool ready = h.prepare(1920, 1080); // as createSwapchain does, before the swapchain
        check(ready == (failAt == 0), "ready only when everything was made", failAt);
        check(h.on() == ready, "on only when ready", failAt);
        if (ready) {
            check(calls == kCalls, "every call that can fail is counted", failAt);
            h.madeSwapchain((VkSwapchainKHR)7);
            check(Display::hdr().state == Display::Hdr::Running && !h.flipped(), "running", failAt);
            check(h.prepare(1920, 1080) && calls == kCalls, "a present makes nothing again", failAt);
            continue;
        }
        check(images == 0 && memories == 0 && views == 0, "nothing left behind", failAt);
        h.madeSwapchain((VkSwapchainKHR)7); // the normal one
        check(Display::hdr().state == Display::Hdr::Failed, "failed is said", failAt);
        check(!h.flipped(), "the normal swapchain isn't made twice", failAt);
        check(!h.pick(formats, out), "not tried again in this play", failAt);
    }
    // A new size whose second image gets no memory: off, and the first image is gone too.
    failAt = 0; calls = images = memories = views = 0;
    VkHdr h;
    load(h);
    VkSurfaceFormatKHR out{};
    h.pick(formats, out); h.prepare(1920, 1080);
    failAt = kCalls + 7;
    check(!h.prepare(1280, 960) && !h.on() && images == 0 && memories == 0 && views == 0, "a new size that can't be made", failAt);
    std::printf("%d checks, %d failed\n", checks, fails);
    return fails ? 1 : 0;
}
