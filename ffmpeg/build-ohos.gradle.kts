plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build-gradle/ohos"))

kotlin {
    ohosArm64()
    sourceSets {
        getByName("ohosArm64Main") {
            kotlin.srcDir("src/ohosMain/kotlin")
            dependencies { implementation(project(":ffmpeg-ohos")) }
        }
    }
}
