import java.util.Properties

// 三端（Android / Web / HarmonyOS）统一版本解析逻辑。
// Single version resolver shared by root Gradle (Android/Web) and app-ohos Gradle.
val (resolvedAppBuildVersion, resolvedAppBuildVersionCode) = run {
    val versionFile = listOf(
        rootDir.resolve("gradle/app-version.properties"),
        rootDir.parentFile.resolve("gradle/app-version.properties"),
    ).firstOrNull { it.isFile }
        ?: error("Missing gradle/app-version.properties relative to $rootDir")

    val props = Properties()
    versionFile.inputStream().use(props::load)
    val defaultVersionName = props.getProperty("versionName")?.trim()?.takeIf { it.isNotEmpty() }
        ?: error("Missing versionName in $versionFile")

    fun normalizeReleaseVersion(raw: String): String =
        raw.trim().removePrefix("client-v").removePrefix("v")

    val semverPattern =
        Regex("""^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-(alpha|beta|rc)(0[1-9]|[1-9][0-9]))?$""")

    val versionName = providers.gradleProperty("appVersionName").orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: providers.environmentVariable("APP_VERSION_NAME").orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: providers.environmentVariable("RELEASE_VERSION").orNull
            ?.let(::normalizeReleaseVersion)
            ?.takeIf { it.isNotEmpty() }
        ?: providers.environmentVariable("GITHUB_REF_NAME").orNull
            ?.takeIf { providers.environmentVariable("GITHUB_REF_TYPE").orNull == "tag" }
            ?.trim()
            ?.takeIf { it.startsWith("client-v") || it.startsWith("v") }
            ?.let(::normalizeReleaseVersion)
            ?.takeIf { semverPattern.matches(it) }
        ?: providers.environmentVariable("CNB_BRANCH").orNull
            ?.trim()
            ?.takeIf { it.startsWith("client-v") }
            ?.let(::normalizeReleaseVersion)
            ?.takeIf { semverPattern.matches(it) }
        ?: defaultVersionName

    require(Regex("""^[0-9A-Za-z._+-]+$""").matches(versionName)) {
        "Invalid app version name: $versionName"
    }

    val rawCode = providers.gradleProperty("appVersionCode").orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: providers.environmentVariable("APP_VERSION_CODE").orNull?.trim()?.takeIf { it.isNotEmpty() }
    val versionCode = if (rawCode != null) {
        rawCode.toIntOrNull()?.takeIf { it > 0 }
            ?: error("Invalid appVersionCode / APP_VERSION_CODE: $rawCode")
    } else {
        (System.currentTimeMillis() / 60_000).toInt()
    }

    versionName to versionCode
}

extra["appBuildVersion"] = resolvedAppBuildVersion
extra["appBuildVersionCode"] = resolvedAppBuildVersionCode
