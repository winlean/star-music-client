plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build/ohos"))

kotlin {
    ohosArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":sae-core"))
            implementation(project(":taglib"))
        }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
