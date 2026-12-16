plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build/ohos"))

kotlin {
    ohosArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":sae-core"))
            api(libs.kotlinx.coroutines.core)
        }
    }
}
