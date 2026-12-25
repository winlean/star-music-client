// 鸿蒙 NAPI 桥接：把 ArkTS 的调用转发到 libkn.so 里由 Kotlin/Native 导出的 C API。
//
// 关键点：
// 1. #include "libkn_api.h" 由 Kotlin/Native 的 export(libs.compose.multiplatform.export) 生成，
//    与 libkn.so 必须来自同一次 link（publish*BinariesToHarmonyApp 已保证一起搬运）。
// 2. 初始化时必须调用 androidx_compose_ui_arkui_init(env, exports)，
//    这是 Compose UI 的 ArkUI 后端入口；漏掉会白屏。
// 3. JS 侧方法名 MainArkUIViewController 必须与 Kotlin 侧 @CName("MainArkUIViewController") 一致。
// 4. StarMediaBridge / StarMediaPickResult 组成 Kotlin ←→ ArkTS 的本地媒体选择通道：
//    ArkTS 注册 bridge 对象 → Kotlin 通过 StarMediaRequestPick 请求选择 → ArkTS 用结果回调答复。
#include "napi/native_api.h"
#include "hilog/log.h"
#include "libkn_api.h"

#include <cstdint>
#include <vector>

#define LOG_TAG "StarMusicNAPI"

static napi_env g_mediaBridgeEnv = nullptr;
static napi_ref g_mediaBridgeRef = nullptr;
static napi_env g_systemBridgeEnv = nullptr;
static napi_ref g_systemBridgeRef = nullptr;
static napi_env g_iapBridgeEnv = nullptr;
static napi_ref g_iapBridgeRef = nullptr;

// Kotlin 经由 StarSystemBridgeReady 拿到的函数指针，发出系统能力/AVSession 更新 JSON。
static void StarSystemInvoke(const char *command) {
    napi_env env = g_systemBridgeEnv;
    if (env == nullptr || g_systemBridgeRef == nullptr) {
        return;
    }
    napi_value bridge = nullptr;
    if (napi_get_reference_value(env, g_systemBridgeRef, &bridge) != napi_ok || bridge == nullptr) {
        return;
    }
    napi_value handle = nullptr;
    if (napi_get_named_property(env, bridge, "handle", &handle) != napi_ok || handle == nullptr) {
        return;
    }
    napi_value arg = nullptr;
    napi_create_string_utf8(env, command == nullptr ? "" : command, NAPI_AUTO_LENGTH, &arg);
    napi_value ignored = nullptr;
    if (napi_call_function(env, bridge, handle, 1, &arg, &ignored) != napi_ok) {
        bool pending = false;
        if (napi_is_exception_pending(env, &pending) == napi_ok && pending) {
            napi_value error = nullptr;
            napi_get_and_clear_last_exception(env, &error);
        }
    }
}

// ArkTS: StarSystemBridge(bridge) —— 注册系统能力与 AVSession 桥接对象。
static napi_value StarSystemBridgeJs(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value arg = nullptr;
    if (napi_get_cb_info(env, info, &argc, &arg, nullptr, nullptr) != napi_ok || argc < 1 || arg == nullptr) {
        return nullptr;
    }
    napi_valuetype type = napi_undefined;
    if (napi_typeof(env, arg, &type) != napi_ok || type != napi_object) {
        return nullptr;
    }
    if (g_systemBridgeRef != nullptr) {
        napi_delete_reference(env, g_systemBridgeRef);
        g_systemBridgeRef = nullptr;
    }
    if (napi_create_reference(env, arg, 1, &g_systemBridgeRef) != napi_ok) {
        g_systemBridgeRef = nullptr;
        return nullptr;
    }
    g_systemBridgeEnv = env;
    StarSystemBridgeReady(reinterpret_cast<void *>(&StarSystemInvoke));
    return nullptr;
}

// ArkTS: StarMediaSessionCommand(action, positionMs) —— 转发播控中心命令回 Kotlin。
static napi_value StarMediaSessionCommandJs(napi_env env, napi_callback_info info) {
    size_t argc = 2;
    napi_value args[2] = {nullptr, nullptr};
    if (napi_get_cb_info(env, info, &argc, args, nullptr, nullptr) != napi_ok || argc < 1) {
        return nullptr;
    }
    size_t length = 0;
    if (napi_get_value_string_utf8(env, args[0], nullptr, 0, &length) != napi_ok) {
        return nullptr;
    }
    std::vector<char> action(length + 1, '\0');
    if (napi_get_value_string_utf8(env, args[0], action.data(), action.size(), &length) != napi_ok) {
        return nullptr;
    }
    int64_t positionMs = 0;
    if (argc >= 2) {
        napi_get_value_int64(env, args[1], &positionMs);
    }
    StarMediaSessionCommand(action.data(), positionMs);
    return nullptr;
}

// ArkTS: StarFlushPendingWrites() —— 转发退后台/退出前的异步落盘请求回 Kotlin。
static napi_value StarFlushPendingWritesJs(napi_env env, napi_callback_info info) {
    StarFlushPendingWrites();
    return nullptr;
}

// ArkTS: StarOpenExternalUri(uri) —— 转发外部 viewData 音频 URI 到 Kotlin 进行临时播放。
static napi_value StarOpenExternalUriJs(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value arg = nullptr;
    if (napi_get_cb_info(env, info, &argc, &arg, nullptr, nullptr) != napi_ok || argc < 1 || arg == nullptr) {
        return nullptr;
    }
    size_t length = 0;
    if (napi_get_value_string_utf8(env, arg, nullptr, 0, &length) != napi_ok || length == 0) {
        return nullptr;
    }
    std::vector<char> uri(length + 1, '\0');
    if (napi_get_value_string_utf8(env, arg, uri.data(), uri.size(), &length) != napi_ok) {
        return nullptr;
    }
    StarOpenExternalUri(uri.data());
    return nullptr;
}

// Kotlin 经由 StarMediaBridgeReady 拿到的这个函数指针发出请求：request 是 JSON（op + 参数）。
static void StarMediaRequestPick(int32_t requestId, const char *request) {
    napi_env env = g_mediaBridgeEnv;
    if (env == nullptr || g_mediaBridgeRef == nullptr) {
        return;
    }
    napi_value bridge = nullptr;
    if (napi_get_reference_value(env, g_mediaBridgeRef, &bridge) != napi_ok || bridge == nullptr) {
        return;
    }
    napi_value handle = nullptr;
    if (napi_get_named_property(env, bridge, "handle", &handle) != napi_ok || handle == nullptr) {
        StarMediaPickResult(requestId, "{\"status\":\"failed\",\"message\":\"The local media bridge has no handle entry\"}");
        return;
    }
    napi_value args[2] = {nullptr, nullptr};
    napi_create_int32(env, requestId, &args[0]);
    napi_create_string_utf8(env, request == nullptr ? "" : request, NAPI_AUTO_LENGTH, &args[1]);
    napi_value ignored = nullptr;
    napi_status status = napi_call_function(env, bridge, handle, 2, args, &ignored);
    if (status == napi_ok) {
        return;
    }
    bool pending = false;
    if (napi_is_exception_pending(env, &pending) == napi_ok && pending) {
        napi_value error = nullptr;
        napi_get_and_clear_last_exception(env, &error);
    }
    StarMediaPickResult(requestId, "{\"status\":\"failed\",\"message\":\"Unable to reach the local media bridge\"}");
}

// ArkTS: StarMediaBridge(bridge) —— 保存可回调的对象，并把调用入口交给 Kotlin。
static napi_value StarMediaBridgeJs(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value arg = nullptr;
    if (napi_get_cb_info(env, info, &argc, &arg, nullptr, nullptr) != napi_ok || argc < 1 || arg == nullptr) {
        return nullptr;
    }
    napi_valuetype type = napi_undefined;
    if (napi_typeof(env, arg, &type) != napi_ok || type != napi_object) {
        return nullptr;
    }
    if (g_mediaBridgeRef != nullptr) {
        napi_delete_reference(env, g_mediaBridgeRef);
        g_mediaBridgeRef = nullptr;
    }
    if (napi_create_reference(env, arg, 1, &g_mediaBridgeRef) != napi_ok) {
        g_mediaBridgeRef = nullptr;
        return nullptr;
    }
    g_mediaBridgeEnv = env;
    StarMediaBridgeReady(reinterpret_cast<void *>(&StarMediaRequestPick));
    return nullptr;
}

// ArkTS: StarMediaPickResult(requestId, payloadJson) —— 把选择结果交回 Kotlin。
static napi_value StarMediaPickResultJs(napi_env env, napi_callback_info info) {
    size_t argc = 2;
    napi_value args[2] = {nullptr, nullptr};
    if (napi_get_cb_info(env, info, &argc, args, nullptr, nullptr) != napi_ok || argc < 2) {
        return nullptr;
    }
    int32_t requestId = 0;
    if (napi_get_value_int32(env, args[0], &requestId) != napi_ok) {
        return nullptr;
    }
    size_t length = 0;
    if (napi_get_value_string_utf8(env, args[1], nullptr, 0, &length) != napi_ok) {
        return nullptr;
    }
    std::vector<char> payload(length + 1, '\0');
    if (napi_get_value_string_utf8(env, args[1], payload.data(), payload.size(), &length) != napi_ok) {
        return nullptr;
    }
    StarMediaPickResult(requestId, payload.data());
    return nullptr;
}

static void StarIapInvoke(int32_t requestId, const char *request) {
    napi_env env = g_iapBridgeEnv;
    if (env == nullptr || g_iapBridgeRef == nullptr) {
        return;
    }
    napi_value bridge = nullptr;
    if (napi_get_reference_value(env, g_iapBridgeRef, &bridge) != napi_ok || bridge == nullptr) {
        return;
    }
    napi_value handle = nullptr;
    if (napi_get_named_property(env, bridge, "handle", &handle) != napi_ok || handle == nullptr) {
        StarIapResult(requestId, "{\"status\":\"failed\",\"message\":\"The IAP bridge has no handle entry\"}");
        return;
    }
    napi_value args[2] = {nullptr, nullptr};
    napi_create_int32(env, requestId, &args[0]);
    napi_create_string_utf8(env, request == nullptr ? "" : request, NAPI_AUTO_LENGTH, &args[1]);
    napi_value ignored = nullptr;
    if (napi_call_function(env, bridge, handle, 2, args, &ignored) == napi_ok) {
        return;
    }
    bool pending = false;
    if (napi_is_exception_pending(env, &pending) == napi_ok && pending) {
        napi_value error = nullptr;
        napi_get_and_clear_last_exception(env, &error);
    }
    StarIapResult(requestId, "{\"status\":\"failed\",\"message\":\"Unable to reach the IAP bridge\"}");
}

static napi_value StarIapBridgeJs(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value arg = nullptr;
    if (napi_get_cb_info(env, info, &argc, &arg, nullptr, nullptr) != napi_ok || argc < 1 || arg == nullptr) {
        return nullptr;
    }
    napi_valuetype type = napi_undefined;
    if (napi_typeof(env, arg, &type) != napi_ok || type != napi_object) {
        return nullptr;
    }
    if (g_iapBridgeRef != nullptr) {
        napi_delete_reference(env, g_iapBridgeRef);
        g_iapBridgeRef = nullptr;
    }
    if (napi_create_reference(env, arg, 1, &g_iapBridgeRef) != napi_ok) {
        g_iapBridgeRef = nullptr;
        return nullptr;
    }
    g_iapBridgeEnv = env;
    StarIapBridgeReady(reinterpret_cast<void *>(&StarIapInvoke));
    return nullptr;
}

static napi_value StarIapResultJs(napi_env env, napi_callback_info info) {
    size_t argc = 2;
    napi_value args[2] = {nullptr, nullptr};
    if (napi_get_cb_info(env, info, &argc, args, nullptr, nullptr) != napi_ok || argc < 2) {
        return nullptr;
    }
    int32_t requestId = 0;
    if (napi_get_value_int32(env, args[0], &requestId) != napi_ok) {
        return nullptr;
    }
    size_t length = 0;
    if (napi_get_value_string_utf8(env, args[1], nullptr, 0, &length) != napi_ok) {
        return nullptr;
    }
    std::vector<char> payload(length + 1, '\0');
    if (napi_get_value_string_utf8(env, args[1], payload.data(), payload.size(), &length) != napi_ok) {
        return nullptr;
    }
    StarIapResult(requestId, payload.data());
    return nullptr;
}

static napi_value MainArkUIViewControllerJs(napi_env env, napi_callback_info info) {
    // 调用 libkn.so 中导出的同名 C 函数（Kotlin @CName("MainArkUIViewController")）
    return reinterpret_cast<napi_value>(MainArkUIViewController(env));
}

EXTERN_C_START
static napi_value Init(napi_env env, napi_value exports) {
    // Compose UI ArkUI 后端初始化
    androidx_compose_ui_arkui_init(env, exports);

    napi_property_descriptor desc[] = {
            {"MainArkUIViewController", nullptr, MainArkUIViewControllerJs, nullptr, nullptr, nullptr,
             napi_default, nullptr},
            {"StarMediaBridge", nullptr, StarMediaBridgeJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarMediaPickResult", nullptr, StarMediaPickResultJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarSystemBridge", nullptr, StarSystemBridgeJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarMediaSessionCommand", nullptr, StarMediaSessionCommandJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarFlushPendingWrites", nullptr, StarFlushPendingWritesJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarOpenExternalUri", nullptr, StarOpenExternalUriJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarIapBridge", nullptr, StarIapBridgeJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarIapResult", nullptr, StarIapResultJs, nullptr, nullptr, nullptr, napi_default, nullptr},
    };
    napi_define_properties(env, exports, sizeof(desc) / sizeof(desc[0]), desc);
    return exports;
}
EXTERN_C_END

static napi_module starMusicModule = {
        .nm_version = 1,
        .nm_flags = 0,
        .nm_filename = nullptr,
        .nm_register_func = Init,
        .nm_modname = "entry",
        .nm_priv = ((void *) 0),
        .reserved = {0},
};

extern "C" __attribute__((constructor)) void RegisterStarMusicModule(void) {
    napi_module_register(&starMusicModule);
}
