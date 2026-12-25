import java.io.File

// HarmonyOS uses the forked Kotlin/Compose toolchain and independently compiles the flat modules.
// 仓库地址统一维护在 ../gradle/repositories.txt（与主工程共用），这里只列 key。
pluginManagement {
    repositories {
        val inCi = System.getenv("GITHUB_ACTIONS") == "true"
        val repoCatalog = rootDir.resolve("../gradle/repositories.txt").readLines()
            .map { it.substringBefore('#').trim() }
            .filter { it.contains('=') }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        if (inCi) {
            maven(repoCatalog.getValue("cpf-public"))
            google {
                content {
                    includeGroupByRegex("com\\.android.*")
                    includeGroupByRegex("com\\.google.*")
                    includeGroupByRegex("androidx.*")
                }
            }
            maven(repoCatalog.getValue("maven-central-google"))
            gradlePluginPortal()
            maven(repoCatalog.getValue("jetbrains-cache"))
        } else {
            listOf("cpf-public", "aliyun-plugins", "aliyun-public", "aliyun-google", "google", "jetbrains-cache")
                .forEach { maven(repoCatalog.getValue(it)) }
        }
    }
}

val localMavenRepo = providers.gradleProperty("localMavenRepo").orNull
val stagedOhosRepo = file("../build/ohos-maven")


// ---- 版本目录 ----------------
// 只有一份 gradle/libs.versions.toml；这里按 ../gradle/ohos-forks.toml 的后缀派生出鸿蒙版，
// alias 名与官方构建完全一致（libs.ktor = 3.5.1 -> 3.5.1-0.1.0-01）。
val ohosCatalogFile = rootDir.resolve("build/ohos-catalog/libs.versions.toml")
run {
    val catalogFile = rootDir.parentFile.resolve("gradle/libs.versions.toml")
    val forksFile = rootDir.parentFile.resolve("gradle/ohos-forks.toml")
    require(catalogFile.isFile) { "找不到版本目录：$catalogFile" }
    require(forksFile.isFile) { "找不到 fork 后缀表：$forksFile" }
    ohosCatalogFile.parentFile.mkdirs()
    ohosCatalogFile.writeText(deriveOhosCatalog(catalogFile, readForkSuffixes(forksFile)))
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files(ohosCatalogFile)) }
    }
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        val inCi = System.getenv("GITHUB_ACTIONS") == "true"
        if (!inCi) {
            mavenLocal()
        }
        if (localMavenRepo != null) {
            maven { url = uri(file(localMavenRepo)) }
        }
        maven {
            url = uri(stagedOhosRepo)
        }
        val repoCatalog = rootDir.resolve("../gradle/repositories.txt").readLines()
            .map { it.substringBefore('#').trim() }
            .filter { it.contains('=') }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        // cpf-public：CPF 重建的 Kotlin / CMP / lifecycle / koin 制品；cpf-inner：其余社区 ohosArm64 制品；
        // winlean-maven：storm / star-ui / sdk / taglib / ffmpeg 的 -ohos 制品。
        if (inCi) {
            maven(repoCatalog.getValue("cpf-public"))
            maven(repoCatalog.getValue("cpf-inner"))
            maven(repoCatalog.getValue("winlean-maven"))
            maven(repoCatalog.getValue("cnb-maven"))
            google {
                content {
                    includeGroupByRegex("com\\.android.*")
                    includeGroupByRegex("com\\.google.*")
                    includeGroupByRegex("androidx.*")
                }
            }
            maven(repoCatalog.getValue("maven-central-google"))
            mavenCentral()
        } else {
            listOf("cpf-public", "cpf-inner", "winlean-maven", "cnb-maven", "aliyun-public", "aliyun-google", "google", "zxhhyj")
                .forEach { maven(repoCatalog.getValue(it)) }
        }
    }
}

rootProject.name = "star_music_ohos"

// 模块路径沿用 Kotlin 的 ":" 层级写法，与 build-ohos 里的 project(":core:model") 一致。// Module paths use Kotlin-style ":" hierarchy, matching project(":core:model") in build-ohos files.
val ohosModules = mutableListOf(
    "app",
    "core:common", "core:platform", "core:navigation", "core:model", "core:domain", "core:data", "core:resources", "core:ui",
    "feature:playlist:api", "feature:playlist:impl",
    "feature:browse:api", "feature:browse:impl",
    "feature:search:api", "feature:search:impl",
    "feature:media-library:api", "feature:media-library:impl",
    "sae-core", "sae-source", "sae-source-navidrome",
    "sae-decoder-ffmpeg", "sae-metadata-taglib", "sae-effects", "sae-playback",
)
ohosModules.forEach { name ->
    val segments = name.split(':')
    // 中间层项目需要显式指定目录，否则 Gradle 会拒绝该配置。    // Intermediate projects need explicit directories, otherwise Gradle rejects configuration.
    for (i in 1 until segments.size) {
        val parent = ":" + segments.take(i).joinToString(":")
        include(parent)
        project(parent).projectDir = file("../" + segments.take(i).joinToString("/"))
    }
    include(":$name")
    project(":$name").apply {
        projectDir = file("../${segments.joinToString("/")}")
        buildFileName = "build-ohos.gradle.kts"
    }
}
listOf("sae-source-ohos", "sae-sink-ohos").forEach { name ->
    include(":$name")
    project(":$name").projectDir = file("../$name")
}

// ---- 鸿蒙版本目录派生 ----------------
// 只改 [versions] 段里登记过的条目，其余行原样保留，因此 alias 名与官方构建完全一致。
// 后缀表出现目录中不存在的版本键时直接报错，避免改名或删除依赖后悄悄失效。

/** 读取 fork 后缀表（[forks] 段）：版本键 -> 后缀，例如 ktor = "-0.1.0-01"。 */
private fun readForkSuffixes(file: File): Map<String, String> {
    val forks = LinkedHashMap<String, String>()
    var inForks = false
    file.readLines().forEachIndexed { index, raw ->
        val line = raw.substringBefore('#').trim()
        if (line.isEmpty()) return@forEachIndexed
        if (line.startsWith("[")) {
            inForks = line == "[forks]"
            return@forEachIndexed
        }
        if (!inForks) return@forEachIndexed
        val eq = line.indexOf('=')
        require(eq > 0) { "第 ${index + 1} 行不是 key = value 形式：$raw" }
        val suffix = line.substring(eq + 1).trim().removeSurrounding("\"")
        require(suffix.isNotEmpty()) { "第 ${index + 1} 行的后缀为空：$raw" }
        forks[line.substring(0, eq).trim()] = suffix
    }
    return forks
}

/** 上游版本 + 后缀，例如 3.5.1 + "-0.1.0-01" -> 3.5.1-0.1.0-01。 */
private fun deriveOhosCatalog(catalogFile: File, forks: Map<String, String>): String {
    val versionLine = Regex("""^(\s*)([\w.-]+)(\s*=\s*)"([^"]+)"(.*)$""")
    var inVersions = false
    val seenKeys = LinkedHashSet<String>()
    val derived = catalogFile.readLines().map { raw ->
        val trimmed = raw.substringBefore('#').trim()
        if (trimmed.startsWith("[")) {
            inVersions = trimmed == "[versions]"
            return@map raw
        }
        val match = if (inVersions) versionLine.matchEntire(raw) else null
        if (match == null) return@map raw
        val (indent, key, separator, upstream, tail) = match.destructured
        seenKeys += key
        val suffix = forks[key] ?: return@map raw
        "$indent$key$separator\"$upstream$suffix\"$tail"
    }
    val unknown = forks.keys - seenKeys
    require(unknown.isEmpty()) {
        "fork 后缀表里有 ${unknown.size} 个条目在版本目录的 [versions] 段中不存在：" +
            "${unknown.joinToString("、")}。改名或删除依赖后请同步后缀表。"
    }
    return derived.joinToString("\n")
}
