plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build/ohos"))

kotlin {
    ohosArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":sae-core"))
            implementation(project(":ffmpeg"))
        }
        getByName("ohosArm64Main").kotlin.srcDir("src/ohosMain/kotlin")
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
