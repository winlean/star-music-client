// 按 Now in Android 的方式做分层校验：core 模块只能依赖更底层的 core 模块，不能依赖 app 或 feature。// Now in Android-style layering check: core modules may only depend on lower-level core modules, never app/feature.
val allowedCoreDependencies = mapOf(
    ":core:navigation" to emptySet<String>(),
    ":core:model" to setOf(":sae-source"),
    ":core:common" to setOf(":core:model"),
    ":core:platform" to setOf(":core:resources", ":sae-core", ":sae-source", ":sae-source-android", ":sae-source-ohos", ":sae-metadata-taglib"),
    ":core:domain" to setOf(":core:model"),
    ":core:data" to setOf(":core:model", ":core:common", ":core:platform", ":core:domain", ":sae-core", ":sae-source", ":sae-source-android", ":sae-source-ohos", ":sae-metadata-taglib"),
    ":core:resources" to emptySet<String>(),
    ":core:ui" to setOf(":core:model", ":core:data", ":core:resources"),
)

tasks.register("verifyArchitectureBoundaries") {
    group = "verification"
    description = "Verify Now in Android-style module boundaries for :core:* modules."

    doLast {
        val problems = mutableListOf<String>()

        allowedCoreDependencies.forEach { (path, allowed) ->
            val module = rootProject.findProject(path)
            if (module == null) {
                problems += "Missing architecture module: $path"
                return@forEach
            }
            module.configurations.flatMap { it.dependencies }
                .filterIsInstance<ProjectDependency>()
                .map { it.path }
                .distinct()
                .filterNot { it == path || it in allowed }
                .forEach { dependency ->
                    problems += "$path must not depend on $dependency (allowed: $allowed)"
                }
        }

        if (problems.isNotEmpty()) throw GradleException(problems.joinToString("\n"))
        logger.lifecycle("Architecture boundaries OK: ${allowedCoreDependencies.keys}")
    }
}
// Feature impl 只能依赖自己的 api、core/*、designsystem 与第三方库。// Feature impl may depend only on its own api, core/*, designsystem and third-party libraries.
val forbiddenFeatureDependencies = setOf(":app", ":app-android")

tasks.register("verifyFeatureBoundaries") {
    group = "verification"
    description = "Verify feature impl modules never depend on :app."

    doLast {
        val problems = mutableListOf<String>()
        rootProject.allprojects.filter { it.path.startsWith(":feature:") }.forEach { module ->
            module.configurations.flatMap { it.dependencies }
                .filterIsInstance<ProjectDependency>()
                .map { it.path }
                .distinct()
                .filter { it in forbiddenFeatureDependencies }
                .forEach { problems += "${module.path} must not depend on $it" }
        }
        if (problems.isNotEmpty()) throw GradleException(problems.joinToString("\n"))
        logger.lifecycle("Feature boundaries OK")
    }
}
