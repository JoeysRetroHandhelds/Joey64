cmake_minimum_required(VERSION 3.22)
project(joey64host C CXX)

add_library(joey64host SHARED
    libretro_host.cpp
    egl_context.cpp
    audio_out.cpp
    perf_hint.cpp
    gpu_clock_pin.cpp
    gpu_clock_boost.cpp
    gpu_counters.cpp
    thermal.cpp
    joeylog.cpp
    vk_context.cpp
    vk_post.cpp
    vk_look.cpp
    vk_sharp.cpp
    vk_hdr.cpp
    libra.cpp
    host_events.cpp
    rewind_test.cpp
    rewind.cpp
    state_ring.cpp
    achievements.cpp
    netplay_server.cpp
    upnp.cpp
    texpack_build.cpp
    hitch_monitor.cpp
    vru.cpp)

add_subdirectory(third_party/libadrenotools)

# rcheevos v12.5.0 (MIT, RetroAchievements; copied from RAOfflineProxy's third_party/rcheevos, commit
# 1433173). Without its hashing code (rhash) except md5.c: the host hashes the ROM it already holds.
set(RC third_party/rcheevos)
file(GLOB RC_SOURCES ${RC}/src/*.c ${RC}/src/rapi/*.c ${RC}/src/rcheevos/*.c)
list(FILTER RC_SOURCES EXCLUDE REGEX "rc_client_external\.c$")
add_library(rcheevos STATIC ${RC_SOURCES} ${RC}/src/rhash/md5.c)
target_include_directories(rcheevos PUBLIC ${RC}/include ${RC}/src)
target_compile_definitions(rcheevos PUBLIC RC_DISABLE_LUA)
target_compile_options(rcheevos PRIVATE -O2 -w)

# miniupnpc 2.3.5 (BSD-3-Clause; third_party/miniupnpc/README.joey64): opens a netplay room's port on the router.
set(MU third_party/miniupnpc)
add_library(miniupnpc STATIC
    ${MU}/src/igd_desc_parse.c ${MU}/src/miniupnpc.c ${MU}/src/minixml.c ${MU}/src/minisoap.c
    ${MU}/src/minissdpc.c ${MU}/src/miniwget.c ${MU}/src/upnpcommands.c ${MU}/src/upnpdev.c
    ${MU}/src/upnpreplyparse.c ${MU}/src/upnperrors.c ${MU}/src/connecthostport.c
    ${MU}/src/portlistingparse.c ${MU}/src/receivedata.c ${MU}/src/addr_is_reserved.c)
target_include_directories(miniupnpc PUBLIC ${MU}/include PRIVATE ${MU}/src)
target_compile_definitions(miniupnpc PUBLIC MINIUPNP_STATICLIB
    PRIVATE MINIUPNPC_SET_SOCKET_TIMEOUT MINIUPNPC_GET_SRC_ADDR _BSD_SOURCE _DEFAULT_SOURCE _XOPEN_SOURCE=600)
target_compile_options(miniupnpc PRIVATE -O2 -w)

# libnatpmp (BSD-3-Clause; third_party/libnatpmp/README.joey64): the same for routers that speak NAT-PMP, not UPnP.
set(NP third_party/libnatpmp)
add_library(natpmp STATIC ${NP}/natpmp.c ${NP}/getgateway.c)
target_include_directories(natpmp PUBLIC ${NP})
target_compile_definitions(natpmp PUBLIC NATPMP_STATICLIB ENABLE_STRNATPMPERR)
target_compile_options(natpmp PRIVATE -O2 -w)

target_include_directories(joey64host PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_link_libraries(joey64host android jnigraphics log EGL GLESv3 aaudio dl adrenotools rcheevos miniupnpc natpmp z)

# Interpolation (Settings > Video): every build type has it, as its rows are in every build.
if(ANDROID_ABI STREQUAL "arm64-v8a")
    add_subdirectory(framegen/dxbc)
    target_sources(joey64host PRIVATE framegen/lsfg_dll.cpp framegen/lsfg_dxbc.cpp framegen/player_modules.cpp
        framegen/lsfg_alpha.cpp framegen/lsfg_beta.cpp framegen/lsfg_gamma.cpp framegen/lsfg_delta.cpp
        framegen/lsfg_mipmaps.cpp framegen/lsfg_generate.cpp framegen/lsfg_chain.cpp framegen/lsfg_common.cpp
        framegen/lsfg_shaders.cpp framegen/lsfg_vkd.cpp framegen/session.cpp)
    target_link_libraries(joey64host dxbc)
    target_compile_definitions(joey64host PRIVATE JOEY64_LS_PILOT=1)
endif()
# Optimized even in debug builds (the only kind so far): at -O0 the host's audio resampler and
# ring took 4-7% of all CPU on the Retroid Flip.
target_compile_options(joey64host PRIVATE -O2)

# 7z reading for the library scan (sevenz_jni.c): 7-Zip's C decoder, LZMA SDK 26.06 (public domain). Its own small
# library, loaded by the launcher without the host. -O2 in debug builds too: the scan's speed is the point.
set(LZ ${CMAKE_CURRENT_SOURCE_DIR}/third_party/lzma-sdk)
add_library(joey64sevenz SHARED sevenz_jni.c
    ${LZ}/7zAlloc.c ${LZ}/7zArcIn.c ${LZ}/7zBuf.c ${LZ}/7zCrc.c ${LZ}/7zCrcOpt.c ${LZ}/7zDec.c ${LZ}/7zStream.c
    ${LZ}/Bcj2.c ${LZ}/Bra.c ${LZ}/Bra86.c ${LZ}/BraIA64.c ${LZ}/CpuArch.c ${LZ}/Delta.c ${LZ}/Lzma2Dec.c ${LZ}/LzmaDec.c
    ${LZ}/Ppmd7.c ${LZ}/Ppmd7Dec.c)
target_include_directories(joey64sevenz PRIVATE ${LZ})
target_compile_definitions(joey64sevenz PRIVATE Z7_PPMD_SUPPORT)
target_compile_options(joey64sevenz PRIVATE -O2 -w)
target_link_libraries(joey64sevenz log)
