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
#define LOG_DOMAIN 0x0001
#define LOG_TAG "StarMusicNAPI"
#include "hilog/log.h"
#include "libkn_api.h"

#include <cstdint>
#include <vector>


// All bridge registrations, calls and callbacks run on the ArkUI JS thread.
// References belong to the registering environment, never a background worker.
struct Bridge {
    napi_env env = nullptr;
    napi_ref receiver = nullptr;
    napi_ref handle = nullptr;
    napi_ref playback = nullptr;

    void clear() {
        if (playback) napi_delete_reference(env, playback);
        if (handle) napi_delete_reference(env, handle);
        if (receiver) napi_delete_reference(env, receiver);
        receiver = handle = playback = nullptr;
        env = nullptr;
    }

    bool owns(napi_env caller, napi_value object) const {
        napi_value current = nullptr;
        bool same = false;
        return env == caller && receiver &&
            napi_get_reference_value(env, receiver, &current) == napi_ok &&
            napi_strict_equals(env, current, object, &same) == napi_ok && same;
    }

    bool bindMethod(napi_value object, const char *name, napi_ref *ref) {
        napi_value method = nullptr;
        napi_valuetype type = napi_undefined;
        return napi_get_named_property(env, object, name, &method) == napi_ok &&
            napi_typeof(env, method, &type) == napi_ok && type == napi_function &&
            napi_create_reference(env, method, 1, ref) == napi_ok;
    }

    bool bind(napi_env caller, napi_callback_info info, bool system = false) {
        size_t argc = 1;
        napi_value object = nullptr;
        if ((env && env != caller) || napi_get_cb_info(caller, info, &argc, &object, nullptr, nullptr) != napi_ok ||
            !argc || owns(caller, object)) return false;
        Bridge next;
        next.env = caller;
        if (napi_create_reference(caller, object, 1, &next.receiver) != napi_ok ||
            !next.bindMethod(object, "handle", &next.handle) ||
            (system && !next.bindMethod(object, "handlePlayback", &next.playback))) {
            next.clear();
            napi_throw_type_error(caller, nullptr, "Invalid Star Music bridge");
            return false;
        }
        clear();
        *this = next;
        return true;
    }

    template<class BuildArgs>
    int32_t call(napi_ref method, size_t argc, BuildArgs buildArgs) const {
        if (!env || !method) return 0;
        napi_env caller = env;
        napi_handle_scope scope = nullptr;
        if (napi_open_handle_scope(caller, &scope) != napi_ok) return 0;
        napi_value object = nullptr, fn = nullptr, result = nullptr, args[3] = {};
        bool ok = napi_get_reference_value(caller, receiver, &object) == napi_ok &&
            napi_get_reference_value(caller, method, &fn) == napi_ok &&
            buildArgs(caller, args) &&
            napi_call_function(caller, object, fn, argc, args, &result) == napi_ok;
        if (!ok) {
            bool pending = false;
            if (napi_is_exception_pending(caller, &pending) == napi_ok && pending) {
                napi_get_and_clear_last_exception(caller, &result);
            }
            OH_LOG_WARN(LOG_APP, "Unable to dispatch bridge call");
        }
        napi_close_handle_scope(caller, scope);
        return ok ? 1 : 0;
    }

    int32_t request(int32_t id, const int8_t *json, int32_t size) const {
        return call(handle, 2, [=](napi_env e, napi_value *args) {
            return napi_create_int32(e, id, &args[0]) == napi_ok &&
                napi_create_string_utf8(e, reinterpret_cast<const char *>(json), size, &args[1]) == napi_ok;
        });
    }
};

static Bridge media, systemBridge, iap;

// Pinned Kotlin bytes are borrowed only until the synchronous N-API call returns.
static int32_t StarSystemInvoke(const int8_t *json, int32_t size) {
    return systemBridge.call(systemBridge.handle, 1, [=](napi_env e, napi_value *args) {
        return napi_create_string_utf8(e, reinterpret_cast<const char *>(json), size, &args[0]) == napi_ok;
    });
}

static int32_t StarPlaybackInvoke(int64_t position, int32_t playing, double speed) {
    return systemBridge.call(systemBridge.playback, 3, [=](napi_env e, napi_value *args) {
        return napi_create_int64(e, position, &args[0]) == napi_ok &&
            napi_get_boolean(e, playing != 0, &args[1]) == napi_ok &&
            napi_create_double(e, speed, &args[2]) == napi_ok;
    });
}

static napi_value StarSystemBridgeJs(napi_env env, napi_callback_info info) {
    if (systemBridge.bind(env, info, true)) {
        StarSystemBridgeReady(reinterpret_cast<void *>(&StarSystemInvoke),
                              reinterpret_cast<void *>(&StarPlaybackInvoke));
    }
    return nullptr;
}

static napi_value StarSpatialAudioStatusJs(napi_env env, napi_callback_info info) {
    size_t argc = 2;
    napi_value args[2] = {};
    int32_t supported = -1, enabled = -1;
    if (napi_get_cb_info(env, info, &argc, args, nullptr, nullptr) == napi_ok && argc == 2 &&
        napi_get_value_int32(env, args[0], &supported) == napi_ok &&
        napi_get_value_int32(env, args[1], &enabled) == napi_ok) {
        StarSpatialAudioStatus(supported, enabled);
    }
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

static int32_t StarMediaRequestPick(int32_t id, const int8_t *json, int32_t size) {
    return media.request(id, json, size);
}

static napi_value StarMediaBridgeJs(napi_env env, napi_callback_info info) {
    if (media.bind(env, info)) StarMediaBridgeReady(reinterpret_cast<void *>(&StarMediaRequestPick));
    return nullptr;
}

static int32_t StarIapInvoke(int32_t id, const int8_t *json, int32_t size) {
    return iap.request(id, json, size);
}

static napi_value StarIapBridgeJs(napi_env env, napi_callback_info info) {
    if (iap.bind(env, info)) StarIapBridgeReady(reinterpret_cast<void *>(&StarIapInvoke));
    return nullptr;
}

// A disappearing page must never detach its replacement.
static napi_value StarDetachBridgeJs(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value object = nullptr;
    if (napi_get_cb_info(env, info, &argc, &object, nullptr, nullptr) != napi_ok || !argc) return nullptr;
    if (media.owns(env, object)) {
        media.clear();
        StarMediaBridgeReady(nullptr);
    } else if (iap.owns(env, object)) {
        iap.clear();
        StarIapBridgeReady(nullptr);
    } else if (systemBridge.owns(env, object)) {
        systemBridge.clear();
        StarSystemBridgeReady(nullptr, nullptr);
    }
    return nullptr;
}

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
            {"StarDetachBridge", nullptr, StarDetachBridgeJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarMediaBridge", nullptr, StarMediaBridgeJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarMediaPickResult", nullptr, StarMediaPickResultJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarSystemBridge", nullptr, StarSystemBridgeJs, nullptr, nullptr, nullptr, napi_default, nullptr},
            {"StarSpatialAudioStatus", nullptr, StarSpatialAudioStatusJs, nullptr, nullptr, nullptr, napi_default, nullptr},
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
