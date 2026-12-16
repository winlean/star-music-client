plugins {
    alias(libs.plugins.androidLibrary)
}

val ffmpegLibs = rootProject.file("ffmpeg/build/android")
val ffmpegAbis = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")

android {
    namespace = "com.zxhhyj.ffmpeg.android"
    compileSdk = 37
    ndkVersion = "28.2.13676358"
    defaultConfig {
        minSdk = libs.versions.androidMinSdk.get().toInt()
        ndk { abiFilters.addAll(ffmpegAbis) }
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

androidComponents.onVariants { variant ->
    variant.sources.jniLibs?.addStaticSourceDirectory(ffmpegLibs.absolutePath)
}

val checkFfmpegAndroidLibraries = tasks.register("checkFfmpegAndroidLibraries") {
    doLast {
        val missing = ffmpegAbis.filterNot { ffmpegLibs.resolve("$it/libffmpeg_bridge_jni.so").isFile }
        check(missing.isEmpty()) {
            "Missing FFmpeg JNI libraries for $missing. Run bash ffmpeg/build-android.sh (Linux) " +
                "or bash ffmpeg/build-android-msys2.sh (Windows/MSYS2)."
        }
    }
}

tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach {
    dependsOn(checkFfmpegAndroidLibraries)
}
