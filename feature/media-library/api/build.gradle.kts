import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
}

kotlin {
    android {
        namespace = "com.zxhhyj.music.feature.medialibrary.api"
        compileSdk = 37
        minSdk = libs.versions.androidMinSdk.get().toInt()

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        withHostTest {}
    }

    wasmJs { browser() }

    sourceSets {
        commonMain.dependencies {
            api(project(":core:model"))
        }
    }
}
