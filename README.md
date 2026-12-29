# Star Music Client

Android、Web 和 HarmonyOS 客户端。

- 共享代码：`app`、`core/*`、`feature/*`、`sae-*`
- 桥接 SDK 通过 `com.zxhhyj:star-music-sdk` 与 `com.zxhhyj:star-music-protocol` 消费 Maven 制品
- Star UI 通过 `com.zxhhyj:star-ui-*` 消费
- Web 构建：`:app-wasm:wasmJsBrowserDistribution`
- Android debug 构建：直接运行 `:app-android:assembleDebug`；FFmpeg/TagLib 原生库通过版本化 Maven 制品引入，CI 由 `build-android` job 执行
- HarmonyOS 构建由 GitHub Actions 的 `verify-ohos` 和独立的 CNB 流水线分别执行。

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

在 Actions 运行页下载 `web-android-cloud-sync` 查看 Playwright 报告和截图，下载 `android-35-device-tests` 查看设备用例报告、logcat 和 `build/android-upgrade/` 下的安装版本、两次单独运行的升级检查结果。两份报告保留 7 天。缺失、失败或跳过用例会导致检查失败。

### 后台播放和覆盖升级

Android 托管模拟器通过 Home 键将应用切到后台，确认屏幕关闭且系统进入锁屏状态后持续检查 30 秒。测试读取媒体通知和 MediaSession 的歌曲信息，通过通知动作暂停和恢复，发送系统下一曲按键，跳到曲尾附近等待自动切歌。唤醒后检查原页面回到前台，停止播放后检查服务和通知均已移除。通知动作直接调用 PendingIntent，不点击系统界面的像素坐标。

Android 和 Oniro 设备任务分别构建固定的旧版 [d0ef77a](https://github.com/winlean/star-music-client/commit/d0ef77a8b1a44027f92332251d2bf689d86d2c3a) 与待测提交，使用测试版本号 `2000001` 和 `2000002`。旧版登录测试账号、创建歌单、修改偏好、下载歌曲并保存播放队列。强制停止旧进程后，用 `adb install -r` 或 `hdc install -r` 覆盖安装，冷启动后通过[共享断言](.github/upgrade/UpgradeState.kt)检查会话、歌单、偏好、下载字节、队列和本地播放。验证阶段不会再次登录或重建队列。

Android 使用同一调试签名，Oniro 使用未签名测试 HAP。这套检查不验证正式签名兼容性、蓝牙设备和厂商省电策略。更新旧版基线时，请同步调整两个工作流中的提交号，并确认测试代码仍能在旧版运行。

### 本地复现

准备 JDK 25、Node.js 24 和一个全新的 Android 15 手机模拟器。按 [服务端 README](https://github.com/winlean/star-music-server#web-与-android-模拟器联调服务) 初始化专用空库，在另一个终端运行 `:server-native:runAndroidUiTestServer`。每轮测试都会修改曲库，重新运行前请使用新的测试库。用 `adb devices` 确认序列号。Gradle 会安装并卸载应用，请勿指定日常使用的设备。

```sh
export ANDROID_SERIAL=emulator-5554
npm --prefix e2e ci --ignore-scripts
e2e/node_modules/.bin/playwright install --only-shell chromium
./gradlew -PwebUiTest=true :app-wasm:wasmJsBrowserDistribution
npm --prefix e2e test
```

仅测试 Android 云曲库时，在全新测试环境运行 `bash .github/scripts/android-device-tests.sh`。不启动测试服务时，可以直接执行 `./gradlew --no-parallel :core:data:connectedAndroidDeviceTest :app:connectedAndroidDeviceTest :app-android:connectedDebugAndroidTest`，云曲库用例会跳过。以上命令默认跳过锁屏和覆盖安装，这两项由 GitHub Actions 在一次性模拟器中启用。

### HarmonyOS ARM64

[CI](.github/workflows/ci.yml) 的 `verify-ohos` 在 GitHub 托管 Ubuntu 上检查模块边界、编译 KLIB，并用 Hvigor 构建未签名的调试 HAP。工具链取自 [Command Line Tools 26.0.1.450 的第三方镜像](https://github.com/ErBWs/ohos-sdk/releases/tag/26.0.1.450)，解包前按脚本中固定的 SHA-256 校验。无需配置签名密钥。

CI 从 HAP 中读取入口、ArkTS 字节码、资源及原生库，核对 ARM64 架构以及 `libentry.so` 导入和 `libkn.so` 导出的桥接符号。校验通过后可在 Actions 下载 `harmonyos-arm64-unsigned`，包含 HAP 和 SHA256SUMS，保留 7 天。构建检查不覆盖安装、启动、AVSession 或升级。

[HarmonyOS runner capabilities](.github/workflows/ohos-hosts.yml) 在该工作流文件变更或手动触发时检查 GitHub 托管 Ubuntu ARM64 和 x64 的虚拟化、架构及图形节点。手动触发时勾选 `include_macos` 可额外检查 Apple Silicon，可能需要排队。此工作流仅采集环境信息，不会启动模拟器，也不参与发布检查。

当前应用依赖 ARM64 原生库。[华为官方 Linux 模拟器](https://developer.huawei.com/consumer/en/doc/harmonyOS-Guides/ide-commandline-emulator/)还需要 KVM 和图形渲染节点。[GitHub 托管的 ARM64 macOS](https://docs.github.com/en/actions/reference/runners/github-hosted-runners#limitations-for-arm64-macos-runners) 不支持嵌套虚拟化。

### Eclipse Oniro ARM64 自动化测试

推送到 `main` 或 `ci/openharmony`、向 `main` 提交 PR 或手动运行 [Eclipse Oniro ARM64](.github/workflows/openharmony.yml) 时，GitHub 托管的 Ubuntu 运行器用 QEMU TCG 启动 [Eclipse Oniro 7.0.7 的 ARM64 手机镜像](https://github.com/eclipse-oniro4openharmony/device_board_oniro/releases/tag/v7.0.7)（基于 OpenHarmony 7）。工作流固定镜像版本和 SHA-256，无需 KVM、Mac、签名密钥或外部设备。

1. 构建任务在独立工作目录中加入[测试入口和流程](.github/openharmony/)，保留应用的 ArkTS 页面、Compose、原生库和播放器。请勿分发 `openharmony-cloud-test-hap-baseline` 或 `openharmony-cloud-test-hap-candidate`。
2. 设备任务创建独立 PostgreSQL 16 和 Ktor 测试服务，通过 HDC 反向转发连接运行器的本地端口。检查两版的安装版本号、启动进程及桥接注册，完成上述升级验证后清理测试数据。
3. [Compose 控件测试](.github/openharmony/ComposeControls.kt) 通过 `LocalSemanticsOwner` 读取合并后的语义树，复用 Android 的 `testTag`、文字和无障碍描述。使用 `SetText`、`ScrollToIndex` 和 `OnClick` 操作控件。找不到唯一可见且启用的目标时测试失败。截图仅供复查，不使用坐标或 OCR 定位。
4. 从曲库进入“更多”和账号页，登录 A，通过上传按钮选择两首静音 FLAC，返回曲库后点歌、切歌、暂停并从指定歌曲菜单下载。核对下载字节，验证 B 的空曲库、播放队列和下载隔离，再切回 A 核对两首歌和下载记录。清理时通过客户端业务接口删除云端歌曲，检查列表清空并点击退出。
5. 应用进入后台并熄屏，AVSession 控制器读取元数据和播放进度，发送暂停、播放、下一曲和跳转命令，等待曲尾自动切回首曲。唤醒后核对原进程并通过 Compose 暂停。熄屏和系统锁屏状态独立记录。
6. 在 Actions 的 `openharmony-cloud` 产物中查看安装和启动日志、`upgrade-seed.txt`、`avsession.txt`、按顺序核对的 `cloud-flow.txt` 和三张页面截图。启动或业务失败时会尝试保存系统日志和故障截图。

这项测试独立于常规 HarmonyOS 构建和发布检查。测试包预设隐私同意和本地服务地址，替换系统文件选择结果。语义动作不验证触摸命中区域、系统软键盘、华为支付、实际听感或商业版 HarmonyOS 真机行为。

## 许可证

本项目使用 Apache License 2.0，详见 [LICENSE](LICENSE)。
