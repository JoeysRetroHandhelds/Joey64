// Joey64 private port, 2026-12-21. See ORIGIN.md.
// SPDX-FileCopyrightText: Copyright 2026 Eden Emulator Project
// SPDX-License-Identifier: GPL-3.0-or-later

#pragma once

#include <cstdint>
#include <map>
#include "lsfg_dll.h"
#include "lsfg_dll.h"
#include "lsfg_vkd.h"

namespace lsfg {

class Device;

class LsfgShaders {
public:
    LsfgShaders() = default;
    LsfgShaders(const Device& device, ModuleSet set,
                uint32_t spirv_target = kSpirv16);
    ~LsfgShaders();

    LsfgShaders(const LsfgShaders&) = delete;
    LsfgShaders& operator=(const LsfgShaders&) = delete;

    [[nodiscard]] bool IsValid() const {
        return valid;
    }

    [[nodiscard]] VkShaderModule Get(uint32_t shader_id) const;

    // The imported DLL was Lossless Scaling 3.3 or later and every LSFG 4 shader translated.
    [[nodiscard]] bool HasLsfg4() const {
        return lsfg4;
    }

    // Shared by the passes: the same shader is in up to seven of them, and Mali took 0.2 to 0.4 s for each. In memory only.
    [[nodiscard]] VkPipelineCache Cache() const {
        return cache;
    }

private:
    void Release();

    VkDevice device{VK_NULL_HANDLE};
    std::map<uint32_t, VkShaderModule> modules;
    VkPipelineCache cache{VK_NULL_HANDLE};
    bool valid{};
    bool lsfg4{};
};

}
