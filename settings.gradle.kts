pluginManagement {
    repositories {
        val inCi = System.getenv("GITHUB_ACTIONS") == "true"
        val repoCatalog = rootDir.resolve("gradle/repositories.txt").readLines()
            .map { it.substringBefore('#').trim() }
            .filter { it.contains('=') }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        if (inCi) {
            maven(repoCatalog.getValue("winlean-level")) {
                content {
                    includeGroup("com.zxhhyj")
                    includeGroup("com.zxhhyj.level")
                }
            }
            google {
                content {
                    includeGroupByRegex("com\\.android.*")
                    includeGroupByRegex("com\\.google.*")
                    includeGroupByRegex("androidx.*")
                }
            }
            maven(repoCatalog.getValue("maven-central-google"))
            gradlePluginPortal()
            listOf("compose-dev", "jetbrains-cache").forEach { maven(repoCatalog.getValue(it)) }
        } else {
            mavenLocal()
            listOf("winlean-level", "aliyun-plugins", "aliyun-public", "aliyun-google", "compose-dev", "jetbrains-cache", "google", "zxhhyj")
                .forEach { maven(repoCatalog.getValue(it)) }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        val inCi = System.getenv("GITHUB_ACTIONS") == "true"
        val repoCatalog = rootDir.resolve("gradle/repositories.txt").readLines()
            .map { it.substringBefore('#').trim() }
            .filter { it.contains('=') }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        if (inCi) {
            google {
                content {
                    includeGroupByRegex("com\\.android.*")
                    includeGroupByRegex("com\\.google.*")
                    includeGroupByRegex("androidx.*")
                }
            }
            maven(repoCatalog.getValue("maven-central-google"))
            mavenCentral()
            listOf("winlean-maven", "winlean-level", "compose-dev", "jetbrains-cache")
                .forEach { maven(repoCatalog.getValue(it)) }
        } else {
            mavenLocal()
            listOf("winlean-maven", "winlean-level", "maven-central", "zxhhyj", "compose-dev", "jetbrains-cache", "google")
                .forEach { maven(repoCatalog.getValue(it)) }
        }
    }
}

rootProject.name = "star-music-client"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")
include(":app-android")
include(":app-wasm")
include(":core:common")
include(":core:platform")
include(":core:navigation")
include(":core:model")
include(":core:resources")
include(":core:ui")
include(":core:domain")
include(":core:data")
include(":feature:playlist:api")
include(":feature:playlist:impl")
include(":feature:browse:api")
include(":feature:browse:impl")
include(":feature:search:api")
include(":feature:search:impl")
include(":feature:media-library:api")
include(":feature:media-library:impl")
include(":sae-core")
include(":sae-source")
include(":sae-source-android")
include(":sae-source-navidrome")
include(":sae-decoder-ffmpeg")
include(":sae-metadata-taglib")
include(":sae-effects")
include(":sae-playback")
include(":sae-sink-android")
