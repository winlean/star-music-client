import com.zxhhyj.level.rules.coroutines.NoGlobalScopeRule
import com.zxhhyj.level.rules.coroutines.NoSwallowCancellationRule
import com.zxhhyj.level.rules.coroutines.NonCancellableCleanupRule
import com.zxhhyj.level.rules.safety.NoCatchThrowableRule
import com.zxhhyj.level.rules.safety.NoDivByZeroRule
import com.zxhhyj.level.rules.safety.RequireAndCheckRule
import com.zxhhyj.level.gradle.LevelExtension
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
                add("levelImplementation", libs.level.rule.noSwallowCancellation)
                add("levelImplementation", libs.level.rule.noGlobalScope)
                add("levelImplementation", libs.level.rule.noDivByZero)
                add("levelImplementation", libs.level.rule.requireAndCheck)
                add("levelImplementation", libs.level.rule.nonCancellableCleanup)
                add("levelImplementation", libs.level.rule.noCatchThrowable)
            }

            extensions.configure<LevelExtension>("level") {
                rules {
                    enable(NoSwallowCancellationRule.noSwallowCancellation)
                    enable(NoGlobalScopeRule.noGlobalScope)
                    enable(NoDivByZeroRule.noDivByZero)
                    enable(RequireAndCheckRule.requireAndCheck)
                    enable(NonCancellableCleanupRule.nonCancellableCleanup)
                    enable(NoCatchThrowableRule.noCatchThrowable)
                }
            }
        }
    }
    plugins.withId("org.jetbrains.kotlin.multiplatform") { attachLevel() }
    plugins.withId("com.android.application") { attachLevel() }
}

apply(from = "gradle/app-version.gradle.kts")

apply(from = "gradle/sae-boundaries.gradle.kts")

apply(from = "gradle/architecture-boundaries.gradle.kts")