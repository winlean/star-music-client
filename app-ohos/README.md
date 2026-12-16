# Star Music 鸿蒙构建

在 DevEco Studio 中打开 `app-ohos`，正常使用 Run / Build Hap 即可。**不需要再手动编译或复制 `libkn.so`。**

## 构建顺序

`entry:PublishKotlinNative` 是 Hvigor 的前置任务，在 CMake、资源处理和原生库打包之前自动执行：

1. 读取当前 Hvigor buildMode（debug 或 release），调用仓库 Gradle Wrapper 的 `:publishDebugBinariesToHarmonyApp` 或 `:publishReleaseBinariesToHarmonyApp`。
2. Gradle 按自身增量规则编译、链接并发布 `libkn.so`、`libkn_api.h` 与 Compose 资源。
3. Gradle 校验发布目录中的动态库和头文件与本次链接产物逐字节一致，成功后 Hvigor 才继续打包。如果原生构建或校验失败，HAP 构建也会失败，不会回退到旧库。

根 Kotlin/Native 链接输出位于仓库的 `build/ohos-gradle/bin/ohosArm64/`，与 Hvigor 的 `app-ohos/build` 分开，避免 DevEco Clean 清除 Gradle 原生构件。Kotlin/Native 构建版本标记在原生输入变化时更新，而不是每次打包时更新，源码未变时可以复用 Gradle 既有构件。

## 命令行

完成本机 OHOS SDK、Kotlin/Native、FFmpeg 静态库及项目依赖准备后，从仓库根目录运行（Linux/MSYS2 可先 `source app-ohos/build-env.sh`）：

```sh
cd app-ohos
hvigorw assembleHap --mode module -p product=default -p module=entry@default -p buildMode=debug --no-daemon
```

将 `buildMode` 换成 `release` 即构建 Release Kotlin/Native 库和 HAP。

自动任务默认使用 DevEco 安装目录的 SDK/JBR，并复用已有的仓库 `.gradle-home` 和 `.konan`。环境变量 `DEVECO_HOME`、`DEVECO_SDK_HOME`、`OHOS_SDK_HOME`、`JAVA_HOME`、`GRADLE_USER_HOME`、`KONAN_DATA_DIR` 若已设置则优先采用。仅在依赖已全部缓存且需要离线构建时，设置 `STAR_MUSIC_OHOS_GRADLE_OFFLINE=1`。

如果只想构建/发布原生库、不打包 HAP，仍可单独运行 `gradlew -p app-ohos :publishDebugBinariesToHarmonyApp`。修改 Kotlin 后请使用完整 Run/Build Hap 安装新包；ArkTS Hot Reload 不能替换正在运行的原生动态库。
