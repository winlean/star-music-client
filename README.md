# Star Music Client

Android、Web 和 HarmonyOS 客户端。

- 共享代码：`app`、`core/*`、`feature/*`、`sae-*`
- 桥接 SDK 通过 `com.zxhhyj:star-music-sdk` 与 `com.zxhhyj:star-music-protocol` 消费 Maven 制品
- Star UI 通过 `com.zxhhyj:star-ui-*` 消费
- Web 构建：`:app-wasm:wasmJsBrowserDistribution`
- Android debug 构建：直接运行 `:app-android:assembleDebug`；FFmpeg/TagLib 原生库通过版本化 Maven 制品引入，CI 在 `verify-and-web` 任务中一并构建
- HarmonyOS 构建由 GitHub Actions 的 `verify-ohos` 和独立的 CNB 流水线分别执行。

`app-android` 的发布签名由 CI 密钥提供；仓库不包含 release keystore。

## 构建与逻辑测试

推送到 `main`、向 `main` 提交 PR 或手动运行 [CI](.github/workflows/ci.yml) 时，GitHub Actions 并行执行两项检查。[客户端发布](.github/workflows/release.yml) 也会先运行同一套检查。

- 检查架构边界，运行 JVM 主机逻辑测试，构建 Android Debug APK 和 Web 生产包。
- 检查 HarmonyOS 模块边界，编译 Kotlin/Native、ArkTS 和 C++，构建未签名的 ARM64 HAP 并校验资源、架构与桥接符号。产物 `harmonyos-arm64-unsigned` 保留 7 天。

使用 `./gradlew testAndroidHostTest` 可单独运行逻辑测试。曲库、歌单和媒体索引读写使用 JVM 版 SQLite。上传、下载、账号隔离、播放队列、歌词解析和音频处理均无需浏览器或设备模拟器。

## 许可证

本项目使用 Apache License 2.0，详见 [LICENSE](LICENSE)。
