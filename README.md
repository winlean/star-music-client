# Star Music Client

Android、Web 和 HarmonyOS 客户端。

- 共享代码：`app`、`core/*`、`feature/*`、`sae-*`
- 桥接 SDK 通过 `com.zxhhyj:star-music-sdk` 与 `com.zxhhyj:star-music-protocol` 消费 Maven 制品
- Star UI 通过 `com.zxhhyj:star-ui-*` 消费
- Web 构建：`:app-wasm:wasmJsBrowserDistribution`
- Android debug 构建：直接运行 `:app-android:assembleDebug`；FFmpeg/TagLib 原生库通过版本化 Maven 制品引入，CI 由 `build-android` job 执行
- HarmonyOS 构建：`app-ohos`（由 CNB 的 `build-ohos` job 执行）

`app-android` 的发布签名由 CI 密钥提供；仓库不包含 release keystore。

## GitHub Actions 端到端测试

### Android 和 Web 双向同步

推送到 `main`、向 `main` 提交 PR 或手动运行 [CI](.github/workflows/ci.yml) 时，`Android 15 and Web cloud sync` 在同一台 GitHub Ubuntu 运行器上启动 Chromium、Android 15 模拟器（API 35、x86_64）、Ktor 测试服务和独立的 PostgreSQL 16。每次使用空库和五个临时账号，邮件和对象存储使用内存实现。

1. Playwright 检查浏览器首屏保留隐私政策且不展示设备存储和通知权限，再登录 A，检查免费套餐，通过文件选择器上传静音 FLAC `CloudWeb`。
2. Android 登录 A，验证 `CloudWeb` 出现在曲库并从服务端删除。随后上传 `CloudAlpha` 和 `CloudBeta`，播放、切歌、暂停并逐字节核对下载文件。清空播放队列，阻断模拟器到测试服务的请求，确认离线播放使用下载文件。恢复连接后切换到 B 检查隔离，切回 A 检查恢复。
3. 原来的浏览器会话点击同步，对照 API 和界面检查曲库只剩 Android 上传的两首歌。验证浏览器收到 HTTP 206、播放进度前进且可以暂停，先取消再确认删除 `CloudBeta`，验证读屏能立即返回曲库并进入账号页。刷新页面后验证登录状态，重新同步并切换到 B 检查隔离。

### 故障恢复

同一个 CI 任务还使用三个专用账号和一段 1 MiB 的静音 WAV。代理只转发到本机测试服务，不修改操作系统的网络设置。

- 上传到 64 KiB 时分别断开连接或强制终止独立的 Chromium 进程。通过另一个 HTTP 客户端确认预占容量归零、没有新增歌曲、入站流量只计入 64 KiB，断线后可重试。
- 两个浏览器会话争抢最后 1 MiB 空间。验证上传中和上传成功后第二个会话均收到 HTTP 402 及空间不足提示。第二端自动刷新已用、剩余和预占容量，最终只有一首歌。另一个账号主动重新选择同一文件时，验证两次独立上传得到不同曲目 ID，容量和流量按两份文件计量。同一上传凭证重复提交由服务端 SDK 集成测试验证。
- 注入同步请求超时和 HTTP 500，核对错误提示、原曲库和重试结果。播放开始后中断音频响应，恢复连接并通过歌曲列表重新播放，确认能读到中断点后的数据。

测试使用 Compose 的可访问性信息定位 Web 控件，由 Chromium 向画布发送点击和键盘事件。Android 测试预设同意隐私政策和通知授权，用 ActivityResult 返回固定文件。系统文件选择器、音质和真实云存储需单独验收。原有设备用例仍覆盖 SQLite 曲库、歌单、媒体索引、语言资源、导航、主题和本地播放。

`-PwebUiTest=true` 只为联调构建启用 `http://127.0.0.1:18081`。Playwright 从本地分发目录加载页面，只放行该地址的 API 请求。常规 Web 构建在另一个任务中使用默认服务地址。协议或测试服务变动时应同步更新 [CI](.github/workflows/ci.yml) 中的 `server_ref`。

[客户端发布](.github/workflows/release.yml) 会针对当前提交重新运行完整 CI，通过后才能打包和发布。[跨端联调](.github/workflows/cloud-sync.yml) 也供服务端 CI 调用，返回实际验证过的客户端提交号，供服务端打包同一版本的 Web 播放器。

在 Actions 运行页下载 `web-android-cloud-sync` 查看 Playwright 报告和截图，下载 `android-35-device-tests` 查看设备用例报告和 logcat。两份报告保留 7 天。缺失、失败或跳过用例会导致检查失败。

### 本地复现

准备 JDK 25、Node.js 24 和一个全新的 Android 15 手机模拟器。按 [服务端 README](https://github.com/winlean/star-music-server#web-与-android-模拟器联调服务) 初始化专用空库，在另一个终端运行 `:server-native:runAndroidUiTestServer`。每轮测试都会修改曲库，重新运行前请使用新的测试库。用 `adb devices` 确认序列号。Gradle 会安装并卸载应用，请勿指定日常使用的设备。

```sh
export ANDROID_SERIAL=emulator-5554
npm --prefix e2e ci --ignore-scripts
e2e/node_modules/.bin/playwright install --only-shell chromium
./gradlew -PwebUiTest=true :app-wasm:wasmJsBrowserDistribution
npm --prefix e2e test
```

仅测试 Android 云曲库时，在全新测试环境运行 `bash .github/scripts/android-device-tests.sh`。不启动测试服务时，可以直接执行 `./gradlew --no-parallel :core:data:connectedAndroidDeviceTest :app:connectedAndroidDeviceTest :app-android:connectedDebugAndroidTest`，云曲库用例会跳过。

### HarmonyOS（可选）

[HarmonyOS emulator](.github/workflows/ohos-emulator.yml) 只在配置后运行，支持推送到 `main` 和手动选择 `main`。PR 继续在 Ubuntu 上检查 KLIB。当前 HAP 只包含 ARM64 原生库。

1. 准备隔离的 Apple Silicon Mac，使用带 `harmonyos` 标签的自托管 runner。只让可信的工作流使用它，避免将个人开发机或签名材料暴露给外部 PR。参见 [GitHub 自托管安全指南](https://docs.github.com/en/actions/reference/security/secure-use#hardening-for-self-hosted-runners)。
2. 将华为 Command Line Tools 26.0.1 安装在 `$HOME/command-line-tools`，或给 runner 设置 `DEVECO_HOME`。用该账号审阅许可、安装 ARM64 手机镜像，确认 `Emulator -imageList -deviceType phone -downloaded true` 能列出镜像。
3. 在 runner 本机将 `OHOS_SIGN_CONFIG` 指向工作目录外的调试签名配置 `sign-config.json5` 绝对路径。证书、密钥和签名配置都留在本机。
4. 在仓库 Settings → Secrets and variables → Actions → Variables 添加 `OHOS_EMULATOR_IMAGE`，值取上一步镜像的 `osVersion`，如 `HarmonyOS 7.0.0(26.0.1)`。留空时任务跳过。

工作流打包调试 HAP，创建临时实例，使用本机 HDC 端口 `15551`，核对实例名后安装应用。它检查首页加载、媒体和系统桥接注册及进程存活，保存日志和截图到 `harmonyos-startup`，退出时清理临时实例。

## 许可证

本项目使用 Apache License 2.0，详见 [LICENSE](LICENSE)。
