plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build/ohos"))

kotlin {
    ohosArm64 {
        compilations.getByName("main").cinterops.create("nethttp") {
            defFile = project.file("src/nativeInterop/cinterop/nethttp.def")
            includeDirs(project.file("src/nativeInterop/cinterop"))
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":sae-source"))
        }
        getByName("ohosArm64Main").kotlin.srcDir("src/ohosMain/kotlin")
    }
}
