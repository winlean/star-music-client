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
            api(compose.runtime)
            api(libs.cpf.navigation3.runtime)
            implementation(libs.cpf.lifecycle.viewmodel.navigation3)
        }
    }
}
