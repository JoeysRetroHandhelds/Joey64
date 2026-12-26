// Joey64 private port, 2026-12-21. See ORIGIN.md.
// SPDX-FileCopyrightText: Copyright 2026 Eden Emulator Project
// SPDX-License-Identifier: GPL-3.0-or-later

#include "lsfg_shaders.hpp"
#include "lsfg_common.hpp"
#include "lsfg_dll.h"

#include <android/log.h>

#define LOG_TAG "LsfgShaders"
#define SHADER_LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define SHADER_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace lsfg {

LsfgShaders::LsfgShaders(const Device& device_, ModuleSet set,
                         uint32_t spirv_target)
    : device{device_.Handle()} {
    if (!set.complete()) return;
    VkPipelineCacheCreateInfo cache_ci{};
    cache_ci.sType = VK_STRUCTURE_TYPE_PIPELINE_CACHE_CREATE_INFO;
    if (vkd.CreatePipelineCache(device, &cache_ci, nullptr, &cache) != VK_SUCCESS) cache = VK_NULL_HANDLE;
    // LSFG 4 is optional: a module of it that fails drops LSFG 4, never the LSFG 3.1 set.
    bool lsfg4_ok = set.hasLsfg4();

    for (Module& module : set.modules) {
        const bool optional = module.id >= kLsfg4First;
        if (optional && !lsfg4_ok) continue;
        if (module.words.size() > 1 && module.words[1] > spirv_target) {
            if (set.variant != Variant::DxbcTranslated && !optional) {

                return;
            }
            if (!downgradeSpirv(module.words, spirv_target)) {

                if (!optional) return;
                lsfg4_ok = false;
                continue;
            }

        }
    }


    for (const Module& module : set.modules) {
        const bool optional = module.id >= kLsfg4First;
        if (optional && !lsfg4_ok) continue;
        VkShaderModuleCreateInfo module_ci{};
        module_ci.sType = VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO;
        module_ci.codeSize = module.words.size() * sizeof(uint32_t);
        module_ci.pCode = module.words.data();

        VkShaderModule handle = VK_NULL_HANDLE;
        if (LsfgTold(vkd.CreateShaderModule(device, &module_ci, nullptr, &handle), "CreateShaderModule") != VK_SUCCESS) {

            if (!optional) {
                Release();
                return;
            }
            lsfg4_ok = false;
            continue;
        }
        modules.emplace(module.id, handle);
    }
    if (set.hasLsfg4() && !lsfg4_ok) {

        for (auto it = modules.begin(); it != modules.end();) {
            if (it->first < kLsfg4First) {
                ++it;
                continue;
            }
            vkd.DestroyShaderModule(device, it->second, nullptr);
            it = modules.erase(it);
        }
    }

    valid = set.complete();
    lsfg4 = valid && lsfg4_ok;
    if (valid) {

    } else {

        Release();
    }
}

LsfgShaders::~LsfgShaders() {
    Release();
}

void LsfgShaders::Release() {
    if (device != VK_NULL_HANDLE) {
        for (auto& [id, module] : modules) {
            vkd.DestroyShaderModule(device, module, nullptr);
        }
        if (cache) vkd.DestroyPipelineCache(device, cache, nullptr);
    }
    cache = VK_NULL_HANDLE;
    modules.clear();
    valid = false;
    lsfg4 = false;
}

VkShaderModule LsfgShaders::Get(uint32_t shader_id) const {
    const auto it = modules.find(shader_id);
    return it == modules.end() ? VK_NULL_HANDLE : it->second;
}

}
