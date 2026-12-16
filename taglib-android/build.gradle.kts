plugins {
    alias(libs.plugins.androidLibrary)
}

android {
    namespace = "com.zxhhyj.taglib.nativebridge"
    compileSdk = 37
    ndkVersion = "28.2.13676358"
    defaultConfig {
        minSdk = libs.versions.androidMinSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
        ndk { abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")) }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DSTAR_TAGLIB_JNI=ON", "-DANDROID_STL=c++_shared")
                targets += "taglib_bridge_jni"
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("../taglib/native/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
