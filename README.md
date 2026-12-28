# Star Music Client

Android、Web 和 HarmonyOS 客户端。

- 共享代码：`app`、`core/*`、`feature/*`、`sae-*`
- 桥接 SDK 通过 `com.zxhhyj:star-music-sdk` 与 `com.zxhhyj:star-music-protocol` 消费 Maven 制品
- Star UI 通过 `com.zxhhyj:star-ui-*` 消费
- Web 构建：`:app-wasm:wasmJsBrowserDistribution`
- Android debug 构建：直接运行 `:app-android:assembleDebug`；FFmpeg/TagLib 原生库通过版本化 Maven 制品引入，CI 由 `build-android` job 执行
- HarmonyOS 构建：`app-ohos`（由 CNB 的 `build-ohos` job 执行）

`app-android` 的发布签名由 CI 密钥提供；仓库不包含 release keystore。

## GitHub Actions 模拟器测试

### Android

[CI](.github/workflows/ci.yml) 在推送到 `main`、向 `main` 提交 PR 或手动运行时触发。`Build Android Debug APK` 使用 GitHub 托管的 Ubuntu 和 KVM 启动 Android 15（API 35、x86_64）。无需连接手机或配置测试账号。

设备测试覆盖 SQLite 曲库、歌单和索引、语言资源、Compose 导航和主题。`PlaybackSmokeTest` 启动主界面，用仓库内的静音 FLAC 验证元数据、播放进度、暂停、跳转和恢复。

`CloudLibraryUiTest` 通过 Compose 控件登录账号 A、上传两首带不同标题的静音 FLAC、播放、切歌、暂停和下载，并逐字节核对下载文件。随后登录 B，检查媒体库、播放队列和下载记录隔离，再切回 A 验证恢复。测试预设同意隐私政策和通知授权，用 Android ActivityResult 返回固定文件，保留应用的读取、上传和播放流程。系统文件选择器、音质和真实云存储需单独验收。

Android 任务从 CI 中指定的 `star-music-server` 提交启动 JVM 测试服务和 PostgreSQL 16，邮件与对象存储使用内存实现。协议或测试服务变动时同步更新 `Checkout the matching test server` 的 `ref`。CI 会检查云曲库用例确实执行，缺失、失败或跳过都会导致任务失败。运行页面的 `android-35-device-tests` 提供 HTML、JUnit XML 和 logcat，保留 7 天。

本地复现时请启动独立的 Android 15 手机模拟器，并按服务端 README 中的「Android 模拟器联调服务」启动全新测试库和服务。用 `adb devices` 确认序列号。Gradle 会安装并卸载应用，请勿指定日常使用的设备。

```sh
export ANDROID_SERIAL=emulator-5554
bash .github/scripts/android-device-tests.sh
```

只运行原有本地设备测试时，可直接执行 `./gradlew --no-parallel :core:data:connectedAndroidDeviceTest :app:connectedAndroidDeviceTest :app-android:connectedDebugAndroidTest`。未传入 `cloudUi=true` 时，云曲库用例跳过。

### HarmonyOS（可选）

[HarmonyOS emulator](.github/workflows/ohos-emulator.yml) 只在配置后运行，支持推送到 `main` 和手动选择 `main`。PR 继续在 Ubuntu 上检查 KLIB。当前 HAP 只包含 ARM64 原生库。

1. 准备隔离的 Apple Silicon Mac，使用带 `harmonyos` 标签的自托管 runner。只让可信的工作流使用它，避免将个人开发机或签名材料暴露给外部 PR。参见 [GitHub 自托管安全指南](https://docs.github.com/en/actions/reference/security/secure-use#hardening-for-self-hosted-runners)。
2. 将华为 Command Line Tools 26.0.1 安装在 `$HOME/command-line-tools`，或给 runner 设置 `DEVECO_HOME`。用该账号审阅许可、安装 ARM64 手机镜像，确认 `Emulator -imageList -deviceType phone -downloaded true` 能列出镜像。
3. 在 runner 本机将 `OHOS_SIGN_CONFIG` 指向工作目录外的调试签名配置 `sign-config.json5` 绝对路径。证书、密钥和签名配置都留在本机。
4. 在仓库 Settings → Secrets and variables → Actions → Variables 添加 `OHOS_EMULATOR_IMAGE`，值取上一步镜像的 `osVersion`，如 `HarmonyOS 7.0.0(26.0.1)`。留空时任务跳过。

工作流打包调试 HAP，创建临时实例，使用本机 HDC 端口 `15551`，核对实例名后安装应用。它检查首页加载、媒体和系统桥接注册及进程存活，保存日志和截图到 `harmonyos-startup`，退出时清理临时实例。

## 许可证

本项目使用 Apache License 2.0，详见 [LICENSE](LICENSE)。
