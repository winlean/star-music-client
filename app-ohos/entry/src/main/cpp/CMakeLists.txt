# 鸿蒙 NAPI 桥接模块（由 app-ohos 的 publish*BinariesToHarmonyApp 任务同步产物）
#
# 需要提前同步的两类产物：
#   entry/src/main/cpp/include/arm64-v8a/libkn_api.h   ← Kotlin/Native export 头文件
#   entry/libs/arm64-v8a/libkn.so                       ← Compose 渲染与业务逻辑
# 以及 `entry/src/main/resources/rawfile/composeResources/<Res 包名>/...` 下的资源。
cmake_minimum_required(VERSION 3.5.0)
project(star_music)

set(NATIVERENDER_ROOT_PATH ${CMAKE_CURRENT_SOURCE_DIR})

if(DEFINED PACKAGE_FIND_FILE)
    include(${PACKAGE_FIND_FILE})
endif()

# 适配版 Compose 的 HAR（提供 compose::skikobridge 等 imported target）
set(COMPOSE_MODULE_PATH ${NATIVERENDER_ROOT_PATH}/../../../oh_modules/@cpf-kmp-cmp/compose)
list(APPEND CMAKE_PREFIX_PATH ${COMPOSE_MODULE_PATH})
find_package(compose REQUIRED CONFIG)

set(LIBKN_ABI_DIR "arm64-v8a")
include_directories(${NATIVERENDER_ROOT_PATH}/include/${LIBKN_ABI_DIR})

add_library(entry SHARED napi_init.cpp)

target_link_libraries(entry PUBLIC libace_napi.z.so)
target_link_libraries(entry PUBLIC libhilog_ndk.z.so)
target_link_libraries(entry PUBLIC librawfile.z.so)

# ★ 顺序很重要：先链接 libkn.so，再链接 HAR 里的 skikobridge
target_link_libraries(entry PUBLIC ${NATIVERENDER_ROOT_PATH}/../../../libs/${LIBKN_ABI_DIR}/libkn.so)
target_link_libraries(entry PUBLIC compose::skikobridge)

target_link_libraries(entry PUBLIC
        ${EGL-lib}
        ${GLES-lib}
        ${hilog-lib}
        ${libace-lib}
        ${libnapi-lib}
        ${libuv-lib}
        libc++_shared.so)
