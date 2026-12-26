plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.androidKotlinMultiplatformLibrary) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.level) apply false
}

allprojects {
    configurations.configureEach {
        resolutionStrategy.cacheChangingModulesFor(0, "seconds")
    }
}

subprojects {
    val attachLevel: () -> Unit = {
        if (!plugins.hasPlugin("com.zxhhyj.level")) {
            apply(plugin = "com.zxhhyj.level")
            dependencies {
                add("levelRule", libs.level.rule.noSwallowCancellation)
                add("levelRule", libs.level.rule.noGlobalScope)
                add("levelRule", libs.level.rule.noDivByZero)
                add("levelRule", libs.level.rule.requireAndCheck)
            }
        }
    }
    plugins.withId("org.jetbrains.kotlin.multiplatform") { attachLevel() }
    plugins.withId("com.android.application") { attachLevel() }
}

apply(from = "gradle/app-version.gradle.kts")

apply(from = "gradle/sae-boundaries.gradle.kts")

apply(from = "gradle/architecture-boundaries.gradle.kts")
