import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
}

// ffmpeg/build holds prebuilt native artifacts and is not a Gradle output directory.
layout.buildDirectory.set(layout.projectDirectory.dir("build-gradle"))

kotlin {
    android {
        namespace = "com.zxhhyj.ffmpeg"
        compileSdk = 37
        minSdk = libs.versions.androidMinSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withHostTest {}
    }
    sourceSets {
        androidMain.dependencies {
            implementation(project(":ffmpeg-android"))
        }
    }
}
