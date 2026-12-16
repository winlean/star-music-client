import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "com.zxhhyj.music.resources"
        compileSdk = 37
        minSdk = libs.versions.androidMinSdk.get().toInt()

        // Compose resources must be packaged into the Android app.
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
        commonMain.dependencies {
            api(compose.runtime)
            api(compose.components.resources)
        }
    }
}

// 资源包名保持与迁移前一致，供 :app 与后续 feature 模块共用。
// Keep the generated resources package unchanged so :app (and future feature modules) share it.
compose.resources {
    publicResClass = true
    packageOfResClass = "com.zxhhyj.music.resources"
    generateResClass = auto
}
