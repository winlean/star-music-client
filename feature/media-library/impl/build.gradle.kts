import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "com.zxhhyj.music.feature.medialibrary.impl"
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
            api(project(":feature:media-library:api"))
            api(project(":core:domain"))
            api(project(":core:data"))
            api(project(":core:navigation"))
            api(project(":core:ui"))
            api(project(":core:resources"))
            api(libs.star.ui.compose)
            api(libs.jetbrains.lifecycle.viewmodel)
            api(compose.runtime)
            api(compose.ui)
            implementation(compose.foundation)
            implementation(libs.koin.core)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
