import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    android {
        namespace = "com.zxhhyj.music.platform"
        compileSdk = 37
        minSdk = libs.versions.androidMinSdk.get().toInt()

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        withHostTest {}
    }

    // 浏览器端目标（sql.js 驱动）
    wasmJs { browser() }

    sourceSets {
        commonMain.dependencies {
            api(project(":core:resources"))
            api(project(":sae-core"))
            api(project(":sae-source"))
            api(compose.runtime)
            api(compose.ui)
            implementation(compose.foundation)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.io)
        }

        androidMain.dependencies {
            implementation(project(":sae-source-android"))
            implementation(project(":sae-metadata-taglib"))
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.lifecycle.service)
        }

        wasmJsMain.dependencies {
            implementation(libs.ktor.client.js)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

// 生成各平台共享的构建版本常量（与 app 构建保持同一数据源）。
// Generate the build-version constants shared by all targets.
val appBuildVersion = rootProject.extra["appBuildVersion"] as String
val appBuildVersionCode = rootProject.extra["appBuildVersionCode"] as Int

val webUiTest = providers.gradleProperty("webUiTest").map { it.toBooleanStrict() }.orElse(false)

val generateBuildInfo = tasks.register("generateBuildInfo") {
    val outputDir = layout.buildDirectory.dir("generated/buildInfo/kotlin")
    inputs.property("versionName", appBuildVersion)
    inputs.property("versionCode", appBuildVersionCode)
    inputs.property("webUiTest", webUiTest)
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("com/zxhhyj/music/platform/BuildInfo.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package com.zxhhyj.music.platform

            internal const val APP_BUILD_VERSION_NAME: String = "$appBuildVersion"
            internal const val APP_BUILD_VERSION_CODE: Int = $appBuildVersionCode
            internal const val WEB_UI_TEST: Boolean = ${webUiTest.get()}
            """.trimIndent()
        )
    }
}

kotlin.sourceSets.getByName("commonMain").kotlin.srcDir(generateBuildInfo)
