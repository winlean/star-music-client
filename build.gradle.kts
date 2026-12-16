plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.androidKotlinMultiplatformLibrary) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinSerialization) apply false
}

val appBuildVersionCode = (System.currentTimeMillis() / 60_000).toInt()
val appBuildVersion = appBuildVersionCode.toString()
extra["appBuildVersion"] = appBuildVersion
extra["appBuildVersionCode"] = appBuildVersionCode

apply(from = "gradle/sae-boundaries.gradle.kts")

apply(from = "gradle/architecture-boundaries.gradle.kts")
