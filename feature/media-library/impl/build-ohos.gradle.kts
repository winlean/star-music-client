plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

layout.buildDirectory.set(layout.projectDirectory.dir("build/ohos"))

kotlin {
    ohosArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":feature:media-library:api"))
            api(project(":core:domain"))
            api(project(":core:data"))
            api(project(":core:navigation"))
            api(project(":core:ui"))
            api(project(":core:resources"))
            api(libs.star.ui.compose.ohos)
            api(libs.cpf.lifecycle.viewmodel)
            api(compose.runtime)
            api(compose.ui)
            implementation(compose.foundation)
            implementation(libs.cpf.koin.core)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
