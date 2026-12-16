plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    // 本模块声明了 @Serializable 类型；缺少插件时 serializer() 不会生成。
    alias(libs.plugins.kotlinSerialization)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build/ohos"))

kotlin {
    ohosArm64()
    sourceSets {
        // app-ohos disables the default hierarchy template, so link ohosMain explicitly.
        val commonMain = getByName("commonMain")
        val ohosMain = create("ohosMain") {
            dependsOn(commonMain)
        }
        getByName("ohosArm64Main").dependsOn(ohosMain)

        commonMain.dependencies {
            api(project(":core:model"))
            api(project(":core:common"))
            api(project(":core:platform"))
            api(project(":core:domain"))
            api(project(":sae-core"))
            api(project(":sae-source"))
            api(libs.star.music.protocol.ohos)
            api(libs.star.music.sdk.ohos)
            api(compose.runtime)
            implementation(libs.storm.core.ohos)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        ohosMain.dependencies {
            implementation(project(":sae-source-ohos"))
            implementation(libs.storm.driver.ohos)
            implementation(libs.androidx.sqlite.bundled)
        }
    }
}
