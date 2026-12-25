import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.Usage
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization) apply false
}

// Hvigor clean removes app-ohos/build. Keep the Gradle linker output outside that tree.
layout.buildDirectory.set(layout.projectDirectory.dir("../build/ohos-gradle"))
apply(from = "../gradle/app-version.gradle.kts")
// CPF Compose 插件的 ohos 渲染后端元数据解析使用 project.repositories（根工程），
// 因此在根工程显式声明 CPF 仓库，避免 detachedConfiguration 回落到无 CPF 的默认仓库。
// The CPF Compose plugin resolves ohos render-backend metadata via root project repositories.
// 地址统一取自 ../gradle/repositories.txt。
val repoCatalog = rootDir.resolve("../gradle/repositories.txt").readLines()
    .map { it.substringBefore('#').trim() }
    .filter { it.contains('=') }
    .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
allprojects {
    val inCi = System.getenv("GITHUB_ACTIONS") == "true"
    repositories {
        if (!inCi) {
            mavenLocal()
        }
        providers.gradleProperty("localMavenRepo").orNull?.let { maven(rootProject.file(it)) }
        maven(rootProject.file("../build/ohos-maven"))
        if (inCi) {
            listOf("cpf-public", "cpf-inner", "winlean-maven", "cnb-maven", "maven-central-google")
                .forEach { maven(repoCatalog.getValue(it)) }
            mavenCentral()
        } else {
            listOf("cpf-public", "cpf-inner", "winlean-maven", "cnb-maven", "aliyun-public", "aliyun-google", "google", "zxhhyj")
                .forEach { maven(repoCatalog.getValue(it)) }
        }
    }
}

// Star UI 的 Compose 资源随 OHOS Maven 制品发布（资源变体 usage=kotlin-multiplatformresources）。
// 这里显式解析该变体，把 rawfile 资源同步进 HAP；Android / JVM / wasmJs 仍直接使用 star-ui 源码。
val starUiHarmonyResources by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
    isTransitive = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, "kotlin-multiplatformresources"))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category::class.java, Category.LIBRARY))
        attribute(
            LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE,
            objects.named(LibraryElements::class.java, "kotlin-multiplatformresources"),
        )
        attribute(Attribute.of("org.jetbrains.kotlin.platform.type", String::class.java), "native")
        attribute(Attribute.of("org.jetbrains.kotlin.native.target", String::class.java), "ohos_arm64")
        attribute(Attribute.of("org.gradle.jvm.environment", String::class.java), "non-jvm")
    }
}
dependencies {
    add(starUiHarmonyResources.name, libs.star.ui.compose.ohos)
}

val rendererBackend = providers.gradleProperty("rendererBackend").getOrElse("skia")
val skikoVersion = libs.versions.skiko.get()
if (rendererBackend == "skia") {
    // Coil and Compose both request the API-only Skiko variant; the skia backend needs the full archive.
    allprojects {
        configurations.configureEach {
            resolutionStrategy.dependencySubstitution {
                substitute(module("org.jetbrains.skiko:skiko-ohosarm64-api"))
                    .using(module("org.jetbrains.skiko:skiko-ohosarm64:$skikoVersion"))
            }
        }
    }
}

kotlin {
    ohosArm64 {
        compilerOptions {
            optIn.add("kotlin.time.ExperimentalTime")
            freeCompilerArgs.add("-XXLanguage:+ExplicitBackingFields")
        }
        binaries.sharedLib {
            baseName = "kn"
            export(libs.compose.multiplatform.export)
            // 新版 fork 的 sharedLib 不再链接 Scrt1.o，因此不需要旧工具链时代的
            // --entry=0 + version-script 规避（那两个做法会因为没有 _start 而报错）。
            // The new fork no longer links Scrt1.o for shared libraries, so the old
            // entry/version-script workaround is unnecessary and now fails outright.
            linkerOpts("-lz", "-lEGL", "-lGLESv2", "-lohresmgr")
            if (rendererBackend == "fusion-renderer") {
                linkerOpts(
                    "-lnative_drawing", "-limage_source", "-lpixelmap", "-lpixelmap_ndk.z",
                    "-lnative_window", "-lace_napi.z", "-lhilog_ndk.z", "-lhitrace_ndk.z",
                    "-luv", "-lunwind", "-licu",
                )
            }
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(project(":app"))
            api(libs.compose.multiplatform.export)
        }
    }
}

subprojects {
    plugins.withId("org.jetbrains.kotlin.multiplatform") {
        extensions.configure<KotlinMultiplatformExtension> {
            targets.withType<KotlinNativeTarget>().configureEach {
                compilerOptions {
                    optIn.add("kotlin.time.ExperimentalTime")
                    freeCompilerArgs.add("-XXLanguage:+ExplicitBackingFields")
                }
            }
        }
    }
}

val harmonyAppDir = providers.gradleProperty("harmonyAppPath").orNull?.let(::file) ?: projectDir
val publishStarUiHarmonyResources = tasks.register<Copy>("publishStarUiHarmonyResources") {
    val resourceFiles = starUiHarmonyResources
    inputs.files(resourceFiles)
    from({ resourceFiles.files.map { zipTree(it) } })
    into(harmonyAppDir.resolve("entry/src/main/resources/rawfile"))
}
listOf("debug", "release").forEach { type ->
    val variant = type.replaceFirstChar { it.uppercaseChar() }
    val publishHeader = tasks.register<Copy>("publish${variant}HarmonyHeader") {
        dependsOn("link${variant}SharedOhosArm64")
        from(layout.buildDirectory.file("bin/ohosArm64/${type}Shared/libkn_api.h"))
        into(harmonyAppDir.resolve("entry/src/main/cpp/include/arm64-v8a"))
    }
    val publishLibrary = tasks.register<Copy>("publish${variant}HarmonyLibrary") {
        dependsOn("link${variant}SharedOhosArm64")
        from(layout.buildDirectory.file("bin/ohosArm64/${type}Shared/libkn.so"))
        into(harmonyAppDir.resolve("entry/libs/arm64-v8a"))
    }
    val publishResources = listOf(
        Triple("App", ":core:resources", "com.zxhhyj.music.resources"),
    ).map { (taskName, module, resourcePackage) ->
        tasks.register<Sync>("publish${variant}${taskName}HarmonyResources") {
            dependsOn("$module:prepareComposeResourcesTaskForCommonMain")
            from(project(module).layout.buildDirectory.dir("generated/compose/resourceGenerator/preparedResources/commonMain/composeResources"))
            into(harmonyAppDir.resolve("entry/src/main/resources/rawfile/composeResources/$resourcePackage"))
        }
    }
    val verify = tasks.register("verify${variant}HarmonyBinaries") {
        dependsOn(publishHeader, publishLibrary, publishResources, publishStarUiHarmonyResources)
        doLast {
            // A Copy task may be up-to-date, but the HAP must never consume an old or wrong-variant library.
            val linked = layout.buildDirectory.dir("bin/ohosArm64/${type}Shared").get().asFile
            val artifacts = listOf(
                linked.resolve("libkn.so") to harmonyAppDir.resolve("entry/libs/arm64-v8a/libkn.so"),
                linked.resolve("libkn_api.h") to harmonyAppDir.resolve("entry/src/main/cpp/include/arm64-v8a/libkn_api.h"),
            )
            for ((source, published) in artifacts) {
                check(source.isFile && published.isFile && source.readBytes().contentEquals(published.readBytes())) {
                    "Harmony $type artifact is missing or stale: $published (expected $source)"
                }
            }
            logger.lifecycle("Verified Harmony $type Kotlin/Native library and header match their sources.")
        }
    }
    tasks.register("publish${variant}BinariesToHarmonyApp") {
        group = "harmony"
        dependsOn(verify)
    }
}

tasks.register("publishBinariesToHarmonyApp") {
    group = "harmony"
    dependsOn("publishDebugBinariesToHarmonyApp")
}



apply(from = "../gradle/sae-boundaries.gradle.kts")
apply(from = "../gradle/architecture-boundaries.gradle.kts")
