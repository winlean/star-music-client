import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    // AGP 9 的 KMP 插件不能再与 com.android.application 共存，因此这里只声明 library 变体，由 :app-android 打包 APK。
    // Android-KMP library target: single variant, consumed by :app.
    android {
        namespace = "com.zxhhyj.music"
        compileSdk = 37
        minSdk = libs.versions.androidMinSdk.get().toInt()

        androidResources {
            enable = true
        }

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        withHostTest {}
    }

    wasmJs { browser() }

    sourceSets {
        // PCM 效果只在支持它的平台上编译。/ Compile PCM effects only for platforms that support them.
        commonMain.dependencies {
            api(project(":sae-core"))
            api(project(":sae-source"))
            implementation(project(":sae-metadata-taglib"))
            implementation(libs.star.music.protocol)
            implementation(libs.star.ui.compose)
            api(project(":core:common"))
            api(project(":core:platform"))
            api(project(":core:data"))
            api(project(":core:resources"))
            api(project(":core:ui"))
            api(project(":feature:playlist:impl"))
            api(project(":feature:browse:impl"))
            api(project(":feature:search:impl"))
            api(project(":feature:media-library:impl"))
            api(project(":core:navigation"))
            api(project(":core:model"))
            api(project(":core:domain"))
            api(libs.androidx.navigation3.runtime)
            implementation(libs.jetbrains.navigation3.ui)
            implementation(libs.jetbrains.lifecycle.viewmodel.navigation3)
            implementation(libs.jetbrains.lifecycle.viewmodel.compose)
            implementation(libs.koin.core)
            implementation(libs.storm.core)
            api(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.animation)
            api(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.coil.compose)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }

        getByName("wasmJsMain") {
            dependencies {
                // 浏览器端 Coil 需要显式网络加载器，否则 https 封面图无法解码。
                implementation(libs.coil.network.ktor3)
                implementation(libs.ktor.client.js)
            }
        }

        getByName("androidMain") {
            dependencies {
                implementation(project(":sae-source-android"))
                // Navidrome 只在原生端注册（浏览器端不提供这个来源）。 / Navidrome is native-only.
                implementation(project(":sae-source-navidrome"))
                implementation(project(":sae-decoder-ffmpeg"))
                implementation(project(":sae-playback"))
                implementation(project(":sae-effects"))
                implementation(project(":sae-sink-android"))
                implementation(libs.storm.driver.androidx.sqlite)
                implementation(libs.androidx.sqlite.bundled)
                implementation(libs.okhttp)
                implementation(libs.coil.network.okhttp)
                implementation(libs.androidx.activity.compose)
                implementation(libs.androidx.core.ktx)
                implementation(libs.androidx.lifecycle.service)
                implementation(libs.androidx.lifecycle.viewmodel.compose)
                implementation(libs.androidx.media)
                // 系统蓝牙探测在 API 36/37 上保留；音频聚焦交给 androidx.media。/ Keep the system Bluetooth probe on API 36/37; androidx.media owns the actual session.
                implementation(libs.androidx.media3.session)
                implementation(libs.ktor.client.okhttp)
            }
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

// Compose Multiplatform 资源包名与 Android applicationId 保持一致：com.zxhhyj.music.resources。

val appBuildVersion = rootProject.extra["appBuildVersion"] as String
val appBuildVersionCode = rootProject.extra["appBuildVersionCode"] as Int

// 应用版本信息：versionName 与 versionCode 由根工程统一注入，构建脚本与关于页共用。
