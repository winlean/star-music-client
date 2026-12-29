plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    // ohosMain 里用 @Serializable 描述 napi 往返的 DTO，需要序列化编译器插件
    alias(libs.plugins.kotlinSerialization)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build/ohos"))

// 与 Android 变体一致：把构建版本写进生成的 BuildInfo.kt（APP_BUILD_VERSION_NAME/CODE）。
val appBuildVersion = rootProject.extra["appBuildVersion"] as String
val appBuildVersionCode = rootProject.extra["appBuildVersionCode"] as Int
val generateBuildInfo = tasks.register("generateBuildInfo") {
    val outputDir = layout.buildDirectory.dir("generated/buildInfo/kotlin")
    inputs.property("versionName", appBuildVersion)
    inputs.property("versionCode", appBuildVersionCode)
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("com/zxhhyj/music/platform/BuildInfo.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package com.zxhhyj.music.platform

            internal const val APP_BUILD_VERSION_NAME: String = "$appBuildVersion"
            internal const val APP_BUILD_VERSION_CODE: Int = $appBuildVersionCode
            """.trimIndent()
        )
    }
}

kotlin {
    ohosArm64()
    sourceSets {
        // app-ohos disables the default hierarchy template, so link ohosMain explicitly.
        val commonMain = getByName("commonMain")
        val ohosMain = create("ohosMain") {
            dependsOn(commonMain)
        }
        getByName("ohosArm64Main").dependsOn(ohosMain)

        commonMain.kotlin.srcDir(generateBuildInfo)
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
        ohosMain.dependencies {
            implementation(project(":sae-source-ohos"))
            implementation(project(":sae-metadata-taglib"))
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
