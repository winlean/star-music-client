plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

val nativeSource = project.file("../ffmpeg")
val nativePrefix = nativeSource.resolve("build/ohos/arm64-v8a")
val libraryDir = nativePrefix.resolve("lib")
val nativeLibraries = listOf(
    "libffmpeg_bridge_ohos.a", "libavformat.a", "libavcodec.a", "libswresample.a", "libavutil.a",
    "libclang_rt.builtins.a",
).map(libraryDir::resolve)

val checkFfmpegOhosLibraries = tasks.register("checkFfmpegOhosLibraries") {
    doLast {
        val missing = nativeLibraries.filterNot { it.isFile }
        check(missing.isEmpty()) {
            "Missing OHOS FFmpeg libraries: $missing. Run bash ffmpeg/build-ohos.sh with OHOS_NDK " +
                "on Linux or MSYS2, or set OHOS_LLVM and OHOS_SYSROOT to the extracted Kotlin/Native " +
                "OHOS toolchain and sysroot directories before running the script in MSYS2 bash."
        }
    }
}

val bridgeHeaders = layout.buildDirectory.dir("generated/cinterop/headers")
val prepareFfmpegOhosHeaders = tasks.register<Copy>("prepareFfmpegOhosHeaders") {
    from(nativeSource.resolve("ffmpeg_bridge_ohos.h"))
    into(bridgeHeaders)
}

kotlin {
    ohosArm64 {
        compilations.getByName("main").cinterops.create("ffmpeg_bridge") {
            defFile = project.file("src/nativeInterop/cinterop/ffmpeg_bridge.def")
            includeDirs(bridgeHeaders.get().asFile)
            extraOpts("-libraryPath", libraryDir.absolutePath)
        }
    }
}

tasks.named("cinteropFfmpeg_bridgeOhosArm64") {
    dependsOn(checkFfmpegOhosLibraries, prepareFfmpegOhosHeaders)
    inputs.files(nativeLibraries)
}
