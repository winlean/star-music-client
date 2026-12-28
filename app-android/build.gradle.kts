plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

// 与根构建、各平台 PlatformInfo 使用同一个构建版本。
// Use the single build version shared with the root build and PlatformInfo.
val appVersionName = rootProject.extra["appBuildVersion"] as String
val appVersionCode = rootProject.extra["appBuildVersionCode"] as Int

android {
    namespace = "com.zxhhyj.music.androidhost"
    compileSdk = 37
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.zxhhyj.music"
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidTargetSdk.get().toInt()
        versionCode = appVersionCode
        versionName = appVersionName
        testApplicationId = "com.zxhhyj.music.androidhost.test"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64"))
        }
    }

    sourceSets.getByName("androidTest").assets.directories.add("../app/src/androidHostTest/resources/audio")

    val releaseKeystore = (providers.gradleProperty("releaseKeystoreFile").orNull
        ?: providers.environmentVariable("ANDROID_RELEASE_KEYSTORE_FILE").orNull)
        ?.takeIf { it.isNotBlank() }
        ?.let { rootProject.file(it) }
        ?.takeIf { it.isFile }
    val releaseStorePassword = (providers.gradleProperty("releaseStorePassword").orNull
        ?: providers.environmentVariable("ANDROID_RELEASE_STORE_PASSWORD").orNull)
        ?.takeIf { it.isNotBlank() }
    val releaseKeyAlias = (providers.gradleProperty("releaseKeyAlias").orNull
        ?: providers.environmentVariable("ANDROID_RELEASE_KEY_ALIAS").orNull)
        ?.takeIf { it.isNotBlank() }
    val releaseKeyPassword = (providers.gradleProperty("releaseKeyPassword").orNull
        ?: providers.environmentVariable("ANDROID_RELEASE_KEY_PASSWORD").orNull)
        ?.takeIf { it.isNotBlank() }
    val hasReleaseSigning = releaseKeystore != null &&
        releaseStorePassword != null && releaseKeyAlias != null && releaseKeyPassword != null

    signingConfigs {
        // 本机沙箱无法写 ~/.android/debug.keystore.lock；debug 用仓库内副本。
        // The sandbox cannot write ~/.android/debug.keystore.lock; use the in-repo debug copy.
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
        getByName("release") {
            // 没有配置发布签名时回退到 debug，仅用于本地/验证构建；正式发布由 CI 注入签名。
            // Fall back to debug when release signing is not configured; production release uses CI secrets.
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.kotlin.test.junit)
    implementation(project(":app"))
    implementation(project(":sae-core"))
    implementation(project(":sae-sink-android"))
    implementation(libs.kotlinx.io)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.media)
    implementation(libs.androidx.activity.compose)
}

