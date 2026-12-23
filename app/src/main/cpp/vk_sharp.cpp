#include "vk_sharp.h"
#include "joeylog.h"
#include "shaders/sharp_spv.h"
#include <android/log.h>

#include <algorithm>

#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64host", __VA_ARGS__)
#define LOGE(...) joeyLog(ANDROID_LOG_ERROR, "joey64host", __VA_ARGS__)

void VkSharp::setDevice(VkDevice device, PFN_vkGetDeviceProcAddr gdpa) {
    device_ = device;
#define VKSHARP_LOAD(name) name = reinterpret_cast<PFN_##name>(gdpa(device, #name));
    VKSHARP_FUNCS(VKSHARP_LOAD)
#undef VKSHARP_LOAD
}

bool VkSharp::ensurePipeline(VkFormat format) {
    if (pipe_ && format == format_) return true;
    if (failed_ || !device_) return false;
    dropPipeline();
    failed_ = true; // until everything below is made

    VkSamplerCreateInfo si{VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO};
    si.magFilter = si.minFilter = VK_FILTER_LINEAR;
    si.mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
    si.addressModeU = si.addressModeV = si.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    if (vkCreateSampler(device_, &si, nullptr, &sampler_) != VK_SUCCESS) return false;

    VkDescriptorSetLayoutBinding b{0, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, 1, VK_SHADER_STAGE_FRAGMENT_BIT, nullptr};
    VkDescriptorSetLayoutCreateInfo dli{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
    dli.bindingCount = 1; dli.pBindings = &b;
    if (vkCreateDescriptorSetLayout(device_, &dli, nullptr, &setLayout_) != VK_SUCCESS) return false;
    VkPushConstantRange pr{VK_SHADER_STAGE_FRAGMENT_BIT, 0, 12 * sizeof(float)};
    VkPipelineLayoutCreateInfo pli{VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
    pli.setLayoutCount = 1; pli.pSetLayouts = &setLayout_;
    pli.pushConstantRangeCount = 1; pli.pPushConstantRanges = &pr;
    if (vkCreatePipelineLayout(device_, &pli, nullptr, &layout_) != VK_SUCCESS) return false;
    VkDescriptorPoolSize size{VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, kFrames};
    VkDescriptorPoolCreateInfo dpi{VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
    dpi.maxSets = kFrames; dpi.poolSizeCount = 1; dpi.pPoolSizes = &size;
    if (vkCreateDescriptorPool(device_, &dpi, nullptr, &pool_) != VK_SUCCESS) return false;
    VkDescriptorSetLayout layouts[kFrames];
    std::fill(layouts, layouts + kFrames, setLayout_);
    VkDescriptorSetAllocateInfo dai{VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
    dai.descriptorPool = pool_; dai.descriptorSetCount = kFrames; dai.pSetLayouts = layouts;
    if (vkAllocateDescriptorSets(device_, &dai, sets_) != VK_SUCCESS) return false;

    VkAttachmentDescription at{};
    at.format = format; at.samples = VK_SAMPLE_COUNT_1_BIT;
    at.loadOp = VK_ATTACHMENT_LOAD_OP_CLEAR; at.storeOp = VK_ATTACHMENT_STORE_OP_STORE;
    at.stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE; at.stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    at.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED; at.finalLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    VkAttachmentReference ref{0, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
    VkSubpassDescription sub{};
    sub.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS; sub.colorAttachmentCount = 1; sub.pColorAttachments = &ref;
    // present() has the image as a transfer destination before (its acquire waits there) and after (the barrier to present).
    VkSubpassDependency dep[2] = {
        {VK_SUBPASS_EXTERNAL, 0, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,
         VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, 0},
        {0, VK_SUBPASS_EXTERNAL, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT,
         VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, VK_ACCESS_TRANSFER_WRITE_BIT, 0}};
    VkRenderPassCreateInfo ri{VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO};
    ri.attachmentCount = 1; ri.pAttachments = &at; ri.subpassCount = 1; ri.pSubpasses = &sub;
    ri.dependencyCount = 2; ri.pDependencies = dep;
    if (vkCreateRenderPass(device_, &ri, nullptr, &pass_) != VK_SUCCESS) return false;

    VkShaderModuleCreateInfo vm{VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO}, fm = vm;
    vm.codeSize = sizeof(k_sharp_vert_spv); vm.pCode = k_sharp_vert_spv;
    fm.codeSize = sizeof(k_sharp_frag_spv); fm.pCode = k_sharp_frag_spv;
    VkShaderModule vs = VK_NULL_HANDLE, fs = VK_NULL_HANDLE;
    bool ok = vkCreateShaderModule(device_, &vm, nullptr, &vs) == VK_SUCCESS && vkCreateShaderModule(device_, &fm, nullptr, &fs) == VK_SUCCESS;
    if (ok) {
        VkPipelineShaderStageCreateInfo st[2]{};
        for (auto& s : st) { s.sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO; s.pName = "main"; }
        st[0].stage = VK_SHADER_STAGE_VERTEX_BIT; st[0].module = vs;
        st[1].stage = VK_SHADER_STAGE_FRAGMENT_BIT; st[1].module = fs;
        VkPipelineVertexInputStateCreateInfo vi{VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
        VkPipelineInputAssemblyStateCreateInfo ia{VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO};
        ia.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
        VkPipelineViewportStateCreateInfo vp{VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO};
        vp.viewportCount = vp.scissorCount = 1;
        VkPipelineRasterizationStateCreateInfo rs{VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO};
        rs.polygonMode = VK_POLYGON_MODE_FILL; rs.cullMode = VK_CULL_MODE_NONE; rs.lineWidth = 1.0f;
        VkPipelineMultisampleStateCreateInfo ms{VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO};
        ms.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;
        VkPipelineColorBlendAttachmentState ba{};
        ba.colorWriteMask = 0xF;
        VkPipelineColorBlendStateCreateInfo cb{VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO};
        cb.attachmentCount = 1; cb.pAttachments = &ba;
        const VkDynamicState ds[2] = {VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR};
        VkPipelineDynamicStateCreateInfo dy{VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO};
        dy.dynamicStateCount = 2; dy.pDynamicStates = ds;
        VkGraphicsPipelineCreateInfo gi{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
        gi.stageCount = 2; gi.pStages = st; gi.pVertexInputState = &vi; gi.pInputAssemblyState = &ia; gi.pViewportState = &vp;
        gi.pRasterizationState = &rs; gi.pMultisampleState = &ms; gi.pColorBlendState = &cb; gi.pDynamicState = &dy;
        gi.layout = layout_; gi.renderPass = pass_;
        ok = vkCreateGraphicsPipelines(device_, VK_NULL_HANDLE, 1, &gi, nullptr, &pipe_) == VK_SUCCESS;
        if (!ok) pipe_ = VK_NULL_HANDLE;
    }
    if (vs) vkDestroyShaderModule(device_, vs, nullptr);
    if (fs) vkDestroyShaderModule(device_, fs, nullptr);
    if (!ok) { LOGE("vulkan: sharp pixels pass failed, using the blits"); return false; }
    format_ = format;
    failed_ = false;
    LOGI("vulkan: sharp pixels pass ready");
    return true;
}

bool VkSharp::prepare(VkImage image, VkFormat format, uint32_t w, uint32_t h) {
    if (!w || !h || !ensurePipeline(format)) return false;
    if (w != w_ || h != h_) { dropTargets(); w_ = w; h_ = h; }
    for (auto& t : targets_) if (t.image == image) { fb_ = t.fb; return true; }
    Target t{image, VK_NULL_HANDLE, VK_NULL_HANDLE};
    VkImageViewCreateInfo vi{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
    vi.image = image; vi.viewType = VK_IMAGE_VIEW_TYPE_2D; vi.format = format;
    vi.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    if (vkCreateImageView(device_, &vi, nullptr, &t.view) != VK_SUCCESS) return false;
    VkFramebufferCreateInfo fi{VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO};
    fi.renderPass = pass_; fi.attachmentCount = 1; fi.pAttachments = &t.view; fi.width = w; fi.height = h; fi.layers = 1;
    if (vkCreateFramebuffer(device_, &fi, nullptr, &t.fb) != VK_SUCCESS) { vkDestroyImageView(device_, t.view, nullptr); return false; }
    targets_.push_back(t);
    fb_ = t.fb;
    return true;
}

void VkSharp::record(VkCommandBuffer cmd, uint32_t frame, VkImageView picture, VkImageLayout layout, const Draw& d) {
    VkDescriptorImageInfo ii{sampler_, picture, layout};
    VkWriteDescriptorSet ws{VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET};
    ws.dstSet = sets_[frame]; ws.descriptorCount = 1; ws.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER; ws.pImageInfo = &ii;
    vkUpdateDescriptorSets(device_, 1, &ws, 0, nullptr);

    VkClearValue black{};
    VkRenderPassBeginInfo bi{VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
    bi.renderPass = pass_; bi.framebuffer = fb_; bi.renderArea = {{0, 0}, {w_, h_}}; bi.clearValueCount = 1; bi.pClearValues = &black;
    vkCmdBeginRenderPass(cmd, &bi, VK_SUBPASS_CONTENTS_INLINE);
    const int32_t l = std::max(d.x, 0), t = std::max(d.y, 0);
    const int32_t r = std::min(d.x + d.w, (int32_t)w_), b = std::min(d.y + d.h, (int32_t)h_);
    if (r > l && b > t) {
        VkViewport vp{0, 0, (float)w_, (float)h_, 0, 1};
        VkRect2D sc{{l, t}, {(uint32_t)(r - l), (uint32_t)(b - t)}};
        const float push[12] = {(float)d.x, (float)d.y, (float)(d.cropW * d.kx) / (float)d.w, (float)(d.cropH * d.ky) / (float)d.h,
                                1.0f / (float)d.kx, 1.0f / (float)d.ky, (float)(d.cropW - 1), (float)(d.cropH - 1),
                                (float)d.cropX, (float)d.cropY, 1.0f / (float)d.imageW, 1.0f / (float)d.imageH};
        vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipe_);
        vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, layout_, 0, 1, &sets_[frame], 0, nullptr);
        vkCmdPushConstants(cmd, layout_, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof push, push);
        vkCmdSetViewport(cmd, 0, 1, &vp);
        vkCmdSetScissor(cmd, 0, 1, &sc);
        vkCmdDraw(cmd, 3, 1, 0, 0);
    }
    vkCmdEndRenderPass(cmd);
}

void VkSharp::dropTargets() {
    for (auto& t : targets_) { vkDestroyFramebuffer(device_, t.fb, nullptr); vkDestroyImageView(device_, t.view, nullptr); }
    targets_.clear();
    fb_ = VK_NULL_HANDLE; w_ = h_ = 0;
}

void VkSharp::dropPipeline() {
    dropTargets();
    if (pipe_) vkDestroyPipeline(device_, pipe_, nullptr);
    if (pass_) vkDestroyRenderPass(device_, pass_, nullptr);
    if (pool_) vkDestroyDescriptorPool(device_, pool_, nullptr);
    if (layout_) vkDestroyPipelineLayout(device_, layout_, nullptr);
    if (setLayout_) vkDestroyDescriptorSetLayout(device_, setLayout_, nullptr);
    if (sampler_) vkDestroySampler(device_, sampler_, nullptr);
    pipe_ = VK_NULL_HANDLE; pass_ = VK_NULL_HANDLE; pool_ = VK_NULL_HANDLE; layout_ = VK_NULL_HANDLE;
    setLayout_ = VK_NULL_HANDLE; sampler_ = VK_NULL_HANDLE; format_ = VK_FORMAT_UNDEFINED;
}

void VkSharp::destroy() {
    if (!device_) return;
    dropPipeline();
    device_ = VK_NULL_HANDLE; failed_ = false;
}
