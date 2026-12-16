import java.util.Properties
import org.gradle.api.tasks.Exec

plugins {
    alias(libs.plugins.kotlinMultiplatform)
}

val nativeSource = project.file("../taglib/native")
val nativeOutput = layout.buildDirectory.dir("native/ohosArm64")
val hostOs = System.getProperty("os.name").lowercase()
val hostArch = System.getProperty("os.arch").lowercase()
val isWindowsHost = hostOs.startsWith("windows")
val isLinuxHost = hostOs.startsWith("linux")
val isX64Host = hostArch in listOf("amd64", "x86_64")
val isArmHost = hostArch in listOf("aarch64", "arm64")
val (hostKey, hostDistribution) = when {
    isWindowsHost && isX64Host -> "mingw_x64" to "windows-x86_64"
    isLinuxHost && isX64Host -> "linux_x64" to "linux-x86_64"
    isLinuxHost && isArmHost -> "linux_aarch64" to "linux-aarch64"
    else -> error("Unsupported Harmony TagLib build host: $hostOs $hostArch (Windows x64 or Linux x64/arm64 required)")
}
val executableSuffix = if (isWindowsHost) ".exe" else ""
val repositoryKonan = rootProject.file("../.konan")
val konanData = providers.environmentVariable("KONAN_DATA_DIR").orNull?.let(::File)
    ?: repositoryKonan.takeIf { it.isDirectory }
    ?: File(System.getProperty("user.home"), ".konan")
val konanHome = providers.gradleProperty("harmonyKonanHome").orNull
    ?: providers.gradleProperty("kotlin.native.home").orNull
    ?: File(konanData, "kotlin-native-prebuilt-$hostDistribution-${libs.versions.kotlin.get()}").absolutePath
val konanPropertiesFile = File(konanHome, "konan/konan.properties")
val konanProperties = Properties().apply {
    if (konanPropertiesFile.isFile) konanPropertiesFile.inputStream().use { load(it) }
}
fun konanDependency(property: String): File? = konanProperties.getProperty(property)?.let { value ->
    File(value).let { if (it.isAbsolute) it else konanData.resolve("dependencies/$value") }
}
// OHOS 目标必须用 llvmOhos.<host> 这套目标 LLVM；llvm.<host>.user 是宿主默认工具链，
// 在新 fork 里已换成通用 llvm-21，缺少 clang/llvm-ranlib。
// The OHOS target must use llvmOhos.<host>; llvm.<host>.user now points at the generic
// host toolchain, which lacks the cross tools.
val llvmDirectory = providers.gradleProperty("taglib.ohosLlvm").orNull?.let(::File)
    ?: konanDependency("llvmOhos.$hostKey")
    ?: konanDependency("llvm.$hostKey.user")
val sysrootDirectory = providers.gradleProperty("taglib.ohosSysroot").orNull?.let(::File)
    ?: konanDependency("targetSysRoot.ohos_arm64")
val sdkDirectories = listOfNotNull(
    providers.environmentVariable("ANDROID_HOME").orNull?.let(::File),
    providers.environmentVariable("ANDROID_SDK_ROOT").orNull?.let(::File),
    if (isWindowsHost) providers.environmentVariable("LOCALAPPDATA").orNull?.let { File(it, "Android/Sdk") } else null,
    File(System.getProperty("user.home"), "Android/Sdk"),
)
val sdkCmakeBins = listOfNotNull(
    providers.environmentVariable("OHOS_SDK_HOME").orNull?.let { File(it, "native/build-tools/cmake/bin") },
) + sdkDirectories.flatMap { sdk ->
    sdk.resolve("cmake").listFiles().orEmpty().sortedByDescending { it.name }.map { it.resolve("bin") }
}
val sdkCmakeBin = sdkCmakeBins.firstOrNull {
    it.resolve("cmake$executableSuffix").isFile && it.resolve("ninja$executableSuffix").isFile
}
fun resolveExecutable(command: String): File? {
    val names = if (isWindowsHost && !command.endsWith(".exe", ignoreCase = true)) {
        listOf(command, "$command.exe")
    } else listOf(command)
    val candidates = names.map(::File) + if (File(command).parent == null) {
        providers.environmentVariable("PATH").orNull.orEmpty().split(File.pathSeparatorChar)
            .filter { it.isNotBlank() }
            .flatMap { directory -> names.map { File(directory, it) } }
    } else emptyList()
    return candidates.firstOrNull { it.isFile && it.canExecute() }?.absoluteFile
}
val cmakeCommand = providers.gradleProperty("taglib.cmake").orNull
    ?: sdkCmakeBin?.resolve("cmake$executableSuffix")?.absolutePath
    ?: "cmake$executableSuffix"
val ninjaCommand = providers.gradleProperty("taglib.ninja").orNull
    ?: sdkCmakeBin?.resolve("ninja$executableSuffix")?.absolutePath
    ?: "ninja$executableSuffix"
val cmakeExecutable = resolveExecutable(cmakeCommand)
val ninjaExecutable = resolveExecutable(ninjaCommand)
val nativeInputs = fileTree(nativeSource) {
    include("**/*.cpp", "**/*.c", "**/*.h", "**/*.hpp", "**/*.cmake", "**/CMakeLists.txt")
}

// 使用与独立 Harmony 编译器相同的 LLVM/sysroot，绝不链接系统 TagLib。 / Use the standalone Harmony compiler's LLVM/sysroot, never the host system TagLib.
val configureTagLibOhos = tasks.register<Exec>("configureTagLibOhos") {
    val cmake = checkNotNull(cmakeExecutable) { "CMake executable not found: $cmakeCommand (set -Ptaglib.cmake)" }
    val ninja = checkNotNull(ninjaExecutable) { "Ninja executable not found: $ninjaCommand (set -Ptaglib.ninja)" }
    val llvm = checkNotNull(llvmDirectory) {
        "Missing llvm.$hostKey.user in $konanPropertiesFile (set -Ptaglib.ohosLlvm)"
    }.absoluteFile
    val sysroot = checkNotNull(sysrootDirectory) {
        "Missing targetSysRoot.ohos_arm64 in $konanPropertiesFile (set -Ptaglib.ohosSysroot)"
    }.absoluteFile
    doFirst {
        val compilerTools = listOf("clang", "clang++", "llvm-ar", "llvm-ranlib")
            .map { llvm.resolve("bin/$it$executableSuffix") }
        val missingTools = (listOf(cmake, ninja) + compilerTools).filterNot { it.isFile && it.canExecute() }
        check(missingTools.isEmpty()) { "Missing or non-executable Harmony TagLib build tools: $missingTools" }
        check(sysroot.isDirectory) { "Missing Harmony TagLib target sysroot: $sysroot" }
    }
    inputs.files(nativeInputs)
    inputs.property("cmakeExecutable", cmake.absolutePath)
    inputs.property("ninjaExecutable", ninja.absolutePath)
    inputs.property("llvmDirectory", llvm.absolutePath)
    inputs.property("sysrootDirectory", sysroot.absolutePath)
    outputs.files(nativeOutput.map { it.file("CMakeCache.txt") }, nativeOutput.map { it.file("build.ninja") })
    commandLine(
        cmake.absolutePath, "-S", nativeSource.absolutePath, "-B", nativeOutput.get().asFile.absolutePath,
        "-G", "Ninja", "-DCMAKE_MAKE_PROGRAM=${ninja.invariantSeparatorsPath}",
        "-DCMAKE_TOOLCHAIN_FILE=${nativeSource.resolve("cmake/ohos-toolchain.cmake").invariantSeparatorsPath}",
        "-DSTAR_OHOS_LLVM=${llvm.invariantSeparatorsPath}",
        "-DSTAR_OHOS_SYSROOT=${sysroot.invariantSeparatorsPath}",
        "-DSTAR_TAGLIB_JNI=OFF", "-DCMAKE_BUILD_TYPE=Release",
    )
}
val buildTagLibOhos = tasks.register<Exec>("buildTagLibOhos") {
    dependsOn(configureTagLibOhos)
    inputs.files(nativeInputs, configureTagLibOhos)
    outputs.files(nativeOutput.map { it.file("lib/libtaglib_bridge_core.a") }, nativeOutput.map { it.file("lib/libtag.a") })
    val cmake = checkNotNull(cmakeExecutable) { "CMake executable not found: $cmakeCommand (set -Ptaglib.cmake)" }
    commandLine(cmake.absolutePath, "--build", nativeOutput.get().asFile.absolutePath,
        "--target", "taglib_bridge_core", "--parallel", "4")
}

kotlin {
    ohosArm64 {
        compilations.getByName("main").cinterops.create("starTaglib") {
            defFile = project.file("src/nativeInterop/cinterop/taglib_bridge.def")
            includeDirs(nativeSource)
            extraOpts("-libraryPath", nativeOutput.get().dir("lib").asFile.absolutePath)
        }
    }
}

tasks.matching { it.name == "cinteropStarTaglibOhosArm64" }.configureEach {
    dependsOn(buildTagLibOhos)
    inputs.files(nativeOutput.map { it.file("lib/libtaglib_bridge_core.a") }, nativeOutput.map { it.file("lib/libtag.a") })
}
