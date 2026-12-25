plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build/ohos"))

kotlin {
    ohosArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":sae-source"))
        }
        getByName("ohosArm64Main") {
            kotlin.srcDir("src/ohosMain/kotlin")
            dependencies {
                api(libs.ktor.client.curl.ohos)
            }
        }
    }
}
