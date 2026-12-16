val allowedDependencies = mapOf(
    ":sae-core" to emptySet<String>(),
    ":sae-source" to setOf(":sae-core"),
    ":sae-source-android" to setOf(":sae-core", ":sae-source"),
    ":sae-source-ohos" to setOf(":sae-core", ":sae-source"),
    ":sae-source-navidrome" to setOf(":sae-core", ":sae-source"),
    ":sae-decoder-ffmpeg" to setOf(":sae-core", ":ffmpeg"),
    ":sae-metadata-taglib" to setOf(":sae-core", ":taglib"),
    ":sae-effects" to setOf(":sae-core"),
    ":sae-playback" to setOf(":sae-core"),
    ":sae-sink-android" to setOf(":sae-core"),
    ":sae-sink-ohos" to setOf(":sae-core"),
    ":ffmpeg" to setOf(":ffmpeg-android", ":ffmpeg-ohos"),
    ":ffmpeg-android" to emptySet<String>(),
    ":ffmpeg-ohos" to emptySet<String>(),
    ":taglib" to setOf(":taglib-android", ":taglib-ohos"),
    ":taglib-android" to emptySet<String>(),
    ":taglib-ohos" to emptySet<String>(),
)

tasks.register("verifySaeBoundaries") {
    group = "verification"
    description = "Verify the SAE and raw audio library dependency graph."
    doLast {
        val problems = mutableListOf<String>()
        val suffix = if (rootProject.findProject(":app-android") != null) "-android" else "-ohos"
        val expected = allowedDependencies.filterKeys { path ->
            (!path.endsWith("-android") && !path.endsWith("-ohos")) || path.endsWith(suffix)
        }
        expected.forEach { (path, allowed) ->
            val component = rootProject.findProject(path)
            if (component == null) {
                problems += "Missing audio library: $path"
                return@forEach
            }
            val dependencies = component.configurations.flatMap { it.dependencies }
            dependencies.filterIsInstance<ProjectDependency>().map { it.path }.distinct()
                .filterNot { it == path || it in allowed }.forEach {
                    problems += "$path declares unexpected project dependency: $it (allowed: $allowed)"
                }
            if (component.pluginManager.hasPlugin("org.jetbrains.compose") ||
                component.pluginManager.hasPlugin("org.jetbrains.kotlin.plugin.compose")) {
                problems += "$path must not install Compose"
            }
            dependencies.filterIsInstance<ExternalModuleDependency>()
                .distinctBy { "${it.group}:${it.name}" }.forEach { dependency ->
                    val group = dependency.group.orEmpty()
                    val name = dependency.name.lowercase()
                    if (group.startsWith("androidx.compose") || group.startsWith("org.jetbrains.compose") ||
                        name.startsWith("storm-") || name.startsWith("mandysa-")) {
                        problems += "$path declares application/UI dependency $group:$name"
                    }
                    if (path == ":sae-core" && (group == "io.ktor" || group.startsWith("com.squareup.okhttp") || group.startsWith("androidx."))) {
                        problems += "$path must remain platform-independent: $group:$name"
                    }
                }
            if (path.startsWith(":sae-")) {
                component.fileTree("src") { include("**/*.kt") }.files.forEach { source ->
                    val packageLine = source.useLines { lines -> lines.firstOrNull { it.startsWith("package ") } }
                    if (packageLine?.startsWith("package com.zxhhyj.sae.") != true) {
                        problems += "$path contains a non-SAE package: ${source.relativeTo(component.projectDir)}"
                    }
                }
            }
            val declarations = component.buildFile.readLines().map { it.substringBefore("//") }.joinToString("\n")
            if (declarations.contains("../app/", ignoreCase = true) || declarations.contains("\"app/", ignoreCase = true)) {
                problems += "$path references application source paths"
            }
        }
        if (problems.isNotEmpty()) throw GradleException(problems.joinToString("\n"))
        logger.lifecycle("Audio library boundaries OK: ${expected.keys}")
    }
}
