import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
}

// SAE kernel：纯契约、状态机与媒体/播放模型。零项目依赖，无 Compose / Storm / Android API / Ktor。
// SAE kernel: pure contracts, state machines and media/playback models. No project dependencies,
// no Compose, Storm, Android APIs, or Ktor.
kotlin {
    android {
        namespace = "com.zxhhyj.sae.core"
        compileSdk = 37
        minSdk = libs.versions.androidMinSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withHostTest {}
    }

    // 浏览器端目标（sql.js 驱动）
    wasmJs { browser() }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.io)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
