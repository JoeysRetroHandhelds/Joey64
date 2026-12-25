#pragma once

// Joey64: PowerVR's driver crashes, or draws garbage, when shader modules and pipelines are made on several threads at
// once (PPSSPP's PVR_SHADER_COMPILE_RACE: a lock over the pipelines alone changed nothing, one over both did). On that
// vendor every such call, and the pipeline cache's own, goes through one lock here. N64_VK_ONE_COMPILE=1 turns it on
// for any GPU (a test switch), =0 off.

#include <vulkan/vulkan.h>
#include "joeylog.h"
#include <android/log.h>
#include <stdint.h>
#include <string.h>
#include <stdlib.h>
#include <atomic>
#include <condition_variable>
#include <mutex>

namespace host_one_compile
{
// First come, first served: with a plain mutex a thread that builds one pipeline after another can keep the emulation
// thread out. Nothing else is locked while it is held.
class Line
{
public:
	void lock()
	{
		std::unique_lock<std::mutex> holder{m};
		const uint64_t mine = next++;
		calls++;
		const bool busy = mine != now;
		if (busy)
			waits++;
		const uint64_t w = waits, c = calls;
		turn.wait(holder, [&] { return now == mine; });
		if (busy && (w == 1 || w == 10 || w == 100 || w == 1000))
			joeyLog(ANDROID_LOG_INFO, "joey64host", "vulkan: one compile at a time: %llu of %llu calls waited for another", (unsigned long long)w,
			     (unsigned long long)c);
	}
	bool try_lock()
	{
		std::lock_guard<std::mutex> holder{m};
		if (next != now)
			return false;
		next++;
		calls++;
		return true;
	}
	void unlock()
	{
		{
			std::lock_guard<std::mutex> holder{m};
			now++;
		}
		turn.notify_all();
	}

private:
	std::mutex m;
	std::condition_variable turn;
	uint64_t next = 0, now = 0, calls = 0, waits = 0;
};

inline Line &line()
{
	static Line l;
	return l;
}

inline bool wanted(uint32_t vendor)
{
	const char *e = getenv("N64_VK_ONE_COMPILE");
	return e && *e ? *e != '0' : vendor == 0x1010;
}

struct Calls
{
	std::atomic<PFN_vkCreateShaderModule> module{nullptr};
	std::atomic<PFN_vkCreateComputePipelines> compute{nullptr};
	std::atomic<PFN_vkCreateGraphicsPipelines> graphics{nullptr};
	std::atomic<PFN_vkCreatePipelineCache> cache{nullptr};
	std::atomic<PFN_vkGetPipelineCacheData> cache_data{nullptr};
};

inline Calls &real()
{
	static Calls c;
	return c;
}

inline VKAPI_ATTR VkResult VKAPI_CALL create_module(VkDevice d, const VkShaderModuleCreateInfo *i,
                                                    const VkAllocationCallbacks *a, VkShaderModule *o)
{
	std::lock_guard<Line> holder{line()};
	return real().module.load()(d, i, a, o);
}

// Asked only for what needs no compile (the caller goes on without it otherwise): "it would" rather than a wait.
template <typename Info>
inline bool no_wait(uint32_t n, const Info *infos)
{
	for (uint32_t i = 0; i < n; i++)
		if (!(infos[i].flags & VK_PIPELINE_CREATE_FAIL_ON_PIPELINE_COMPILE_REQUIRED_BIT))
			return false;
	return n != 0;
}

template <typename Info, typename Call>
inline VkResult create_pipelines(Call call, VkDevice d, VkPipelineCache c, uint32_t n, const Info *infos,
                                 const VkAllocationCallbacks *a, VkPipeline *o)
{
	if (no_wait(n, infos))
	{
		if (!line().try_lock())
		{
			for (uint32_t i = 0; i < n; i++)
				o[i] = VK_NULL_HANDLE;
			return VK_PIPELINE_COMPILE_REQUIRED;
		}
		std::lock_guard<Line> holder{line(), std::adopt_lock};
		return call(d, c, n, infos, a, o);
	}
	std::lock_guard<Line> holder{line()};
	return call(d, c, n, infos, a, o);
}

inline VKAPI_ATTR VkResult VKAPI_CALL create_compute(VkDevice d, VkPipelineCache c, uint32_t n,
                                                     const VkComputePipelineCreateInfo *i,
                                                     const VkAllocationCallbacks *a, VkPipeline *o)
{
	return create_pipelines(real().compute.load(), d, c, n, i, a, o);
}

inline VKAPI_ATTR VkResult VKAPI_CALL create_graphics(VkDevice d, VkPipelineCache c, uint32_t n,
                                                      const VkGraphicsPipelineCreateInfo *i,
                                                      const VkAllocationCallbacks *a, VkPipeline *o)
{
	return create_pipelines(real().graphics.load(), d, c, n, i, a, o);
}

inline VKAPI_ATTR VkResult VKAPI_CALL create_cache(VkDevice d, const VkPipelineCacheCreateInfo *i,
                                                   const VkAllocationCallbacks *a, VkPipelineCache *o)
{
	std::lock_guard<Line> holder{line()};
	return real().cache.load()(d, i, a, o);
}

inline VKAPI_ATTR VkResult VKAPI_CALL cache_data(VkDevice d, VkPipelineCache c, size_t *size, void *data)
{
	std::lock_guard<Line> holder{line()};
	return real().cache_data.load()(d, c, size, data);
}

// Vulkan's own look-up functions, giving out the calls above in place of the driver's: whatever is given this one (the
// core, the picture passes, librashader) shares the lock.
inline PFN_vkGetInstanceProcAddr &real_instance()
{
	static PFN_vkGetInstanceProcAddr f = nullptr;
	return f;
}
inline PFN_vkGetDeviceProcAddr &real_device()
{
	static PFN_vkGetDeviceProcAddr f = nullptr;
	return f;
}

inline PFN_vkVoidFunction swap(const char *name, PFN_vkVoidFunction f)
{
	if (!f || !name)
		return f;
#define ONE(n, slot, mine) \
	if (!strcmp(name, n)) \
	{ \
		real().slot = reinterpret_cast<decltype(real().slot.load())>(f); \
		return reinterpret_cast<PFN_vkVoidFunction>(mine); \
	}
	ONE("vkCreateShaderModule", module, create_module)
	ONE("vkCreateComputePipelines", compute, create_compute)
	ONE("vkCreateGraphicsPipelines", graphics, create_graphics)
	ONE("vkCreatePipelineCache", cache, create_cache)
	ONE("vkGetPipelineCacheData", cache_data, host_one_compile::cache_data)
#undef ONE
	return f;
}

inline VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL device_proc(VkDevice d, const char *name)
{
	return swap(name, real_device()(d, name));
}

inline VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL instance_proc(VkInstance i, const char *name)
{
	PFN_vkVoidFunction f = real_instance()(i, name);
	if (f && name && !strcmp(name, "vkGetInstanceProcAddr"))
		return reinterpret_cast<PFN_vkVoidFunction>(instance_proc);
	if (f && name && !strcmp(name, "vkGetDeviceProcAddr"))
	{
		real_device() = reinterpret_cast<PFN_vkGetDeviceProcAddr>(f);
		return reinterpret_cast<PFN_vkVoidFunction>(device_proc);
	}
	return swap(name, f);
}

inline PFN_vkGetInstanceProcAddr wrap(PFN_vkGetInstanceProcAddr f)
{
	real_instance() = f;
	return instance_proc;
}
}
