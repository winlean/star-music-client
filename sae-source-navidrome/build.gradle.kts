import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
}

// Navidrome 来源只编进原生客户端（Android / 鸿蒙）。
// 浏览器端不提供这个来源：添加入口由已注册的 provider 描述符生成，wasm 端不注册即不出现。
// The Navidrome source is compiled into native clients only; the browser build never registers it,
// and the add-source entry is generated from registered descriptors, so it disappears on web.
kotlin {
    android {
        namespace = "com.zxhhyj.sae.source.navidrome"
        compileSdk = 37
        minSdk = libs.versions.androidMinSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withHostTest {}
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":sae-source"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
