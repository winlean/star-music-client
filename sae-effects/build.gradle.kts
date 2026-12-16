import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
}

// SAE effects：纯 PCM DSP（效果链/均衡器/限幅/空间/交叉淡化混音）。
// 仅 android 声明；鸿蒙由 harmony 构建按目录共享源码。
// SAE effects: pure PCM DSP. Only android is declared; Harmony shares the sources by directory
// from its own build.
kotlin {
    android {
        namespace = "com.zxhhyj.sae.effects"
        compileSdk = 37
        minSdk = libs.versions.androidMinSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        withHostTest {}
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":sae-core"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
