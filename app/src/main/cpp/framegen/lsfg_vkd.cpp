// Joey64 private port, 2026-12-21. See ORIGIN.md.

#include "lsfg_vkd.h"


#include <android/log.h>

LsfgVkDispatch vkd;

namespace {
bool g_ready = false;
}

bool lsfgVkdInit(VkInstance instance, VkDevice device, PFN_vkGetInstanceProcAddr gi, PFN_vkGetDeviceProcAddr gd) {
    if (!instance || !device || !gi || !gd) return false;
    LsfgVkDispatch table;
    table.AllocateDescriptorSets = reinterpret_cast<PFN_vkAllocateDescriptorSets>(gd(device, "vkAllocateDescriptorSets"));
    table.AllocateMemory = reinterpret_cast<PFN_vkAllocateMemory>(gd(device, "vkAllocateMemory"));
    table.BindBufferMemory = reinterpret_cast<PFN_vkBindBufferMemory>(gd(device, "vkBindBufferMemory"));
    table.BindImageMemory = reinterpret_cast<PFN_vkBindImageMemory>(gd(device, "vkBindImageMemory"));
    table.CmdBindDescriptorSets = reinterpret_cast<PFN_vkCmdBindDescriptorSets>(gd(device, "vkCmdBindDescriptorSets"));
    table.CmdBindPipeline = reinterpret_cast<PFN_vkCmdBindPipeline>(gd(device, "vkCmdBindPipeline"));
    table.CmdCopyImage = reinterpret_cast<PFN_vkCmdCopyImage>(gd(device, "vkCmdCopyImage"));
    table.CmdBlitImage = reinterpret_cast<PFN_vkCmdBlitImage>(gd(device, "vkCmdBlitImage"));
    table.CmdDispatch = reinterpret_cast<PFN_vkCmdDispatch>(gd(device, "vkCmdDispatch"));
    table.CmdPipelineBarrier = reinterpret_cast<PFN_vkCmdPipelineBarrier>(gd(device, "vkCmdPipelineBarrier"));
    table.CreateBuffer = reinterpret_cast<PFN_vkCreateBuffer>(gd(device, "vkCreateBuffer"));
    table.CreateComputePipelines = reinterpret_cast<PFN_vkCreateComputePipelines>(gd(device, "vkCreateComputePipelines"));
    table.CreateDescriptorPool = reinterpret_cast<PFN_vkCreateDescriptorPool>(gd(device, "vkCreateDescriptorPool"));
    table.CreateDescriptorSetLayout = reinterpret_cast<PFN_vkCreateDescriptorSetLayout>(gd(device, "vkCreateDescriptorSetLayout"));
    table.CreateImage = reinterpret_cast<PFN_vkCreateImage>(gd(device, "vkCreateImage"));
    table.CreateImageView = reinterpret_cast<PFN_vkCreateImageView>(gd(device, "vkCreateImageView"));
    table.CreatePipelineCache = reinterpret_cast<PFN_vkCreatePipelineCache>(gd(device, "vkCreatePipelineCache"));
    table.DestroyPipelineCache = reinterpret_cast<PFN_vkDestroyPipelineCache>(gd(device, "vkDestroyPipelineCache"));
    table.CreatePipelineLayout = reinterpret_cast<PFN_vkCreatePipelineLayout>(gd(device, "vkCreatePipelineLayout"));
    table.CreateSampler = reinterpret_cast<PFN_vkCreateSampler>(gd(device, "vkCreateSampler"));
    table.CreateShaderModule = reinterpret_cast<PFN_vkCreateShaderModule>(gd(device, "vkCreateShaderModule"));
    table.DestroyBuffer = reinterpret_cast<PFN_vkDestroyBuffer>(gd(device, "vkDestroyBuffer"));
    table.DestroyDescriptorPool = reinterpret_cast<PFN_vkDestroyDescriptorPool>(gd(device, "vkDestroyDescriptorPool"));
    table.DestroyDescriptorSetLayout = reinterpret_cast<PFN_vkDestroyDescriptorSetLayout>(gd(device, "vkDestroyDescriptorSetLayout"));
    table.DestroyImage = reinterpret_cast<PFN_vkDestroyImage>(gd(device, "vkDestroyImage"));
    table.DestroyImageView = reinterpret_cast<PFN_vkDestroyImageView>(gd(device, "vkDestroyImageView"));
    table.DestroyPipeline = reinterpret_cast<PFN_vkDestroyPipeline>(gd(device, "vkDestroyPipeline"));
    table.DestroyPipelineLayout = reinterpret_cast<PFN_vkDestroyPipelineLayout>(gd(device, "vkDestroyPipelineLayout"));
    table.DestroySampler = reinterpret_cast<PFN_vkDestroySampler>(gd(device, "vkDestroySampler"));
    table.DestroyShaderModule = reinterpret_cast<PFN_vkDestroyShaderModule>(gd(device, "vkDestroyShaderModule"));
    table.FreeMemory = reinterpret_cast<PFN_vkFreeMemory>(gd(device, "vkFreeMemory"));
    table.GetBufferMemoryRequirements = reinterpret_cast<PFN_vkGetBufferMemoryRequirements>(gd(device, "vkGetBufferMemoryRequirements"));
    table.GetImageMemoryRequirements = reinterpret_cast<PFN_vkGetImageMemoryRequirements>(gd(device, "vkGetImageMemoryRequirements"));
    table.GetPhysicalDeviceMemoryProperties = reinterpret_cast<PFN_vkGetPhysicalDeviceMemoryProperties>(gi(instance, "vkGetPhysicalDeviceMemoryProperties"));
    table.MapMemory = reinterpret_cast<PFN_vkMapMemory>(gd(device, "vkMapMemory"));
    table.UnmapMemory = reinterpret_cast<PFN_vkUnmapMemory>(gd(device, "vkUnmapMemory"));
    table.UpdateDescriptorSets = reinterpret_cast<PFN_vkUpdateDescriptorSets>(gd(device, "vkUpdateDescriptorSets"));
    table.CmdCopyBufferToImage = reinterpret_cast<PFN_vkCmdCopyBufferToImage>(gd(device, "vkCmdCopyBufferToImage"));
    table.CmdCopyImageToBuffer = reinterpret_cast<PFN_vkCmdCopyImageToBuffer>(gd(device, "vkCmdCopyImageToBuffer"));
    table.WaitForFences = reinterpret_cast<PFN_vkWaitForFences>(gd(device, "vkWaitForFences"));
    table.GetPhysicalDeviceFormatProperties = reinterpret_cast<PFN_vkGetPhysicalDeviceFormatProperties>(gi(instance, "vkGetPhysicalDeviceFormatProperties"));
    table.GetPhysicalDeviceImageFormatProperties = reinterpret_cast<PFN_vkGetPhysicalDeviceImageFormatProperties>(gi(instance, "vkGetPhysicalDeviceImageFormatProperties"));
    table.GetImageSubresourceLayout = reinterpret_cast<PFN_vkGetImageSubresourceLayout>(gd(device, "vkGetImageSubresourceLayout"));
    table.GetMemoryFdPropertiesKHR = reinterpret_cast<PFN_vkGetMemoryFdPropertiesKHR>(gd(device, "vkGetMemoryFdPropertiesKHR"));
    table.CmdClearColorImage = reinterpret_cast<PFN_vkCmdClearColorImage>(gd(device, "vkCmdClearColorImage"));
    bool ok = true;
#define COPY(fn)                                                                   \
    do {                                                                           \
        vkd.fn = table.fn;                                                         \
        if (!vkd.fn) {                                                             \
            __android_log_print(ANDROID_LOG_ERROR, "LsfgVkd",                      \
                                "entry point vk" #fn " did not resolve");          \
            ok = false;                                                            \
        }                                                                          \
    } while (0)

    COPY(AllocateDescriptorSets);
    COPY(AllocateMemory);
    COPY(BindBufferMemory);
    COPY(BindImageMemory);
    COPY(CmdBindDescriptorSets);
    COPY(CmdBindPipeline);
    COPY(CmdCopyImage);
    COPY(CmdBlitImage);
    COPY(CmdDispatch);
    COPY(CmdPipelineBarrier);
    COPY(CreateBuffer);
    COPY(CreateComputePipelines);
    COPY(CreateDescriptorPool);
    COPY(CreateDescriptorSetLayout);
    COPY(CreateImage);
    COPY(CreateImageView);
    COPY(CreatePipelineCache);
    COPY(DestroyPipelineCache);
    COPY(CreatePipelineLayout);
    COPY(CreateSampler);
    COPY(CreateShaderModule);
    COPY(DestroyBuffer);
    COPY(DestroyDescriptorPool);
    COPY(DestroyDescriptorSetLayout);
    COPY(DestroyImage);
    COPY(DestroyImageView);
    COPY(DestroyPipeline);
    COPY(DestroyPipelineLayout);
    COPY(DestroySampler);
    COPY(DestroyShaderModule);
    COPY(FreeMemory);
    COPY(GetBufferMemoryRequirements);
    COPY(GetImageMemoryRequirements);
    COPY(GetPhysicalDeviceMemoryProperties);
    COPY(MapMemory);
    COPY(UnmapMemory);
    COPY(UpdateDescriptorSets);
#undef COPY
    vkd.CmdCopyBufferToImage = table.CmdCopyBufferToImage;
    vkd.CmdCopyImageToBuffer = table.CmdCopyImageToBuffer;
    vkd.WaitForFences = table.WaitForFences;
    vkd.GetPhysicalDeviceFormatProperties = table.GetPhysicalDeviceFormatProperties;
    vkd.GetPhysicalDeviceImageFormatProperties = table.GetPhysicalDeviceImageFormatProperties;
    vkd.GetImageSubresourceLayout = table.GetImageSubresourceLayout;
    vkd.GetMemoryFdPropertiesKHR = table.GetMemoryFdPropertiesKHR;
    vkd.CmdClearColorImage = table.CmdClearColorImage;

    g_ready = ok;
    return ok;
}

bool lsfgVkdReady() { return g_ready; }
