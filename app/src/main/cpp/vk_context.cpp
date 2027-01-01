#include <vector>
#include "joeylog.h"
#include "dev_env.h"
#include "vk_context.h"
#include "one_compile.h"
#ifdef JOEY64_LS_PILOT
#include "framegen/session.h"
#include "framegen/player_modules.h"
#endif
#include "display_opts.h"
#include "hitch_monitor.h"
#include "screen_call.h"
#include "pace_aside.h"
#include "pace_lead.h"
#include "present_margin_stats.h"
#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <dlfcn.h>
#include <pthread.h>
#include <sched.h>
#include <sys/resource.h>
#include <string>
#include <adrenotools/driver.h>
// Dev env N64_LOG_ERR=1 logs info at error level, for devices whose logd drops everything
// below error (Retroid Pocket Duo).
#define LOGI(...) joeyLog(ANDROID_LOG_INFO, "joey64host", __VA_ARGS__)
#define LOGE(...) joeyLog(ANDROID_LOG_ERROR, "joey64host", __VA_ARGS__)

namespace {
int64_t monoNs() {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000000000 + ts.tv_nsec;
}
#define VK_FUNCS(X) X(vkAcquireNextImageKHR) X(vkAllocateCommandBuffers) X(vkBeginCommandBuffer) X(vkCmdBlitImage) X(vkCmdClearColorImage) X(vkCmdPipelineBarrier) X(vkCreateAndroidSurfaceKHR) X(vkCreateCommandPool) X(vkCreateDevice) X(vkCreateFence) X(vkCreateSemaphore) X(vkCreateSwapchainKHR) X(vkDestroyCommandPool) X(vkDestroyDevice) X(vkDestroyFence) X(vkDestroyInstance) X(vkDestroySemaphore) X(vkDestroySurfaceKHR) X(vkDestroySwapchainKHR) X(vkDeviceWaitIdle) X(vkEndCommandBuffer) X(vkEnumerateDeviceExtensionProperties) X(vkEnumeratePhysicalDevices) X(vkFreeCommandBuffers) X(vkGetDeviceQueue) X(vkGetPhysicalDeviceFeatures2) X(vkGetPhysicalDeviceProperties) X(vkGetPhysicalDeviceProperties2) X(vkGetPhysicalDeviceQueueFamilyProperties) X(vkGetPhysicalDeviceSurfaceCapabilitiesKHR) X(vkGetPhysicalDeviceSurfaceFormatsKHR) X(vkGetPhysicalDeviceSurfacePresentModesKHR) X(vkGetPhysicalDeviceSurfaceSupportKHR) X(vkGetSwapchainImagesKHR) X(vkQueuePresentKHR) X(vkQueueSubmit) X(vkResetCommandBuffer) X(vkResetFences) X(vkWaitForFences) X(vkGetFenceStatus) X(vkGetDeviceProcAddr) X(vkCreateImage) X(vkDestroyImage) X(vkGetImageMemoryRequirements) X(vkAllocateMemory) X(vkFreeMemory) X(vkBindImageMemory) X(vkGetPhysicalDeviceMemoryProperties) X(vkQueueWaitIdle) X(vkCreateImageView) X(vkDestroyImageView) X(vkCreateBuffer) X(vkDestroyBuffer) X(vkGetBufferMemoryRequirements) X(vkBindBufferMemory) X(vkMapMemory) X(vkUnmapMemory) X(vkCmdCopyImage) X(vkCmdCopyImageToBuffer) X(vkInvalidateMappedMemoryRanges) X(vkCreateQueryPool) X(vkDestroyQueryPool) X(vkCmdResetQueryPool) X(vkCmdWriteTimestamp) X(vkGetQueryPoolResults)
#define VK_DECLARE(f) PFN_##f f = nullptr;
VK_FUNCS(VK_DECLARE)
PFN_vkCreateInstance vkCreateInstance = nullptr;

std::string g_driverDir, g_driverName, g_hookDir, g_tmpDir;
// Loaded once per process and never closed (drivers like Turnip don't survive dlclose); shared by
// probe() and init(). g_customFailed: the custom driver didn't load or has no usable GPU.
void* g_sysLib = nullptr;
void* g_customLib = nullptr;
bool g_customFailed = false;
// hostQueryReset from the last probe of the system [0] and the custom [1] driver: 1 yes, 0 no, -1 not probed.
int g_hostReset[2] = {-1, -1};
// maxComputeWorkGroupInvocations from the last probe of the system [0] and the custom [1] driver, 0 not probed.
std::atomic<uint32_t> g_groupLimit[2]{};

void* systemLibrary() {
    if (!g_sysLib) g_sysLib = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    return g_sysLib;
}

// N64_VK_DIRECT=1 (test switch, 2026-11-22, from WatermelonDS 0.8.0.rc4 openDriverWithAndroidSurface): open the custom
// driver itself as a Vulkan ICD (loader interface 5, vk_icdGetInstanceProcAddr) so it draws through its own Android
// surface, with no loader and no adrenotools hooks in between. Mesa drivers for Mali have their own Android
// surface code but did not start through adrenotools on the RG353P. Any failed check falls back to adrenotools.
// g_customGipa: set when the driver was opened this way (no exported vkGetInstanceProcAddr then).
PFN_vkGetInstanceProcAddr g_customGipa = nullptr;

void* openDirect() {
    const std::string path = g_driverDir + g_driverName;
    void* h = dlopen(path.c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!h) { LOGE("vulkan direct: dlopen %s: %s", path.c_str(), dlerror()); return nullptr; }
    auto get = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(h, "vk_icdGetInstanceProcAddr"));
    using Negotiate = VkResult (VKAPI_PTR*)(uint32_t*);
    auto negotiate = reinterpret_cast<Negotiate>(dlsym(h, "vk_icdNegotiateLoaderICDInterfaceVersion"));
    if (!negotiate && get) negotiate = reinterpret_cast<Negotiate>(get(VK_NULL_HANDLE, "vk_icdNegotiateLoaderICDInterfaceVersion"));
    uint32_t version = 5;
    const char* why = nullptr;
    if (!get) why = "no vk_icdGetInstanceProcAddr";
    else if (!negotiate) why = "no vk_icdNegotiateLoaderICDInterfaceVersion";
    else if (negotiate(&version) != VK_SUCCESS || version != 5) why = "loader interface 5 refused";
    uint32_t api = 0, n = 0;
    std::vector<VkExtensionProperties> exts;
    if (!why) {
        auto ver = reinterpret_cast<PFN_vkEnumerateInstanceVersion>(get(VK_NULL_HANDLE, "vkEnumerateInstanceVersion"));
        auto en = reinterpret_cast<PFN_vkEnumerateInstanceExtensionProperties>(get(VK_NULL_HANDLE, "vkEnumerateInstanceExtensionProperties"));
        if (!ver || ver(&api) != VK_SUCCESS || api < VK_API_VERSION_1_1) why = "below Vulkan 1.1";
        else if (!get(VK_NULL_HANDLE, "vkCreateInstance")) why = "no vkCreateInstance";
        else if (!en || en(nullptr, &n, nullptr) != VK_SUCCESS || !n) why = "no instance extensions";
        else { exts.resize(n); if (en(nullptr, &n, exts.data()) != VK_SUCCESS) why = "no instance extensions"; else exts.resize(n); }
    }
    auto has = [&](const char* name) {
        for (auto& e : exts) if (!strcmp(e.extensionName, name)) return true;
        return false;
    };
    if (!why && (!has(VK_KHR_SURFACE_EXTENSION_NAME) || !has(VK_KHR_ANDROID_SURFACE_EXTENSION_NAME)))
        why = "no Android surface of its own";
    if (why) { LOGI("vulkan direct: %s: %s, using adrenotools", g_driverName.c_str(), why); dlclose(h); return nullptr; }
    g_customGipa = get;
    LOGI("vulkan direct: %s opened as an ICD (interface 5, Vulkan %u.%u), its own Android surface", g_driverName.c_str(),
         VK_VERSION_MAJOR(api), VK_VERSION_MINOR(api));
    return h;
}

void* customLibrary() {
    static const bool direct = getenv("N64_VK_DIRECT") && *getenv("N64_VK_DIRECT") == '1';
    if (!g_customLib && !g_customFailed && !g_driverName.empty() && direct) {
        g_customGipa = nullptr;
        g_customLib = openDirect();
        if (g_customLib) LOGI("vulkan: loaded custom driver %s%s directly", g_driverDir.c_str(), g_driverName.c_str());
    }
    if (!g_customLib && !g_customFailed && !g_driverName.empty()) {
        g_customGipa = nullptr;
        g_customLib = adrenotools_open_libvulkan(RTLD_NOW, ADRENOTOOLS_DRIVER_CUSTOM, g_tmpDir.c_str(), g_hookDir.c_str(),
                                                 g_driverDir.c_str(), g_driverName.c_str(), nullptr, nullptr);
        if (g_customLib) LOGI("vulkan: loaded custom driver %s%s", g_driverDir.c_str(), g_driverName.c_str());
        else { LOGE("vulkan: custom driver %s failed to load", g_driverName.c_str()); g_customFailed = true; }
    }
    return g_customLib;
}
bool hasExt(const std::vector<VkExtensionProperties>& exts, const char* name) {
    for (auto& e : exts) if (!strcmp(e.extensionName, name)) return true;
    return false;
}

void imageBarrier(VkCommandBuffer cmd, VkImage image, const VkImageSubresourceRange& range,
                  VkImageLayout from, VkImageLayout to, VkAccessFlags srcAccess, VkAccessFlags dstAccess,
                  VkPipelineStageFlags srcStage, VkPipelineStageFlags dstStage,
                  uint32_t srcFamily = VK_QUEUE_FAMILY_IGNORED, uint32_t dstFamily = VK_QUEUE_FAMILY_IGNORED) {
    VkImageMemoryBarrier b{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
    b.srcAccessMask = srcAccess; b.dstAccessMask = dstAccess;
    b.oldLayout = from; b.newLayout = to;
    b.srcQueueFamilyIndex = srcFamily; b.dstQueueFamilyIndex = dstFamily;
    b.image = image; b.subresourceRange = range;
    vkCmdPipelineBarrier(cmd, srcStage, dstStage, 0, 0, nullptr, 0, nullptr, 1, &b);
}

const VkImageSubresourceRange kColorRange{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
} // namespace

void VkContext::setCustomDriver(const char* driverDir, const char* libName, const char* hookDir,
                                const char* tmpDir) {
    g_driverDir = driverDir; g_driverName = libName; g_hookDir = hookDir; g_tmpDir = tmpDir;
    g_customLib = nullptr; g_customFailed = false; g_customGipa = nullptr;
}

bool VkContext::customDriver() { return g_customLib && !g_customFailed; }

int VkContext::hostQueryReset() {
    // the library init() will use: the custom driver when it loaded and probed, else the system's
    return g_customLib && !g_customFailed ? g_hostReset[1] : g_hostReset[0];
}

uint32_t VkContext::computeGroupLimit(bool custom) { return g_groupLimit[custom ? 1 : 0].load(std::memory_order_relaxed); }

std::string VkContext::probe(bool custom) {
    g_hostReset[custom ? 1 : 0] = -1;
    g_groupLimit[custom ? 1 : 0].store(0, std::memory_order_relaxed);
    void* lib = custom ? customLibrary() : systemLibrary();
    if (!lib) return "";
    auto gipa = custom && g_customGipa ? g_customGipa : reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(lib, "vkGetInstanceProcAddr"));
    auto create = gipa ? reinterpret_cast<PFN_vkCreateInstance>(gipa(VK_NULL_HANDLE, "vkCreateInstance")) : nullptr;
    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    // The probe asks for the loader's own version (up to 1.3), so the features it reads are what the driver has at
    // its best, not only what a 1.1 instance sees; the game's instance stays at the core's 1.1
    uint32_t instVersion = VK_API_VERSION_1_1;
    if (auto enumVer = gipa ? reinterpret_cast<PFN_vkEnumerateInstanceVersion>(gipa(VK_NULL_HANDLE, "vkEnumerateInstanceVersion")) : nullptr)
        if (enumVer(&instVersion) != VK_SUCCESS) instVersion = VK_API_VERSION_1_1;
    app.apiVersion = std::max(VK_API_VERSION_1_1, std::min(instVersion, VK_API_VERSION_1_3));
    VkInstanceCreateInfo ici{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    ici.pApplicationInfo = &app;
    VkInstance inst = VK_NULL_HANDLE;
    std::string out;
    if (create && create(&ici, nullptr, &inst) == VK_SUCCESS) {
        auto enumerate = reinterpret_cast<PFN_vkEnumeratePhysicalDevices>(gipa(inst, "vkEnumeratePhysicalDevices"));
        auto getProps = reinterpret_cast<PFN_vkGetPhysicalDeviceProperties>(gipa(inst, "vkGetPhysicalDeviceProperties"));
        auto destroyInst = reinterpret_cast<PFN_vkDestroyInstance>(gipa(inst, "vkDestroyInstance"));
        auto getFeatures2 = reinterpret_cast<PFN_vkGetPhysicalDeviceFeatures2>(gipa(inst, "vkGetPhysicalDeviceFeatures2"));
        auto getProps2 = reinterpret_cast<PFN_vkGetPhysicalDeviceProperties2>(gipa(inst, "vkGetPhysicalDeviceProperties2"));
        uint32_t n = 1;
        VkPhysicalDevice gpu = VK_NULL_HANDLE;
        VkResult r = enumerate(inst, &n, &gpu);
        if ((r == VK_SUCCESS || r == VK_INCOMPLETE) && n && gpu) {
            VkPhysicalDeviceProperties props;
            getProps(gpu, &props);
            g_hostReset[custom ? 1 : 0] = 0;   // until the features say otherwise below
            // parallel-RDP was written for 16-bit and 8-bit storage buffers (storageBuffer16BitAccess, storageBuffer8BitAccess);
            // since core no-storage-main the core runs without them (32-bit fallback shaders, a few % slower), so the field
            // now says whether the driver has them natively. It runs on a Vulkan 1.1 instance (the core's
            // application info), so Granite takes 8-bit storage only through VK_KHR_8bit_storage: the driver must list
            // it. The Adreno 610 (Snapdragon 665) has no 16-bit storage on its Qualcomm driver or Turnip. The Adreno 650
            // (Snapdragon 865, RP Mini V2 tester report 2026-11-08) failed Granite's 8-bit check on its Qualcomm driver,
            // the bundled Turnip and four dev Turnips; Mesa sets storage_8bit (feature and extension) only on a7xx
            // and keeps a6xx at Vulkan 1.3 for it. The field: 1 both native, 0 not both (the core's fallback), -1 not asked.
            int s16 = -1;
            if (getFeatures2 && props.apiVersion >= VK_API_VERSION_1_1) {
                bool ext8 = false, extReset = false;
                auto enumExt = reinterpret_cast<PFN_vkEnumerateDeviceExtensionProperties>(gipa(inst, "vkEnumerateDeviceExtensionProperties"));
                uint32_t ne = 0;
                if (enumExt && enumExt(gpu, nullptr, &ne, nullptr) == VK_SUCCESS && ne) {
                    std::vector<VkExtensionProperties> ext(ne);
                    if (enumExt(gpu, nullptr, &ne, ext.data()) == VK_SUCCESS)
                        for (uint32_t i = 0; i < ne; i++)
                            if (!strcmp(ext[i].extensionName, VK_KHR_8BIT_STORAGE_EXTENSION_NAME)) ext8 = true;
                            else if (!strcmp(ext[i].extensionName, VK_EXT_HOST_QUERY_RESET_EXTENSION_NAME)) extReset = true;
                }
                // 8-bit storage is core in Vulkan 1.2; its struct is only chained when the driver knows it
                bool core8 = props.apiVersion >= VK_API_VERSION_1_2 && app.apiVersion >= VK_API_VERSION_1_2;
                VkPhysicalDevice16BitStorageFeatures f16{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_16BIT_STORAGE_FEATURES};
                VkPhysicalDevice8BitStorageFeatures f8{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_8BIT_STORAGE_FEATURES};
                VkPhysicalDeviceFeatures2 f2{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2};
                // hostQueryReset (audit 0.2.13 S4): what parallel-RDP's QueryPool needs for its timestamps (Granite takes it
                // as the Vulkan 1.2 core feature, or through VK_EXT_host_query_reset, which the core enables when listed);
                // the host turns N64_GPU_TIME on only where it's there (hostQueryReset()).
                VkPhysicalDeviceHostQueryResetFeatures fReset{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_HOST_QUERY_RESET_FEATURES};
                const bool askReset = core8 || extReset;   // core8: a 1.2 device on a 1.2 instance
                f2.pNext = &f16;
                if (ext8 || core8) f16.pNext = &f8;
                if (askReset) { fReset.pNext = f2.pNext; f2.pNext = &fReset; }
                getFeatures2(gpu, &f2);
                g_hostReset[custom ? 1 : 0] = askReset && fReset.hostQueryReset ? 1 : 0;
                LOGI("vulkan probe (%s): hostQueryReset %s", custom ? "custom" : "system",
                     g_hostReset[custom ? 1 : 0] ? (core8 ? "yes (Vulkan 1.2)" : "yes (VK_EXT_host_query_reset)") : "no");
                bool s8 = f8.storageBuffer8BitAccess;
                // The core asks for a Vulkan 1.2 instance since core vk12 (31663e8), so Granite also takes 8-bit storage
                // as a 1.2 core feature (PurpleVK on the Adreno 650 has it only that way, tester report 2026-11-08 19:32).
                s16 = f16.storageBuffer16BitAccess && s8 && (ext8 || core8) ? 1 : 0;
                LOGI("vulkan probe (%s): instance %u.%u, device %u.%u; storage buffers 16-bit %d, 8-bit %d, "
                     "VK_KHR_8bit_storage %s%s", custom ? "custom" : "system",
                     VK_VERSION_MAJOR(app.apiVersion), VK_VERSION_MINOR(app.apiVersion),
                     VK_VERSION_MAJOR(props.apiVersion), VK_VERSION_MINOR(props.apiVersion),
                     f16.storageBuffer16BitAccess ? 1 : 0, s8 ? 1 : 0, ext8 ? "listed" : "not listed",
                     s8 && !ext8 ? " (8-bit storage only as Vulkan 1.2 core: needs the core's 1.2 instance)" : "");
            }
            // The driver's own name and version (Vulkan 1.2), for Settings › On screen's stats.
            std::string driver;
            if (getProps2 && props.apiVersion >= VK_API_VERSION_1_2) {
                VkPhysicalDeviceDriverProperties dp{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES};
                VkPhysicalDeviceProperties2 p2{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2};
                p2.pNext = &dp;
                getProps2(gpu, &p2);
                driver = std::string(dp.driverName) + (dp.driverInfo[0] ? std::string(", ") + dp.driverInfo : "");
                for (char& c : driver) if (c == '|' || c == '\n') c = ' ';
            }
            // A custom .so that isn't a driver can still "load" through adrenotools and hand back the phone's own driver
            // (Odin 3 Portal 2026-11-29: a garbage user driver probed as the Qualcomm one, so the pick was never marked
            // "Didn't load"). The custom probe naming the system probe's driver and version = it didn't load.
            static std::string systemDriver;
            if (!custom) systemDriver = driver;
            else if (!driver.empty() && driver == systemDriver) {
                LOGE("vulkan probe (custom): %s is the phone's own driver (%s): the custom driver didn't load",
                     g_driverName.c_str(), driver.c_str());
                destroyInst(inst, nullptr);
                g_customFailed = true; g_customLib = nullptr; g_customGipa = nullptr;
                return "";
            }
            g_groupLimit[custom ? 1 : 0].store(props.limits.maxComputeWorkGroupInvocations, std::memory_order_relaxed);
            char buf[640];
            // The 4th field, maxStorageBufferRange in MB, caps parallel-RDP's upscaling (MainActivity.capUpscaling).
            snprintf(buf, sizeof buf, "%u|%u.%u|%d|%u|%s|%s", props.vendorID, VK_VERSION_MAJOR(props.apiVersion),
                     VK_VERSION_MINOR(props.apiVersion), s16, props.limits.maxStorageBufferRange >> 20, props.deviceName, driver.c_str());
            out = buf;
        }
        destroyInst(inst, nullptr);
    }
    if (out.empty() && custom) { g_customFailed = true; g_customLib = nullptr; g_customGipa = nullptr; }
    LOGI("vulkan probe (%s): %s", custom ? "custom" : "system", out.empty() ? "no usable GPU" : out.c_str());
    return out;
}

PFN_vkGetInstanceProcAddr VkContext::instanceProcAddr() {
    void* lib = customLibrary();
    if (!lib) lib = systemLibrary();
    if (!lib) return nullptr;
    return lib == g_customLib && g_customGipa ? g_customGipa
                                              : reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(lib, "vkGetInstanceProcAddr"));
}

bool VkContext::loadLibrary() {
    lib_ = customLibrary();
    if (!lib_ && !g_driverName.empty()) LOGE("vulkan: custom driver %s unusable, using system driver", g_driverName.c_str());
    if (!lib_) lib_ = systemLibrary();
    if (!lib_) { LOGE("cannot load libvulkan.so"); return false; }
    gipa_ = lib_ == g_customLib && g_customGipa ? g_customGipa
                                                : reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(lib_, "vkGetInstanceProcAddr"));
    if (!gipa_) { LOGE("no vkGetInstanceProcAddr"); return false; }
    vkCreateInstance = reinterpret_cast<PFN_vkCreateInstance>(gipa_(VK_NULL_HANDLE, "vkCreateInstance"));
    return vkCreateInstance != nullptr;
}

bool VkContext::init(const retro_hw_render_context_negotiation_interface_vulkan* negotiation) {
    negotiation_ = negotiation;
    lost_ = false; losing_ = false;
    autoTimed_ = false; autoSum_ = 0; autoN_ = 0; autoLogSum_ = 0; autoLogN_ = 0; autoFrom_ = 0; // auto pacing starts on Steady
    autoBack_ = false; autoP2dSum_ = 0; autoP2dN_ = 0; steadyP2d_ = 0; timedSeen_ = 0;
    fastPace_ = true; fastN_ = 0; fastLate_ = 0; missN_ = 0; fastWin_ = 0; fastT0_ = 0;
    stepNs_ = 0; stepAge_ = 0; aimNext_ = -1; oddAims_ = oddLate_ = probeLeft_ = sinceProbe_ = 0; oddDead_ = false;
    if (!loadLibrary()) return false;

    VkApplicationInfo defaultApp{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    defaultApp.pApplicationName = "Joey64";
    defaultApp.apiVersion = VK_API_VERSION_1_1;
    const VkApplicationInfo* app = &defaultApp;
    if (negotiation_ && negotiation_->get_application_info && negotiation_->get_application_info())
        app = negotiation_->get_application_info();

    // An HDR10 TV may connect after Vulkan starts on an SDR handheld. Only enable advertised extensions.
    bool hdrSpace = false;
    {
        auto list = reinterpret_cast<PFN_vkEnumerateInstanceExtensionProperties>(gipa_(VK_NULL_HANDLE, "vkEnumerateInstanceExtensionProperties"));
        uint32_t n = 0;
        if (list && list(nullptr, &n, nullptr) == VK_SUCCESS) {
            std::vector<VkExtensionProperties> avail(n);
            list(nullptr, &n, avail.data());
            hdrSpace = hasExt(avail, VK_EXT_SWAPCHAIN_COLOR_SPACE_EXTENSION_NAME);
        }
    }
    const char* instExts[] = {VK_KHR_SURFACE_EXTENSION_NAME, VK_KHR_ANDROID_SURFACE_EXTENSION_NAME, VK_EXT_SWAPCHAIN_COLOR_SPACE_EXTENSION_NAME};
    VkInstanceCreateInfo ici{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    ici.pApplicationInfo = app;
    ici.enabledExtensionCount = hdrSpace ? 3 : 2;
    ici.ppEnabledExtensionNames = instExts;
    if (vkCreateInstance(&ici, nullptr, &instance_) != VK_SUCCESS) { LOGE("vkCreateInstance failed"); return false; }
#define VK_LOAD(f) f = reinterpret_cast<PFN_##f>(gipa_(instance_, #f));
    VK_FUNCS(VK_LOAD)
#undef VK_LOAD
    {
        uint32_t one = 1;
        VkPhysicalDevice first = VK_NULL_HANDLE;
        VkPhysicalDeviceProperties props{};
        VkResult r = vkEnumeratePhysicalDevices(instance_, &one, &first);
        if ((r == VK_SUCCESS || r == VK_INCOMPLETE) && first) vkGetPhysicalDeviceProperties(first, &props);
        if (host_one_compile::wanted(props.vendorID)) {
            gipa_ = host_one_compile::wrap(gipa_);
            vkGetDeviceProcAddr = reinterpret_cast<PFN_vkGetDeviceProcAddr>(gipa_(instance_, "vkGetDeviceProcAddr"));
            LOGI("vulkan: shaders and pipelines are made one at a time on this GPU (vendor 0x%x)", props.vendorID);
        }
    }

    // Display timing for the latency stats, if the first GPU (the one the core picks) offers it.
    bool displayTiming = false, hdrMeta = false;
    {
        uint32_t n = 1;
        VkPhysicalDevice first = VK_NULL_HANDLE;
        VkResult r = vkEnumeratePhysicalDevices(instance_, &n, &first);
        if ((r == VK_SUCCESS || r == VK_INCOMPLETE) && first) {
            uint32_t en = 0;
            vkEnumerateDeviceExtensionProperties(first, nullptr, &en, nullptr);
            std::vector<VkExtensionProperties> avail(en);
            vkEnumerateDeviceExtensionProperties(first, nullptr, &en, avail.data());
            displayTiming = hasExt(avail, VK_GOOGLE_DISPLAY_TIMING_EXTENSION_NAME);
            hdrMeta = hdrSpace && hasExt(avail, VK_EXT_HDR_METADATA_EXTENSION_NAME);
            if (VkHdr::possible()) LOGI("vulkan: HDR10 screen, colour spaces %s, HDR metadata %s", hdrSpace ? "yes" : "no", hdrMeta ? "yes" : "no");
        }
    }

    // Let the core create the device (Granite knows which extensions/features parallel-RDP wants).
    if (negotiation_ && negotiation_->create_device) {
        retro_vulkan_context ctx{};
        std::vector<const char*> devExts = {VK_KHR_SWAPCHAIN_EXTENSION_NAME};
        if (displayTiming) devExts.push_back(VK_GOOGLE_DISPLAY_TIMING_EXTENSION_NAME);
        if (hdrMeta) devExts.push_back(VK_EXT_HDR_METADATA_EXTENSION_NAME);
        VkPhysicalDeviceFeatures noFeatures{}; // Granite dereferences this, so never pass null
        if (negotiation_->create_device(&ctx, instance_, VK_NULL_HANDLE, VK_NULL_HANDLE, gipa_,
                                        devExts.data(), (unsigned)devExts.size(), nullptr, 0, &noFeatures)) {
            gpu_ = ctx.gpu; device_ = ctx.device; queue_ = ctx.queue; queueFamily_ = ctx.queue_family_index;
            LOGI("vulkan: device created by core");
        } else {
            LOGE("vulkan: core create_device failed, falling back");
        }
    }

    if (!device_) {
        uint32_t n = 0;
        vkEnumeratePhysicalDevices(instance_, &n, nullptr);
        if (!n) { LOGE("no Vulkan GPU"); return false; }
        std::vector<VkPhysicalDevice> gpus(n);
        vkEnumeratePhysicalDevices(instance_, &n, gpus.data());
        gpu_ = gpus[0];

        uint32_t qn = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(gpu_, &qn, nullptr);
        std::vector<VkQueueFamilyProperties> qfs(qn);
        vkGetPhysicalDeviceQueueFamilyProperties(gpu_, &qn, qfs.data());
        queueFamily_ = UINT32_MAX;
        for (uint32_t i = 0; i < qn; ++i)
            if ((qfs[i].queueFlags & (VK_QUEUE_GRAPHICS_BIT | VK_QUEUE_COMPUTE_BIT)) ==
                (VK_QUEUE_GRAPHICS_BIT | VK_QUEUE_COMPUTE_BIT)) { queueFamily_ = i; break; }
        if (queueFamily_ == UINT32_MAX) { LOGE("no graphics+compute queue"); return false; }

        uint32_t en = 0;
        vkEnumerateDeviceExtensionProperties(gpu_, nullptr, &en, nullptr);
        std::vector<VkExtensionProperties> avail(en);
        vkEnumerateDeviceExtensionProperties(gpu_, nullptr, &en, avail.data());
        std::vector<const char*> exts = {VK_KHR_SWAPCHAIN_EXTENSION_NAME};
        for (const char* e : {VK_GOOGLE_DISPLAY_TIMING_EXTENSION_NAME, "VK_KHR_8bit_storage", "VK_KHR_16bit_storage", "VK_KHR_shader_float16_int8",
                              "VK_EXT_external_memory_host", "VK_KHR_driver_properties",
                              "VK_KHR_timeline_semaphore", "VK_KHR_synchronization2"})
            if (hasExt(avail, e)) exts.push_back(e);

        // Enable everything the GPU supports; the core picks what it uses.
        VkPhysicalDeviceVulkan12Features f12{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES};
        VkPhysicalDeviceVulkan11Features f11{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_1_FEATURES};
        VkPhysicalDeviceFeatures2 f2{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2};
        VkPhysicalDeviceProperties props;
        vkGetPhysicalDeviceProperties(gpu_, &props);
        if (props.apiVersion >= VK_API_VERSION_1_2) { f2.pNext = &f11; f11.pNext = &f12; }
        vkGetPhysicalDeviceFeatures2(gpu_, &f2);

        float prio = 1.0f;
        VkDeviceQueueCreateInfo qci{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
        qci.queueFamilyIndex = queueFamily_; qci.queueCount = 1; qci.pQueuePriorities = &prio;
        VkDeviceCreateInfo dci{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
        dci.pNext = &f2;
        dci.queueCreateInfoCount = 1; dci.pQueueCreateInfos = &qci;
        dci.enabledExtensionCount = (uint32_t)exts.size(); dci.ppEnabledExtensionNames = exts.data();
        if (vkCreateDevice(gpu_, &dci, nullptr, &device_) != VK_SUCCESS) { LOGE("vkCreateDevice failed"); return false; }
        vkGetDeviceQueue(device_, queueFamily_, 0, &queue_);
        ownDevice_ = true;
    }

    if (displayTiming)
        getPastTiming_ = reinterpret_cast<PFN_vkGetPastPresentationTimingGOOGLE>(
            vkGetDeviceProcAddr(device_, "vkGetPastPresentationTimingGOOGLE"));
    if (displayTiming)
        getRefreshCycle_ = reinterpret_cast<PFN_vkGetRefreshCycleDurationGOOGLE>(
            vkGetDeviceProcAddr(device_, "vkGetRefreshCycleDurationGOOGLE"));
    LOGI("vulkan: display timing %s", getPastTiming_ ? "on" : "unavailable");

    VkPhysicalDeviceProperties props;
    vkGetPhysicalDeviceProperties(gpu_, &props);
    LOGI("vulkan: %s, api %u.%u.%u, driver 0x%x", props.deviceName, VK_VERSION_MAJOR(props.apiVersion),
         VK_VERSION_MINOR(props.apiVersion), VK_VERSION_PATCH(props.apiVersion), props.driverVersion);
    {
        VkPhysicalDeviceDriverProperties dp{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES};
        VkPhysicalDeviceProperties2 p2{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2};
        p2.pNext = &dp;
        if (props.apiVersion >= VK_API_VERSION_1_2) vkGetPhysicalDeviceProperties2(gpu_, &p2);
        char version[16]; snprintf(version, sizeof version, "0x%x", props.driverVersion);
        driverText_ = std::string(props.deviceName) + ", driver " + version + (dp.driverName[0] ? std::string(" ") + dp.driverName : "")
            + (dp.driverInfo[0] ? std::string(", ") + dp.driverInfo : "");
    }
    {
        // parallel-RDP's upscaling binds RDRAM x factor^2 as one storage buffer (8x: 512 MB), so these limits matter.
        VkPhysicalDeviceMemoryProperties mem;
        vkGetPhysicalDeviceMemoryProperties(gpu_, &mem);
        unsigned long long heap = 0;
        for (uint32_t i = 0; i < mem.memoryHeapCount; i++)
            if (mem.memoryHeaps[i].flags & VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) heap = std::max(heap, (unsigned long long)mem.memoryHeaps[i].size);
        LOGI("vulkan limits: maxStorageBufferRange %u MB, maxImageDimension2D %u, device-local heap %llu MB",
             props.limits.maxStorageBufferRange >> 20, props.limits.maxImageDimension2D, heap >> 20);
    }

    VkCommandPoolCreateInfo pci{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
    pci.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
    pci.queueFamilyIndex = queueFamily_;
    vkCreateCommandPool(device_, &pci, nullptr, &pool_);
    VkCommandBufferAllocateInfo ai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
    ai.commandPool = pool_; ai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY; ai.commandBufferCount = kSyncFrames;
    vkAllocateCommandBuffers(device_, &ai, frameCmds_);
    VkFenceCreateInfo fci{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
    fci.flags = VK_FENCE_CREATE_SIGNALED_BIT;
    for (auto& f : frameFences_) vkCreateFence(device_, &fci, nullptr, &f);
    static_assert(kSyncFrames == VkPost::kFrames, "present pass sets per frame");
    VkPhysicalDeviceMemoryProperties memProps;
    vkGetPhysicalDeviceMemoryProperties(gpu_, &memProps);
    post_.setDevice(device_, memProps, vkGetDeviceProcAddr, [this] {
        std::lock_guard<std::mutex> lk(queueMutex_);
        vkQueueWaitIdle(queue_);
    });
    {
        // Granite (the core's device) enables shaderFloat16 whenever VK_KHR_shader_float16_int8 lists it; our own
        // fallback device doesn't chain it on Vulkan 1.1, so only the core's counts.
        bool listed = false;
        uint32_t en = 0;
        vkEnumerateDeviceExtensionProperties(gpu_, nullptr, &en, nullptr);
        std::vector<VkExtensionProperties> avail(en);
        vkEnumerateDeviceExtensionProperties(gpu_, nullptr, &en, avail.data());
        listed = hasExt(avail, VK_KHR_SHADER_FLOAT16_INT8_EXTENSION_NAME);
        VkPhysicalDeviceShaderFloat16Int8Features f16{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SHADER_FLOAT16_INT8_FEATURES};
        VkPhysicalDeviceFeatures2 f2{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2};
        if (listed) { f2.pNext = &f16; vkGetPhysicalDeviceFeatures2(gpu_, &f2); }
        bool half = !ownDevice_ && listed && f16.shaderFloat16;
        post_.setFloat16(half);
        LOGI("vulkan: shaderFloat16 %s", half ? "on" : listed && f16.shaderFloat16 ? "supported, not enabled (own device)" : "no");
    }
    static_assert(kSyncFrames == VkLook::kFrames, "picture pass sets per frame");
    static_assert(kSyncFrames == VkHdr::kFrames, "HDR pass sets per frame");
    hdr_.setDevice(device_, memProps, vkGetDeviceProcAddr, hdrSpace, hdrMeta, [this] {
        std::lock_guard<std::mutex> lk(queueMutex_);
        vkQueueWaitIdle(queue_);
    });
    look_.setDevice(device_, memProps, vkGetDeviceProcAddr, [this] {
        std::lock_guard<std::mutex> lk(queueMutex_);
        vkQueueWaitIdle(queue_);
    });
    static_assert(kSyncFrames == VkSharp::kFrames, "sharp pass sets per frame");
    sharpDraw_.setDevice(device_, vkGetDeviceProcAddr);
    const char* dupes = getenv("N64_SKIP_DUPES");
    skipDupesWanted_ = !(dupes && *dupes == '0');
    // Black frame insertion presents every refresh (a frame, then black), so repeats can't be skipped.
    bfiOn_ = Display::opts().bfi;
    skipDupes_ = skipDupesWanted_ && !bfiOn_;
    const char* early = getenv("N64_EARLY_ACQUIRE");
    earlyAcquire_ = early ? atoi(early) : 0; // new frames in a row before acquiring early (2 = first try)
    if (earlyAcquire_ > 0) LOGI("vulkan: early acquire after %d new frames in a row", earlyAcquire_);

    iface_.interface_type = RETRO_HW_RENDER_INTERFACE_VULKAN;
    iface_.interface_version = RETRO_HW_RENDER_INTERFACE_VULKAN_VERSION;
    iface_.handle = this;
    iface_.instance = instance_;
    iface_.gpu = gpu_;
    iface_.device = device_;
    iface_.get_device_proc_addr = vkGetDeviceProcAddr;
    iface_.get_instance_proc_addr = gipa_;
    iface_.queue = queue_;
    iface_.queue_index = queueFamily_;
    iface_.set_image = setImage;
    iface_.get_sync_index = getSyncIndex;
    iface_.get_sync_index_mask = getSyncIndexMask;
    iface_.set_command_buffers = setCommandBuffers;
    iface_.wait_sync_index = waitSyncIndex;
    iface_.lock_queue = lockQueue;
    iface_.unlock_queue = unlockQueue;
    iface_.set_signal_semaphore = setSignalSemaphore;
    return true;
}

void VkContext::attachWindow(ANativeWindow* win) {
    screencall::Mark mark(screencall::GAME, "taking a new window");
    swapFails_ = 0;
    if (surface_) {
        if (!waitIdle()) return; // nothing is drawn any more: destroy() lets go of it
        destroySwapchain();
        vkDestroySurfaceKHR(instance_, surface_, nullptr);
        surface_ = VK_NULL_HANDLE;
    }
    surfaceLost_ = false; // the old one, whatever the present thread said about it
    window_ = win;
    if (!win) return;
    hdr_.newSurface();
    VkAndroidSurfaceCreateInfoKHR sci{VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR};
    sci.window = win;
    if (vkCreateAndroidSurfaceKHR(instance_, &sci, nullptr, &surface_) != VK_SUCCESS) {
        LOGE("vkCreateAndroidSurfaceKHR failed"); surface_ = VK_NULL_HANDLE; return;
    }
    VkBool32 supported = VK_FALSE;
    vkGetPhysicalDeviceSurfaceSupportKHR(gpu_, queueFamily_, surface_, &supported);
    if (!supported) LOGE("vulkan: queue family %u cannot present", queueFamily_);
    startSwapchain();
}

void VkContext::startSwapchain() {
    createSwapchain();
}

void VkContext::resizeSwapchain() {
    if (surface_) rebuildSwapchain();
}

bool VkContext::rebuildSwapchain() {
    screencall::Mark mark(screencall::GAME, "making the swapchain again");
    screencall::hold("rebuild");
    if (!waitIdle()) return false;
    destroySwapchain();
    return createSwapchain();
}

bool VkContext::createSwapchain() {
    screencall::Mark mark(screencall::GAME, "making the swapchain");
    // A failure leaves no swapchain, and the run loop tries again every 250 ms (code audit 3, p5 L1): only the first
    // three failures in a row and then one in 40 are logged.
    auto failed = [this](const char* what, VkResult r) {
        if (r == VK_ERROR_SURFACE_LOST_KHR) surfaceLost_ = true;
        const uint32_t n = ++swapFails_;
        if (n <= 3 || n % 40 == 0) LOGE("vulkan: %s (%d), no swapchain (try %u)", what, (int)r, n);
        swapchain_ = VK_NULL_HANDLE;
        return false;
    };
    if (surfaceLost_) return false; // the run loop makes the surface again first
    // Dev: N64_SWAP_FAIL_TEST=1 fails every create, as seen on the RG477M (the game screen's swapWatch test); a
    // number over 1 fails that many first (one every 250 ms), for a first picture that comes late.
    static const char* const failTest = getenv("N64_SWAP_FAIL_TEST");
    static const int failFirst = failTest && atoi(failTest) > 1 ? atoi(failTest) : 0;
    if (failTest && (!failFirst || swapFails_ < (uint32_t)failFirst)) return failed("N64_SWAP_FAIL_TEST", VK_ERROR_INITIALIZATION_FAILED);
    VkSurfaceCapabilitiesKHR caps{};
    if (VkResult r = vkGetPhysicalDeviceSurfaceCapabilitiesKHR(gpu_, surface_, &caps); r != VK_SUCCESS)
        return failed("vkGetPhysicalDeviceSurfaceCapabilitiesKHR", r);

    uint32_t fn = 0;
    VkResult fr = vkGetPhysicalDeviceSurfaceFormatsKHR(gpu_, surface_, &fn, nullptr);
    if (fr != VK_SUCCESS || fn == 0) return failed("the surface has no formats", fr); // formats[0] below
    std::vector<VkSurfaceFormatKHR> formats(fn);
    vkGetPhysicalDeviceSurfaceFormatsKHR(gpu_, surface_, &fn, formats.data());
    VkSurfaceFormatKHR fmt = formats[0];
    for (auto& f : formats)
        if ((f.format == VK_FORMAT_R8G8B8A8_UNORM || f.format == VK_FORMAT_B8G8R8A8_UNORM) &&
            (!VkHdr::possible() || f.colorSpace == VK_COLOR_SPACE_SRGB_NONLINEAR_KHR)) { fmt = f; break; }
    const VkSurfaceFormatKHR plain = fmt;
    hdr_.pick(formats, fmt);

    uint32_t count = std::max(caps.minImageCount + 1, 3u);
    // EXPERIMENT: N64_SWAP_IMAGES=<n> asks for n swapchain images (2 = one frame less queued, less lag; the Flip
    // fell to ~40 fps with 2, the faster devices are untested). Never below what the driver allows.
    if (const char* env = getenv("N64_SWAP_IMAGES"))
        if (int n = atoi(env); n > 0) count = std::max((uint32_t)n, caps.minImageCount);
    if (caps.maxImageCount) count = std::min(count, caps.maxImageCount);
    LOGI("vulkan: swapchain images: min %u max %u, asking %u", caps.minImageCount, caps.maxImageCount, count);

    extent_ = caps.currentExtent;
    if (extent_.width == UINT32_MAX) {
        extent_.width = (uint32_t)ANativeWindow_getWidth(window_);
        extent_.height = (uint32_t)ANativeWindow_getHeight(window_);
    }
    if (const uint32_t ww = wantW_, wh = wantH_; ww && wh && (extent_.width != ww || extent_.height != wh)) {
        // currentExtent can lag a turn of the screen (wantSize): build at the size Android gave.
        LOGI("vulkan: the surface says %ux%u, the window is %ux%u: using the window's", extent_.width, extent_.height, ww, wh);
        extent_.width = std::max(caps.minImageExtent.width, std::min(caps.maxImageExtent.width, ww));
        extent_.height = std::max(caps.minImageExtent.height, std::min(caps.maxImageExtent.height, wh));
        if (extent_.width != ww || extent_.height != wh) {
            triedW_ = ww; triedH_ = wh;
            LOGI("vulkan: %ux%u is outside what the surface takes, built at %ux%u", ww, wh, extent_.width, extent_.height);
        }
    }
    // DEV N64_SWAP_SCALE=<percent> (azahar-rf deep dive idea 3, their e27e9d128): a swapchain that share of the
    // window's size, the window's shape kept; Android's swapchain asks the compositor to scale each buffer to the window
    // (NATIVE_WINDOW_SCALING_MODE_SCALE_TO_WINDOW), so the clear, the blit and every Look pass write fewer pixels and the
    // display hardware (or the compositor's GPU pass: check dumpsys SurfaceFlinger) does the last scale. The picture is
    // then scaled twice and loses its sharp edges; for power and low-end speed A/Bs only.
    fullExtent_ = extent_;
    if (const char* env = getenv("N64_SWAP_SCALE")) {
        const int pct = atoi(env);
        if (pct >= 25 && pct < 100) {
            const VkExtent2D full = extent_;
            extent_.width = std::max(caps.minImageExtent.width, std::min(caps.maxImageExtent.width, (full.width * pct + 50) / 100));
            extent_.height = std::max(caps.minImageExtent.height, std::min(caps.maxImageExtent.height, (full.height * pct + 50) / 100));
            static bool said = false;
            if (!said) { said = true; LOGI("vulkan: swapchain at %d%% of the window (%ux%u of %ux%u), scaled by the compositor", pct, extent_.width, extent_.height, full.width, full.height); }
        }
    }

    VkCompositeAlphaFlagBitsKHR alpha = VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;
    for (auto a : {VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR, VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR})
        if (caps.supportedCompositeAlpha & a) { alpha = a; break; }

    if (hdr_.on() && !hdr_.prepare(extent_.width, extent_.height)) fmt = plain;
    VkSwapchainCreateInfoKHR ci{VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR};
    ci.surface = surface_;
    ci.minImageCount = count;
    ci.imageFormat = fmt.format;
    format_ = fmt.format;
    ci.imageColorSpace = fmt.colorSpace;
    ci.imageExtent = extent_;
    ci.imageArrayLayers = 1;
    ci.imageUsage = VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
    ci.imageSharingMode = VK_SHARING_MODE_EXCLUSIVE;
    // Identity lets the compositor rotate if the panel is mounted rotated. M4 can pre-rotate.
    ci.preTransform = (caps.supportedTransforms & VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR)
                          ? VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR : caps.currentTransform;
    ci.compositeAlpha = alpha;
    // FIFO = vsync (M4 adds Swappy). Unthrottled (fast-forward) prefers mailbox, then immediate.
    ci.presentMode = VK_PRESENT_MODE_FIFO_KHR;
    if (wantUnthrottled_) {
        uint32_t mn = 0;
        vkGetPhysicalDeviceSurfacePresentModesKHR(gpu_, surface_, &mn, nullptr);
        std::vector<VkPresentModeKHR> modes(mn);
        vkGetPhysicalDeviceSurfacePresentModesKHR(gpu_, surface_, &mn, modes.data());
        for (auto want : {VK_PRESENT_MODE_MAILBOX_KHR, VK_PRESENT_MODE_IMMEDIATE_KHR})
            if (std::find(modes.begin(), modes.end(), want) != modes.end()) { ci.presentMode = want; break; }
    }
    unthrottled_ = wantUnthrottled_;
    ci.clipped = VK_TRUE;
    VkResult r = vkCreateSwapchainKHR(device_, &ci, nullptr, &swapchain_);
    if (r != VK_SUCCESS && r != VK_ERROR_SURFACE_LOST_KHR && hdr_.on()) {
        hdr_.failed("no HDR10 swapchain");
        ci.imageFormat = format_ = plain.format; ci.imageColorSpace = plain.colorSpace;
        r = vkCreateSwapchainKHR(device_, &ci, nullptr, &swapchain_);
    }
    if (r != VK_SUCCESS) return failed("vkCreateSwapchainKHR", r);
    hdr_.madeSwapchain(swapchain_);

    uint32_t n = 0;
    vkGetSwapchainImagesKHR(device_, swapchain_, &n, nullptr);
    images_.resize(n);
    vkGetSwapchainImagesKHR(device_, swapchain_, &n, images_.data());
#ifdef JOEY64_LS_PILOT
    if (getenv("N64_INTERP_CONTROL"))
        LOGI("framegen images min=%u request=%u actual=%u",caps.minImageCount,count,n);
#endif

    VkSemaphoreCreateInfo sci{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
    renderDone_.resize(n); acquireSems_.resize(n + 1);
    for (auto& s : renderDone_) vkCreateSemaphore(device_, &sci, nullptr, &s);
    for (auto& s : acquireSems_) vkCreateSemaphore(device_, &sci, nullptr, &s);
    acquireSlot_ = 0;
    repaint_ = true; // the last image isn't on the new swapchain yet
    if (const uint32_t n = swapFails_.load()) LOGI("vulkan: swapchain made after %u failed tries", n);
    swapFails_ = 0; ++swapBuilds_;
    LOGI("vulkan: swapchain %ux%u, %u images, format %d, present mode %d", extent_.width, extent_.height,
         n, fmt.format, ci.presentMode);
    updateSwapInterval();
    return true;
}

// Re-read now and then: the system can change the refresh rate under us (battery saver, thermal).
void VkContext::updateSwapInterval() {
    uint32_t interval = 1;
    const int modeBefore = swapMode_;
    const uint64_t refreshBefore = refreshNs_;
    skipDupes_ = skipDupesWanted_; // presented again below only while black frames go in
    VkRefreshCycleDurationGOOGLE rc{};
    if (getRefreshCycle_ && swapchain_ && getRefreshCycle_(device_, swapchain_, &rc) == VK_SUCCESS && rc.refreshDuration) {
        double ratio = 1e9 / (double)rc.refreshDuration / contentHz_;
        // Only whole multiples pace evenly (120 Hz for 60 fps; not 90 Hz, or 120 Hz for PAL's 50).
        uint32_t n = (uint32_t)(ratio + 0.5);
        if (n >= 2 && std::abs(ratio - n) < 0.03 * n) interval = n;
        refreshNs_ = rc.refreshDuration;
        // Opt-in for now: presenting twice (1) fills the swapchain queue, which cost 8-16 ms of
        // poll->display (Duo 22-25 -> 31-39 ms, Portal 18-25 -> 32-41 ms) for even pacing. Timed
        // pacing (2) costs 2-7 ms (Portal, Duo, Odin 3) for nearly the same evenness.
        const char* si = getenv("N64_SWAP_INTERVAL");
        swapMode_ = si ? atoi(si) : 0;
        // 3 = auto (the 120 Hz default with Steady, 2026-11-17): Steady until the swapchain queue backs up, then
        // timed pacing for the rest of the game (autoTimed_, set in collectTiming).
        // Black frames need a spare refresh: a screen at a whole multiple of the game's rate. Without one (a 60 Hz mode, PAL's
        // 50 fps at 120 Hz, 90 Hz) black frame insertion does nothing, so it changes nothing either (BFI and run-ahead audit
        // 2026-12-08, B2): repeats stay skipped and the pacing is the one chosen, 60 Hz timed pacing included. Before, the
        // setting alone presented every repeat, forced timed pacing (which then paced nothing at one refresh a frame) and
        // turned 60 Hz timed pacing off.
        // N64_BFI_ANY_RATE=1 (dev, changes mid-game within 128 presents): as before.
        static DevEnv eBfiAny("N64_BFI_ANY_RATE");
        const bool bfiNow = Display::opts().bfi && (interval >= 2 || eBfiAny.is('1'));
        const bool bfiIdle = Display::opts().bfi && !bfiNow;
        if (bfiIdle != bfiIdle_)
            LOGI("vulkan: black frame insertion %s (refresh %.2f Hz, game %.2f fps)", bfiIdle ? "has no spare refresh here: off, repeats skipped" : "can go in again",
                 1e9 / (double)rc.refreshDuration, contentHz_);
        bfiIdle_ = bfiIdle;
        if (bfiNow) skipDupes_ = false;
        // Auto pacing (Steady's switch to timed pacing) isn't used with black frames, which are always timed: its rules
        // (2 missed slots a window end fast pacing) were made for Steady's queue.
        autoPace_ = swapMode_ == 3 && !bfiNow;
        if (swapMode_ == 3) swapMode_ = autoTimed_ && !autoBack_ ? 2 : 1;
        if (swapMode_ == 2 && !getPastTiming_) swapMode_ = 0; // timed pacing needs display timing
        // Black frames take the spare refreshes. Plain FIFO filled the swapchain queue (every refresh presented, the
        // game running ahead until acquire blocked): ~35 ms queue to screen against ~4 ms off (5j, Odin 3 Portal SM64,
        // 2026-11-28). With display timing the picture is timed as timed pacing does and each black one asks for
        // the refresh after it (paceFrame), so the game starts just in time. N64_BFI_TIMED=0 gives plain FIFO.
        static const bool bfiTimed = !(getenv("N64_BFI_TIMED") && *getenv("N64_BFI_TIMED") == '0');
        if (bfiNow) swapMode_ = bfiTimed && getPastTiming_ ? 2 : 0;
        if (swapMode_ == 0 && !bfiNow) interval = 1;
        // N64_PACE60=1 (dev, 2026-11-29): on a screen at the game's rate (interval 1) with repeats skipped, plain FIFO shows
        // a new picture at the first refresh after its present, and the loop is paced by audio (present calls sd 2.4-2.6 ms):
        // a 30 fps game whose presents sit near a refresh's latch showed pictures 1 then 3 refreshes apart in bursts as the
        // phase drifted (Flip Banjo-Kazooie: 244-280 stutters in 90 s, all "ready late" 3-refresh gaps after a 1-refresh
        // one; presenting repeats too gave 0 at 44.5 ms poll to display against 28). Timed pacing aims every frame at a
        // refresh and asks for it, so a picture can't come a refresh early, and starts the frame just in time.
        // The 60 Hz default since 2026-11-30 (N64_PACE60=0 off). Flip 90 s: Banjo 111 -> 22 stutters,
        // DK64 161 -> 19; RP5 DK64 10 min 685 -> 81 with 6 ms less lag; 3-6 ms more lag on the Flip, Pocket Block and RG353P
        // (queue: PACE60's extra lag). Only within 1% of the game's rate: the audio drain may play at most 1% fast, so a
        // panel further off (RG 55G1, 60.9 Hz for a 60.0 fps game: 1.4%) left the audio clock behind the grid and frames
        // missed their slots (2026-11-25: 17-34 stutters against 2-3 free-running). Steps aside in paceFrame while the game
        // runs behind.
        static DevEnv ePace60("N64_PACE60");
        // N64_PACE60_NEAR=<percent> (dev, Run 2 Batch 1x idea (c), hakuX's vblank lock, 2026-11-30): how far the panel may
        // be from the game's rate (1%); pair with N64_AUDIO_DRIFT so the audio can follow a panel further off.
        static DevEnv eNear("N64_PACE60_NEAR");
        const double nearPct = eNear.get() && atof(eNear.get()) > 0 ? atof(eNear.get()) : 1.0;
        const bool near = std::abs(ratio - 1.0) < nearPct / 100.0;
        const bool want = !ePace60.is('0') && near && interval == 1 && swapMode_ != 1 && skipDupes_ && getPastTiming_ &&
                          !bfiNow;
        if (want != pace60Want_)
            LOGI("vulkan: 60 Hz timed pacing %s (refresh %.2f Hz, game %.2f fps, %.2f%% off)", want ? "on" : "off",
                 1e9 / (double)rc.refreshDuration, contentHz_, (ratio - 1.0) * 100.0);
        pace60Want_ = want;
        timed1_ = want && !pace60Rule_.aside();
        if (want) swapMode_ = 2;
        static DevEnv eFrac("N64_PACE_FRAC");
        const bool frac = eFrac.is('1') && swapMode_ == 2 && interval == 1 && !want && ratio > 1.5 && getPastTiming_ &&
                          !bfiNow;
        if (frac != fracTimed_)
            LOGI("vulkan: fractional timed pacing %s (refresh %.2f Hz, game %.2f fps, %.2f refreshes a frame)", frac ? "on" : "off",
                 1e9 / (double)rc.refreshDuration, contentHz_, ratio);
        fracTimed_ = frac; fracIdealNs_ = 0;
        if (interval != swapInterval_)
            LOGI("vulkan: refresh %.1f Hz, game %.2f fps: swap interval %u%s", 1e9 / (double)rc.refreshDuration,
                 contentHz_, interval, swapMode_ == 2 ? " (timed)" : "");
    }
    if (interval != swapInterval_ || swapMode_ != modeBefore || pacelead::otherRefresh(refreshBefore, refreshNs_)) forgetLost();
    swapInterval_ = interval;
}

void VkContext::destroySwapchain() {
    videoStats_.store(0, std::memory_order_relaxed);
    if (!swapchain_) return;
    laterDone();
    {
        std::lock_guard<std::mutex> lk(laterMutex_);
        if (laterResults_.swapchainGone()) surfaceLost_ = true;
    }
    for (auto s : renderDone_) vkDestroySemaphore(device_, s, nullptr);
    for (auto s : acquireSems_) vkDestroySemaphore(device_, s, nullptr);
    sharpDraw_.dropTargets();
    renderDone_.clear(); acquireSems_.clear(); images_.clear();
    vkDestroySwapchainKHR(device_, swapchain_, nullptr);
    swapchain_ = VK_NULL_HANDLE;
    acquired_ = false;
    forgetLost();
}

// Pictures of the swapchain or display mode before: their timing never comes, or says nothing about this one.
void VkContext::forgetLost() {
    std::fill(std::begin(bfiPicAt_), std::end(bfiPicAt_), (uint8_t)0);
    pacedStreak_ = 0;
}

void VkContext::markLost(const char* what, VkResult r) {
    if (losing_.exchange(true)) return;
    lostWhat_ = what; lostResult_ = (int)r;
    lost_ = true; // after what it says: another thread than the reader's can come here (screenLost)
    LOGE("Vulkan: %s (%d): the GPU stopped answering, the game stops", what, (int)r);
}

// A frame's fence: 5 s at most, far past any frame's GPU work (Odin 3 at 8x: under 20 ms). The Flip's Mali
// driver returns VK_TIMEOUT early when a signal lands in the wait (the stutter monitor's SIGPROF: Perfect Dark
// "stopped answering" within seconds at full speed, 2026-11-17), so an early timeout waits again for the rest.
bool VkContext::waitFrameFence(uint32_t i) {
    if (lost_) return false;
    auto nowNs = [] { timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return (uint64_t)t.tv_sec * 1000000000ull + t.tv_nsec; };
    const uint64_t end = nowNs() + 5000000000ull;
    VkResult r;
    {
        hitch::Span span(hitch::FENCE);
        for (uint64_t left = 5000000000ull;;) {
            r = vkWaitForFences(device_, 1, &frameFences_[i], VK_TRUE, left);
            if (r != VK_TIMEOUT) break;
            const uint64_t now = nowNs();
            if (now >= end) break;
            left = end - now;
            static std::atomic<int> early{0};
            if (early.fetch_add(1) == 0) LOGI("Vulkan: a fence wait returned early (%.1f s left), waiting again", left / 1e9);
        }
    }
    const uint64_t waited = nowNs() - (end - 5000000000ull);
    fenceWaitNs_.fetch_add(waited, std::memory_order_relaxed);
    static std::atomic<uint64_t> longest{250000000ull}; // how close a healthy game comes to the 5 s
    if (waited > longest.load()) { longest = waited; LOGI("Vulkan: longest wait for a frame's fence so far: %.0f ms", waited * 1e-6); }
    if (r == VK_SUCCESS) return true;
    markLost(r == VK_TIMEOUT ? "a frame's GPU work wasn't done in 5 s" : "vkWaitForFences", r);
    return false;
}

bool VkContext::beginFrame(bool show) {
    if (!swapchain_ || laterLost()) return false;
    if (const bool b = Display::opts().bfi; b != bfiOn_) { // turned on or off mid-game (Game settings › Video)
        // Repeats must be presented while it's on, and the interval (2 at 120 Hz) and pacing change with it now,
        // not at the next 128-present re-read (5j, 2026-11-28: before, a skipped repeat put no black after it, so in a
        // 30 fps game FIFO kept the last black image up for the repeat's refreshes too; found by reading).
        bfiOn_ = b;
        newStreak_ = 0;
        updateSwapInterval(); // sets skipDupes_: repeats are presented only while black frames can go in
        LOGI("vulkan: black frame insertion %s mid-game, repeats %s", b ? "on" : "off", skipDupes_ ? "skipped" : "presented");
    }
    if (wantUnthrottled_ != unthrottled_ || hdr_.flipped()) { // a failed rebuild leaves no swapchain to acquire from (run loop retries)
        const int64_t t0 = monoNs();
        const bool made = rebuildSwapchain();
        ++modeRebuilds_; modeRebuildNs_ += monoNs() - t0;
        if (!made) return false;
    }
    skip_ = !show;
    if (skip_) { // run the core's work without touching the swapchain
        sync_ = (sync_ + 1) % kSyncFrames;
        if (!waitFrameFence(sync_)) return false;
        acquired_ = true;
        presented_ = false;
        return true;
    }
    // N64_FENCE_AHEAD=1|2 (dev, Run 2 Batch 1x idea (a), 2026-11-30; Swappy's fence half, as flycast / Android Frame
    // Pacing do): before pacing and the input poll, wait until the GPU is done with the frame 1 or 2 back, so frames
    // don't pile up in the GPU and compositor queue (the Flip shows a picture ~32 ms after its present). The sync
    // fences are created signalled and reset only right before their submit, so a wait never hangs on one not sent.
    {
        static DevEnv eAhead("N64_FENCE_AHEAD");
        const int k = eAhead.get() ? atoi(eAhead.get()) : 0;
        if (k == 1 || k == 2) {
            const uint32_t i = (sync_ + kSyncFrames + 1 - (uint32_t)k) % kSyncFrames; // the next sync_ is sync_+1
            if (!waitFrameFence(i)) return false;
        }
    }
    // N64_FRAMES_IN_FLIGHT=1|2|3 (dev, 2026-12-10): at most N frames unfinished on the GPU once this one is submitted.
    // Before pacing and the input poll, wait for the frame N back (from the one about to run) to finish: 1 = the last
    // frame done, 2 = the one before it, 3 = the oldest of our kSyncFrames, which the fence ring waits on anyway (the
    // control). Where the GPU is the limit and the core no longer waits for it inside the frame (the smart-sync copy
    // alias), the CPU otherwise runs up to the ring and the swapchain ahead and the wait moves to present, so the
    // poll is ~2 GPU frames older at display (Adreno 610 New Tetris 1x 59.7 -> 88.3 ms, Duo 4x 46 -> 96 ms). The
    // fences signal after all the frame's queue work, the core's own submits included. Same wait point as
    // N64_FENCE_AHEAD (k = N), with its blocks counted for the stats line. 0: off; unset: the game's own cap on this GPU
    // (setGameFlightCap), usually none. Not while unthrottled.
    {
        static DevEnv eFif("N64_FRAMES_IN_FLIGHT");
        const char* e = eFif.get();
        const int n = e ? atoi(e) : gameFlightCap_;
        int cap = n >= 1 && n <= (int)kSyncFrames ? n : 0;
        // Our own pictures in between need two: with one, the CPU's half of a frame (which waits for the picture's commands)
        // and the GPU's (two pictures) take turns. RG 55G1, Paper Mario with a texture pack: 56-58 -> 59-61 fps, and
        // interpolation no longer turns itself off; poll->display 29 -> 35 ms.
        if (cap == 1 && interpEnabled_ && framegenOn()) cap = 2;
        if (cap != capN_) {
            capN_ = cap;
            if (cap) LOGI("vulkan: frames in flight capped at %d (%s)", cap, cap != n ? "pictures are drawn in between" : e ? "N64_FRAMES_IN_FLIGHT" : "this game on this GPU");
            else LOGI("vulkan: frames in flight cap off");
        }
        if (cap && !unthrottled_) {
            const uint32_t i = (sync_ + kSyncFrames + 1 - (uint32_t)cap) % kSyncFrames; // the next sync_ is sync_+1
            if (vkGetFenceStatus(device_, frameFences_[i]) == VK_NOT_READY) {
                const int64_t w0 = monoNs();
                if (!waitFrameFence(i)) return false;
                ++capBlocks_;
                capNs_ += (uint64_t)(monoNs() - w0);
            }
        }
    }
    if (laterOn_) laterWaitAhead();
    if (pacedAhead_) pacedAhead_ = false; // run-ahead paced before its real frame (paceAhead)
    else paceFrame();
    if (skipDupes_ && earlyAcquire_ > 0 && newStreak_ >= earlyAcquire_ && !laterOn_ && !(pairLater_ && framegenOn())) { // that would wait for the last picture
        // every-frame stretch: acquire before the run, so a full swapchain is waited on before the input poll
        if (!acquireImage()) return false;
        sync_ = (sync_ + 1) % kSyncFrames;
        if (!waitFrameFence(sync_)) return false;
        acquired_ = true;
        presented_ = false;
        return true;
    }
    if (skipDupes_) { // acquire once the core reports a new frame (present), so repeats cost nothing
        sync_ = (sync_ + 1) % kSyncFrames;
        if (!waitFrameFence(sync_)) return false;
        if (frameStartNs_ == -1) frameStartNs_ = monoNs(); // the pacing budget includes the run
        needAcquire_ = true;
        acquired_ = true;
        presented_ = false;
        return true;
    }
    if (!acquireImage()) return false;
    sync_ = (sync_ + 1) % kSyncFrames;
    if (!waitFrameFence(sync_)) return false;
    acquired_ = true;
    presented_ = false;
    return true;
}

bool VkContext::acquireImage() {
    screencall::Mark mark(screencall::GAME, "vkAcquireNextImageKHR");
    const uint64_t held = laterOn_ ? presentNs() : 0;
    if (!laterDone()) return false;
    if (laterOn_) {
        laterAhead_.held((int64_t)(presentNs() - held));
        laterWaited_ = 0;
    }
    presentlater::Result p;
    { std::lock_guard<std::mutex> lk(laterMutex_); p = laterResults_.take(); }
    if (p == presentlater::Result::Rebuild) { rebuildSwapchain(); return false; }
    if (p == presentlater::Result::SurfaceLost) { loseSurface("vkQueuePresentKHR"); return false; }
    if (p == presentlater::Result::Recover) { recoverScreen("vkQueuePresentKHR", laterFailed_.load()); return false; }
    currentAcquire_ = acquireSems_[acquireSlot_];
    acquireSlot_ = (acquireSlot_ + 1) % (uint32_t)acquireSems_.size();
    VkResult r;
    {
        hitch::Span span(hitch::ACQUIRE);
        int64_t a0 = monoNs();
        screencall::hold("acquire");
        r = vkAcquireNextImageKHR(device_, swapchain_, UINT64_MAX, currentAcquire_, VK_NULL_HANDLE, &index_);
        int64_t a = monoNs() - a0;
        acqSumNs_ += a; acqMaxNs_ = std::max(acqMaxNs_, a); ++acqN_;
    }
    // Dev N64_ACQUIRE_FAIL, N64_PRESENT_FAIL (screen_recover.h forced): what a call gives instead.
    static const char* const failTest = getenv("N64_ACQUIRE_FAIL");
    static long calls = 0;
    if (failTest) r = (VkResult)screenrecover::forced(failTest, ++calls, r);
    if (r == VK_ERROR_OUT_OF_DATE_KHR) { rebuildSwapchain(); return false; }
    if (r == VK_ERROR_SURFACE_LOST_KHR) { loseSurface("vkAcquireNextImageKHR"); return false; }
    if (r == VK_ERROR_DEVICE_LOST) { markLost("vkAcquireNextImageKHR", r); return false; }
    if (r != VK_SUCCESS && r != VK_SUBOPTIMAL_KHR) { recoverScreen("vkAcquireNextImageKHR", r); return false; }
    if (frameStartNs_ == -1) frameStartNs_ = monoNs();
    return true;
}

void VkContext::videoRefresh(const void* data, unsigned w, unsigned h) {
    if (!acquired_ || presented_) return;
    if (data == RETRO_HW_FRAME_BUFFER_VALID) { imageW_ = w; imageH_ = h; present(true); }
    else present(false); // dupe: show the last image again
}

// Timed pacing (swapMode_ 2). Display slots are every swapInterval_-th refresh, on the grid of a
// past frame's actual display time. Each frame targets the first slot it can make and starts
// (polls input, runs) just in time for it: frame work so far (decaying peak) plus two refreshes
// for the compositor and a margin. Present asks for that slot, so every frame shows the same number
// of refreshes without presenting twice, and the queue stays short.
void VkContext::paceFrame() {
    frameStartNs_ = 0;
    late_ = false;
    // A black refresh: the one after this frame's picture slot, no sleep. Only when the picture had a slot: a black one
    // aimed after an older target (the first frames, before any display time) was already due with the picture still
    // queued, and SurfaceFlinger dropped the picture (15 in the first 10 s of SM64, 2026-11-28).
    if (bfiRepeat_) {
        if (swapMode_ == 2 && picTargetNs_ && refreshNs_) desiredNs_ = picTargetNs_ + bfiRepeat_ * refreshNs_ - refreshNs_ / 2;
        return;
    }
    picTargetNs_ = 0;
    // 60 Hz timed pacing steps aside while the game runs behind (prototype d, 2026-11-25; N64_PACE60_BEHIND=0 never): below
    // full speed the timed lead only adds lag and uneven pictures (RG353P OoT 57 fps: 25-29 -> 45-50 stutters, 35 -> 51 ms;
    // Conker 49 fps 53-61 -> 140-145). Speed is frames begun per 2 s window against the game's rate: under 97% free-running,
    // at 99.5% or more paced again. The third step-aside past the first 600 frames (a load's slow seconds) used to last for
    // the play: right for a slow game, but three resolution changes or short slowdowns left the rest of the play unpaced
    // (Mario Kart 64 on the Flip: 120-127 late pictures a minute after them, 2 with pacing back). Since 2026-12-23 stalls aren't
    // counted, and after the third it comes back once the speed has held for 30 s, then 60 s, then 120 s (pace_aside.h).
    // N64_PACE60_EXCUSE=0 (dev): the old rule.
    static const bool behindOk = !(getenv("N64_PACE60_BEHIND") && *getenv("N64_PACE60_BEHIND") == '0');
    static const bool comeBack = !(getenv("N64_PACE60_EXCUSE") && *getenv("N64_PACE60_EXCUSE") == '0');
    if (pace60Want_ && behindOk && !unthrottled_ && contentHz_ > 0) {
        // N64_PACE60_SLOW_WINDOWS=2 (by GPU, GpuRules; 1 = off): one slow window is a load or a scene change, not a slow game: pacing stays until
        // a second one follows it, unless the window was slow without its long frames too (paceaside::kNear).
        static const int slowWindows = getenv("N64_PACE60_SLOW_WINDOWS") ? std::max(1, std::min(5, atoi(getenv("N64_PACE60_SLOW_WINDOWS")))) : 1;
        const paceaside::Step s = pace60Rule_.frame(monoNs(), contentHz_, comeBack, slowWindows);
        if (s.held) LOGI("pacing: one slow window (%.1f%% speed, %.1f%% without %d long frames): 60 Hz timed pacing stays on", s.speed * 100.0, s.rest * 100.0, s.stalls);
        if (s.changed && pace60Rule_.aside())
            LOGI("pacing: 60 Hz timed pacing off while the game runs behind (%.1f%% speed, %.1f%% without %d long frames; counted %d of %d)",
                 s.speed * 100.0, s.rest * 100.0, s.stalls, pace60Rule_.counted(), paceaside::kFree);
        else if (s.changed) {
            lastTargetNs_ = 0;
            LOGI("pacing: 60 Hz timed pacing back on (%.1f%% speed, %d windows at full speed)", s.speed * 100.0, pace60Rule_.fullWindows());
        }
        timed1_ = !pace60Rule_.aside();
    }
    if (swapMode_ != 2 || (swapInterval_ < 2 && !timed1_ && !fracTimed_) || unthrottled_ || paceOff_ || !refreshNs_) {
        if (paceOff_) lastTargetNs_ = 0; // aim from now when pacing comes back
        held_ = {};
        return;
    }
    uint64_t anchor; double extra;
    {
        std::lock_guard<std::mutex> lk(timingMutex_);
        anchor = lastActual_; extra = extraLeadNs_;
    }
    int64_t now = monoNs();
    if (!anchor) { frameStartNs_ = -1; return; } // no display time seen yet
    uint64_t period = fracTimed_ && contentHz_ > 0 ? (uint64_t)(1e9 / contentHz_) : refreshNs_ * swapInterval_;
    // The compositor needs a present about two refreshes before display (measured on the Portal;
    // earliestPresentTime can't be used for this: it includes our own queued frames, and feeding
    // it back made the budget run away). GPU time after the present call isn't in workMaxNs_, so
    // frames that still miss their slot add lead (extraLeadNs_, up to two refreshes).
    // After auto pacing's switch the lead is 12 ms: the default lead was most of timed pacing's lag (game 59 under
    // Steady's backed-up queue 45-52 ms -> 13-16 ms with it, 2026-11-17, 0-24 uneven frames).
    // The work stays capped at one period: two (so a 20-30 fps game's long new picture starts in time) cost 2.5-6 ms more
    // poll to display for no fewer late pictures (2026-11-22, RG 476H and Odin 2 Portal at 2x, games 01 24 81).
    static DevEnv eCatchUp("N64_PACE_CATCHUP"), eBaseUs("N64_PACE_BASE_US"), eFast("N64_PACE_FAST"); // dev_env.h: change mid-game
    const bool catchUp = !eCatchUp.is('0');
    // N64_PACE_BASE_US (dev, 2026-11-22): the fixed part of the lead in microseconds, for the lag hunt.
    int64_t baseUs = eBaseUs.get() ? atoll(eBaseUs.get()) : -1;
    // N64_PACE_DEADLINE=1 (dev, pacing review idea 2, 2026-12-09; off by default): the lead's floor from Android's own
    // compositor deadline (setPaceDeadlineUs) instead of GpuRules.PACE_LEAD_US: base = max(today's base, deadline +
    // 1.5 ms). The table's N64_PACE_BASE_US (marked N64_PACE_LEAD_TABLE=1 by MainActivity) is ignored; a --es env
    // N64_PACE_BASE_US still wins. Fast pacing stays on while the floor is at most its 13.5 ms. No deadline known yet:
    // today's lead. Off: nothing here changes.
    // N64_PACE_ADAPTIVE=1 (2026-12-10; on by default for screens under 65 Hz since 0.2.16, GpuRules.settings): the same floor plus the extra lead from missed slots on top of
    // it, held N64_PACE_ADAPTIVE_HOLD timed presents (300) after each grow, then decaying N64_PACE_ADAPTIVE_DECAY a present
    // (0.999) back toward the floor, never below (pace_lead.h). Screens under 65 Hz only (GpuRules.PACE_LEAD_MAX_HZ): at
    // 120 Hz the floor (about 11.8 ms) is under fast pacing's 13.5 ms, so there pacing is as today. A floor and its current
    // lead are logged every 5 s with the grows and decays since the last line.
    // N64_PACE_ADAPTIVE=2 (dev, 2026-12-10): =1 plus the cadence-slot test (pace_lead.h CadenceSlip): in a game showing a
    // picture every N >= 2 refreshes, a picture that slipped a refresh past its cadence slot (3-then-1 at 30 fps) and that
    // the late test left out as a catch-up frame grows the lead too. Every other picture is judged as with =1.
    static DevEnv eDeadline("N64_PACE_DEADLINE"), eLeadTable("N64_PACE_LEAD_TABLE"), eAdaptive("N64_PACE_ADAPTIVE");
    const bool cadenceWant = eAdaptive.is('2');
    const bool adaptiveWant = eAdaptive.is('1') || cadenceWant;
    const bool adaptiveHere = adaptiveWant && pacelead::adaptiveApplies(refreshNs_);
    uint64_t deadlineFloorNs = 0;
    if (adaptiveWant && !adaptiveHere && paceAdaptiveLogged_ != -2) {
        paceAdaptiveLogged_ = -2;
        LOGI("pacing: N64_PACE_ADAPTIVE on, but the screen is %.1f Hz (65 Hz or more): pacing as today", 1e9 / (double)refreshNs_);
    }
    if (eDeadline.is('1') || adaptiveHere) {
        const char* mode = adaptiveHere ? "N64_PACE_ADAPTIVE" : "N64_PACE_DEADLINE";
        const int dUs = paceDeadlineUs_.load();
        if (dUs > 0) {
            if (eLeadTable.is('1')) baseUs = -1;
            if (baseUs < 0) deadlineFloorNs = pacelead::floorNs(dUs);
        }
        const int logKey = (dUs > 0 ? (int)(deadlineFloorNs / 1000) : 0) * 2 + (adaptiveHere ? 1 : 0);
        if (logKey != paceDeadlineLogged_) {
            paceDeadlineLogged_ = logKey;
            if (dUs <= 0) LOGI("pacing: %s on, no Android deadline yet: today's lead", mode);
            else if (!deadlineFloorNs) LOGI("pacing: %s on, Android deadline %d us, but N64_PACE_BASE_US=%lld from --es env wins", mode, dUs, (long long)baseUs);
            else LOGI("pacing: %s on, Android deadline %d us: lead floor %llu us%s, fast pacing %s", mode, dUs,
                      (unsigned long long)(deadlineFloorNs / 1000), eLeadTable.is('1') ? " (the chip table's lead ignored)" : "",
                      pacelead::fastAllowed(deadlineFloorNs) ? "kept" : "off");
        }
    }
    // collectTiming's grow / hold / decay rule follows this (the floor known and applied, under 65 Hz).
    const bool adaptiveOn = adaptiveHere && deadlineFloorNs > 0;
    const bool cadenceOn = adaptiveOn && cadenceWant;
    if (adaptiveOn != paceAdaptiveOn_.load() || cadenceOn != paceCadence_.load()) {
        std::lock_guard<std::mutex> lk(timingMutex_);
        if (adaptiveOn != paceAdaptiveOn_.load()) {
            paceAdaptiveOn_ = adaptiveOn;
            adapt_.reset(); adapt_.extraNs = extraLeadNs_; // carries on from today's extra lead
            adaptLate_.reset();
            adaptLogNs_ = 0;
        }
        paceCadence_ = cadenceOn;
        cadSlip_.reset();
    }
    // Fast pacing (2026-11-22, N64_PACE_FAST=0 off): a 13.5 ms lead (at most; auto pacing's is 12) and a work peak that falls
    // back 2% a frame, until the game misses its slots, then the old lead and 0.5% for the rest of the play. Measured,
    // poll to display: Odin 2 / Odin 3 Portal ~21 -> ~14.5 ms (Conker 46-50 -> 38-40) with 0-6 slots missed; but on the RG
    // 476H at 2x Ocarina of Time missed 625-675 slots of ~4200 against 117-161 for no less lag, while Conker there gained
    // 7 ms: a 300-frame window with more than 2 slots missed (not after a long frame) turns it off.
    const bool fastOk = !eFast.is('0') && baseUs < 0 && pacelead::fastAllowed(deadlineFloorNs); // once off, fast pacing stays off for the play
    if (!fastOk) fastPace_ = false;
    if (fastPace_ && !fastT0_) fastT0_ = monoNs();
    if (fastPace_ && ++fastN_ >= 300) {
        int late, nNotes;
        MissNote notes[8];
        {
            std::lock_guard<std::mutex> lk(timingMutex_);
            late = fastLate_; fastLate_ = 0;
            nNotes = std::min(missN_, 8); std::copy(missNotes_, missNotes_ + nNotes, notes); missN_ = 0;
        }
        fastN_ = 0;
        const int win = ++fastWin_;
        // N64_PACE_FAST_LATE (dev, 2026-11-22): how many missed slots in a window turn it off. 8 with Steady, less lag
        // (2026-11-25: upscaled, 2 tripped in DK64 / Conker on three of the four 120 Hz devices
        // and cost 3-5 ms of lag; 8 kept it on, 20 added nothing), 2 for Steady's auto pacing (not measured at 8).
        static DevEnv eLate("N64_PACE_FAST_LATE"), eLateLog("N64_PACE_LOG");
        const char* lateEnv = eLate.get();
        const int lateMax = lateEnv ? atoi(lateEnv) : autoPace_ ? 2 : 8;
        const bool lateLog = eLateLog.is('1');
        // N64_PACE_FAST_GRACE=<n> (dev, 2026-11-30): the first n windows after load can't turn fast pacing off (Run 2: the
        // Flip's fallback fired on start-up misses). Logged as "would have".
        static DevEnv eGrace("N64_PACE_FAST_GRACE");
        const int grace = eGrace.get() ? atoi(eGrace.get()) : 0;
        if (lateLog) LOGI("pacing: fast window %d, %d slots missed in 300", win, late);
        const bool trip = late > lateMax;
        if (trip || (lateLog && nNotes)) {
            // Which slots, and why: "frame late" = its earliest possible display was past the slot (more lead helps);
            // "compositor" = it was ready in time and the slot was still missed; "dropped" = a BFI picture never shown.
            for (int k = 0; k < nNotes; ++k) {
                const MissNote& m = notes[k];
                LOGI("pacing: missed slot %u at %.1f s: shown %.1f ms late, earliest %+.1f ms, margin %.1f ms, %s", m.id, m.t,
                     m.lateMs, m.earlyMs, m.marginMs, m.dropped ? "dropped" : m.earlyMs > 0.75 * refreshNs_ / 1e6 ? "frame late" : "compositor");
            }
        }
        if (trip && win <= grace) LOGI("pacing: %d slots missed in window %d, would have gone back to the longer lead (grace %d)", late, win, grace);
        else if (trip) { fastPace_ = false; LOGI("pacing: %d slots missed in 300 (window %d, %.1f s in), back to the longer lead for this game", late, win, (monoNs() - fastT0_) / 1e9); }
    }
    // At one refresh a frame (60 Hz timed pacing) the longer lead is 14 ms, not two refreshes (34 ms at 60 Hz: Flip Conker
    // poll->display 40 -> 58 ms once fast pacing gave up; a fixed 14 ms gave 49, Pocket Block Banjo 55 -> 45, 2026-11-25).
    const uint64_t oldBase = autoTimed_ ? 12000000ull : timed1_ && swapInterval_ < 2 ? 14000000ull : 2 * refreshNs_ + 1000000;
    const uint64_t baseNs = baseUs >= 0 ? (uint64_t)baseUs * 1000ull : fastPace_ ? std::min<uint64_t>(13500000ull, oldBase) : oldBase;
    uint64_t budget = (uint64_t)std::min(workMaxNs_, (double)period) + pacelead::lead(baseNs, deadlineFloorNs, extra);
    if (adaptiveOn) {
        const int64_t t = monoNs();
        if (!adaptLogNs_) adaptLogNs_ = t;
        else if (t - adaptLogNs_ >= 5000000000ll) {
            int grows, decays, lost, cad = 0, slips = 0, slipGrows = 0;
            pacelead::LateTally lt;
            { std::lock_guard<std::mutex> lk(timingMutex_); grows = adapt_.grows; decays = adapt_.decays; lost = lostGrows_; lostGrows_ = 0; adapt_.grows = adapt_.decays = 0;
              lt = adaptLate_; adaptLate_.reset();
              cad = cadSlip_.cadence(); slips = cadSlip_.slips; slipGrows = cadSlip_.eligible; cadSlip_.slips = cadSlip_.eligible = 0; }
            // =2 adds the cadence (0 = none steady, or 60 fps) and the slips against it, and how many of them were catch-up
            // frames the late test left out (the ones that may grow the lead; the hold can still stop one).
            char cadBuf[96] = "";
            if (cadenceOn) snprintf(cadBuf, sizeof cadBuf, "; cadence %d, slips %d, of them behind %d", cad, slips, slipGrows);
            // The missed frames (shown over 3/4 refresh past their desired time) by why the late test did or didn't grow
            // the lead (pace_lead.h LateTally): compositor-late (earliest time on time), behind (catch-up), hold, counted.
            LOGI("pacing: adaptive lead: floor %llu us, base %llu us, lead %llu us (extra %.0f us), %d grows, %d decays in %.1f s; "
                 "missed %d: compositor-late %d, behind %d, hold %d, counted %d; %d steps for pictures never shown%s",
                 (unsigned long long)(deadlineFloorNs / 1000), (unsigned long long)(baseNs / 1000),
                 (unsigned long long)(pacelead::lead(baseNs, deadlineFloorNs, extra) / 1000), extra / 1000.0, grows, decays, (t - adaptLogNs_) / 1e9,
                 lt.missed, lt.compositor, lt.behind, lt.held, lt.counted, lost, cadBuf);
            adaptLogNs_ = t;
        }
    }
    // N64_PACE_MARGIN=1 (dev, Run 2, PACE60 lag idea (3), 2026-11-30): take off the lead the compositor didn't need, from
    // display timing's presentMargin (how long before its slot it had the frame): collectTiming learns marginTrimNs_.
    {
        static DevEnv eMargin("N64_PACE_MARGIN");
        if (eMargin.is('1')) {
            double trim;
            { std::lock_guard<std::mutex> lk(timingMutex_); trim = marginTrimNs_; }
            const uint64_t t = (uint64_t)trim, floor = 4000000ull + (uint64_t)std::min(workMaxNs_, (double)period);
            budget = budget > t + floor ? budget - t : std::min(budget, floor);
        }
    }
    uint64_t earliest = (uint64_t)now + budget;
    uint64_t k = earliest > anchor ? (earliest - anchor + period - 1) / period : 0;
    uint64_t target = anchor + k * period;
    // Catch-up (2026-11-22, N64_PACE_CATCHUP=0 gives the old aim): the next target was at least the earliest start, so a
    // frame longer than a period (a 20 fps game's new picture at 2x on the RG 476H's Mali) moved every later target a
    // refresh back for good (49 emu fps). Now the target is the last one + a period; a late frame runs without sleeping
    // and the cheap repeats after it make the time up, as the speed cap does. More than 50 ms behind starts over from now.
    uint64_t start = earliest;
    if (catchUp && lastTargetNs_ && earliest < lastTargetNs_ + period + 50000000ull) start = 0;
    // Re-anchor (2026-11-22, N64_PACE_REANCHOR=0 off): a game running a hair slower than the target march (16.66 ms steps)
    // slips behind by a little each frame; under 50 ms the catch-up kept aiming at the old grid for good, so no frame slept
    // and every third present missed its slot from then on (RG 476H Conker, Odin 2 Portal Paper Mario: 12 -> 0 ms sleep over
    // ~20 s, then 100 of 300 slots missed). A second with no frame able to sleep drops the debt and aims from now.
    static DevEnv eReanchor("N64_PACE_REANCHOR");
    const bool reanchor = !eReanchor.is('0');
    // Sooner, with generated pictures, when the audio or the speed cap holds the game while it is late: that debt is never made up (pace_held.h).
    // N64_PACE_HELD=<n> (dev): after n such frames, 0 = never.
    static DevEnv eHeld("N64_PACE_HELD");
    const double lateMs = lastTargetNs_ ? (double)((int64_t)(earliest - lastTargetNs_ - period)) / 1e6 : 0;
    const bool held = held_.add(!noSleepRun_, heldMs_, lateMs, (double)refreshNs_ / 2e6, !genLead() || !catchUp || start ? 0 : eHeld.get() ? atoi(eHeld.get()) : 2);
    heldMs_ = 0;
    late_ = catchUp && noSleepRun_ > 0 && start == 0 && lateMs > (double)refreshNs_ / 2e6;
    if (reanchor && catchUp && (noSleepRun_ >= 60 || held)) { start = earliest; noSleepRun_ = 0; ++reanchorN_; late_ = false; }
    if (autoTimed_) {
        // Learned grid step: aim at the first refresh at or after the earliest start and half a refresh before the
        // last slot's period, not on the period grid of the last display time (a frame shown a refresh off the even
        // phase moved that grid half a period, and the next frame skipped a whole slot: Mario Tennis 54 fps). Where
        // odd refreshes don't show (panels the 60 Hz content switches: Odin 3, Odin 3 Portal, Duo), learned from
        // display timing in collectTiming, the step is the frame period, looked at again for 120 frames every 1200.
        if (!stepNs_ || ++stepAge_ >= 120) {
            stepAge_ = 0;
            VkRefreshCycleDurationGOOGLE rc{};
            stepNs_ = getRefreshCycle_ && swapchain_ && getRefreshCycle_(device_, swapchain_, &rc) == VK_SUCCESS && rc.refreshDuration
                ? rc.refreshDuration : refreshNs_;
        }
        uint64_t step = stepNs_;
        if (oddDead_) {
            if (probeLeft_ > 0) --probeLeft_;
            else if (++sinceProbe_ >= 1200) { sinceProbe_ = 0; probeLeft_ = 120; oddAims_ = oddLate_ = 0; }
            if (probeLeft_ <= 0) step = period;
        }
        uint64_t want = start;
        if (lastTargetNs_ && lastTargetNs_ + period - step / 2 > want) want = lastTargetNs_ + period - step / 2;
        target = anchor + (want > anchor ? (want - anchor + step - 1) / step : 0) * step;
    } else {
        // Refresh grid (2026-11-22, 120 Hz judder; N64_PACE_GRID=0 gives the old aim): the explicit timed path
        // (N64_SWAP_INTERVAL=2) aimed on the grid of the last display time, so a frame shown a refresh late moved every later
        // target and the game lost the time (RG 476H game 24: frame gaps 15/27/8 ms with a lost refresh every few cycles, 56.2
        // emu fps, 199 underruns in 600 frames). Now the next target is the last target + a period, on the refresh grid, as
        // auto pacing aims. RG 476H judder set: OoT 56.3 -> 60.0, Paper Mario 58.8 -> 60.0, Conker 56.4 -> 60.1 emu fps.
        static DevEnv eGrid("N64_PACE_GRID");
        const bool grid = !eGrid.is('0');
        if (grid && lastTargetNs_) {
            uint64_t want = std::max(start, lastTargetNs_ + period - refreshNs_ / 2);
            target = anchor + (want > anchor ? (want - anchor + refreshNs_ - 1) / refreshNs_ : 0) * refreshNs_;
        }
    }
    if (fracTimed_) {
        // The ideal clock moves on a frame period each frame; the target is the refresh nearest it, so the gaps run 2,2,3,2,3
        // refreshes at 50 fps on 120 Hz. A frame that can't make it (or the first) starts the clock over from its target.
        fracIdealNs_ = fracIdealNs_ ? fracIdealNs_ + period : target;
        uint64_t near = anchor + (fracIdealNs_ > anchor ? (fracIdealNs_ - anchor + refreshNs_ / 2) / refreshNs_ : 0) * refreshNs_;
        if (near < earliest && catchUp && earliest > near + 50000000ull) { fracIdealNs_ = target; near = target; }
        if (lastTargetNs_ && near < lastTargetNs_ + refreshNs_ / 2) near = lastTargetNs_ + refreshNs_;
        target = near;
    } else if (lastTargetNs_ && target + refreshNs_ / 2 < lastTargetNs_ + period)
        target = lastTargetNs_ + period; // never two frames in one slot
    if (autoTimed_) aimNext_ = (int)(((target - anchor + refreshNs_ / 2) / refreshNs_) & 1);
    if (lastTargetNs_ && target > lastTargetNs_) stepSumNs_ += (double)(target - lastTargetNs_);
    lastTargetNs_ = target;
    picTargetNs_ = target;
    behind_ = catchUp && earliest > target; // starts with less than its budget: a miss here isn't a lead problem
    // N64_PACE_DESIRED_US (dev, 2026-12-14, the RG477M's 1-then-3 refreshes: our image ready early, still shown a refresh
    // past its slot): how far before the target the desired present time is set, in microseconds (default half a
    // refresh); "a" sends no desired time (auto timestamps) while the sleep still times the queue.
    static DevEnv eDesired("N64_PACE_DESIRED_US");
    // desiredShiftNs_: how much earlier than half a refresh the desired time went, added back when the timings come in, so
    // the missed-slot tests still measure against the slot (with 7 ms every present read as missed and fast pacing went off).
    desiredShiftNs_ = 0;
    if (eDesired.is('a')) desiredNs_ = 0;
    else if (eDesired.get() && *eDesired.get()) {
        const uint64_t m = std::min<uint64_t>(target, (uint64_t)std::max(0, atoi(eDesired.get())) * 1000ull);
        desiredNs_ = target - m;
        desiredShiftNs_ = (int64_t)m - (int64_t)(refreshNs_ / 2);
    } else desiredNs_ = target - refreshNs_ / 2; // half a refresh early: the compositor rounds up to the slot
    struct timespec ts{(time_t)((target - budget) / 1000000000ull), (long)((target - budget) % 1000000000ull)};
    if ((int64_t)(target - budget) > now) {
        noSleepRun_ = 0;
        hitch::Span span(hitch::PACE);
        {
            hitch::PaceSleep sleep(hitch::SleepFor::Display, (int64_t)(target - budget) - monoNs());
            clock_nanosleep(CLOCK_MONOTONIC, TIMER_ABSTIME, &ts, nullptr);
        }
        pacedNs_ += monoNs() - now; // not the frame's work (takePacedMs)
    }
    else ++noSleepRun_;
    static DevEnv ePaceLog("N64_PACE_LOG");
    const bool paceLog = ePaceLog.is('1');
    if (paceLog) {
        if ((int64_t)(target - budget) > now) sleepSumNs_ += (int64_t)(target - budget) - now;
        else ++noSleepN_;
        budgetSum_ += (double)budget;
        if (++paceN_ >= 300) {
            double q; int qn, lates;
            { std::lock_guard<std::mutex> lk(timingMutex_); q = qN_ ? qSumNs_ / qN_ : 0; qn = qN_; lates = lateN_; qSumNs_ = 0; qN_ = 0; lateN_ = 0; }
            LOGE("pace: %d frames, budget mean %.1f ms (work peak %.1f, extra lead %.1f), sleep mean %.1f ms, %d not slept, "
                 "acquires %d mean %.2f max %.2f ms, target step mean %.2f ms of %.2f, present to display %.2f ms (%d), %d slots missed, %d re-anchors",
                 paceN_, budgetSum_ / paceN_ / 1e6,
                 workMaxNs_ / 1e6, extra / 1e6, sleepSumNs_ / (double)paceN_ / 1e6, noSleepN_, acqN_,
                 acqN_ ? acqSumNs_ / (double)acqN_ / 1e6 : 0.0, acqMaxNs_ / 1e6, stepSumNs_ / paceN_ / 1e6, (double)period / 1e6,
                 q / 1e6, qn, lates, reanchorN_);
            reanchorN_ = 0;
            paceN_ = 0; budgetSum_ = 0; sleepSumNs_ = 0; acqSumNs_ = 0; acqMaxNs_ = 0; acqN_ = 0; noSleepN_ = 0; stepSumNs_ = 0;
        }
    }
    frameStartNs_ = -1; // set once the image is acquired: work excludes swapchain waits
}

// Run-ahead (BFI and run-ahead audit 2026-12-08, R1): the real frame polls the input that the shown picture answers, so
// the wait for the picture's slot goes before it. Paced in the shown frame's beginFrame (before), the sleep sat between
// that poll and the picture (Run 3, Odin 2 Portal: Paper Mario's poll to display 14.4 -> 31-34 ms with 1 frame of
// run-ahead, sleep 11.8 ms). The work measured for the budget then runs from here: the real frame, the state, the extra
// frames and the present. Mali's early acquire (N64_EARLY_ACQUIRE) still acquires in the shown frame.
void VkContext::paceAhead() {
    pacedAhead_ = false;
    if (!swapchain_ || lost_) return;
    paceFrame();
    if (frameStartNs_ == -1) frameStartNs_ = monoNs();
    pacedAhead_ = true;
}

bool VkContext::showAgain(bool paused) {
    // paused (audit 0.2.9): with black frame insertion the last image queued is a black repeat, so a paused game (pause
    // menu, Pause hotkey, the in-game Picture and Crop panels) went black; the paused picture goes up with no black after it.
    if (paused && !Display::opts().bfi) paused = false;
    if (!hasWindow() || !haveImage_) return false;
    struct Now { bool& on; const bool was; ~Now() { on = was; } } now{laterOn_, laterOn_}; // the present's own answer, not a later one's
    laterOn_ = false;
    if (!beginFrame(true)) return false;
    wentOut_ = false;
    repaint_ = true;
    present(false);
    const bool shown = wentOut_ && !laterLost();
    pausedShow_ = paused;
    endFrame();
    pausedShow_ = false;
    return shown;
}

void VkContext::showBlack() {
    if (!hasWindow() || lost_ || !beginFrame(true)) return;
    repaint_ = black_ = pausedShow_ = true;
    present(false);
    endFrame();
    black_ = pausedShow_ = false;
}

void VkContext::showPaused() {
    if (Display::opts().bfi) showAgain(true);
}

#ifdef JOEY64_LS_PILOT
bool VkContext::prepareLs() {
    if (lsFailed_) return false;
    const VkExtent2D extent{imageW_, imageH_};
    if (ls_ && ls_->matches(extent)) return true;
    // A session works at one size. A game that changes its picture's size (a 480-line menu, 240 lines in play) gets one for each.
    for (auto*& other : lsOther_)
        if (other && other->matches(extent)) {
            std::swap(ls_, other);
            ls_->reset();
            lsPending_ = lsIndex_ = lsNextN_ = 0;
            return true;
        }
    // Too big or too small: this size alone, so a 480-line menu at 6x doesn't take it from the 240 lines played after it.
    if (!lsfg::Session::fits(extent)) {
        if (extent.width != lsWant_.width || extent.height != lsWant_.height)
            LOGI("framegen LS: no session at %u x %u", extent.width, extent.height);
        lsWant_ = extent;
        lsWantN_ = 0;
        return false;
    }
    // One is being made (0.1 to 0.6 s of shader compiling, on its own thread; the game goes on without generated pictures meanwhile).
    if (lsMaker_.joinable()) {
        if (!lsMade_.load(std::memory_order_acquire)) return false;
        lsMaker_.join();
        if (!lsNew_) {
            lsFailed_ = !ls_;       // the device or the file; with one running it is this size alone
            return false;
        }
        if (!ls_) {
            // Command buffers for the generated pictures' own submit, only once there is something to generate them with.
            VkCommandBufferAllocateInfo ai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
            ai.commandPool = pool_; ai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY; ai.commandBufferCount = kSyncFrames;
            if (const VkResult e = vkAllocateCommandBuffers(device_, &ai, lsCmds_); e != VK_SUCCESS) {
                for (auto& c : lsCmds_) c = VK_NULL_HANDLE;
                LOGI("framegen LS: no command buffers of its own (%d), generated pictures go with the frame", (int)e);
            }
        } else {
            auto*& kept = !lsOther_[0] ? lsOther_[0] : lsOther_[1];
            if (kept) {
                waitIdle();
                delete kept;
            }
            kept = ls_;
            lsPending_ = lsIndex_ = lsNextN_ = 0;
        }
        ls_ = lsNew_;
        lsNew_ = nullptr;
        return ls_->matches(extent);
    }
    if (extent.width != lsWant_.width || extent.height != lsWant_.height) {
        lsWant_ = extent;
        lsWantN_ = 0;
    }
    // The first one at once; another size only when it stays, not for a picture or two between scenes.
    if (++lsWantN_ != (ls_ ? 15u : 1u)) return false;
    const auto fallback = [this](const char* reason) {
        LOGI("framegen LS fallback=%s width=%u height=%u", reason, imageW_, imageH_);
        lsFailed_ = !ls_;
        return false;
    };
    try {
        auto modules = lsfg::playerModules();
        if (!modules) return fallback("no-input");
        const bool half = modules->variant == lsfg::Variant::SpirvFp16;
        if (!lsFeatures_ || !lsFeatures_(device_, half)) return fallback("enabled-features");
        VkPhysicalDeviceProperties props{};
        vkGetPhysicalDeviceProperties(gpu_, &props);
        if (props.apiVersion < VK_API_VERSION_1_3) return fallback("api");
        // Its largest group is 1024 invocations; a GPU that reports less (Mali-G57: 512) loses the device running it.
        if (props.limits.maxComputeWorkGroupInvocations < 1024) return fallback("group-limit");
        uint32_t n = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(gpu_, &n, nullptr);
        std::vector<VkQueueFamilyProperties> families(n);
        vkGetPhysicalDeviceQueueFamilyProperties(gpu_, &n, families.data());
        if (queueFamily_ >= n || !(families[queueFamily_].queueFlags & VK_QUEUE_COMPUTE_BIT) ||
            !lsfgVkdInit(instance_, device_, gipa_, vkGetDeviceProcAddr)) return fallback("queue-or-dispatch");
        lsMade_ = false;
        lsMaker_ = std::thread([this, modules, extent, half] {
            pthread_setname_np(pthread_self(), "joey64-framegen");
            const int64_t began = monoNs();
            const char* stage = "session";
            try {
                auto session = std::make_unique<lsfg::Session>(device_, gpu_);
                if (session->init(*modules, extent, stage)) {
                    // The game's black border is looked for in its pictures. Dev N64_LS_EDGES=<left:top:right:bottom> pixels gives it, 0:0:0:0 none.
                    int l = 0, t = 0, r = 0, b = 0;
                    const char* edges = getenv("N64_LS_EDGES");
                    if (edges && sscanf(edges, "%d:%d:%d:%d", &l, &t, &r, &b) == 4) session->border(l, t, r, b);
                    lsNew_ = session.release();
                }
            } catch (...) { stage = "initialization"; }
            if (lsNew_) LOGI("framegen LS ready width=%u height=%u variant=%s in %.1f ms", extent.width, extent.height,
                             half ? "fp16" : modules->variant == lsfg::Variant::SpirvFp32 ? "fp32" : "translated", (monoNs() - began) / 1e6);
            else LOGI("framegen LS fallback=%s width=%u height=%u", stage, extent.width, extent.height);
            lsMade_.store(true, std::memory_order_release);
        });
        return false;
    } catch (...) { return fallback("initialization"); }
}

unsigned VkContext::beginInterpolation(bool show) {
    if (getenv("N64_P2_LINK_TRACE") && getenv("N64_INTERP_CONTROL") && getenv("N64_LS_VIDEO"))
        LOGI("link begin index=%u", unsigned(lsVideoN_));
    interpPair_ = interpSecond_ = false;
    interpMask_ = 0;
    // Match the swap interval's 3% tolerance. Odin 3 reports 8.22 to 8.33 ms
    // on the same 120 Hz display mode. A tighter gate drops every other slot.
    constexpr auto near120 = [](uint64_t ns) {
        return ns > 10000000000ull / 1236 && ns <= 10000000000ull / 1164;
    };
    static_assert(near120(8226628) && near120(8333333) && near120(8341667));
    static_assert(!near120(0) && !near120(6944444) && !near120(10000000) &&
                  !near120(11111111) && !near120(16666667));
    const char* target = getenv("N64_INTERP_TARGET");
    const bool screen120 = target && !strcmp(target, "120") && swapInterval_ == 2 && near120(refreshNs_) &&
            !unthrottled_ && !slowed_ && !Display::opts().bfi;
    const bool onGrid = swapMode_ == 2 && getPastTiming_ && !paceOff_;
    static const bool only120 = getenv("N64_INTERP_ONLY120") && *getenv("N64_INTERP_ONLY120") == '1';
    fill_.only120 = only120;
    // The game draws 60 by itself (its 60 fps setting): without a second picture a refresh (another refresh rate, no display timing, timed pacing
    // given up) nothing made is ever shown, so nothing is made until there is one.
    const bool idle = fill_.idle(screen120 && (swapMode_ == 1 || onGrid), interpReal_, interpGenerated_);
    if (idle != interpIdle_) {
        interpIdle_ = idle;
        if (idle) holdChoice_.reset();
        LOGI("framegen: %s", idle ? "waits, no second picture a refresh here and the game draws 60 by itself" : "goes on, two pictures a refresh");
    }
    // Dev N64_INTERP_AUTOOFF=1 (or the seconds before the first new try, 60): off in a game it cannot fill (framegen_hold.h).
    static const int autoOff = getenv("N64_INTERP_AUTOOFF") ? atoi(getenv("N64_INTERP_AUTOOFF")) : 0;
    if (autoOff > 0 && show && !idle) {
        if (autoOff > 1) fill_.firstWait = (unsigned)autoOff * 60;
        // The first session's shaders take 0.1 to 0.6 s to make, 10 s on a Mali-G57: nothing to judge until then.
        const bool making = lsMaker_.joinable() && !ls_;
        const unsigned down = fill_.down;
        fill_.two = interpDouble_ && !down;
        if (unthrottled_ || slowed_ || pausedShow_ || making || Display::opts().bfi) fill_.skip(interpReal_, interpGenerated_);
        else if (fill_.refresh(interpDouble_ ? 2 : 1, interpReal_, interpGenerated_)) {
            holdChoice_.reset();
            LOGI("framegen: %s", fill_.down != down ? (fill_.down ? "60 from here, not filled at 120" : "120 tried again") : fill_.off ? "off, this game's refreshes are not being filled" : "tried again");
        } else if (fill_.paced(monoNs(), contentHz_)) {
            holdChoice_.reset();
            LOGI("framegen: %s, the game fell behind its speed with it", fill_.off ? "off" : "60 from here");
        }
        if (fill_.down != down) lsReset_ = true;
        const char* ls = getenv("N64_LS_ACTIVE");
        ran120_ |= interpDouble_;
        interpState_.store((ls && *ls == '1' && lsFailed_ ? 3 : !fill_.off ? 0 : fill_.behind ? 2 : 1) | fill_.down << 4 | (ran120_ ? 256 : 0) | (gpuFull_ ? 512 : 0),
                           std::memory_order_relaxed);
    }
    const bool filling = !idle && (autoOff <= 0 || !fill_.off);
    interpEnabled_ = show && filling && getenv("N64_INTERP") && !strcmp(getenv("N64_INTERP"), "1");
    const char* active = getenv("N64_LS_ACTIVE");
    lsRequested_ = show && filling && !interpEnabled_ && active && !strcmp(active, "1") &&
                   !unthrottled_ && !slowed_ && !Display::opts().bfi;
    const bool doubleRate = screen120 && !fill_.down;
    // Timed mode paces the VI once. Submit the other picture against its own
    // refresh on the same grid, never by pacing the game a second time.
    interpTimedPair_ = doubleRate && (interpEnabled_ || lsRequested_) && onGrid;
    const bool pair = doubleRate && (swapMode_ == 1 || interpTimedPair_);
    lsDouble_ = lsRequested_ && pair;
    if (show) interpDouble_ = pair;
    const bool resetHistory = lsReset_.exchange(false);
    if (resetHistory || !interpEnabled_) p2SourcePoll_ = 0;
    if (resetHistory || (!lsRequested_ && ls_)) {
        if (ls_) ls_->reset();
        lsPending_ = lsIndex_ = lsGap_ = 0;
        lsNextStaged_ = lsNextIn_ = lsNextKnown_ = lsNextNew_ = false;
        lsNextVi_ = lsNextHold_ = lsNextN_ = 0;
    }
    if (lsRequested_ && lsGap_ < 5) ++lsGap_;
    if (!filling) return 0;
    return interpEnabled_ && pair ? 120 : 60;
}

void VkContext::interpolationRate(unsigned asked, unsigned used) {
    if (asked != 120 || used != 60 || fill_.down || fill_.off) return;
    fill_.to60(FramegenFill::Waits);
    LOGI("framegen: %s, the real pictures wait", fill_.off ? "off" : "60 from here");
}

void VkContext::stageInterpolation(const retro_vulkan_image* extra, unsigned mask) {
    interpMask_ = mask;
    interpPair_ = extra != nullptr;
    if (extra) interpExtra_ = *extra;
}
#endif

#ifdef JOEY64_LS_PILOT
bool VkContext::wantsNextPicture() const {
    static const bool on = getenv("N64_INTERP_NOHOLD") && !strcmp(getenv("N64_INTERP_NOHOLD"), "1");
    return on && lsRequested_;
}

void VkContext::offerNextPicture(const retro_vulkan_image* next, unsigned state) {
    // Dev N64_INTERP_AUTOHOLD=1 (with N64_INTERP_NOHOLD=1): games that never finish a picture before its swap get the hold instead.
    static const bool autoHold = getenv("N64_INTERP_AUTOHOLD") && *getenv("N64_INTERP_AUTOHOLD") == '1';
    if (state) {
        if (autoHold && holdChoice_.picture((lsNextVi_ + 1) * (lsDouble_ ? 2 : 1), state == 1)) {
            LOGI("framegen: real pictures %s", holdChoice_.hold ? "wait for the generated ones (none is ready before its swap)"
                                                               : "on their own refresh again");
            if (ls_) ls_->reset();
            lsPending_ = lsIndex_ = 0;
            lsGap_ = std::min(lsNextVi_ + 1, 5u);
            lsNextIn_ = lsNextKnown_ = false;
        }
        lsNextHold_ = lsNextVi_ + 1;
        lsNextVi_ = 0;
        lsNextNew_ = true;
        lsNextKnown_ = state == 1 && lsNextIn_;
        lsNextIn_ = false;
        lsNextN_ = 0;
    } else if (lsNextVi_ < 60) ++lsNextVi_;
    lsNextStaged_ = next != nullptr;
    if (next) lsNext_ = *next;
}
#endif

void VkContext::endFrame() {
    bool begun = acquired_;
    if (acquired_ && !presented_) present(false); // an acquired image must be presented
    if (keptDone_ && keptImage_ && !skip_) dropKeptPicture();
    // Black frame insertion (Settings › Video): on a screen at a whole multiple of the game's rate, the
    // frame's spare refreshes are presented black, for less motion blur. Off while unthrottled.
    bool bfi = Display::opts().bfi && swapInterval_ >= 2 && !unthrottled_ && !slowed_ && !pausedShow_; // not in slow motion or paused
    bool extraTimed = false;
#ifdef JOEY64_LS_PILOT
    extraTimed = interpTimedPair_ && !pausedShow_ && !bfi &&
                 ((interpEnabled_ && interpPair_) || (lsDouble_ && (lsPending_ || lsNextN_)));
#endif
    // Sample displayed frames only. A skipped frame must not briefly erase a running mode.
    if (begun && !skip_) {
        int mode = bfi ? -1 : 0;
#ifdef JOEY64_LS_PILOT
        if (!bfi && !pausedShow_ && !unthrottled_ && !slowed_ && !fill_.off &&
            (interpEnabled_ || (lsRequested_ && ls_ && !lsFailed_)))
            mode = interpDouble_ && !fill_.down ? 120 : 60;
#endif
        videoStats_.store(mode, std::memory_order_relaxed);
    }
    bool shown = begun && !skip_ && (swapMode_ == 1 || bfi || extraTimed) && !needAcquire_;
    acquired_ = false;
    needAcquire_ = false;
    // Swap interval: present the frame again, so with FIFO each one is shown for swapInterval_
    // refreshes and emulation is paced to the game's rate. Not while unthrottled (fast-forward).
    if (!shown || unthrottled_ || swapInterval_ < 2) return;
    int64_t poll = pollNs_;
    pollNs_ = 0; // latency is measured on the frame's first present
    for (uint32_t k = 1; k < swapInterval_; ++k) {
        bfiRepeat_ = (bfi || extraTimed) ? k : 0; // paceFrame only, black_ remains separate
        bool ok = beginFrame(true);
        bfiRepeat_ = 0;
        if (!ok) break;
        repaint_ = true; // the repeat is the point here
        black_ = bfi;
#ifdef JOEY64_LS_PILOT
        interpSecond_ = true;
        if (interpEnabled_ && interpPair_ && !bfi && k == 1 && !pausedShow_) {
            image_ = interpExtra_;
            // Only the last present may overlap the next run. The first must go
            // out before we acquire this image. acquireImage waits before reuse.
            const bool before = laterOn_;
            if (pairLater_ && swapInterval_ == 2) laterOn_ = true;
            present(true);
            laterOn_ = before;
        } else
#endif
        present(false);
        black_ = false;
        acquired_ = false;
        needAcquire_ = false;
    }
    pollNs_ = poll;
}

// Dev N64_PRESENT_GPU=1: the GPU time of present()'s own commands (crop, shader, scaling to the screen), read back when
// the frame slot comes round again (its fence is waited for first); mean and worst of every 300 presents in the log.
void VkContext::gpuTimeBegin(VkCommandBuffer cmd) {
    static const bool on = [] { const char* e = getenv("N64_PRESENT_GPU"); return e && *e == '1'; }();
    if (!on) return;
    if (!gpuTimes_) {
        VkPhysicalDeviceProperties props;
        vkGetPhysicalDeviceProperties(gpu_, &props);
        gpuTickNs_ = props.limits.timestampPeriod;
        VkQueryPoolCreateInfo qi{VK_STRUCTURE_TYPE_QUERY_POOL_CREATE_INFO};
        qi.queryType = VK_QUERY_TYPE_TIMESTAMP; qi.queryCount = 2 * kSyncFrames;
        if (vkCreateQueryPool(device_, &qi, nullptr, &gpuTimes_) != VK_SUCCESS) { gpuTimes_ = VK_NULL_HANDLE; return; }
    }
    uint64_t t[2];
    if (gpuTimed_[sync_] && vkGetQueryPoolResults(device_, gpuTimes_, 2 * sync_, 2, sizeof t, t, sizeof t[0], VK_QUERY_RESULT_64_BIT) == VK_SUCCESS && t[1] >= t[0]) {
        const double ms = (double)(t[1] - t[0]) * gpuTickNs_ / 1e6;
        gpuSumMs_ += ms; gpuWorstMs_ = std::max(gpuWorstMs_, ms);
        if (++gpuTimedN_ == 300) {
            LOGI("present GPU (300): %.3f ms, worst %.2f", gpuSumMs_ / 300, gpuWorstMs_);
            gpuSumMs_ = gpuWorstMs_ = 0; gpuTimedN_ = 0;
        }
    }
    vkCmdResetQueryPool(cmd, gpuTimes_, 2 * sync_, 2);
    vkCmdWriteTimestamp(cmd, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, gpuTimes_, 2 * sync_);
    gpuTimed_[sync_] = true;
}

void VkContext::gpuTimeEnd(VkCommandBuffer cmd) {
    if (gpuTimes_) vkCmdWriteTimestamp(cmd, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, gpuTimes_, 2 * sync_ + 1);
}

// The emulation thread's part of a present goes no further than the submit; see vk_context.h. Everything that touches the
// swapchain or a frame's fence on the emulation thread calls laterDone() first.
void VkContext::laterLoop() {
    pthread_setname_np(pthread_self(), "joey64-present");
    setpriority(PRIO_PROCESS, 0, -8);
    cpu_set_t all; // it would inherit the emulation thread's core
    CPU_ZERO(&all);
    for (int i = 0; i < 16; ++i) CPU_SET(i, &all);
    sched_setaffinity(0, sizeof all, &all);
    long pictures = 0;
    std::unique_lock<std::mutex> lk(laterMutex_);
    for (;;) {
        laterCv_.wait(lk, [&] { return laterBusy_ || laterQuit_; });
        if (!laterBusy_) return;
        const LaterPresent p = later_;
        lk.unlock();
        const int64_t t0 = monoNs();
        VkResult r = VK_TIMEOUT;
        while (r == VK_TIMEOUT && monoNs() - t0 < 5000000000ll) r = vkWaitForFences(device_, 1, &frameFences_[p.fence], VK_TRUE, 1000000000ull);
        const int64_t t1 = monoNs();
        const bool drawn = r == VK_SUCCESS;
        if (drawn) {
            VkPresentTimeGOOGLE when{p.id, p.desired};
            VkPresentTimesInfoGOOGLE times{VK_STRUCTURE_TYPE_PRESENT_TIMES_INFO_GOOGLE};
            times.swapchainCount = 1; times.pTimes = &when;
            VkPresentInfoKHR pi{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
            pi.waitSemaphoreCount = 1; pi.pWaitSemaphores = &renderDone_[p.image];
            pi.swapchainCount = 1; pi.pSwapchains = &swapchain_; pi.pImageIndices = &p.image;
            if (getPastTiming_) pi.pNext = &times;
            screencall::Mark mark(screencall::PRESENT_LATER, "vkQueuePresentKHR");
            std::lock_guard<std::mutex> tk(timingMutex_); // vkGetPastPresentationTimingGOOGLE reads the same swapchain
            std::lock_guard<std::mutex> qk(queueMutex_);
            screencall::hold("present");
            r = vkQueuePresentKHR(queue_, &pi);
        }
        const int64_t t2 = monoNs();
        // Dev N64_PRESENT_LATER_FAIL=<n>:<VkResult>/...: the n-th picture of this thread gives that result.
        static const char* failTest = getenv("N64_PRESENT_LATER_FAIL");
        ++pictures;
        for (const char* p = failTest; p && *p;) {
            char* e = nullptr;
            const long n = strtol(p, &e, 10);
            if (e == p || *e != ':') break;
            const long give = strtol(e + 1, &e, 10);
            if (n == pictures) { r = (VkResult)give; LOGI("present later: picture %ld gives %ld (N64_PRESENT_LATER_FAIL)", n, give); }
            p = *e == '/' ? e + 1 : nullptr;
        }
        lk.lock();
        // Without its fence a picture never went out: as in waitFrameFence, whatever the reason.
        const presentlater::Result kind = drawn ? laterResult(r) : presentlater::Result::GpuLost;
        if (kind == presentlater::Result::GpuLost && !laterResults_.gpuLost()) {
            laterWhat_ = drawn ? "vkQueuePresentKHR" : r == VK_TIMEOUT ? "a frame's GPU work wasn't done in 5 s" : "vkWaitForFences";
            laterLostResult_ = r;
        }
        if (kind == presentlater::Result::Recover) laterFailed_ = r;
        laterResults_.put(kind);
        laterGpuNs_ += t1 - t0; laterCallNs_ += t2 - t1;
        laterWorkNs_.fetch_add((uint64_t)(t2 - t0), std::memory_order_relaxed);
        if (++laterN_ == 300) {
            LOGI("present later (300): waited for the GPU %.2f ms, the call %.2f ms, the emulation held %.2f ms, %.2f before a frame", laterGpuNs_ / 300e6,
                 laterCallNs_ / 300e6, laterHeldNs_ / 300e6, laterFrontNs_ / 300e6);
            laterN_ = 0; laterGpuNs_ = laterCallNs_ = laterHeldNs_ = laterFrontNs_ = 0;
        }
        laterBusy_ = false;
        laterCv_.notify_all();
    }
}

void VkContext::presentLater(const LaterPresent& p) {
    std::lock_guard<std::mutex> lk(laterMutex_);
    if (!laterThread_.joinable()) {
        laterQuit_ = false;
        laterThread_ = std::thread([this] { laterLoop(); });
        LOGI("vulkan: the present thread started (N64_PRESENT_LATER)");
    }
    later_ = p;
    laterBusy_ = true;
    laterCv_.notify_all();
}

// presentlater::Ahead: before the pacing and the input poll.
void VkContext::laterWaitAhead() {
    const int64_t left = laterAhead_.ns() - laterWaited_;
    if (left < 500000 || !laterThread_.joinable()) return;
    std::unique_lock<std::mutex> lk(laterMutex_);
    if (!laterBusy_) return;
    hitch::Span span(hitch::PRESENT);
    const int64_t t = monoNs();
    laterCv_.wait_for(lk, std::chrono::nanoseconds(left), [&] { return !laterBusy_; });
    const int64_t d = monoNs() - t;
    laterWaited_ += d; laterFrontNs_ += d;
    presentNs_.fetch_add((uint64_t)d, std::memory_order_relaxed);
}

presentlater::Result VkContext::laterResult(VkResult r) {
    return r == VK_ERROR_DEVICE_LOST ? presentlater::Result::GpuLost : r == VK_ERROR_SURFACE_LOST_KHR ? presentlater::Result::SurfaceLost
         : r == VK_ERROR_OUT_OF_DATE_KHR ? presentlater::Result::Rebuild : r < 0 ? presentlater::Result::Recover : presentlater::Result::Ok; // as present() takes its own
}

bool VkContext::laterLost() {
    if (lost_ || !laterThread_.joinable()) return lost_;
    std::lock_guard<std::mutex> lk(laterMutex_);
    if (laterResults_.gpuLost()) markLost(laterWhat_, laterLostResult_);
    return lost_;
}

bool VkContext::laterDone() {
    if (!laterThread_.joinable()) return !lost_;
    std::unique_lock<std::mutex> lk(laterMutex_);
    if (laterBusy_) {
        hitch::Span span(hitch::PRESENT);
        const int64_t t = monoNs();
        laterCv_.wait(lk, [&] { return !laterBusy_; });
        const int64_t d = monoNs() - t;
        laterHeldNs_ += d;
        presentNs_.fetch_add((uint64_t)d, std::memory_order_relaxed);
    }
    lk.unlock();
    return !laterLost();
}

void VkContext::laterStop() {
    {
        std::lock_guard<std::mutex> lk(laterMutex_);
        laterQuit_ = true;
        laterCv_.notify_all();
    }
    if (laterThread_.joinable()) laterThread_.join();
}

void VkContext::present(bool newImage) {
    if (laterLost()) { presented_ = true; return; } // nothing more goes to a GPU that stopped answering
    if (skip_) { submitSkipped(newImage); return; }
#ifdef JOEY64_LS_PILOT
    bool lsGenerated = false, lsReal = false;
    VkImage lsVideoImage = VK_NULL_HANDLE;
    // One generated picture is made at a time, the next one after this refresh's own picture is done, so no refresh waits for the ones
    // after it. Dev N64_LS_SPLIT=0: all of an interval's at its first refresh.
    static const bool lsSplitOn = !(getenv("N64_LS_SPLIT") && *getenv("N64_LS_SPLIT") == '0') && !getenv("N64_LS_COST_ONLY");
    const bool lsSplit = lsSplitOn && lsCmds_[0];
    int lsMakeNext = -1;
    const bool lsShow = lsRequested_ && !pausedShow_ && !black_;
    // After a slow frame the GPU has little time to spare for catching up: the generated pictures kept the game a refresh late for
    // 1 to 3 s, the sound ran dry and every other picture was dropped (Retroid Pocket 5). While late, an interval gets only
    // its real picture. N64_LS_CATCHUP=0 (dev): always generated.
    static DevEnv eLsCatchUp("N64_LS_CATCHUP");
    const bool lsMakes = !late_ || eLsCatchUp.is('0');
    const bool advance = !interpSecond_ || lsDouble_;
    // The picture's size changed: generated pictures of the old size still waiting go, and so does the history they came from.
    if (lsShow && ls_ && haveImage_ && !ls_->matches({imageW_, imageH_})) {
        if (lsPending_ || lsNextN_) {
            static int logged = 0;
            if (++logged <= 20) LOGI("framegen LS: now %u x %u, the generated pictures still waiting are dropped", imageW_, imageH_);
        }
        ls_->reset();
        lsPending_ = lsIndex_ = lsNextN_ = 0;
        lsNextIn_ = lsNextKnown_ = false;
    }
    if (lsShow && lsPending_) repaint_ = true;
    const bool early = wantsNextPicture() && lsShow && !holdChoice_.hold;
    const unsigned earlySlot = lsNextVi_ * (lsDouble_ ? 2u : 1u) + (lsDouble_ && interpSecond_ ? 1u : 0u);
    if (early && !interpSecond_ && lsNextStaged_) repaint_ = true;
    if (early && lsNextN_) repaint_ = true;
#endif
    if (needAcquire_) {
        // N64_SKIP_DUPES: a repeat frame leaves the last image up (FIFO keeps showing it); presenting
        // it again was a blit, a submit and a present per refresh while games draw 20-30 frames a second.
        if (!newImage && !repaint_) { presented_ = true; newStreak_ = 0; return; }
        if (!acquireImage()) { presented_ = true; return; }
        needAcquire_ = false;
    }
    newStreak_ = newImage ? newStreak_ + 1 : 0;
    repaint_ = false;
    VkCommandBuffer cmd = frameCmds_[sync_];
    VkImage dst = images_[index_];
    VkExtent2D dstExtent = extent_;
    const bool pq = hdr_.on(); // the swapchain is HDR10
    const bool hdr = !black_ && hdr_.prepare(extent_.width, extent_.height); // drawn into its SDR image first
    const bool noPicture = black_ || (pq && !hdr); // the normal picture's numbers would be wrong light on an HDR10 swapchain
    if (hdr) dst = hdr_.source();
    vkResetFences(device_, 1, &frameFences_[sync_]);
    vkResetCommandBuffer(cmd, 0);
    VkCommandBufferBeginInfo bi{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    bi.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    vkBeginCommandBuffer(cmd, &bi);
    gpuTimeBegin(cmd);

    imageBarrier(cmd, dst, kColorRange, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                 0, VK_ACCESS_TRANSFER_WRITE_BIT, hdr ? VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT : VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
    // With a picture to draw, the whole-image clear is left out; the bars are filled below (or nothing, when the
    // Picture pass copies the whole window in). N64_CLEAR_BARS=0 clears the whole image every time.
    static const bool barsOnly = [] { const char* e = getenv("N64_CLEAR_BARS"); return !(e && e[0] == '0'); }();
    const bool clearBarsOnly = barsOnly && haveImage_ && imageW_ && imageH_ && !noPicture && ensureBarsImage();
    VkClearColorValue black{};
    if (pq && black_) black.float32[3] = 1.0f; // as the HDR pass writes it
    const bool picture = haveImage_ && imageW_ && imageH_ && !noPicture;
    if (!picture) vkCmdClearColorImage(cmd, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &black, 1, &kColorRange);

    if (picture) {
        VkImage src = image_.create_info.image;
        VkImageLayout layout = image_.image_layout;
        VkImageSubresourceRange range = image_.create_info.subresourceRange;
        range.levelCount = 1; range.layerCount = 1;
        // Ownership transfer only when the core hands over from another queue family this frame.
        bool transfer = newImage && srcQueueFamily_ != VK_QUEUE_FAMILY_IGNORED && srcQueueFamily_ != queueFamily_;
        uint32_t fromFam = transfer ? srcQueueFamily_ : VK_QUEUE_FAMILY_IGNORED;
        uint32_t toFam = transfer ? queueFamily_ : VK_QUEUE_FAMILY_IGNORED;
        VkImageView sourceView = image_.image_view;
#ifdef JOEY64_LS_PILOT
        bool lsMeasured = false;
        const auto lsMeasure = [&](VkCommandBuffer c, VkImage from) {
            if (lsMeasured) return;
            lsMeasured = true;
            if (!ls_->measure(c, from, sync_)) return;
            static int logged = 0;
            const int* e = ls_->borderNow();
            if (++logged <= 40) LOGI("framegen LS border: left %d top %d right %d bottom %d", e[0], e[1], e[2], e[3]);
        };
        if (early) {
            // The real picture is shown on its own VI. It only goes into the history when it was not there already.
            const auto feed = [&](const retro_vulkan_image& from, unsigned count) -> unsigned {
                VkImageSubresourceRange r = from.create_info.subresourceRange;
                r.levelCount = r.layerCount = 1;
                imageBarrier(cmd, from.create_info.image, r, from.image_layout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                             VK_ACCESS_MEMORY_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT,
                             VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
                lsMeasure(cmd, from.create_info.image);
                const unsigned made = ls_->input(cmd, from.create_info.image, count);
                imageBarrier(cmd, from.create_info.image, r, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, from.image_layout,
                             VK_ACCESS_TRANSFER_READ_BIT, VK_ACCESS_MEMORY_READ_BIT,
                             VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
                return made;
            };
            const bool usable = !transfer && image_.create_info.format == VK_FORMAT_R8G8B8A8_UNORM &&
                                !range.baseMipLevel && !range.baseArrayLayer && prepareLs();
            if (newImage && lsNextNew_) {
                lsSourcePoll_ = pollNs_;
                lsReal = true;
                if (usable && !lsNextKnown_) feed(image_, 0);
                lsNextNew_ = false;
            }
            if (usable && lsNextStaged_ && !lsNextIn_) {
                // As long as the one before was up, or as long as this one is up already: a game between 30 and 60 fps (GoldenEye, 48)
                // mixes one and two refreshes, and its spare ones nearly always follow a picture that had none.
                const unsigned earlySlots = lsNextSlots_ = std::max(lsNextHold_, lsNextVi_ + 1) * (lsDouble_ ? 2u : 1u);
                const unsigned count = lsMakes && earlySlots > 1 && earlySlots <= 6 ? std::min((unsigned)lsfg::LSFG_MAX_GENERATIONS, earlySlots - 1) : 0;
                lsNextN_ = feed(lsNext_, count);
                lsNextIn_ = true;
                for (unsigned i = 0; !lsSplit && i < lsNextN_; ++i) ls_->make(cmd, i);
            }
            lsNextStaged_ = false;
            // The picture whose time this refresh is; the last one stays when the game is late.
            const unsigned at = usable && lsNextN_ && lsNextSlots_ ? std::min(lsNextN_, earlySlot * (lsNextN_ + 1) / lsNextSlots_) : 0;
            if (usable && at < lsNextN_) lsMakeNext = (int)at;
            if (at) {
                ls_->make(cmd, at - 1);
                auto& out = ls_->output(at - 1);
                src = out.Handle();
                sourceView = out.View();
                layout = VK_IMAGE_LAYOUT_GENERAL;
                range = kColorRange;
                lsGenerated = true;
                lsReal = false;
                lsVideoImage = src;
            }
        } else if (lsShow && newImage) {
            lsSourcePoll_ = pollNs_;
            // A new source always supersedes the previous prediction. Never queue work
            // for more than one real interval. Keep the core's actual image for the last tick.
            lsPending_ = lsIndex_ = 0;
            const unsigned slots = lsGap_ * (lsDouble_ ? 2u : 1u);
            lsGap_ = 0;
            if (!transfer && image_.create_info.format == VK_FORMAT_R8G8B8A8_UNORM &&
                !range.baseMipLevel && !range.baseArrayLayer && prepareLs()) {
                imageBarrier(cmd, src, range, layout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                             VK_ACCESS_MEMORY_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT,
                             VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
                lsMeasure(cmd, src);
                const unsigned generated = ls_->input(cmd, src, lsMakes && slots && slots <= 6 ? std::min((unsigned)lsfg::LSFG_MAX_GENERATIONS, slots - 1) : 0);
                for (unsigned i = 0; !lsSplit && i < generated; ++i) ls_->make(cmd, i);
                imageBarrier(cmd, src, range, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, layout,
                             VK_ACCESS_TRANSFER_READ_BIT, VK_ACCESS_MEMORY_READ_BIT,
                             VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
                // Timing control. Showing the older samples after the source would reverse motion.
                if (generated && getenv("N64_INTERP_CONTROL") && getenv("N64_LS_COST_ONLY")) {
                    static bool logged = false;
                    if (!logged) LOGI("framegen LS cost control discards %u older samples", generated);
                    logged = true;
                } else if (generated) lsPending_ = generated + 1;
            } else if (ls_) ls_->reset();
        }
        if (lsShow && lsPending_) {
            const unsigned index = advance ? lsIndex_++ : (lsIndex_ ? lsIndex_ - 1 : 0);
            if (index + 1 < lsPending_) {
                ls_->make(cmd, index);
                if (index + 2 < lsPending_) lsMakeNext = (int)index + 1;
                auto& out = ls_->output(index);
                src = out.Handle();
                sourceView = out.View();
                layout = VK_IMAGE_LAYOUT_GENERAL;
                range = kColorRange;
                lsGenerated = advance;
                if (advance) lsVideoImage = src;
            } else if (advance) {
                lsReal = true;
                lsPending_ = lsIndex_ = 0;
            }
        }
#endif
        // Crop edges (Settings › Video): the kept part of the picture is copied into cropImage_ first, and from
        // there on it is the picture (pic, picView, cropW x cropH), so the shape, shaders, sides and colour all
        // see the cropped one. Paused, showAgain draws it again with a new amount at once.
        // The game's own border goes the same way (Display::cutOf).
        Display::Cut cut0;
        // Zoom cuts what runs off the window: the whole window's shape (N64_SWAP_SCALE's smaller swapchain has the same).
        const bool fullBigger = fullExtent_.width > dstExtent.width && fullExtent_.width && fullExtent_.height;
        const int zoomW = fullBigger ? (int)fullExtent_.width : (int)dstExtent.width, zoomH = fullBigger ? (int)fullExtent_.height : (int)dstExtent.height;
        bool crop = Display::cutOf((int)imageW_, (int)imageH_, cut0, nullptr, zoomW, zoomH) && image_.image_view &&
                    ensureCropImage(imageW_ - cut0.l - cut0.r, imageH_ - cut0.t - cut0.b, image_.create_info.format);
        uint32_t cropW = crop ? imageW_ - cut0.l - cut0.r : imageW_, cropH = crop ? imageH_ - cut0.t - cut0.b : imageH_;
        double shape = crop ? Display::cutShape((int)imageW_, (int)imageH_, cut0) : 1.0;
        VkImage pic = crop ? cropImage_ : src;
        VkImageView picView = crop ? cropView_ : sourceView;
        VkFormat picFormat = image_.create_info.format;
        // Settings › Video: the shape (4:3, 16:9, stretch) and integer scaling, as the GLES path
        // (display_opts.h). Dev switch N64_ASPECT=W:H still wins.
        int32_t winW = (int32_t)dstExtent.width, winH = (int32_t)dstExtent.height;
        int32_t x, y, dstW, dstH;
        if (fullExtent_.width > dstExtent.width && fullExtent_.width && fullExtent_.height) {
            // N64_SWAP_SCALE: placed as on the whole window (integer scaling's multiple, the held picture's
            // pictureRect), then scaled down into the smaller swapchain.
            int32_t fx, fy, fw, fh;
            Display::fit((int32_t)fullExtent_.width, (int32_t)fullExtent_.height, (int)cropW, (int)cropH, fx, fy, fw, fh, shape);
            const double sx = (double)winW / fullExtent_.width, sy = (double)winH / fullExtent_.height;
            x = (int32_t)(fx * sx + 0.5); y = (int32_t)(fy * sy + 0.5);
            dstW = std::min(winW - x, (int32_t)(fw * sx + 0.5)); dstH = std::min(winH - y, (int32_t)(fh * sy + 0.5));
        } else
            Display::fit(winW, winH, (int)cropW, (int)cropH, x, y, dstW, dstH, shape);
        { // what goes off the picture and where it goes, once each time either changes (crop checks)
            static int last[10] = {-1};
            const int now[10] = {(int)imageW_, (int)imageH_, cut0.l, cut0.t, cut0.r, cut0.b, x, y, dstW, dstH};
            if (memcmp(last, now, sizeof now) != 0) {
                memcpy(last, now, sizeof now);
                LOGI("picture: %dx%d, cut l %d t %d r %d b %d, shape %.4f, at %d,%d %dx%d", now[0], now[1], cut0.l, cut0.t,
                     cut0.r, cut0.b, shape, x, y, dstW, dstH);
            }
        }
        const auto drawnFrom = [&] { // everything the passes below draw from
            DrawnFrom f;
            memset(&f, 0, sizeof f); // compared as bytes, padding too
            auto& o = Display::opts();
            f.edits = o.edits;
            f.src = src;
            f.picture[0] = imageW_; f.picture[1] = imageH_;
            f.images[0] = Display::sidesImage().gen; f.images[1] = Display::overlayImage().gen;
            const int32_t cut[4] = {cut0.l, cut0.t, cut0.r, cut0.b}, rect[4] = {x, y, dstW, dstH},
                          colour[6] = {o.brightness, o.contrast, o.saturation, o.gamma, o.sharpen, o.strength};
            memcpy(f.cut, cut, sizeof cut);
            memcpy(f.rect, rect, sizeof rect);
            memcpy(f.colour, colour, sizeof colour);
            f.win[0] = winW; f.win[1] = winH;
            f.look = Display::lookPush(winW, winH, (int)cropW, (int)cropH, (int)cropH, x, y, dstW, dstH, 1.0f);
            return f;
        };
        const DrawnFrom asked = drawnFrom();
        // Colour or sharpening changed: the compute pass (vk_post.cpp) samples the picture into an
        // image at the shown size, which is copied in; else the plain blit (no extra cost).
        // Your own RetroArch preset (libra.h): Colour first at the game's size (no Sharpening), then the
        // preset into libraImage_ at Shader scale, then Sides and Overlay around and over it.
        // A new preset: the old chain goes once the frames in flight are done with it.
        if (libra_.stale()) { std::lock_guard<std::mutex> lk(queueMutex_); vkQueueWaitIdle(queue_); }
        bool libra = picView && dstW > 0 && dstH > 0 &&
                     libra_.ready(instance_, gpu_, device_, queue_, queueFamily_, gipa_, queueMutex_, kSyncFrames);
        if (libra) {
            const auto size = Display::presetSize(dstW, dstH, Display::opts().scale.load());
            libra = ensureLibraImage(size.w, size.h);
        }
        uint32_t postW = libra ? cropW : (uint32_t)dstW, postH = libra ? cropH : (uint32_t)dstH;
        bool post = (libra ? Display::opts().colourOn() : Display::opts().postOn()) && picView && dstW > 0 && dstH > 0 &&
                    post_.prepare(postW, postH);
        // Shader, sides, overlay or colour-blind help: the Picture pass (vk_look.cpp) draws the whole
        // window from the picture (or the colour pass's result), which is then copied in.
        bool look = Display::opts().lookOn(true) && picView && dstW > 0 && dstH > 0 &&
                    look_.prepare((uint32_t)winW, (uint32_t)winH);
        bool sampled = post || look || libra;
        // Sharp display: nearest to the first whole multiple at least the screen size, then a linear step
        // down (under 2:1, so the 2x2 blit filter sees every pixel). Rounding down instead left OoT's
        // 640x480 at 1x on the Flip's 752-line screen, a plain linear 1.57x stretch.
        // Sharp pixels: the dev switch (setSharp) or Settings › Video › Shader (look.glsl's id 1).
        bool sharp = sharp_ || ffSharp_ || Display::opts().has(1);
        uint32_t kx = sharp ? std::max(1, (dstW + (int32_t)cropW - 1) / (int32_t)cropW) : 1;
        uint32_t ky = sharp ? std::max(1, (dstH + (int32_t)cropH - 1) / (int32_t)cropH) : 1;
        // Shown at a whole multiple both ways (and all of it on the screen), the linear step below would copy the
        // enlarged picture 1:1: one nearest blit straight to the screen gives the same pixels without it.
        // Dev switch N64_SHARP_ONE=0: the two blits there too.
        static const bool sharpOneOk = [] { const char* e = getenv("N64_SHARP_ONE"); return !(e && e[0] == '0'); }();
        const bool sharpOne = sharpOneOk && (kx > 1 || ky > 1) && dstW == (int32_t)(cropW * kx) && dstH == (int32_t)(cropH * ky) &&
                              x >= 0 && y >= 0 && x + dstW <= winW && y + dstH <= winH;
        // At any other size the two blits give what one render pass can work out (vk_sharp.h): the shown picture (the core's, or a generated one), the crop
        // too, straight to the screen. N64_SHARP_ONE=0 leaves this out as well.
        const VkFormat srcView = image_.create_info.format;
        const bool sharpPass = !hdr && sharpOneOk && !sharpOne && (kx > 1 || ky > 1) && !sampled && sourceView && dstW > 0 && dstH > 0 &&
                               (srcView == VK_FORMAT_R8G8B8A8_UNORM || srcView == VK_FORMAT_B8G8R8A8_UNORM) &&
                               (format_ == VK_FORMAT_R8G8B8A8_UNORM || format_ == VK_FORMAT_B8G8R8A8_UNORM) &&
                               sharpDraw_.prepare(dst, format_, (uint32_t)winW, (uint32_t)winH);
        if (sharp && !sampled) {
            static int told[5] = {-1}; // once each time the picture's size or the way changes
            const int now[5] = {sharpOne ? 1 : sharpPass ? 2 : 0, (int)cropW, (int)cropH, dstW, dstH};
            if (memcmp(told, now, sizeof now) != 0) {
                memcpy(told, now, sizeof now);
                LOGI("vulkan: sharp pixels %ux%u -> %dx%d in %s", cropW, cropH, dstW, dstH, sharpOne ? "one draw" : sharpPass ? "one pass" : "two draws");
            }
        }
        // The same picture again, with nothing changed since the shaders drew it: their result is still there. Not for a
        // RetroArch preset or LCD grid's ghosting: those also draw from their last frames, so a repeat isn't the same.
        // A setting changed since the passes got ready ([asked]) is drawn, and not kept.
        static const bool keepDrawn = [] { const char* e = getenv("N64_KEEP_DRAWN"); return !(e && e[0] == '0'); }();
        DrawnFrom from = drawnFrom();
        const bool keepable = sampled && keepDrawn && !libra && !(look && Display::lookGhosts()) && !memcmp(&from, &asked, sizeof from) && !(from.edits & 1);
        from.passes = (post ? 1u : 0u) | (look ? 2u : 0u);
        from.sharpK = std::max(kx, ky);
        const bool again = keepable && !newImage && kept_.image && src == image_.create_info.image && !memcmp(&from, &kept_.from, sizeof from);
        if (!again) kept_.image = VK_NULL_HANDLE; // what is drawn below may write over it
        const auto keep = [&](VkImage image, VkImageLayout l, bool wholeWindow) {
            if (!keepable || src != image_.create_info.image) return; // a generated picture: the next one has the same image
            // Recording reads the settings again: one changed meanwhile isn't what this result is kept under.
            DrawnFrom now = drawnFrom();
            now.passes = from.passes; now.sharpK = from.sharpK;
            if (memcmp(&now, &from, sizeof now) != 0) return;
            kept_.image = image; kept_.layout = l; kept_.whole = wholeWindow;
            memcpy(&kept_.from, &from, sizeof from);
        };
        if (sampled) {
            ++(again ? kept_.again : kept_.drawn);
            if (kept_.again + kept_.drawn == 600) {
                LOGI("vulkan: shaders ran for %u of 600 pictures shown, %u were the one before again", kept_.drawn, kept_.again);
                kept_.again = kept_.drawn = 0;
            }
        }
        const bool sampledHere = sampled || sharpPass; // the picture is read by a shader, not by a blit
        const bool cropCopy = crop && !sharpPass && !again;      // the sharp pass reads the kept part itself
        // The sharp pass clears as it begins; the bars are all it leaves black.
        if (!clearBarsOnly && !sharpPass) vkCmdClearColorImage(cmd, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &black, 1, &kColorRange);
        if (clearBarsOnly && !look && !sharpPass) clearBars(cmd, dst, winW, winH, x, y, dstW, dstH);
        // librashader's descriptors say SHADER_READ_ONLY_OPTIMAL, so it gets that even from a GENERAL image.
        VkImageLayout blitLayout = libra ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL
                                 : layout == VK_IMAGE_LAYOUT_GENERAL && !cropCopy ? VK_IMAGE_LAYOUT_GENERAL
                                 : sampledHere ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL : VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        VkAccessFlags readAccess = sampledHere ? VK_ACCESS_SHADER_READ_BIT : VK_ACCESS_TRANSFER_READ_BIT;
        VkPipelineStageFlags readStage = libra ? VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT
                                       : sharpPass ? VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT
                                       : sampled ? VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT : VK_PIPELINE_STAGE_TRANSFER_BIT;
        // With Crop edges the core's picture is only read by the crop copy.
        VkImageLayout srcLayout = !cropCopy ? blitLayout : layout == VK_IMAGE_LAYOUT_GENERAL ? VK_IMAGE_LAYOUT_GENERAL
                                : VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        VkAccessFlags srcAccess = cropCopy ? VK_ACCESS_TRANSFER_READ_BIT : readAccess;
        VkPipelineStageFlags srcStage = cropCopy ? VK_PIPELINE_STAGE_TRANSFER_BIT : readStage;
        imageBarrier(cmd, src, range, layout, srcLayout,
                     VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_SHADER_WRITE_BIT | VK_ACCESS_TRANSFER_WRITE_BIT,
                     srcAccess, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, srcStage, fromFam, toFam);
        if (cropCopy) {
            VkImageSubresourceRange one{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
            // The previous frame's reads of it come first.
            imageBarrier(cmd, cropImage_, one, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                         0, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
            VkImageBlit cut{};
            cut.srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, range.baseMipLevel, range.baseArrayLayer, 1};
            cut.srcOffsets[0] = {cut0.l, cut0.t, 0};
            cut.srcOffsets[1] = {cut0.l + (int32_t)cropW, cut0.t + (int32_t)cropH, 1};
            cut.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
            cut.dstOffsets[1] = {(int32_t)cropW, (int32_t)cropH, 1};
            vkCmdBlitImage(cmd, src, srcLayout, cropImage_, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &cut, VK_FILTER_NEAREST);
            imageBarrier(cmd, cropImage_, one, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, blitLayout,
                         VK_ACCESS_TRANSFER_WRITE_BIT, readAccess, VK_PIPELINE_STAGE_TRANSFER_BIT, readStage);
        }
        VkImageBlit blit{};
        blit.srcSubresource = crop ? VkImageSubresourceLayers{VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1}
                                   : VkImageSubresourceLayers{VK_IMAGE_ASPECT_COLOR_BIT, range.baseMipLevel, range.baseArrayLayer, 1};
        blit.srcOffsets[1] = {(int32_t)cropW, (int32_t)cropH, 1};
        blit.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        blit.dstOffsets[0] = {x, y, 0};
        blit.dstOffsets[1] = {x + dstW, y + dstH, 1};
        VkImageBlit whole{}; // the Picture pass's window, copied as it is
        whole.srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        whole.srcOffsets[1] = {winW, winH, 1};
        whole.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        whole.dstOffsets[1] = {winW, winH, 1};
        VkImageBlit placed{}; // only the picture, already at the shown size, to its place
        placed.srcSubresource = whole.srcSubresource; placed.dstSubresource = whole.dstSubresource;
        placed.srcOffsets[1] = {dstW, dstH, 1};
        placed.dstOffsets[0] = {x, y, 0};
        placed.dstOffsets[1] = {x + dstW, y + dstH, 1};
        if (again) {
            vkCmdBlitImage(cmd, kept_.image, kept_.layout, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, kept_.whole ? &whole : &placed,
                           VK_FILTER_NEAREST);
        } else if (libra) {
            static bool told = false;
            if (!told) {
                told = true;
                LOGI("librashader: picture %ux%u (format %d, layout %d) -> %dx%d", cropW, cropH,
                     (int)picFormat, (int)layout, (int)libraW_, (int)libraH_);
            }
            VkImageSubresourceRange one{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
            VkImage in = pic;
            VkFormat inFormat = picFormat;
            if (post) { // Colour at the game's own size, read by the preset
                VkImage out = VK_NULL_HANDLE;
                post_.record(cmd, sync_, picView, blitLayout, cropW, cropH, cropW, cropH, 1, &out);
                imageBarrier(cmd, out, one, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                             VK_ACCESS_SHADER_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                             VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT);
                in = out;
                inFormat = VK_FORMAT_R8G8B8A8_UNORM;
            }
            // The previous frame's blit or Picture pass may still read it.
            imageBarrier(cmd, libraImage_, one, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,
                         0, VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT | VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                         VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT);
            libra_.frame(cmd, in, inFormat, cropW, cropH, libraImage_, VK_FORMAT_R8G8B8A8_UNORM,
                         libraW_, libraH_);
            if (look) { // Sides and Overlay around and over the preset's picture
                imageBarrier(cmd, libraImage_, one, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                             VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT,
                             VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT);
                VkImage win = VK_NULL_HANDLE;
                Display::LookPush lp = Display::lookPush(winW, winH, (int)libraW_, (int)libraH_, (int)cropH, x, y, dstW, dstH, 1.0f);
                look_.record(cmd, sync_, libraView_, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, lp, &win);
                vkCmdBlitImage(cmd, win, VK_IMAGE_LAYOUT_GENERAL, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &whole,
                               VK_FILTER_NEAREST);
            } else {
                imageBarrier(cmd, libraImage_, one, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                             VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT,
                             VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
                placed.srcOffsets[1] = {(int)libraW_, (int)libraH_, 1};
                vkCmdBlitImage(cmd, libraImage_, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                               1, &placed, libraH_ == (uint32_t)dstH ? VK_FILTER_NEAREST : VK_FILTER_LINEAR);
            }
        } else if (post && look) {
            VkImage out = VK_NULL_HANDLE, win = VK_NULL_HANDLE;
            post_.record(cmd, sync_, picView, blitLayout, cropW, cropH, (uint32_t)dstW, (uint32_t)dstH,
                         std::max(kx, ky), &out);
            VkImageSubresourceRange one{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
            imageBarrier(cmd, out, one, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                         VK_ACCESS_SHADER_WRITE_BIT, VK_ACCESS_SHADER_READ_BIT, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT,
                         VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT);
            Display::LookPush lp = Display::lookPush(winW, winH, dstW, dstH, (int)cropH, x, y, dstW, dstH, 1.0f);
            look_.record(cmd, sync_, post_.outView(), VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, lp, &win);
            keep(win, VK_IMAGE_LAYOUT_GENERAL, true);
            vkCmdBlitImage(cmd, win, VK_IMAGE_LAYOUT_GENERAL, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &whole,
                           VK_FILTER_NEAREST);
        } else if (look) {
            VkImage win = VK_NULL_HANDLE;
            Display::LookPush lp = Display::lookPush(winW, winH, (int)cropW, (int)cropH, (int)cropH, x, y, dstW, dstH, 1.0f);
            look_.record(cmd, sync_, picView, blitLayout, lp, &win);
            keep(win, VK_IMAGE_LAYOUT_GENERAL, true);
            vkCmdBlitImage(cmd, win, VK_IMAGE_LAYOUT_GENERAL, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &whole,
                           VK_FILTER_NEAREST);
        } else if (post) {
            VkImage out = VK_NULL_HANDLE;
            post_.record(cmd, sync_, picView, blitLayout, cropW, cropH, (uint32_t)dstW, (uint32_t)dstH,
                         std::max(kx, ky), &out);
            // A blit, not a copy: the swapchain may be BGRA. Same size, so nearest is exact.
            vkCmdBlitImage(cmd, out, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                           1, &placed, VK_FILTER_NEAREST);
            keep(out, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, false);
        } else if (sharpOne) {
            vkCmdBlitImage(cmd, pic, blitLayout, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &blit, VK_FILTER_NEAREST);
        } else if (sharpPass) {
            sharpDraw_.record(cmd, sync_, sourceView, srcLayout, {x, y, dstW, dstH, crop ? (uint32_t)cut0.l : 0, crop ? (uint32_t)cut0.t : 0,
                                                                         cropW, cropH, imageW_, imageH_, kx, ky});
        } else if ((kx > 1 || ky > 1) && ensureSharpImage(cropW * kx, cropH * ky, picFormat)) {
            VkImageSubresourceRange whole{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
            // The previous frame's linear blit may still read it: wait for that before writing.
            imageBarrier(cmd, sharpImage_, whole, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                         0, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
            VkImageBlit up = blit;
            up.dstOffsets[0] = {0, 0, 0};
            up.dstOffsets[1] = {(int32_t)sharpW_, (int32_t)sharpH_, 1};
            vkCmdBlitImage(cmd, pic, blitLayout, sharpImage_, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &up, VK_FILTER_NEAREST);
            imageBarrier(cmd, sharpImage_, whole, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                         VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT,
                         VK_PIPELINE_STAGE_TRANSFER_BIT);
            VkImageBlit down = blit;
            down.srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
            down.srcOffsets[1] = {(int32_t)sharpW_, (int32_t)sharpH_, 1};
            vkCmdBlitImage(cmd, sharpImage_, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                           1, &down, VK_FILTER_LINEAR);
        } else {
            vkCmdBlitImage(cmd, pic, blitLayout, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &blit, VK_FILTER_LINEAR);
        }

        imageBarrier(cmd, src, range, srcLayout, layout, srcAccess, 0,
                     srcStage, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, toFam, fromFam);
    }

    if (hdr) {
        dst = images_[index_];
        imageBarrier(cmd, dst, kColorRange, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                     0, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
        hdr_.record(cmd, sync_, dst);
    }
    imageBarrier(cmd, dst, kColorRange, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_PRESENT_SRC_KHR,
                 VK_ACCESS_TRANSFER_WRITE_BIT, 0, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT);
    gpuTimeEnd(cmd);
    vkEndCommandBuffer(cmd);

    std::vector<VkCommandBuffer> submitCmds;
    std::vector<VkSemaphore> waits{currentAcquire_};
    if (newImage) {
        submitCmds = coreCmds_;
        // Semaphores from set_image are ignored when the core uses set_command_buffers.
        if (coreCmds_.empty()) waits.insert(waits.end(), waitSems_.begin(), waitSems_.end());
    }
    submitCmds.push_back(cmd);
#ifdef JOEY64_LS_PILOT
    VkSubmitInfo lsSubmit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    if (lsSplit && lsMakeNext >= 0 && ls_) {
        // Not begun: the picture is made in its own refresh's work instead. Not ended: what it recorded never runs, so the session's
        // images aren't what it takes them for, and the engine stops for this play.
        if (vkResetCommandBuffer(lsCmds_[sync_], 0) == VK_SUCCESS && vkBeginCommandBuffer(lsCmds_[sync_], &bi) == VK_SUCCESS) {
            ls_->make(lsCmds_[sync_], (unsigned)lsMakeNext);
            if (const VkResult e = vkEndCommandBuffer(lsCmds_[sync_]); e == VK_SUCCESS) {
                lsSubmit.commandBufferCount = 1;
                lsSubmit.pCommandBuffers = &lsCmds_[sync_];
            } else {
                LOGE("framegen LS: a generated picture couldn't be recorded (%d), off", (int)e);
                lsFailed_ = true;
                lsPending_ = lsIndex_ = lsNextN_ = 0;
            }
        }
    }
#endif
    std::vector<VkPipelineStageFlags> stages(waits.size(), VK_PIPELINE_STAGE_TRANSFER_BIT);
    std::vector<VkSemaphore> signals{renderDone_[index_]};
    if (signalSem_) signals.push_back(signalSem_);

    VkSubmitInfo si{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    si.waitSemaphoreCount = (uint32_t)waits.size(); si.pWaitSemaphores = waits.data(); si.pWaitDstStageMask = stages.data();
    si.commandBufferCount = (uint32_t)submitCmds.size(); si.pCommandBuffers = submitCmds.data();
    si.signalSemaphoreCount = (uint32_t)signals.size(); si.pSignalSemaphores = signals.data();

    VkPresentInfoKHR pi{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
    pi.waitSemaphoreCount = 1; pi.pWaitSemaphores = &renderDone_[index_];
    pi.swapchainCount = 1; pi.pSwapchains = &swapchain_; pi.pImageIndices = &index_;
    // Once a present has carried a desired time (timed pacing), 0 no longer means "none": Android's swapchain then sets no
    // timestamp and the window keeps the last one, so every later buffer is queued with that old, non-auto time, and
    // SurfaceFlinger drops queued buffers whose time has passed (BufferQueueConsumer::acquireBuffer, skipped only for
    // auto timestamps). Black frame insertion turned on after timed pacing showed ~65 of 120 presents a second, the
    // monitor counting pictures dropped (5j, Odin 3 Portal 2026-11-28); auto pacing's way back to Steady has it too.
    // NATIVE_WINDOW_TIMESTAMP_AUTO (INT64_MIN) is non-zero as a desired time, so it reaches the window and puts it back
    // on auto timestamps.
    uint64_t desired = desiredNs_;
    if (desired) timedSent_ = true;
    else if (timedSent_) desired = (uint64_t)INT64_MIN;
    VkPresentTimeGOOGLE when{++presentId_, desired};
    desiredNs_ = 0;
    if (frameStartNs_ > 0) { // track how long frames take, for the pacing budget
        // N64_PACE_DECAY (dev, 2026-11-22): how fast the work peak falls back per frame (0.995: half in ~2.3 s).
        static DevEnv eDecay("N64_PACE_DECAY");
        const double decayEnv = eDecay.get() ? atof(eDecay.get()) : -1;
        const double decay = decayEnv > 0 ? decayEnv : fastPace_ ? 0.98 : 0.995;
        workMaxNs_ = std::max((double)(monoNs() - frameStartNs_), workMaxNs_ * decay);
        frameStartNs_ = 0;
    }
    VkPresentTimesInfoGOOGLE times{VK_STRUCTURE_TYPE_PRESENT_TIMES_INFO_GOOGLE};
    if (getPastTiming_) {
        presentPollNs_[presentId_ % kTimingRing] = pollNs_;
#ifdef JOEY64_LS_PILOT
        // Attribute a delayed real frame to its source VI, including second presents.
        const bool measureSource = getenv("N64_INTERP_CONTROL") && !interpEnabled_ && !pausedShow_ && !black_;
        lsRealPoll_[presentId_ % kTimingRing] = !measureSource ? 0 :
                lsReal ? lsSourcePoll_ : newImage && !lsGenerated ? pollNs_ : 0;
        lsFirstPoll_[presentId_ % kTimingRing] = measureSource && newImage ? pollNs_ : 0;
        if (interpEnabled_ && getenv("N64_INTERP_CONTROL") && !pausedShow_ && !black_ && newImage) {
            // A P2 batch spans VIs. The second present may close it.
            const bool generated = (interpMask_ & (interpSecond_ ? 2u : 1u)) != 0;
            if (!p2SourcePoll_ && !interpSecond_ && !(generated && getenv("N64_P2_PREDICT60"))) {
                p2SourcePoll_ = pollNs_;
                lsFirstPoll_[presentId_ % kTimingRing] = pollNs_;
            }
            static const bool nohold = getenv("N64_INTERP_NOHOLD") && !strcmp(getenv("N64_INTERP_NOHOLD"), "1");
            if (nohold && !(interpMask_ & 4u) && !generated && !interpSecond_) {
                // The real picture goes out on the VI the game swaps to it: its own poll, as with interpolation off.
                lsRealPoll_[presentId_ % kTimingRing] = pollNs_;
                p2SourcePoll_ = 0;
            } else if (!generated) {
                lsRealPoll_[presentId_ % kTimingRing] = p2SourcePoll_;
                p2SourcePoll_ = 0;
            }
        }
#endif
        presentCallNs_[presentId_ % kTimingRing] = monoNs();
        aimOdd_[presentId_ % kTimingRing] = (uint8_t)(aimNext_ + 1);
        behindAt_[presentId_ % kTimingRing] = behind_ && !genLead();
        bfiPicAt_[presentId_ % kTimingRing] = (uint8_t)(desired && desired != (uint64_t)INT64_MIN && !black_ && ((Display::opts().bfi && !bfiIdle_) || genLead()));
        // A game with a new picture every refresh on a 60 Hz screen: a dropped one is a missing picture there too, and no
        // timing comes back for it either (F-Zero X at 2x on the Retroid Pocket 5: 1 to 63 of 620 pictures in 10 s, 2026-12-26).
        // N64_LOST_LEAD=0 (dev): not counted.
        static DevEnv eLost("N64_LOST_LEAD");
        // Only while 60 Hz timed pacing is at work: a run built up in fast-forward or while pacing was aside doesn't count.
        pacedStreak_ = pacelead::pacedStreak(pacedStreak_, newStreak_, desired && desired != (uint64_t)INT64_MIN && !black_ &&
                                             timed1_ && swapInterval_ < 2 && !unthrottled_ && !paceOff_);
        if (!bfiPicAt_[presentId_ % kTimingRing] && pacedStreak_ >= 30 && pacelead::adaptiveApplies(refreshNs_) && !eLost.is('0'))
            bfiPicAt_[presentId_ % kTimingRing] = 2;
        aimNext_ = -1;
        times.swapchainCount = 1; times.pTimes = &when;
        pi.pNext = &times;
        int64_t t = monoNs();
        std::lock_guard<std::mutex> lk(timingMutex_);
        if (lastCallNs_ && t - lastCallNs_ < 100000000) {
            double d = (t - lastCallNs_) / 1e6;
            callSum_ += d; callSq_ += d * d; ++callN_;
        }
        lastCallNs_ = t;
    }
    VkResult r;
    {
        hitch::Span span(hitch::PRESENT);
        const int64_t p0 = monoNs();
        // Dev N64_PRESENT_PREWAIT=1 (ten ideas #7, 2026-12-05; hakuX's HLE_QUIRK_PRESENT_CPU_WAIT, swapchain.c): wait for
        // the previous present's work with the queue lock NOT held. Android's queueBuffer throttle waits for that frame
        // inside vkQueuePresentKHR anyway (the low-end logs' present samples asleep in do_sys_poll / futex), and while
        // it does we hold queueMutex_, which parallel-RDP's ring and timeline threads need for their own submits. Same
        // submissions in the same order; only where the wait happens moves. Not the closed present thread (11-05).
        static const bool prewait = getenv("N64_PRESENT_PREWAIT") && *getenv("N64_PRESENT_PREWAIT") == '1';
        if (prewait && prevPresentSync_ >= 0 && prevPresentSync_ != (int)sync_)
            vkWaitForFences(device_, 1, &frameFences_[prevPresentSync_], VK_TRUE, 100000000ull);
        const int64_t p1 = monoNs();
        screencall::Mark mark(screencall::GAME, "vkQueuePresentKHR");
        std::lock_guard<std::mutex> lk(queueMutex_);
        const int64_t p2 = monoNs();
        // A failed submit signals neither the fence nor the semaphore the present would wait for.
#ifdef JOEY64_LS_PILOT
        const VkSubmitInfo both[2] = {si, lsSubmit};
        VkResult s = vkQueueSubmit(queue_, lsSubmit.commandBufferCount ? 2 : 1, both, frameFences_[sync_]);
#else
        VkResult s = vkQueueSubmit(queue_, 1, &si, frameFences_[sync_]);
#endif
        const int64_t p3 = monoNs();
        if (noteSubmit) noteSubmit('p', (int)s);
        if (s != VK_SUCCESS) { markLost("vkQueueSubmit", s); r = s; }
        else if (laterOn_) r = VK_SUCCESS; // presentLater, below
        else { screencall::hold("present"); r = vkQueuePresentKHR(queue_, &pi); }
        const int64_t p4 = monoNs();
        prevPresentSync_ = (int)sync_;
        presentNs_.fetch_add((uint64_t)(p4 - p0), std::memory_order_relaxed);
        // Dev N64_PRESENT_SPLIT=1 (on with the pre-wait too): every 300 presents, where present()'s time went: the
        // pre-wait, waiting for our own queue lock (parallel-RDP submitting), vkQueueSubmit, vkQueuePresentKHR. Tells
        // the Mali "futex" present samples apart: our lock or the driver.
        static const bool split = prewait || (getenv("N64_PRESENT_SPLIT") && *getenv("N64_PRESENT_SPLIT") == '1');
        if (split) {
            static int64_t sum[4] = {}, worst[4] = {};
            static int n = 0;
            const int64_t d[4] = {p1 - p0, p2 - p1, p3 - p2, p4 - p3};
            for (int i = 0; i < 4; ++i) { sum[i] += d[i]; worst[i] = std::max(worst[i], d[i]); }
            if (++n == 300) {
                LOGI("present split (300): pre-wait %.2f ms (worst %.1f), queue lock %.2f (%.1f), submit %.2f (%.1f), "
                     "present %.2f (%.1f)", sum[0] / 300e6, worst[0] / 1e6, sum[1] / 300e6, worst[1] / 1e6,
                     sum[2] / 300e6, worst[2] / 1e6, sum[3] / 300e6, worst[3] / 1e6);
                for (int i = 0; i < 4; ++i) sum[i] = worst[i] = 0;
                n = 0;
            }
        }
    }
#ifdef JOEY64_LS_PILOT
    if ((interpEnabled_ || lsRequested_ || fill_.off || getenv("N64_INTERP_CONTROL")) && !pausedShow_ &&
        (r == VK_SUCCESS || r == VK_SUBOPTIMAL_KHR)) {
        if (lsGenerated) ++interpGenerated_;
        else if (lsReal) ++interpReal_;
        else if (!newImage) ++interpRepeat_;
        else if (interpMask_ & (interpSecond_ ? 2u : 1u)) ++interpGenerated_;
        else ++interpReal_;
        // Private visual run only. Capture the game layer, never the OS display.
        const bool p2Sample = interpEnabled_ && newImage;
        const bool synthetic = lsGenerated || (p2Sample && (interpMask_ & (interpSecond_ ? 2u : 1u)));
        const unsigned videoLimit = (lsDouble_ || (p2Sample && interpPair_)) ? 360u : 180u;
        const bool linkTrace = p2Sample && getenv("N64_P2_LINK_TRACE") && getenv("N64_INTERP_CONTROL");
        // N64_LS_VIDEO_AT=<n>: from the n-th real picture on.
        const char* at = getenv("N64_LS_VIDEO_AT");
        const unsigned videoAt = at && *at ? unsigned(atoi(at)) : linkTrace ? 184u : 210u;
        if (((lsShow && (lsGenerated || lsReal)) || p2Sample) && interpReal_ >= videoAt &&
            imageW_ == 640 && (imageH_ == 240 || imageH_ == 480) && lsVideoN_ < videoLimit &&
            getenv("N64_LS_VIDEO")) {
            std::vector<uint8_t> pixels;
            unsigned w=0, h=0;
            bool ok = capture(pixels,w,h,lsVideoImage) && pixels.size()==size_t(640)*imageH_*4;
            if (ok && h == 480) { // line pairs averaged, so each picture has one size and a missing field shows
                for (unsigned i = 0; i < 240*2560; ++i) {
                    const uint8_t* from = &pixels[i/2560*2*2560 + i%2560];
                    pixels[i] = uint8_t((from[0] + from[2560] + 1) / 2);
                }
                pixels.resize(640*240*4);
            }
            char pkg[128] = "";
            if (FILE* c = fopen("/proc/self/cmdline", "rb")) { if (!fread(pkg, 1, sizeof(pkg) - 1, c)) pkg[0] = 0; fclose(c); }
            if (char* colon = strchr(pkg, ':')) *colon = 0;
            FILE* f = ok ? fopen((std::string("/data/data/") + pkg + "/no_backup/movie.raw").c_str(),
                                 lsVideoN_ ? "ab" : "wb") : nullptr;
            if (f) {
                ok = fputc(synthetic ? 'G' : 'R', f) != EOF &&
                     fwrite(pixels.data(),1,pixels.size(),f)==pixels.size();
                if (fclose(f)) ok=false;
            } else ok=false;
            if (ok && linkTrace)
                LOGI("link stored index=%u synthetic=%u", unsigned(lsVideoN_), unsigned(synthetic));
            if (!ok) lsVideoN_=360;
            else if (++lsVideoN_ == videoLimit) LOGI("framegen video complete n=%u",lsVideoN_);
        }
        if ((interpReal_ + interpGenerated_ + interpRepeat_) % 300 == 0)
            LOGI("framegen engine=%s real=%u generated=%u repeats=%u refreshNs=%llu",
                 interpEnabled_ ? "P2" : ls_ && lsRequested_ ? "LS" : "Off", interpReal_, interpGenerated_, interpRepeat_,
                 (unsigned long long)refreshNs_);
    }
#endif
    if (r == VK_SUCCESS || r == VK_SUBOPTIMAL_KHR) wentOut_ = true;
    if (r == VK_SUCCESS || r == VK_SUBOPTIMAL_KHR) hitch::presented(when.presentID, newImage, monoNs(), desired == (uint64_t)INT64_MIN ? 0 : (int64_t)desired);
    if (laterOn_ && r == VK_SUCCESS) presentLater({index_, sync_, when.presentID, desired});
    if (r == VK_ERROR_DEVICE_LOST && !lost_) markLost("vkQueuePresentKHR", r);
    static const char* const failTest = getenv("N64_PRESENT_FAIL");
    static long calls = 0;
    if (failTest) r = (VkResult)screenrecover::forced(failTest, ++calls, r);
    waitSems_.clear(); coreCmds_.clear(); signalSem_ = VK_NULL_HANDLE;
    presented_ = true;
    collectTiming();
    if ((presentId_ & 127) == 0) updateSwapInterval();
    // SUBOPTIMAL is returned every frame on Android when preTransform != currentTransform
    // (we pick identity on purpose), so only OUT_OF_DATE triggers a rebuild.
    if (r == VK_ERROR_OUT_OF_DATE_KHR) rebuildSwapchain();
    else if (r == VK_ERROR_SURFACE_LOST_KHR) loseSurface("vkQueuePresentKHR");
    else if (r < 0 && r != VK_ERROR_DEVICE_LOST) recoverScreen("vkQueuePresentKHR", r);
}

// Any other failure of a screen call: the swapchain is made again, at once the first time, then ever less often while they go
// on (screen_recover.h; the run loop's retry makes it).
void VkContext::recoverScreen(const char* where, int r) {
    const bool now = recover_.failed(monoNs());
    const int n = recover_.run();
    if (n <= 3 || n % 10 == 0) LOGE("vulkan: %s (%d), making the swapchain again%s (time %d)", where, r, now ? "" : " in a moment", n);
    if (now) rebuildSwapchain();
    else if (waitIdle()) destroySwapchain();
}

// The window's surface stopped working (presents to it were ignored before): no swapchain until the host makes the
// surface again from the window it holds, every 250 ms while that fails (code audit 3, p5 L1).
void VkContext::loseSurface(const char* where) {
    LOGE("vulkan: %s: the surface was lost, making it again", where);
    if (!waitIdle()) return;
    destroySwapchain();
    surfaceLost_ = true;
}

// A window whose swapchain couldn't be made: another try (the run loop, every 250 ms; code audit 3, p5 L1).
void VkContext::retrySwapchain() {
    if (needsSwapchain() && !surfaceLost_ && recover_.mayTry(monoNs())) createSwapchain();
}

// Without generated pictures most refreshes repeat the last one, so a present that is dropped or behind its slot often shows nothing
// wrong, and a dropped one has no timing for the lead to learn from. With them every refresh has a picture of its own: each dropped or
// late one is a visible miss and grows the lead. Dev N64_INTERP_LEAD=0: as without them.
bool VkContext::genLead() const {
#ifdef JOEY64_LS_PILOT
    static const bool off = getenv("N64_INTERP_LEAD") && *getenv("N64_INTERP_LEAD") == '0';
    return !off && (interpEnabled_ || lsRequested_);
#else
    return false;
#endif
}

void VkContext::collectTiming() {
    if (!getPastTiming_ || !swapchain_) return;
    std::lock_guard<std::mutex> lk(timingMutex_);
    VkPastPresentationTimingGOOGLE past[8];
    uint32_t n = 8;
    if (getPastTiming_(device_, swapchain_, &n, past) < 0) return;
    ++dbgCalls_; dbgEntries_ += (int)n;
    for (uint32_t i = 0; i < n; ++i)
        if (past[i].desiredPresentTime == (uint64_t)INT64_MIN) past[i].desiredPresentTime = 0; // our AUTO (present()): none
        else if (past[i].desiredPresentTime && desiredShiftNs_) past[i].desiredPresentTime += desiredShiftNs_; // N64_PACE_DESIRED_US
    for (uint32_t i = 0; i < n; ++i) {
        hitch::shown(past[i].presentID, (int64_t)past[i].actualPresentTime, (int64_t)past[i].earliestPresentTime, refreshNs_);
#ifdef JOEY64_LS_PILOT
        // Track every presentation, including second presents with no new poll.
        // A gap in feedback IDs is unknown, never a successful display sample.
        if (getenv("N64_INTERP_CONTROL") && refreshNs_) {
            const uint64_t time = past[i].actualPresentTime;
            if (!fgLastTime_ || past[i].presentID != fgLastId_ + 1 || time <= fgLastTime_) {
                ++fgMissing_;
            } else {
                const auto gap = (time - fgLastTime_ + refreshNs_/2) / refreshNs_;
                if (gap == 1) ++fgOne_;
                else if (gap == 2) ++fgTwo_;
                else if (gap > 2) ++fgLong_;
                else ++fgMissing_;
            }
            fgLastTime_=time;
            fgLastId_=past[i].presentID;
            if (++fgIntervals_ == 300) {
                LOGI("framegen feedback last=%u one=%u two=%u longer=%u unknown=%u",
                     fgLastId_,fgOne_,fgTwo_,fgLong_,fgMissing_);
                fgIntervals_=fgOne_=fgTwo_=fgLong_=fgMissing_=0;
            }
        }
#endif
        // Black frame insertion: a picture that missed its slot isn't shown late, it's dropped (the black one queued
        // behind it is due at the same refresh, and SurfaceFlinger shows the newest), so no timing comes back for it and
        // the lead never grew: SM64's intro at 4x dropped every new picture for ~3 s (Odin 3 Portal, 2026-11-28). A timed
        // picture missing between two reported presents counts as a late one.
        if (const uint32_t id = past[i].presentID; id > lastSeenId_) {
            if (swapMode_ == 2 && lastSeenId_ && id - lastSeenId_ < kTimingRing && presentId_ - id < kTimingRing) {
                static const bool holdB = !(getenv("N64_LEAD_HOLD") && *getenv("N64_LEAD_HOLD") == '0');
                for (uint32_t k = lastSeenId_ + 1; k < id; ++k) {
                    const uint32_t s = k % kTimingRing;
                    if (presentId_ - k >= kTimingRing || !bfiPicAt_[s] || behindAt_[s]) continue; // its slot may be a newer picture's
                    if (bfiPicAt_[s] == 2) {
                        // Small steps, half a refresh at most: the lead is input delay.
                        ++lateN_;
                        if (holdB && k <= leadHoldId_) continue;
                        const double most = refreshNs_ / 2.0, step = refreshNs_ / 8.0;
                        if (extraLeadNs_ >= most) continue; // nothing to add, and a larger lead from late pictures keeps falling back
                        leadHoldId_ = presentId_;
                        ++lostGrows_;
                        if (paceAdaptiveOn_.load()) { pacelead::Tuning tu; tu.maxRefreshes = 0.5; adapt_.growBy(step, refreshNs_, tu); extraLeadNs_ = adapt_.extraNs; }
                        else extraLeadNs_ = std::min(extraLeadNs_ + step, most);
                        continue;
                    }
                    ++lateN_; ++fastLate_;
                    if (missN_ < 8) missNotes_[missN_++] = {k, fastT0_ ? (float)((monoNs() - fastT0_) / 1e9) : 0.f, 0.f, 0.f, 0.f, true};
                    if (holdB && k <= leadHoldId_) continue;
                    leadHoldId_ = presentId_;
                    static DevEnv eMax("N64_PACE_LEAD_MAX");
                    const bool gen = genLead(), slow = refreshNs_ > 14000000;
                    const double step = gen && slow ? refreshNs_ / 4.0 : refreshNs_ / 2.0;
                    const double most = !gen ? 2.0 : eMax.get() ? atof(eMax.get()) : slow ? 1.0 : 2.0;
                    extraLeadNs_ = std::min(extraLeadNs_ + step, most * refreshNs_);
                    if (paceAdaptiveOn_.load()) { pacelead::Tuning tu; tu.maxRefreshes = most; adapt_.growBy(step, refreshNs_, tu); extraLeadNs_ = adapt_.extraNs; }
                }
            }
            lastSeenId_ = id;
        }
        if (presentId_ - past[i].presentID < kTimingRing && past[i].actualPresentTime) {
            const uint32_t slot = past[i].presentID % kTimingRing;
            // Auto pacing: Steady's queue has backed up when the present call to display averages over 4 refreshes
            // across 120 frames (healthy 2-3; backed up, game 59, 4.3-5.0; Mario Tennis at 2x on the Duo 3.7, which
            // timed pacing gave 63-100 uneven frames for 1 ms: kept on Steady). N64_AUTO_PACE_REFRESHES overrides.
            const int64_t call = presentCallNs_[slot];
            const double q = call ? (double)((int64_t)past[i].actualPresentTime - call) : -1;
            const int64_t poll = presentPollNs_[slot];
            const double p2d = poll ? (double)((int64_t)past[i].actualPresentTime - poll) : -1;
            if (autoPace_ && !autoBack_ && q > 0 && q < 500e6) {
                static const double limit = getenv("N64_AUTO_PACE_REFRESHES") ? atof(getenv("N64_AUTO_PACE_REFRESHES")) : 4.0;
                autoSum_ += q; autoLogSum_ += q;
                if (p2d > 0 && p2d < 500e6) { autoP2dSum_ += p2d; ++autoP2dN_; }
                // Not in the first 10 s: the game's first frame (~108 ms) and a loaded state (50-220 ms) underrun the
                // audio, and the catch-up fills Steady's queue (Odin 3 game 59: 41-48 ms for ~5-7 s), which a panel a
                // little over 120 Hz (Odin 3 121.6) drains by itself; one a little under (Duo 119.9: two refreshes are
                // 59.95 a second, slower than the game) never does, and that's the case to switch (2026-11-17).
                const int64_t shownAt = (int64_t)past[i].actualPresentTime;
                if (!autoTimed_ && (!autoFrom_ || shownAt < autoFrom_)) {
                    if (!autoFrom_) autoFrom_ = shownAt + 10000000000LL;
                    autoSum_ = 0; autoN_ = 0; autoP2dSum_ = 0; autoP2dN_ = 0;
                } else if (!autoTimed_ && ++autoN_ == 120) {
                    // Steady presents each frame twice and only the first carries its poll, so 120 presents give at
                    // most 60 poll-to-display samples (a 30 fps game 30): 20 is enough to compare against later.
                    if (autoSum_ / autoN_ > limit * refreshNs_ && autoP2dN_ >= 20) {
                        autoTimed_ = true; // updateSwapInterval picks it up within 128 presents
                        steadyP2d_ = autoP2dSum_ / autoP2dN_;
                        LOGI("pace: auto: present to display %.2f ms over 120 frames (%.1f refreshes), poll to display %.2f ms: timed pacing from now",
                             autoSum_ / autoN_ / 1e6, autoSum_ / autoN_ / refreshNs_, steadyP2d_ / 1e6);
                    }
                    autoSum_ = 0; autoN_ = 0; autoP2dSum_ = 0; autoP2dN_ = 0;
                } else if (autoTimed_ && ++timedSeen_ == 180) {
                    autoP2dSum_ = 0; autoP2dN_ = 0; // the first frames after the switch drain Steady's queue: not counted
                } else if (autoTimed_ && timedSeen_ == 480) {
                    // Kept only when it pays: GPU-bound games reach a backed-up queue's present-to-display too (Duo 2x
                    // Perfect Dark at 4.2 refreshes, 48-51 -> 55 ms with timed pacing), so unless timed pacing's poll to
                    // display is at least 10% under Steady's, Steady for the rest of the game (2026-11-17).
                    const double timed = autoP2dN_ ? autoP2dSum_ / autoP2dN_ : 0;
                    if (timed > 0 && timed > 0.9 * steadyP2d_) {
                        autoBack_ = true;
                        LOGI("pace: auto: poll to display %.2f ms timed against %.2f ms steady: back to Steady", timed / 1e6, steadyP2d_ / 1e6);
                    } else
                        LOGI("pace: auto: poll to display %.2f ms timed against %.2f ms steady: timed pacing kept", timed / 1e6, steadyP2d_ / 1e6);
                }
                if (++autoLogN_ == 300) {
                    LOGI("pace: auto: present to display over 300 frames %.2f ms (%s)", autoLogSum_ / autoLogN_ / 1e6,
                         autoTimed_ ? "timed" : "steady");
                    autoLogSum_ = 0; autoLogN_ = 0;
                }
            }
            // Learned grid step: a frame aimed at an odd refresh that shows a refresh late means odd slots don't show.
            const uint8_t aim = aimOdd_[slot];
            aimOdd_[slot] = 0;
            if (aim == 2 && past[i].desiredPresentTime) {
                ++oddAims_;
                const double late = (double)((int64_t)past[i].actualPresentTime - (int64_t)past[i].desiredPresentTime) - refreshNs_ / 2.0;
                if (late > refreshNs_ * 0.5) ++oddLate_;
                if (oddAims_ >= 60) {
                    const bool dead = oddLate_ * 2 > oddAims_;
                    if (dead != oddDead_)
                        LOGI("pace: odd slots %s (%d of %d aims shown a refresh late): grid step now %s", dead ? "don't show" : "show",
                             oddLate_, oddAims_, dead ? "the frame period" : "one refresh");
                    oddDead_ = dead; oddAims_ = oddLate_ = 0; probeLeft_ = 0;
                }
            }
        }
        if (presentId_ - past[i].presentID >= kTimingRing) { ++dbgOld_; continue; } // too old for the ring
#ifdef JOEY64_LS_PILOT
        const auto observe = [&](int64_t& stamp, int64_t& sum, unsigned& count, const char* kind) {
            const int64_t age = int64_t(past[i].actualPresentTime) - stamp;
            const bool ok = stamp && age > 0 && age <= 500000000;
            stamp = 0;
            if (!ok) return;
            sum += age;
            if (++count == 150) {
                LOGI("framegen source-%s n=150 meanMs=%.3f", kind, sum / 150e6);
                count = 0;
                sum = 0;
            }
        };
        const unsigned sourceSlot = past[i].presentID % kTimingRing;
        const int64_t source = lsRealPoll_[sourceSlot], call = presentCallNs_[sourceSlot];
        const int64_t display = int64_t(past[i].actualPresentTime);
        if (source && call >= source && display >= call && display-source <= 500000000) {
            realWorkSum_ += call-source;
            realQueueSum_ += display-call;
            if (++realParts_ == 150) {
                LOGI("framegen real breakdown n=150 pollToCallMs=%.3f callToDisplayMs=%.3f",
                     realWorkSum_/150e6, realQueueSum_/150e6);
                realWorkSum_=realQueueSum_=0;
                realParts_=0;
            }
        }
        observe(lsRealPoll_[sourceSlot], lsRealSum_, lsRealN_, "real");
        observe(lsFirstPoll_[sourceSlot], lsFirstSum_, lsFirstN_, "first");
#endif
        int64_t poll = presentPollNs_[past[i].presentID % kTimingRing];
        if (!poll || !past[i].actualPresentTime) { ++dbgNoPoll_; continue; }
        double ms = ((int64_t)past[i].actualPresentTime - poll) / 1e6;
        if (ms <= 0 || ms > 500) { ++dbgRange_; continue; }
        latSumMs_ += ms; latCount_++;
        latMaxMs_ = std::max(latMaxMs_, ms);
        // Dev check N64_PRESENT_MARGIN=1 (2026-11-05 recheck): log presentMargin (how long before its display slot the
        // compositor had the frame) as mean/min/max over every 300 frames, to see whether the driver reports usable values.
        static const bool marginLog = getenv("N64_PRESENT_MARGIN") && *getenv("N64_PRESENT_MARGIN") == '1';
        if (marginLog) {
            static thread_local PresentMarginStats stats;
            if (stats.add(past[i].presentMargin)) {
                LOGI("vulkan: presentMargin over 300 frames: mean %.2f ms, min %.2f, max %.2f, negative (late) %d",
                     stats.sum / stats.count, stats.low, stats.high, stats.negative);
                stats = {};
            }
        }
        if (swapMode_ == 2 && past[i].desiredPresentTime) {
            // Only misses where the frame itself came too late (earliest possible display past the
            // target): more lead can't fix slots the compositor skips on its own (Portal).
            bool late = (int64_t)(past[i].actualPresentTime - past[i].desiredPresentTime) > (int64_t)(refreshNs_ * 3 / 4) &&
                        (int64_t)(past[i].earliestPresentTime - past[i].desiredPresentTime) > (int64_t)(refreshNs_ * 3 / 4);
            // Timings come at least 5 presents late (AOSP swapchain.cpp MIN_NUM_FRAMES_AGO), so one slow spell reports several
            // late frames that all went out before any more lead could show: after a step, frames presented before it don't
            // add more (2026-11-22, N64_LEAD_HOLD=0 gives the old step per late frame). With catch-up, without these two rules
            // the RG477M's lead climbed to 10-13 ms at 2x (games 01, 24) with a few stutters; with them it stays under 1 ms.
            static const bool hold = !(getenv("N64_LEAD_HOLD") && *getenv("N64_LEAD_HOLD") == '0');
            // A frame catch-up started behind its slot (after a long one) was late by design; the catch-up makes it up.
            const bool behind = behindAt_[past[i].presentID % kTimingRing];
            const bool lateBeforeBehind = late;
            if (late && behind) late = false;
            const bool missed = (int64_t)(past[i].actualPresentTime - past[i].desiredPresentTime) > (int64_t)(refreshNs_ * 3 / 4);
            // Fast pacing's guard counts every missed slot a catch-up didn't cause, not only frames that came late: on the RG
            // 476H at 2x Conker missed 9-30 slots a run with the short lead (1-4 with the long one) while no frame was late
            // by its earliest time (the compositor wanted it sooner), so the late count stayed 0 (lag8u-476, 2026-11-22).
            if (missed && !behind) {
                ++fastLate_;
                if (missN_ < 8) missNotes_[missN_++] = {past[i].presentID, fastT0_ ? (float)(((int64_t)past[i].actualPresentTime - fastT0_) / 1e9) : 0.f,
                    (float)(((int64_t)past[i].actualPresentTime - (int64_t)past[i].desiredPresentTime) / 1e6),
                    (float)(((int64_t)past[i].earliestPresentTime - (int64_t)past[i].desiredPresentTime) / 1e6),
                    (float)((int64_t)past[i].presentMargin / 1e6), false}; // read signed: a driver sent a wrapped value (RG477M: 18446744027136 ms)
            }
            if (missed) ++lateN_;
            if (const int64_t c = presentCallNs_[past[i].presentID % kTimingRing]) {
                const int64_t q = (int64_t)past[i].actualPresentTime - c;
                if (q > 0 && q < 500000000) { qSumNs_ += (double)q; ++qN_; }
            }
            // The adaptive line's count of missed frames by reason (before the hold line below moves leadHoldId_).
            if (paceAdaptiveOn_.load())
                adaptLate_.note(missed, (int64_t)(past[i].earliestPresentTime - past[i].desiredPresentTime) > (int64_t)(refreshNs_ * 3 / 4),
                                behind, hold && past[i].presentID <= leadHoldId_);
            // N64_PACE_ADAPTIVE=2 (paceFrame): this picture's gap after the last one, in refreshes, against the game's cadence
            // (pace_lead.h CadenceSlip). One that confirms a slip of a picture the late test left out only as behind counts
            // as late here, under the same hold (judged by the slipped picture's id). A picture the rule above already
            // grew for, or one not behind, is never added: those are judged as with =1.
            bool cadGrow = false;
            if (paceCadence_.load()) {
                int gap = 0;
                if (lastActual_ && past[i].presentID == lastId_ + 1 && !bfiOn_ && past[i].actualPresentTime > lastActual_)
                    gap = (int)std::lround((double)(past[i].actualPresentTime - lastActual_) / (double)refreshNs_);
                uint32_t slipId = 0;
                if (cadSlip_.note(past[i].presentID, gap, lateBeforeBehind && behind, slipId) && !late &&
                    !(hold && slipId <= leadHoldId_))
                    cadGrow = true;
            }
            if (late && hold && past[i].presentID <= leadHoldId_) late = false;
            else if (late) leadHoldId_ = presentId_;
            if (cadGrow && !late) { late = true; leadHoldId_ = presentId_; }
            // N64_PACE_LEAD_MAX / _LEAD_STEP / _LEAD_DECAY (dev, Run 2, PACE60 lag ideas (1) and (2), 2026-11-30): the most
            // lead missed slots may add, in refreshes (2), what one late frame adds (0.5), and how fast it falls back a
            // frame (0.995); the Flip's 6 ms of extra lag was this lead grown to 16-17 ms.
            // On a 60 Hz screen the defaults are 0.25 and 0.98 (Run 2 "leadfast", 2026-11-30): median
            // poll->display back to or below the old pacing's on the RG353P, Flip and Pocket Block (Flip Banjo 31.6 -> 23.5 ms,
            // Conker 50.1 -> 42.6), smoothness the same. Faster screens keep 0.5 / 0.995 (not measured there).
            static DevEnv eLeadMax("N64_PACE_LEAD_MAX"), eLeadStep("N64_PACE_LEAD_STEP"), eLeadDecay("N64_PACE_LEAD_DECAY");
            const bool sixty = refreshNs_ > 14000000;
            const double leadMax = eLeadMax.get() ? atof(eLeadMax.get()) : sixty && genLead() ? 1.0 : 2.0;
            const double leadStep = eLeadStep.get() ? atof(eLeadStep.get()) : (sixty ? 0.25 : 0.5);
            const double leadDecay = eLeadDecay.get() && atof(eLeadDecay.get()) > 0 ? atof(eLeadDecay.get()) : (sixty ? 0.98 : 0.995);
            if (paceAdaptiveOn_.load()) {
                // N64_PACE_ADAPTIVE=1 (paceFrame): the same step and cap, but after a grow the lead holds, then decays slower,
                // back toward the floor (pace_lead.h). The Pocket Block needs about 9 ms over its 29.1 ms floor in 30 fps
                // games; at 0.98 a frame that extra was gone in under a second and the next slot missed (the RP5's once a
                // second fall under the latch, 2026-12-09).
                static DevEnv eAdDecay("N64_PACE_ADAPTIVE_DECAY"), eAdHold("N64_PACE_ADAPTIVE_HOLD");
                pacelead::Tuning tu;
                tu.stepRefreshes = leadStep; tu.maxRefreshes = leadMax;
                if (eAdDecay.get() && atof(eAdDecay.get()) > 0 && atof(eAdDecay.get()) <= 1) tu.decay = atof(eAdDecay.get());
                if (eAdHold.get()) tu.holdFrames = std::max(0, atoi(eAdHold.get()));
                // N64_PACE_ADAPTIVE_TIME=1 (dev, 2026-12-21): the hold and the decay count frame times, not pictures. Counted by
                // pictures, a 20 fps game kept a grown lead three times as long as the same game with interpolation on.
                static DevEnv eAdTime("N64_PACE_ADAPTIVE_TIME");
                int steps = 1;
                if (eAdTime.is('1') && lastActual_ && past[i].actualPresentTime > lastActual_)
                    steps = (int)std::clamp(std::lround((double)(past[i].actualPresentTime - lastActual_) * contentHz_ / 1e9), 1L, 4L);
                if (late) adapt_.grow(refreshNs_, tu); else adapt_.onTime(tu, steps);
                extraLeadNs_ = adapt_.extraNs;
            } else
                extraLeadNs_ = late ? std::min(extraLeadNs_ + refreshNs_ * leadStep, leadMax * refreshNs_) : extraLeadNs_ * leadDecay;
            // N64_PACE_MARGIN's learning: every 60 timed frames, half of the smallest margin above 2 ms comes off the lead
            // (up to 12 ms); a missed slot halves what was taken off.
            static DevEnv eMarginL("N64_PACE_MARGIN");
            if (eMarginL.is('1')) {
                marginMinNs_ = std::min(marginMinNs_, (double)past[i].presentMargin);
                if (missed && !behind) ++marginLate_;
                if (++marginN_ >= 60) {
                    if (marginLate_) marginTrimNs_ *= 0.5;
                    else if (marginMinNs_ < 1e17) marginTrimNs_ = std::max(0.0, std::min(12e6, marginTrimNs_ + 0.5 * (marginMinNs_ - 2e6)));
                    static int logN = 0;
                    if (++logN % 5 == 0) LOGI("pacing: margin trim %.1f ms (window min margin %.1f ms, %d missed)", marginTrimNs_ / 1e6, marginMinNs_ / 1e6, marginLate_);
                    marginN_ = 0; marginLate_ = 0; marginMinNs_ = 1e18;
                }
            }
        }
        // Steady (swap mode 1) presents each frame twice and only the first carries its poll (skipped above), so
        // there the frame before is two presents back (2026-11-21: the counter read 0/0/0/0 in Steady).
        if (lastActual_ && (past[i].presentID == lastId_ + 1 || (swapMode_ == 1 && past[i].presentID == lastId_ + 2))) {
            // Even = the gap is a whole number of game frames (one, or with repeats skipped any number:
            // OoT's 20 fps is 3), within the tolerance of a 120 Hz refresh either way.
            double gap = (int64_t)(past[i].actualPresentTime - lastActual_) / 1e6, frame = 1000.0 / contentHz_;
            double k = skipDupes_ ? std::max(1.0, std::round(gap / frame)) : 1.0;
            if (gap - k * frame < -2.7 || gap - k * frame > 2.8) ++uneven_;
            if (refreshNs_) { // how many refreshes each frame stayed up (cadence)
                long n = std::lround(gap * 1e6 / (double)refreshNs_);
                ++shownFor_[std::max(1L, std::min(4L, n)) - 1];
            }
        }
        else ++dbgGap_;
        lastActual_ = past[i].actualPresentTime; lastId_ = past[i].presentID;
    }
}

bool VkContext::takeLatency(double& meanMs, double& maxMs, int& uneven) {
    std::lock_guard<std::mutex> lk(timingMutex_);
    if (!latCount_) return false;
    meanMs = latSumMs_ / latCount_; maxMs = latMaxMs_; uneven = uneven_; uneven_ = 0;
    latSumMs_ = latMaxMs_ = 0; latCount_ = 0;
    return true;
}

std::string VkContext::takeCadence() {
    std::lock_guard<std::mutex> lk(timingMutex_);
    char buf[128] = "";
    if (callN_) {
        double mean = callSum_ / callN_, sd = std::sqrt(std::max(0.0, callSq_ / callN_ - mean * mean));
        snprintf(buf, sizeof buf, ", shown 1/2/3/4+ refreshes %d/%d/%d/%d, present every %.2f ms (sd %.2f)",
                 shownFor_[0], shownFor_[1], shownFor_[2], shownFor_[3], mean, sd);
    }
    static const bool dbg = getenv("N64_TIMING_DEBUG") && *getenv("N64_TIMING_DEBUG") == '1';
    std::string out = buf;
    if (dbg) {
        char d[160];
        snprintf(d, sizeof d, ", timing debug: %d reads, %d entries, %d too old, %d no poll/time, %d out of range, %d not next",
                 dbgCalls_, dbgEntries_, dbgOld_, dbgNoPoll_, dbgRange_, dbgGap_);
        out += d;
    }
    dbgCalls_ = dbgEntries_ = dbgOld_ = dbgNoPoll_ = dbgRange_ = dbgGap_ = 0;
    shownFor_[0] = shownFor_[1] = shownFor_[2] = shownFor_[3] = 0;
    callSum_ = callSq_ = 0; callN_ = 0;
    return out;
}

// Skipped frame: submit only what the core handed over (so its semaphores are consumed and the
// sync index's fence signals), with no blit or present.
void VkContext::submitSkipped(bool newImage) {
    if (!laterDone()) { waitSems_.clear(); coreCmds_.clear(); signalSem_ = VK_NULL_HANDLE; presented_ = true; return; }
    vkResetFences(device_, 1, &frameFences_[sync_]);
    std::vector<VkSemaphore> waits;
    std::vector<VkCommandBuffer> cmds;
    if (newImage) {
        cmds = coreCmds_;
        if (coreCmds_.empty()) waits = waitSems_;
    }
    std::vector<VkPipelineStageFlags> stages(waits.size(), VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
    VkSubmitInfo si{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    si.waitSemaphoreCount = (uint32_t)waits.size(); si.pWaitSemaphores = waits.data(); si.pWaitDstStageMask = stages.data();
    si.commandBufferCount = (uint32_t)cmds.size(); si.pCommandBuffers = cmds.data();
    si.signalSemaphoreCount = signalSem_ ? 1 : 0; si.pSignalSemaphores = &signalSem_;
    {
        std::lock_guard<std::mutex> lk(queueMutex_);
        VkResult s = vkQueueSubmit(queue_, 1, &si, frameFences_[sync_]);
        if (noteSubmit) noteSubmit('s', (int)s);
        if (s != VK_SUCCESS) markLost("vkQueueSubmit (skipped frame)", s);
    }
    waitSems_.clear(); coreCmds_.clear(); signalSem_ = VK_NULL_HANDLE;
    presented_ = true;
}

void VkContext::destroy() {
    if (!instance_) return;
#ifdef JOEY64_LS_PILOT
    if (lsMaker_.joinable()) lsMaker_.join();
#endif
    laterDone();
    if (device_) {
        std::lock_guard<std::mutex> lk(queueMutex_);
        vkDeviceWaitIdle(device_); // a lost GPU too
    }
    laterStop();
#ifdef JOEY64_LS_PILOT
    delete lsNew_;
    lsNew_ = nullptr;
    delete ls_;
    ls_ = nullptr;
    for (auto*& other : lsOther_) {
        delete other;
        other = nullptr;
    }
    for (auto& c : lsCmds_) c = VK_NULL_HANDLE; // freed with the pool
    lsWant_ = {};
    lsWantN_ = 0;
    lsFailed_ = lsRequested_ = lsDouble_ = false;
    lsNextStaged_ = lsNextIn_ = lsNextKnown_ = lsNextNew_ = false;
    lsNextVi_ = lsNextHold_ = lsNextN_ = 0;
    lsPending_ = lsIndex_ = lsGap_ = 0;
    holdChoice_.reset();
    fill_ = {};
    ran120_ = gpuFull_ = false;
    interpState_ = 0;
#endif
    post_.destroy();
    look_.destroy();
    sharpDraw_.destroy();
    if (gpuTimes_) vkDestroyQueryPool(device_, gpuTimes_, nullptr);
    gpuTimes_ = VK_NULL_HANDLE;
    for (auto& t : gpuTimed_) t = false;
    hdr_.destroy();
    libra_.destroy();
    kept_.image = VK_NULL_HANDLE;
    destroyLibraImage();
    destroySharpImage();
    destroyCropImage();
    destroyKeptImage();
    if (barsImage_) vkDestroyImage(device_, barsImage_, nullptr);
    if (barsMem_) vkFreeMemory(device_, barsMem_, nullptr);
    barsImage_ = VK_NULL_HANDLE; barsMem_ = VK_NULL_HANDLE;
    destroySwapchain();
    if (surface_) vkDestroySurfaceKHR(instance_, surface_, nullptr);
    for (auto& f : frameFences_) if (f) { vkDestroyFence(device_, f, nullptr); f = VK_NULL_HANDLE; }
    if (pool_) vkDestroyCommandPool(device_, pool_, nullptr); // frees frameCmds_
    if (negotiation_ && negotiation_->destroy_device && !ownDevice_) negotiation_->destroy_device();
    if (device_) vkDestroyDevice(device_, nullptr); // owned by the frontend either way
    vkDestroyInstance(instance_, nullptr);
    lib_ = nullptr; // stays loaded for the process (see systemLibrary)
    surface_ = VK_NULL_HANDLE; pool_ = VK_NULL_HANDLE; device_ = VK_NULL_HANDLE; instance_ = VK_NULL_HANDLE;
}

// ---- screenshots ------------------------------------------------------------

bool VkContext::capture(std::vector<uint8_t>& rgba, unsigned& w, unsigned& h, VkImage generated) {
    if (!device_ || !haveImage_ || !imageW_ || !imageH_) return false;
    VkFormat fmt = image_.create_info.format;
    bool bgra = fmt == VK_FORMAT_B8G8R8A8_UNORM || fmt == VK_FORMAT_B8G8R8A8_SRGB;
    if (!bgra && fmt != VK_FORMAT_R8G8B8A8_UNORM && fmt != VK_FORMAT_R8G8B8A8_SRGB) {
        LOGE("vulkan: capture: the core's image format %d isn't 8-bit RGBA/BGRA", fmt);
        return false;
    }
    w = imageW_; h = imageH_;
    VkDeviceSize size = (VkDeviceSize)w * h * 4;
    VkBuffer buf = VK_NULL_HANDLE;
    VkDeviceMemory mem = VK_NULL_HANDLE;
    VkCommandBuffer cmd = VK_NULL_HANDLE;
    VkFence fence = VK_NULL_HANDLE;
    bool ok = false;
    do {
        VkBufferCreateInfo bci{VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO};
        bci.size = size; bci.usage = VK_BUFFER_USAGE_TRANSFER_DST_BIT; bci.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
        if (vkCreateBuffer(device_, &bci, nullptr, &buf) != VK_SUCCESS) break;
        VkMemoryRequirements req;
        vkGetBufferMemoryRequirements(device_, buf, &req);
        VkPhysicalDeviceMemoryProperties mp;
        vkGetPhysicalDeviceMemoryProperties(gpu_, &mp);
        uint32_t type = UINT32_MAX;
        for (uint32_t t = 0; t < mp.memoryTypeCount && type == UINT32_MAX; ++t)
            if ((req.memoryTypeBits & (1u << t)) && (mp.memoryTypes[t].propertyFlags & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT)) type = t;
        VkMemoryAllocateInfo mai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        mai.allocationSize = req.size; mai.memoryTypeIndex = type;
        if (type == UINT32_MAX || vkAllocateMemory(device_, &mai, nullptr, &mem) != VK_SUCCESS) break;
        vkBindBufferMemory(device_, buf, mem, 0);

        VkCommandBufferAllocateInfo ai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
        ai.commandPool = pool_; ai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY; ai.commandBufferCount = 1;
        if (vkAllocateCommandBuffers(device_, &ai, &cmd) != VK_SUCCESS) { cmd = VK_NULL_HANDLE; break; }
        VkFenceCreateInfo fci{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        if (vkCreateFence(device_, &fci, nullptr, &fence) != VK_SUCCESS) { fence = VK_NULL_HANDLE; break; }

        VkCommandBufferBeginInfo bi{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        bi.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        vkBeginCommandBuffer(cmd, &bi);
        VkImage src = generated ? generated : image_.create_info.image;
        VkImageLayout layout = generated ? VK_IMAGE_LAYOUT_GENERAL : image_.image_layout;
        VkImageSubresourceRange range = generated ? kColorRange : image_.create_info.subresourceRange;
        range.levelCount = 1; range.layerCount = 1;
        VkImageLayout copyLayout = layout == VK_IMAGE_LAYOUT_GENERAL ? VK_IMAGE_LAYOUT_GENERAL : VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL;
        // The queue already ran the frame's present (same queue, in order); the barrier orders the copy after it.
        imageBarrier(cmd, src, range, layout, copyLayout,
                     VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_SHADER_WRITE_BIT | VK_ACCESS_TRANSFER_WRITE_BIT,
                     VK_ACCESS_TRANSFER_READ_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
        VkBufferImageCopy region{};
        region.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, range.baseMipLevel, range.baseArrayLayer, 1};
        region.imageExtent = {w, h, 1};
        vkCmdCopyImageToBuffer(cmd, src, copyLayout, buf, 1, &region);
        imageBarrier(cmd, src, range, copyLayout, layout, VK_ACCESS_TRANSFER_READ_BIT, 0,
                     VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
        VkBufferMemoryBarrier bb{VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER};
        bb.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT; bb.dstAccessMask = VK_ACCESS_HOST_READ_BIT;
        bb.srcQueueFamilyIndex = bb.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        bb.buffer = buf; bb.size = VK_WHOLE_SIZE;
        vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT, 0, 0, nullptr, 1, &bb, 0, nullptr);
        vkEndCommandBuffer(cmd);
        VkSubmitInfo si{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        si.commandBufferCount = 1; si.pCommandBuffers = &cmd;
        {
            std::lock_guard<std::mutex> lk(queueMutex_);
            if (vkQueueSubmit(queue_, 1, &si, fence) != VK_SUCCESS) break;
        }
        // An early timeout waits again for the rest, as waitFrameFence does (a signal landing in the wait, Mali-G52): a save
        // state's picture was given up 4 ms after it began.
        const int64_t capEnd = monoNs() + 2000000000ll;
        VkResult done;
        do done = vkWaitForFences(device_, 1, &fence, VK_TRUE, (uint64_t)std::max<int64_t>(0, capEnd - monoNs()));
        while (done == VK_TIMEOUT && monoNs() < capEnd);
        if (done != VK_SUCCESS) {
            // The copy may still be running: wait it out before its buffer and command buffer are freed.
            LOGE("vulkan: capture: GPU didn't finish in 2 s, waiting for the queue");
            std::lock_guard<std::mutex> lk(queueMutex_);
            vkQueueWaitIdle(queue_);
            break;
        }
        void* p = nullptr;
        if (vkMapMemory(device_, mem, 0, VK_WHOLE_SIZE, 0, &p) != VK_SUCCESS) break;
        VkMappedMemoryRange mr{VK_STRUCTURE_TYPE_MAPPED_MEMORY_RANGE};
        mr.memory = mem; mr.size = VK_WHOLE_SIZE;
        vkInvalidateMappedMemoryRanges(device_, 1, &mr);
        rgba.assign((const uint8_t*)p, (const uint8_t*)p + size);
        vkUnmapMemory(device_, mem);
        if (bgra) for (size_t i = 0; i < rgba.size(); i += 4) std::swap(rgba[i], rgba[i + 2]);
        for (size_t i = 3; i < rgba.size(); i += 4) rgba[i] = 255;   // the N64 picture has no meaningful alpha
        ok = true;
    } while (false);
    if (fence) vkDestroyFence(device_, fence, nullptr);
    if (cmd) vkFreeCommandBuffers(device_, pool_, 1, &cmd);
    if (buf) vkDestroyBuffer(device_, buf, nullptr);
    if (mem) vkFreeMemory(device_, mem, nullptr);
    if (!ok) LOGE("vulkan: capture failed (%ux%u)", w, h);
    return ok;
}

// ---- sharp display prescale image -----------------------------------------

bool VkContext::ensureSharpImage(uint32_t w, uint32_t h, VkFormat format) {
    if (sharpImage_ && w == sharpW_ && h == sharpH_ && format == sharpFormat_) return true;
    if (sharpImage_) { // earlier frames may still read the old one (rare: the game changed resolution)
        std::lock_guard<std::mutex> lk(queueMutex_);
        vkQueueWaitIdle(queue_);
    }
    destroySharpImage();
    VkImageCreateInfo ci{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
    ci.imageType = VK_IMAGE_TYPE_2D; ci.format = format; ci.extent = {w, h, 1};
    ci.mipLevels = 1; ci.arrayLayers = 1; ci.samples = VK_SAMPLE_COUNT_1_BIT; ci.tiling = VK_IMAGE_TILING_OPTIMAL;
    ci.usage = VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT;
    ci.sharingMode = VK_SHARING_MODE_EXCLUSIVE; ci.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    if (vkCreateImage(device_, &ci, nullptr, &sharpImage_) != VK_SUCCESS) { sharpImage_ = VK_NULL_HANDLE; return false; }
    VkPhysicalDeviceMemoryProperties mp;
    vkGetPhysicalDeviceMemoryProperties(gpu_, &mp);
    VkMemoryRequirements req;
    vkGetImageMemoryRequirements(device_, sharpImage_, &req);
    uint32_t type = UINT32_MAX;
    for (uint32_t t = 0; t < mp.memoryTypeCount && type == UINT32_MAX; ++t)
        if ((req.memoryTypeBits & (1u << t)) && (mp.memoryTypes[t].propertyFlags & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)) type = t;
    VkMemoryAllocateInfo mai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
    mai.allocationSize = req.size; mai.memoryTypeIndex = type;
    if (type == UINT32_MAX || vkAllocateMemory(device_, &mai, nullptr, &sharpMem_) != VK_SUCCESS) {
        LOGE("vulkan: sharp image memory failed"); destroySharpImage(); return false;
    }
    vkBindImageMemory(device_, sharpImage_, sharpMem_, 0);
    sharpW_ = w; sharpH_ = h; sharpFormat_ = format;
    LOGI("vulkan: sharp display prescale %ux%u", w, h);
    return true;
}

bool VkContext::ensureLibraImage(uint32_t w, uint32_t h) {
    if (libraImage_ && w == libraW_ && h == libraH_) return true;
    if (libraImage_) {
        std::lock_guard<std::mutex> lk(queueMutex_);
        vkQueueWaitIdle(queue_);
    }
    destroyLibraImage();
    VkImageCreateInfo ci{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
    ci.imageType = VK_IMAGE_TYPE_2D; ci.format = VK_FORMAT_R8G8B8A8_UNORM; ci.extent = {w, h, 1};
    ci.mipLevels = 1; ci.arrayLayers = 1; ci.samples = VK_SAMPLE_COUNT_1_BIT; ci.tiling = VK_IMAGE_TILING_OPTIMAL;
    ci.usage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT;
    ci.sharingMode = VK_SHARING_MODE_EXCLUSIVE; ci.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    if (vkCreateImage(device_, &ci, nullptr, &libraImage_) != VK_SUCCESS) { libraImage_ = VK_NULL_HANDLE; return false; }
    VkPhysicalDeviceMemoryProperties mp;
    vkGetPhysicalDeviceMemoryProperties(gpu_, &mp);
    VkMemoryRequirements req;
    vkGetImageMemoryRequirements(device_, libraImage_, &req);
    uint32_t type = UINT32_MAX;
    for (uint32_t t = 0; t < mp.memoryTypeCount && type == UINT32_MAX; ++t)
        if ((req.memoryTypeBits & (1u << t)) && (mp.memoryTypes[t].propertyFlags & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)) type = t;
    VkMemoryAllocateInfo mai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
    mai.allocationSize = req.size; mai.memoryTypeIndex = type;
    if (type == UINT32_MAX || vkAllocateMemory(device_, &mai, nullptr, &libraMem_) != VK_SUCCESS) {
        LOGE("vulkan: librashader image memory failed"); destroyLibraImage(); return false;
    }
    vkBindImageMemory(device_, libraImage_, libraMem_, 0);
    VkImageViewCreateInfo vi{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
    vi.image = libraImage_; vi.viewType = VK_IMAGE_VIEW_TYPE_2D; vi.format = VK_FORMAT_R8G8B8A8_UNORM;
    vi.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    if (vkCreateImageView(device_, &vi, nullptr, &libraView_) != VK_SUCCESS) { libraView_ = VK_NULL_HANDLE; destroyLibraImage(); return false; }
    libraW_ = w; libraH_ = h;
    LOGI("librashader: output %ux%u", w, h);
    return true;
}

bool VkContext::ensureCropImage(uint32_t w, uint32_t h, VkFormat format) {
    if (cropImage_ && w == cropW_ && h == cropH_ && format == cropFormat_) return true;
    if (cropImage_) { // earlier frames may still read the old one (a new amount, or the game changed resolution)
        std::lock_guard<std::mutex> lk(queueMutex_);
        vkQueueWaitIdle(queue_);
    }
    destroyCropImage();
    VkImageCreateInfo ci{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
    ci.imageType = VK_IMAGE_TYPE_2D; ci.format = format; ci.extent = {w, h, 1};
    ci.mipLevels = 1; ci.arrayLayers = 1; ci.samples = VK_SAMPLE_COUNT_1_BIT; ci.tiling = VK_IMAGE_TILING_OPTIMAL;
    ci.usage = VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
    ci.sharingMode = VK_SHARING_MODE_EXCLUSIVE; ci.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    if (vkCreateImage(device_, &ci, nullptr, &cropImage_) != VK_SUCCESS) { cropImage_ = VK_NULL_HANDLE; return false; }
    VkPhysicalDeviceMemoryProperties mp;
    vkGetPhysicalDeviceMemoryProperties(gpu_, &mp);
    VkMemoryRequirements req;
    vkGetImageMemoryRequirements(device_, cropImage_, &req);
    uint32_t type = UINT32_MAX;
    for (uint32_t t = 0; t < mp.memoryTypeCount && type == UINT32_MAX; ++t)
        if ((req.memoryTypeBits & (1u << t)) && (mp.memoryTypes[t].propertyFlags & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)) type = t;
    VkMemoryAllocateInfo mai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
    mai.allocationSize = req.size; mai.memoryTypeIndex = type;
    if (type == UINT32_MAX || vkAllocateMemory(device_, &mai, nullptr, &cropMem_) != VK_SUCCESS) {
        LOGE("vulkan: crop image memory failed"); destroyCropImage(); return false;
    }
    vkBindImageMemory(device_, cropImage_, cropMem_, 0);
    VkImageViewCreateInfo vi{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
    vi.image = cropImage_; vi.viewType = VK_IMAGE_VIEW_TYPE_2D; vi.format = format;
    vi.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    if (vkCreateImageView(device_, &vi, nullptr, &cropView_) != VK_SUCCESS) { cropView_ = VK_NULL_HANDLE; destroyCropImage(); return false; }
    cropW_ = w; cropH_ = h; cropFormat_ = format;
    LOGI("vulkan: crop edges %ux%u", w, h);
    return true;
}

// The picture [image_] into its own image, for paused frames nobody sees. Waited for: the core may use the source again at once.
bool VkContext::keepPicture() {
    if (!device_ || lost_ || !haveImage_ || !imageW_ || !imageH_) return false;
    keptDone_ = false;
    if (keptImage_ && image_.create_info.image == keptImage_) return keptValid_; // put back before, and nothing new since
    const VkFormat format = image_.create_info.format;
    keptValid_ = false;
    if (keptImage_ && (keptW_ != imageW_ || keptH_ != imageH_ || keptFormat_ != format)) {
        if (!waitIdle()) return false; // an earlier frame may still read it
        destroyKeptImage();
    }
    if (!keptImage_) {
        VkImageCreateInfo ci{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
        ci.imageType = VK_IMAGE_TYPE_2D; ci.format = format; ci.extent = {imageW_, imageH_, 1};
        ci.mipLevels = 1; ci.arrayLayers = 1; ci.samples = VK_SAMPLE_COUNT_1_BIT; ci.tiling = VK_IMAGE_TILING_OPTIMAL;
        ci.usage = VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
        ci.sharingMode = VK_SHARING_MODE_EXCLUSIVE; ci.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
        if (vkCreateImage(device_, &ci, nullptr, &keptImage_) != VK_SUCCESS) { keptImage_ = VK_NULL_HANDLE; return false; }
        VkPhysicalDeviceMemoryProperties mp;
        vkGetPhysicalDeviceMemoryProperties(gpu_, &mp);
        VkMemoryRequirements req;
        vkGetImageMemoryRequirements(device_, keptImage_, &req);
        uint32_t type = UINT32_MAX;
        for (uint32_t t = 0; t < mp.memoryTypeCount && type == UINT32_MAX; ++t)
            if ((req.memoryTypeBits & (1u << t)) && (mp.memoryTypes[t].propertyFlags & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)) type = t;
        VkMemoryAllocateInfo mai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
        mai.allocationSize = req.size; mai.memoryTypeIndex = type;
        if (type == UINT32_MAX || vkAllocateMemory(device_, &mai, nullptr, &keptMem_) != VK_SUCCESS) {
            LOGE("vulkan: kept picture memory failed"); destroyKeptImage(); return false;
        }
        if (vkBindImageMemory(device_, keptImage_, keptMem_, 0) != VK_SUCCESS) { destroyKeptImage(); return false; }
        VkImageViewCreateInfo vi{VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
        vi.image = keptImage_; vi.viewType = VK_IMAGE_VIEW_TYPE_2D; vi.format = format;
        vi.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        if (vkCreateImageView(device_, &vi, nullptr, &keptView_) != VK_SUCCESS) { keptView_ = VK_NULL_HANDLE; destroyKeptImage(); return false; }
        keptW_ = imageW_; keptH_ = imageH_; keptFormat_ = format;
    }
    VkCommandBufferAllocateInfo ai{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
    ai.commandPool = pool_; ai.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY; ai.commandBufferCount = 1;
    VkCommandBuffer cmd = VK_NULL_HANDLE;
    if (vkAllocateCommandBuffers(device_, &ai, &cmd) != VK_SUCCESS) return false;
    VkCommandBufferBeginInfo bi{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    bi.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    if (vkBeginCommandBuffer(cmd, &bi) != VK_SUCCESS) { vkFreeCommandBuffers(device_, pool_, 1, &cmd); return false; }
    VkImage src = image_.create_info.image;
    VkImageSubresourceRange range = image_.create_info.subresourceRange;
    range.levelCount = 1; range.layerCount = 1;
    imageBarrier(cmd, src, range, image_.image_layout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, VK_ACCESS_MEMORY_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT,
                 VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
    imageBarrier(cmd, keptImage_, kColorRange, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 0, VK_ACCESS_TRANSFER_WRITE_BIT,
                 VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
    VkImageCopy copy{};
    copy.srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, range.baseMipLevel, range.baseArrayLayer, 1};
    copy.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    copy.extent = {imageW_, imageH_, 1};
    vkCmdCopyImage(cmd, src, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, keptImage_, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &copy);
    imageBarrier(cmd, src, range, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image_.image_layout, VK_ACCESS_TRANSFER_READ_BIT, VK_ACCESS_MEMORY_READ_BIT,
                 VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
    imageBarrier(cmd, keptImage_, kColorRange, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_ACCESS_TRANSFER_WRITE_BIT,
                 VK_ACCESS_MEMORY_READ_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
    VkResult e = vkEndCommandBuffer(cmd);
    VkSubmitInfo si{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    si.commandBufferCount = 1; si.pCommandBuffers = &cmd;
    if (e == VK_SUCCESS) {
        std::lock_guard<std::mutex> lk(queueMutex_);
        e = vkQueueSubmit(queue_, 1, &si, VK_NULL_HANDLE);
        if (e == VK_SUCCESS) e = vkQueueWaitIdle(queue_);
    }
    if (e == VK_ERROR_DEVICE_LOST) markLost("vkQueueSubmit (the paused picture's copy)", e);
    vkFreeCommandBuffers(device_, pool_, 1, &cmd);
    return keptValid_ = e == VK_SUCCESS;
}

bool VkContext::keptPictureBack() {
    if (!keptValid_ || lost_) return false;
    image_.image_view = keptView_;
    image_.image_layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    image_.create_info.image = keptImage_;
    image_.create_info.format = keptFormat_;
    image_.create_info.subresourceRange = kColorRange;
    imageW_ = keptW_; imageH_ = keptH_;
    waitSems_.clear();
    return true;
}

void VkContext::dropKeptPicture() {
    keptDone_ = true;
    if (!keptImage_ || image_.create_info.image == keptImage_ || !waitIdle()) return;
    destroyKeptImage();
}

void VkContext::destroyKeptImage() {
    if (keptView_) vkDestroyImageView(device_, keptView_, nullptr);
    keptView_ = VK_NULL_HANDLE;
    if (keptImage_) vkDestroyImage(device_, keptImage_, nullptr);
    if (keptMem_) vkFreeMemory(device_, keptMem_, nullptr);
    keptImage_ = VK_NULL_HANDLE; keptMem_ = VK_NULL_HANDLE; keptW_ = keptH_ = 0; keptValid_ = keptDone_ = false;
}

bool VkContext::ensureBarsImage() {
    if (barsImage_) return true;
    VkImageCreateInfo ci{VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO};
    ci.imageType = VK_IMAGE_TYPE_2D; ci.format = VK_FORMAT_R8G8B8A8_UNORM; ci.extent = {8, 8, 1};
    ci.mipLevels = 1; ci.arrayLayers = 1; ci.samples = VK_SAMPLE_COUNT_1_BIT; ci.tiling = VK_IMAGE_TILING_OPTIMAL;
    ci.usage = VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT;
    ci.sharingMode = VK_SHARING_MODE_EXCLUSIVE; ci.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    if (vkCreateImage(device_, &ci, nullptr, &barsImage_) != VK_SUCCESS) { barsImage_ = VK_NULL_HANDLE; return false; }
    VkPhysicalDeviceMemoryProperties mp;
    vkGetPhysicalDeviceMemoryProperties(gpu_, &mp);
    VkMemoryRequirements req;
    vkGetImageMemoryRequirements(device_, barsImage_, &req);
    uint32_t type = UINT32_MAX;
    for (uint32_t t = 0; t < mp.memoryTypeCount && type == UINT32_MAX; ++t)
        if ((req.memoryTypeBits & (1u << t)) && (mp.memoryTypes[t].propertyFlags & VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT)) type = t;
    VkMemoryAllocateInfo mai{VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO};
    mai.allocationSize = req.size; mai.memoryTypeIndex = type;
    if (type == UINT32_MAX || vkAllocateMemory(device_, &mai, nullptr, &barsMem_) != VK_SUCCESS) {
        vkDestroyImage(device_, barsImage_, nullptr); barsImage_ = VK_NULL_HANDLE; barsMem_ = VK_NULL_HANDLE;
        LOGE("vulkan: bars image memory failed: the whole image is cleared as before");
        return false;
    }
    vkBindImageMemory(device_, barsImage_, barsMem_, 0);
    LOGI("vulkan: N64_CLEAR_BARS: only the bars are cleared");
    return true;
}

void VkContext::clearBars(VkCommandBuffer cmd, VkImage dst, int32_t winW, int32_t winH, int32_t x, int32_t y, int32_t w, int32_t h) {
    // The 8x8 black source is cleared in this command buffer each time (64 pixels), so it needs no setup of its own.
    VkImageSubresourceRange one{VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    imageBarrier(cmd, barsImage_, one, VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                 0, VK_ACCESS_TRANSFER_WRITE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
    VkClearColorValue black{};
    vkCmdClearColorImage(cmd, barsImage_, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &black, 1, &one);
    imageBarrier(cmd, barsImage_, one, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                 VK_ACCESS_TRANSFER_WRITE_BIT, VK_ACCESS_TRANSFER_READ_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT);
    // The picture's rectangle, kept inside the window; an empty one leaves the whole window as one bar.
    const int32_t x0 = std::max(0, std::min(x, winW)), y0 = std::max(0, std::min(y, winH));
    const int32_t x1 = std::max(x0, std::min(x + std::max(w, 0), winW)), y1 = std::max(y0, std::min(y + std::max(h, 0), winH));
    const int32_t r[4][4] = {{0, 0, winW, y0}, {0, y1, winW, winH}, {0, y0, x0, y1}, {x1, y0, winW, y1}};
    VkImageBlit b[4]; uint32_t n = 0;
    for (auto& q : r) {
        if (q[2] <= q[0] || q[3] <= q[1]) continue;
        VkImageBlit& bl = b[n++];
        bl = VkImageBlit{};
        bl.srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        bl.srcOffsets[1] = {8, 8, 1};
        bl.dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        bl.dstOffsets[0] = {q[0], q[1], 0};
        bl.dstOffsets[1] = {q[2], q[3], 1};
    }
    if (n) vkCmdBlitImage(cmd, barsImage_, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, dst, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                          n, b, VK_FILTER_NEAREST);
}

void VkContext::destroyCropImage() {
    if (cropView_) vkDestroyImageView(device_, cropView_, nullptr);
    cropView_ = VK_NULL_HANDLE;
    if (cropImage_) vkDestroyImage(device_, cropImage_, nullptr);
    if (cropMem_) vkFreeMemory(device_, cropMem_, nullptr);
    cropImage_ = VK_NULL_HANDLE; cropMem_ = VK_NULL_HANDLE; cropW_ = cropH_ = 0;
}

void VkContext::destroyLibraImage() {
    if (libraView_) vkDestroyImageView(device_, libraView_, nullptr);
    libraView_ = VK_NULL_HANDLE;
    if (libraImage_) vkDestroyImage(device_, libraImage_, nullptr);
    if (libraMem_) vkFreeMemory(device_, libraMem_, nullptr);
    libraImage_ = VK_NULL_HANDLE; libraMem_ = VK_NULL_HANDLE; libraW_ = libraH_ = 0;
}

void VkContext::destroySharpImage() {
    if (sharpImage_) vkDestroyImage(device_, sharpImage_, nullptr);
    if (sharpMem_) vkFreeMemory(device_, sharpMem_, nullptr);
    sharpImage_ = VK_NULL_HANDLE; sharpMem_ = VK_NULL_HANDLE; sharpW_ = sharpH_ = 0;
}

// ---- interface callbacks ---------------------------------------------------

void VkContext::setImage(void* h, const retro_vulkan_image* img, uint32_t n, const VkSemaphore* sems, uint32_t fam) {
    auto* self = static_cast<VkContext*>(h);
    self->image_ = *img; // create_info.pNext is not followed
    self->haveImage_ = true;
    self->kept_.image = VK_NULL_HANDLE; // another picture, maybe in the same image
    if (self->onImage) self->onImage();
    self->waitSems_.assign(sems, sems + n);
    self->srcQueueFamily_ = fam;
}
uint32_t VkContext::getSyncIndex(void* h) { return static_cast<VkContext*>(h)->sync_; }
uint32_t VkContext::getSyncIndexMask(void*) { return (1u << kSyncFrames) - 1; }
void VkContext::setCommandBuffers(void* h, uint32_t n, const VkCommandBuffer* cmds) {
    auto* self = static_cast<VkContext*>(h);
    self->coreCmds_.assign(cmds, cmds + n);
}
void VkContext::waitSyncIndex(void* h) {
    auto* self = static_cast<VkContext*>(h);
    self->waitFrameFence(self->sync_);
}
// vkDeviceWaitIdle needs every queue of the device externally synchronized, and parallel-RDP submits on our queue from
// its own thread under lock_queue: waiting without the lock raced those submits (found 2026-11-29 in the watch-list
// sweep: RetroArch e37b011fa fixed the same race). Swapchain rebuilds (netplay catch-up, unthrottle, a lost surface) wait
// here. Callers must not hold queueMutex_.
bool VkContext::waitIdle() {
    if (!laterDone()) return false; // it might wait for good
    VkResult r;
    { std::lock_guard<std::mutex> lk(queueMutex_); r = vkDeviceWaitIdle(device_); }
    if (r == VK_ERROR_DEVICE_LOST) markLost("vkDeviceWaitIdle", r);
    return !lost_;
}
void VkContext::lockQueue(void* h) { static_cast<VkContext*>(h)->queueMutex_.lock(); }
void VkContext::unlockQueue(void* h) { static_cast<VkContext*>(h)->queueMutex_.unlock(); }
void VkContext::setSignalSemaphore(void* h, VkSemaphore s) { static_cast<VkContext*>(h)->signalSem_ = s; }
