# PowerVR BXM-8-256 shutdown and compilation

The two Android native stacks from 0.2.19 point to different driver calls. They share an installation path. There is no evidence that the calls overlapped. The call names come from inspection of the release binary. No matching phone was available to reproduce either crash.

## Closing a game

The strongest lead is the way the core treats an unsuccessful GPU wait as completion. This is a real error path in the source. The report has no wait results, so it cannot establish that this path caused the crash. I found no ordinary shutdown path where a pipeline worker still owns a core command pool when it is destroyed.

Line numbers below use app 235905a23 (0.2.19) and its pinned core e64f91e4. Host paths start at `app/src/main/cpp`. Core video paths start at `mupen64plus-video-paraLLEl`. The renderer and Vulkan directories are under `parallel-rdp`.

1. After the game loop, `libretro_host.cpp:3268–3281` calls the hardware context destroy callback, unloads the game, deinitializes the core and finally destroys host Vulkan resources. The host's own pool is separate and freed after another idle wait in `vk_context.cpp:1949–1970`. The reported core frames fit the core pool destructor.
2. Core `libretro/libretro.c:1985–1993` calls `parallel_deinit`, which calls `RDP::deinit` in `parallel.cpp:201–205`. In `rdp.cpp:6156–6170` the final cache save joins an outstanding periodic saver when enabled (563–581), then the texture worker stops, then the command processor, device and context are released in order. The final cache read can precede the end of compilation. It does not destroy a command pool.
3. `parallel-rdp/rdp_device.cpp:205–208,1965–1969` flushes and waits on the processor timeline. `parallel-rdp/rdp_renderer.cpp:121–130` signals stop, joins the prebuild threads and resets the compile worker. Its destructor joins the thread in `parallel-rdp/worker_thread.hpp:56–66`. These destructors finish before the device reset.
4. `vulkan/device.cpp:2206–2212,2564–2584` drains the frame, submits pending work and calls `vkDeviceWaitIdle` under the host queue lock installed in `rdp.cpp:5982–5985`. **Failure is logged and cleanup continues.** At 2609–2613 each frame runs `begin` and trims its pools. At 2946–2964 terminal timeline and fence wait results are ignored before reset. `vulkan/wait_retry.hpp:36–75` retries timeouts for about ten seconds and returns other errors immediately. A failed wait alone provides no completion evidence.
5. `vulkan/command_pool.cpp:152–178` resets used pools, resets again with release, frees buffers, clears both vectors and trims. `vulkan/device.cpp:3083–3087` calls frame begin again on destruction. `vulkan/command_pool.cpp:68–75` conditionally frees remaining buffers then destroys the pool. Two free call sites in the binary do not prove either ran twice. The normal trim leaves both vectors empty.

The same order remains in app 92d78d249 at `libretro_host.cpp:4442–4456` and `vk_context.cpp:2853–2906`, and in its core 0e3c6451 at `rdp.cpp:8340–8384`, `vulkan/device.cpp:2245–2251,2609–2651,2985–3003` and `vulkan/command_pool.cpp:68–75,152–178`.

## Proposed change for review

First record the last submit, idle and frame wait results, worker completion, pool identifier and reset/trim/destroy stages in the existing crash diagnostics. Check the result of each wait before reclaiming the frame. Stop new work on failure, propagate the error to the host and enter the device-loss path on device loss. For other errors keep pending resources alive until a successful drain or controlled session teardown. A return from the device destructor alone still runs the member destructors.

For a successful final drain, try a PowerVR-only close path that skips redundant command pool resets, individual frees and trimming, letting a single pool destruction reclaim its buffers. Preserve frame resource cleanup and normal in-play pool recycling. Test this separately from wait failures. Verify with validation enabled, immediate quit during cold compilation, repeated reopen/close and injected wait failures. If all waits succeeded, a driver cleanup defect remains plausible. No core change was made.

## Compute pipeline crash

Core 95de86c1 is in 0e3c6451. It covers the reported compute creation call **for concurrent compilation**. It serializes driver entry and cannot guarantee that a single shader will compile successfully.

- In 0e3c6451, `vulkan/device.cpp:1147` takes the context table. `vulkan/command_buffer.cpp:1282` calls its `vkCreateComputePipelines`. `vulkan/context.cpp:1764–1781` installs wrappers after loading the table. `vulkan/one_compile.hpp:66–70,94–155` defaults on for vendor 0x1010 unless overridden by `N64_VK_ONE_COMPILE`. Module, graphics, compute, cache creation and cache reads share a lock. A busy nonblocking compile can return compile-required without entering the driver.
- `parallel-rdp/rdp_renderer.cpp:8665,8918,8982,9052` limits parallel prebuilding. App 92d78d249 also wraps the Vulkan lookup passed to the core in `vk_context.cpp:332–335,363` and `one_compile.h:165–206`. Neither guard wraps pool destruction.
- Check the vendor and one-at-a-time startup logs on the affected phone and compare the two signatures separately after rollout. A compiler crash inside a serialized call, a driver-internal worker race and a shutdown failure are still possible.
