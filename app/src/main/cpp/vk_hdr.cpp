#include "vk_hdr.h"
#include "joeylog.h"
#include "shaders/post_spv.h"
#include <android/log.h>
#include <algorithm>

#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64host", __VA_ARGS__)
#define LOGE(...) joeyLog(ANDROID_LOG_ERROR, "joey64host", __VA_ARGS__)

namespace {
const VkImageSubresourceRange kWhole{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};

void barrier(PFN_vkCmdPipelineBarrier fn, VkCommandBuffer cmd, VkImage img, VkImageLayout from, VkImageLayout to,
             VkAccessFlags srcA, VkAccessFlags dstA, VkPipelineStageFlags srcS, VkPipelineStageFlags dstS) {
    VkImageMemoryBarrier b{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
    b.oldLayout = from; b.newLayout = to; b.srcAccessMask = srcA; b.dstAccessMask = dstA;
    b.srcQueueFamilyIndex = b.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    b.image = img; b.subresourceRange = kWhole;
    fn(cmd, srcS, dstS, 0, 0, nullptr, 0, nullptr, 1, &b);
}
} // namespace

bool VkHdr::asked() const {
    return colourSpace_ && !broken_ && Display::hdr().on.load(std::memory_order_acquire);
}

bool VkHdr::pick(const std::vector<VkSurfaceFormatKHR>& formats, VkSurfaceFormatKHR& out) {
    on_ = false;
    if (Display::hdr().on.load(std::memory_order_acquire) && !colourSpace_ && !broken_) failed("no VK_EXT_swapchain_colorspace");
    if (!asked()) return false;
    // Android 13 takes HDR10 for a swapchain without listing it.
    bool listed = false, ten = false;
    for (auto& f : formats) {
        if (f.format != VK_FORMAT_A2B10G10R10_UNORM_PACK32) continue;
        ten = true;
        listed = listed || f.colorSpace == VK_COLOR_SPACE_HDR10_ST2084_EXT;
    }
    if (!ten) { failed("the surface has no 10-bit format"); return false; }
    out = {VK_FORMAT_A2B10G10R10_UNORM_PACK32, VK_COLOR_SPACE_HDR10_ST2084_EXT};
    on_ = true;
    LOGI("vulkan: HDR10%s", listed ? "" : ", not on the surface's list");
    return true;
}

void VkHdr::failed(const char* why) {
    broken_ = true; on_ = false;
    Display::hdr().state.store(Display::Hdr::Failed, std::memory_order_release);
    LOGE("vulkan: HDR didn't start (%s), the normal picture", why);
}

void VkHdr::madeSwapchain(VkSwapchainKHR swapchain) {
    remake_ = false; swapchain_ = swapchain; sentPeak_ = sentPaper_ = 0;
    if (!broken_) Display::hdr().state.store(on_ ? Display::Hdr::Running : Display::Hdr::Off, std::memory_order_release);
}

bool VkHdr::prepare(uint32_t w, uint32_t h) {
    if (!on_ || !w || !h) return false;
    if (ensurePipeline() && ensureImages(w, h)) return true;
    failed("its pass couldn't be made"); // on_ is off now, but the swapchain still HDR10: made again next frame
    remake_ = true;
    return false;
}

void VkHdr::setDevice(VkDevice device, const VkPhysicalDeviceMemoryProperties& mem, PFN_vkGetDeviceProcAddr gdpa,
                      bool colourSpace, bool metadata, std::function<void()> idle) {
    device_ = device; mem_ = mem; idle_ = std::move(idle);
    colourSpace_ = colourSpace; broken_ = remake_ = false;
#define VKHDR_LOAD(name) name = reinterpret_cast<PFN_##name>(gdpa(device, #name));
    VKHDR_FUNCS(VKHDR_LOAD)
#undef VKHDR_LOAD
    setMetadata_ = metadata ? reinterpret_cast<PFN_vkSetHdrMetadataEXT>(gdpa(device, "vkSetHdrMetadataEXT")) : nullptr;
}

void VkHdr::sendMetadata(float paper, float peak) {
    if (!setMetadata_ || !swapchain_ || (peak == sentPeak_ && paper == sentPaper_)) return;
    sentPeak_ = peak; sentPaper_ = paper;
    VkHdrMetadataEXT m{VK_STRUCTURE_TYPE_HDR_METADATA_EXT};
    m.displayPrimaryRed = {0.708f, 0.292f}; m.displayPrimaryGreen = {0.170f, 0.797f}; // BT.2020, D65
    m.displayPrimaryBlue = {0.131f, 0.046f}; m.whitePoint = {0.3127f, 0.3290f};
    m.minLuminance = 0.001f;
    m.maxLuminance = m.maxContentLightLevel = peak;
    m.maxFrameAverageLightLevel = paper;
    setMetadata_(device_, 1, &swapchain_, &m);
    LOGI("vulkan: HDR metadata sent, peak %.0f nits, average %.0f", m.maxLuminance, m.maxFrameAverageLightLevel);
}

bool VkHdr::ensurePipeline() {
    if (pipe_) return true;
    if (!device_) return false;

    VkSamplerCreateInfo si{VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO};
    si.magFilter = si.minFilter = VK_FILTER_LINEAR;
    si.mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
    si.addressModeU = si.addressModeV = si.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    if (vkCreateSampler(device_, &si, nullptr, &sampler_) != VK_SUCCESS) return false;

    VkDescriptorSetLayoutBinding b[2]{};
    for (uint32_t i = 0; i < 2; ++i) {
        b[i].binding = i; b[i].descriptorCount = 1; b[i].stageFlags = VK_SHADER_STAGE_COMPUTE_BIT;
        b[i].descriptorType = i == 1 ? VK_DESCRIPTOR_TYPE_STORAGE_IMAGE : VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
    }
    VkDescriptorSetLayoutCreateInfo dli{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
    dli.bindingCount = 2; dli.pBindings = b;
    if (vkCreateDescriptorSetLayout(device_, &dli, nullptr, &setLayout_) != VK_SUCCESS) return false;

    VkPushConstantRange pr{VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(Push)};
    VkPipelineLayoutCreateInfo pli{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
    pli.setLayoutCount = 1; pli.pSetLayouts = &setLayout_;
    pli.pushConstantRangeCount = 1; pli.pPushConstantRanges = &pr;
    if (vkCreatePipelineLayout(device_, &pli, nullptr, &layout_) != VK_SUCCESS) return false;

    VkDescriptorPoolSize sizes[2] = {{VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, kFrames},
                                     {VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, kFrames}};
    VkDescriptorPoolCreateInfo dpi{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
    dpi.maxSets = kFrames; dpi.poolSizeCount = 2; dpi.pPoolSizes = sizes;
    if (vkCreateDescriptorPool(device_, &dpi, nullptr, &pool_) != VK_SUCCESS) return false;
    VkDescriptorSetLayout layouts[kFrames];
    std::fill(layouts, layouts + kFrames, setLayout_);
    VkDescriptorSetAllocateInfo dai{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
    dai.descriptorPool = pool_; dai.descriptorSetCount = kFrames; dai.pSetLayouts = layouts;
    if (vkAllocateDescriptorSets(device_, &dai, sets_) != VK_SUCCESS) return false;

    VkShaderModuleCreateInfo mi{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO};
    mi.codeSize = sizeof(k_post_hdr_spv); mi.pCode = k_post_hdr_spv;
    if (vkCreateShaderModule(device_, &mi, nullptr, &module_) != VK_SUCCESS) return false;
    VkComputePipelineCreateInfo ci{VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
    ci.stage = {VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO};
    ci.stage.stage = VK_SHADER_STAGE_COMPUTE_BIT; ci.stage.module = module_; ci.stage.pName = "main";
    ci.layout = layout_;
    if (vkCreateComputePipelines(device_, VK_NULL_HANDLE, 1, &ci, nullptr, &pipe_) != VK_SUCCESS) {
        LOGE("vulkan: HDR shader failed");
        pipe_ = VK_NULL_HANDLE;
        return false;
    }
    LOGI("vulkan: HDR pass ready");
    return true;
}

bool VkHdr::makeImage(uint32_t w, uint32_t h, VkFormat format, VkImageUsageFlags usage, Img& img) {
    VkImageCreateInfo ci{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
    ci.imageType = VK_IMAGE_TYPE_2D; ci.format = format; ci.extent = {w, h, 1};
    ci.mipLevels = 1; ci.arrayLayers = 1; ci.samples = VK_SAMPLE_COUNT_1_BIT; ci.tiling = VK_IMAGE_TILING_OPTIMAL;
    ci.usage = usage; ci.sharingMode = VK_SHARING_MODE_EXCLUSIVE; ci.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    if (vkCreateImage(device_, &ci, nullptr, &img.image) != VK_SUCCESS) { img.image = VK_NULL_HANDLE; return false; }
    VkMemoryRequirements req;
    vkGetImageMemoryRequirements(device_, img.image, &req);
    uint32_t type = UINT32_MAX;
    for (uint32_t t = 0; t < mem_.memoryTypeCount && type == UINT32_MAX; ++t)
        if ((req.memoryTypeBits & (1u << t)) && (mem_.memoryTypes[t].propertyFlags & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)) type = t;
    VkMemoryAllocateInfo mai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
    mai.allocationSize = req.size; mai.memoryTypeIndex = type;
    if (type == UINT32_MAX || vkAllocateMemory(device_, &mai, nullptr, &img.mem) != VK_SUCCESS) { img.mem = VK_NULL_HANDLE; freeImage(img); return false; }
    if (vkBindImageMemory(device_, img.image, img.mem, 0) != VK_SUCCESS) { freeImage(img); return false; }
    VkImageViewCreateInfo vi{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
    vi.image = img.image; vi.viewType = VK_IMAGE_VIEW_TYPE_2D; vi.format = ci.format; vi.subresourceRange = kWhole;
    if (vkCreateImageView(device_, &vi, nullptr, &img.view) != VK_SUCCESS) { img.view = VK_NULL_HANDLE; freeImage(img); return false; }
    return true;
}

void VkHdr::freeImage(Img& img) {
    if (img.view) vkDestroyImageView(device_, img.view, nullptr);
    if (img.image) vkDestroyImage(device_, img.image, nullptr);
    if (img.mem) vkFreeMemory(device_, img.mem, nullptr);
    img = Img{};
}

bool VkHdr::ensureImages(uint32_t w, uint32_t h) {
    if (in_.image && w == w_ && h == h_) return true;
    if (in_.image && idle_) idle_(); // earlier frames may still use them
    freeImage(in_); freeImage(out_);
    w_ = h_ = 0;
    if (!makeImage(w, h, VK_FORMAT_R8G8B8A8_UNORM, VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT, in_) ||
        !makeImage(w, h, VK_FORMAT_R16G16B16A16_SFLOAT, VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT, out_)) {
        LOGE("vulkan: HDR images %ux%u failed", w, h);
        freeImage(in_); freeImage(out_);
        return false;
    }
    w_ = w; h_ = h;
    return true;
}

void VkHdr::record(VkCommandBuffer cmd, uint32_t frame, VkImage dst) {
    const Display::Hdr& o = Display::hdr();
    const float peak = (float)std::max(o.peak.load(std::memory_order_relaxed), 1);
    const Push push{std::clamp((float)o.paper.load(std::memory_order_relaxed), 1.0f, peak), peak,
                    (float)o.sun.load(std::memory_order_relaxed)};
    sendMetadata(push.paper, push.sun > 0 ? 10000.0f : push.peak);
    barrier(vkCmdPipelineBarrier, cmd, in_.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
            VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT);
    barrier(vkCmdPipelineBarrier, cmd, out_.image, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_GENERAL, 0,
            VK_ACCESS_SHADER_WRITE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT);
    VkDescriptorImageInfo src{sampler_, in_.view, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL};
    VkDescriptorImageInfo to{VK_NULL_HANDLE, out_.view, VK_IMAGE_LAYOUT_GENERAL};
    VkWriteDescriptorSet w[2]{};
    for (uint32_t i = 0; i < 2; ++i) {
        w[i].sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET; w[i].dstSet = sets_[frame]; w[i].dstBinding = i;
        w[i].descriptorCount = 1; w[i].pImageInfo = i ? &to : &src;
        w[i].descriptorType = i ? VK_DESCRIPTOR_TYPE_STORAGE_IMAGE : VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
    }
    vkUpdateDescriptorSets(device_, 2, w, 0, nullptr);
    vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipe_);
    vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, layout_, 0, 1, &sets_[frame], 0, nullptr);
    vkCmdPushConstants(cmd, layout_, VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(push), &push);
    vkCmdDispatch(cmd, (w_ + 7) / 8, (h_ + 7) / 8, 1);
    barrier(vkCmdPipelineBarrier, cmd, out_.image, VK_IMAGE_LAYOUT_GENERAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
            VK_ACCESS_SHADER_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
    VkImageBlit copy{};
    copy.srcSubresource = copy.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    copy.srcOffsets[1] = copy.dstOffsets[1] = {(int32_t)w_, (int32_t)h_, 1};
    vkCmdBlitImage(cmd, out_.image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &copy, VK_FILTER_NEAREST);
}

void VkHdr::destroy() {
    if (!device_) return;
    freeImage(in_); freeImage(out_);
    if (pipe_) vkDestroyPipeline(device_, pipe_, nullptr);
    if (module_) vkDestroyShaderModule(device_, module_, nullptr);
    if (pool_) vkDestroyDescriptorPool(device_, pool_, nullptr);
    if (layout_) vkDestroyPipelineLayout(device_, layout_, nullptr);
    if (setLayout_) vkDestroyDescriptorSetLayout(device_, setLayout_, nullptr);
    if (sampler_) vkDestroySampler(device_, sampler_, nullptr);
    pipe_ = VK_NULL_HANDLE; module_ = VK_NULL_HANDLE; pool_ = VK_NULL_HANDLE; layout_ = VK_NULL_HANDLE;
    setLayout_ = VK_NULL_HANDLE; sampler_ = VK_NULL_HANDLE;
    w_ = h_ = 0; on_ = broken_ = colourSpace_ = remake_ = false;
    device_ = VK_NULL_HANDLE;
}
