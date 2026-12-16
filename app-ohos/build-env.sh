#!/usr/bin/env bash
# Source from the repository root before building HarmonyOS (Linux or Windows/MSYS2):
#   source app-ohos/build-env.sh
#   bash ffmpeg/build-ohos.sh
#   ./gradlew -p ../storm/harmony -PskipSigning=true -PstagingRepository="$PWD/build/ohos-maven" publishAllPublicationsToStagingRepository
#   ./gradlew -p ../mandysa/harmony -PskipSigning=true -PstagingRepository="$PWD/build/ohos-maven" publishAllPublicationsToStagingRepository
#   (cd app-ohos && hvigorw assembleHap --mode module -p product=default -p module=entry@default -p buildMode=debug --no-daemon)
# Hvigor automatically runs the matching publishDebug/ReleaseBinariesToHarmonyApp task before packing;
# a separate Gradle invocation is only necessary to build the native library without creating a HAP.

project_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
case "$(uname -s)" in
  MSYS*|MINGW*|CYGWIN*)
    default_deveco="$(cygpath -u "${ProgramFiles:-C:\\Program Files}")/Huawei/DevEco Studio"
    DEVECO_HOME="$(cygpath -u "${DEVECO_HOME:-$default_deveco}")"
    konan_host="mingw_x64"
    konan_distribution="windows-x86_64"
    ;;
  Linux*)
    DEVECO_HOME="${DEVECO_HOME:-$HOME/.local/opt/devecostudio}"
    case "$(uname -m)" in
      aarch64|arm64) konan_host="linux_aarch64"; konan_distribution="linux-aarch64" ;;
      *) konan_host="linux_x64"; konan_distribution="linux-x86_64" ;;
    esac
    ;;
  *) DEVECO_HOME="${DEVECO_HOME:-$HOME/.local/opt/devecostudio}"; konan_host=""; konan_distribution="" ;;
esac
export DEVECO_HOME
export DEVECO_SDK_HOME="${DEVECO_SDK_HOME:-$DEVECO_HOME/sdk}"
export OHOS_SDK_HOME="${OHOS_SDK_HOME:-$DEVECO_SDK_HOME/default/openharmony}"
# DevEco Studio 布局用 jbr / tools/node；Command Line Tools 布局用 tool/jre / tool/node。
# DevEco Studio uses jbr / tools/node, while Command Line Tools use tool/jre / tool/node.
if [[ -d "$DEVECO_HOME/tool/jre" && -d "$DEVECO_HOME/tool/node" ]]; then
  cli_layout=true
  # tool/jre 只有运行时，Gradle 编译 Kotlin DSL 需要完整 JDK；优先已有的 JAVA_HOME / PATH 里的 javac。
  if [[ -z "${JAVA_HOME:-}" ]]; then
    if command -v javac >/dev/null 2>&1; then
      JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
    else
      echo "warning: 未找到 JDK，JAVA_HOME 回退到 CLI 自带的 JRE；Gradle 构建需要设置 JAVA_HOME 为 JDK。" >&2
      JAVA_HOME="$DEVECO_HOME/tool/jre"
    fi
  fi
  export JAVA_HOME
  export NODE_HOME="${NODE_HOME:-$DEVECO_HOME/tool/node}"
  export DEVECO_NODE_HOME="${DEVECO_NODE_HOME:-$NODE_HOME}"
  export PATH="$DEVECO_HOME/bin:$JAVA_HOME/bin:$NODE_HOME/bin:$OHOS_SDK_HOME/toolchains:$OHOS_SDK_HOME/native/build-tools/cmake/bin:$PATH"
else
  cli_layout=false
  export JAVA_HOME="${JAVA_HOME:-$DEVECO_HOME/jbr}"
  export NODE_HOME="${NODE_HOME:-$DEVECO_HOME/tools/node}"
  export PATH="$JAVA_HOME/bin:$NODE_HOME:$DEVECO_HOME/tools/hvigor/bin:$DEVECO_HOME/tools/ohpm/bin:$DEVECO_HOME/tools/bin:$OHOS_SDK_HOME/toolchains:$PATH"
fi
if [[ -d "$project_root/.konan" ]]; then
  export KONAN_DATA_DIR="${KONAN_DATA_DIR:-$project_root/.konan}"
else
  export KONAN_DATA_DIR="${KONAN_DATA_DIR:-$HOME/.konan}"
fi
if [[ -d "$project_root/.gradle-home" ]]; then
  export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$project_root/.gradle-home}"
fi

kotlin_upstream="$(sed -n 's/^kotlin = "\([0-9][0-9A-Za-z.-]*\)"\r*$/\1/p' "$project_root/gradle/libs.versions.toml")"
kotlin_fork="$(sed -n 's/^kotlin = "\(-[0-9][0-9A-Za-z.-]*\)"\r*$/\1/p' "$project_root/gradle/ohos-forks.toml")"
kotlin_version="$kotlin_upstream$kotlin_fork"
konan_properties="$KONAN_DATA_DIR/kotlin-native-prebuilt-$konan_distribution-$kotlin_version/konan/konan.properties"
if [[ -n "$konan_host" && -f "$konan_properties" ]]; then
  konan_dependency() {
    awk -F= -v key="$1" '{name=$1; gsub(/^[[:space:]]+|[[:space:]]+$/, "", name); if(name==key){gsub(/^[[:space:]]+|[[:space:]]+$/, "", $2); print $2; exit}}' "$konan_properties"
  }
  llvm_dependency="$(konan_dependency "llvmOhos.$konan_host")"
  sysroot_dependency="$(konan_dependency 'targetSysRoot.ohos_arm64')"
  if [[ -n "$llvm_dependency" && -n "$sysroot_dependency" && -d "$KONAN_DATA_DIR/dependencies/$llvm_dependency/bin" && -d "$KONAN_DATA_DIR/dependencies/$sysroot_dependency/usr/include" ]]; then
    export OHOS_LLVM="${OHOS_LLVM:-$KONAN_DATA_DIR/dependencies/$llvm_dependency}"
    export OHOS_SYSROOT="${OHOS_SYSROOT:-$KONAN_DATA_DIR/dependencies/$sysroot_dependency}"
  fi
fi

case "$(uname -s)" in
  MSYS*|MINGW*|CYGWIN*)
    # The Windows toolchain cannot always write generated C adapter bitcode under the system temp directory.
    mkdir -p "$project_root/build/ohos-tmp"
    ohos_temp="$(cygpath -am "$project_root/build/ohos-tmp")"
    export TEMP="$ohos_temp" TMP="$ohos_temp" TMPDIR="$ohos_temp"
    export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }-Djava.io.tmpdir=\"$ohos_temp\""
    ;;
esac

if [[ "$(uname -s)" == Linux* ]]; then
  NV_LIBS=""
  if command -v nix >/dev/null 2>&1; then
    NV_LIBS=$(nix eval --impure --raw --expr 'with import <nixpkgs>{}; lib.makeLibraryPath [ libglvnd mesa libdrm libx11 libxext libxrender libxcb libxkbcommon wayland libpng libjpeg libwebp freetype zlib expat jsoncpp alsa-lib libpulseaudio bzip2 nss libxscrnsaver libxtst gtk3 lz4 ]' 2>/dev/null)
  fi
  export LD_LIBRARY_PATH="$OHOS_SDK_HOME/previewer/common/bin:$DEVECO_SDK_HOME/default/hms/toolchains/lib${NV_LIBS:+:$NV_LIBS}:$HOME/.local/share/devecostudio/ld-libs:$HOME/.local/share/devecostudio/atomic-lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
fi
