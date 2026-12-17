# Star Music Client

Android、Web 和 HarmonyOS 客户端。

- 共享代码：`app`、`core/*`、`feature/*`、`sae-*`
- 桥接 SDK 通过 `com.zxhhyj:star-music-sdk` 与 `com.zxhhyj:star-music-protocol` 消费 Maven 制品
- Star UI 通过 `com.zxhhyj:star-ui-*` 消费
- Web 构建：`:app-wasm:wasmJsBrowserDistribution`
- Android debug 构建：直接运行 `:app-android:assembleDebug`；FFmpeg/TagLib 原生库通过版本化 Maven 制品引入，CI 由 `build-android` job 执行
- HarmonyOS 构建：`app-ohos`（由 CNB 的 `build-ohos` job 执行）

`app-android` 的发布签名由 CI 密钥提供；仓库不包含 release keystore。

## 许可证

本项目使用 Apache License 2.0，详见 [LICENSE](LICENSE)。
