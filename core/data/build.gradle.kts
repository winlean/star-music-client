import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    // 本模块声明了 @Serializable 的枚举/数据类；缺了插件会生成不出 serializer，Wasm 上直接失败
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    android {
        namespace = "com.zxhhyj.music.data"
        compileSdk = 37
        minSdk = libs.versions.androidMinSdk.get().toInt()

        // Compose packages assets for the device test APK.
        androidResources { enable = true }

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        withHostTest {}
        withDeviceTest {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    // 浏览器端：用 sql.js（同步 wasm）而不是 Web Worker 驱动
    wasmJs { browser() }

    sourceSets {
        commonMain.dependencies {
            api(project(":core:model"))
            api(project(":core:common"))
            api(project(":core:platform"))
            api(project(":core:domain"))
            api(project(":sae-core"))
            api(project(":sae-source"))
            api(libs.star.music.protocol)
            api(libs.star.music.sdk)
            // commonMain 的标签读写走 TagLib 适配层；wasm 上该后端的 available=false
            implementation(project(":sae-metadata-taglib"))
            api(compose.runtime)
            implementation(libs.storm.core)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }

        androidMain.dependencies {
            implementation(project(":sae-source-android"))
            implementation(project(":sae-metadata-taglib"))
            implementation(libs.storm.driver.androidx.sqlite)
            implementation(libs.androidx.sqlite.bundled)
        }

        wasmJsMain.dependencies {
            implementation(libs.storm.driver.sqljs)
        }

        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
            implementation(libs.kotlin.test.junit)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }

        // Android host test 运行在 JVM 上，需要 JVM 版 bundled SQLite 原生库才能跑真实数据库迁移测试。
        getByName("androidHostTest").dependencies {
            implementation(libs.androidx.sqlite.bundled.jvm)
        }
    }
}
