#!/usr/bin/env bash
# 构建桌面 FFmpeg 静态库与 JNI 动态库；只解码本地文件，网络由应用负责。
# Build the desktop FFmpeg static libraries and JNI bridge; local decoding only, networking stays in the app.
#
# 当前桌面原生构建只支持 Linux（x86_64 / aarch64）；其它宿主直接报错。
# Desktop native builds are Linux-only (x86_64 / aarch64); other hosts fail explicitly.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
build="$root/build"
version="n9.1"

if [[ "$(uname -s)" != Linux* ]]; then
  echo "Desktop FFmpeg builds are Linux-only (host: $(uname -s))." >&2
  exit 1
fi

case "$(uname -m)" in
  x86_64|amd64) arch=x86_64 ;;
  arm64|aarch64) arch=aarch64 ;;
  *) echo "Unsupported Linux architecture: $(uname -m)" >&2; exit 1 ;;
esac

platform="linux-$arch"
prefix="$build/desktop/$platform"
src="$build/src/FFmpeg-$version-$platform"
lib_name=libffmpeg_bridge.so

if [[ "${FFMPEG_DRY_RUN:-0}" == "1" ]]; then
  echo "platform=$platform prefix=$prefix lib=$lib_name"
  exit 0
fi

# 已是最新则跳过 JNI 编译（Gradle 外部调用时也保持幂等）。
# Skip the JNI compile when everything is up to date (keeps external Gradle calls idempotent).
if [[ "${FFMPEG_FORCE_REBUILD:-0}" != "1" && -f "$prefix/$lib_name" \
    && "$prefix/$lib_name" -nt "$root/ffmpeg_bridge.cpp" \
    && "$prefix/$lib_name" -nt "$root/build-desktop.sh" \
    && "$prefix/$lib_name" -nt "$prefix/lib/libavcodec.a" ]]; then
  echo "FFmpeg JNI is up to date: $prefix/$lib_name"
  exit 0
fi

jobs="${FFMPEG_JOBS:-}"
if [[ -z "$jobs" ]]; then
  jobs="$(nproc 2>/dev/null || echo 4)"
fi

cc="${CC:-cc}"
cxx="${CXX:-c++}"
if ! command -v "$cc" >/dev/null 2>&1; then
  echo "C compiler not found: $cc. Install gcc or clang plus make." >&2
  exit 1
fi

# 复用旧版 Linux 布局（build/desktop/lib + build/desktop/libffmpeg_bridge.so）。
# Reuse the old Linux layout (build/desktop/lib + build/desktop/libffmpeg_bridge.so).
legacy="$build/desktop"
if [[ "${FFMPEG_FORCE_REBUILD:-0}" != "1" && ! -f "$prefix/lib/libavcodec.a" && -f "$legacy/lib/libavcodec.a" ]]; then
  echo "Reusing legacy FFmpeg build at $legacy"
  mkdir -p "$prefix"
  [[ -d "$legacy/include" ]] && cp -R "$legacy/include" "$prefix/"
  cp -R "$legacy/lib" "$prefix/"
  [[ -f "$legacy/libffmpeg_bridge.so" ]] && cp "$legacy/libffmpeg_bridge.so" "$prefix/"
fi

if [[ "${FFMPEG_FORCE_REBUILD:-0}" == "1" ]]; then
  echo "Force rebuild: removing $prefix/lib, $prefix/include and $prefix/$lib_name"
  rm -rf "$prefix/lib" "$prefix/include" "$prefix/$lib_name"
fi

if [[ ! -f "$prefix/lib/libavcodec.a" ]]; then
  mkdir -p "$build/src"
  if [[ ! -d "$src" ]]; then
    echo "Downloading FFmpeg $version ..."
    curl -L --fail --max-time 600 \
      "https://codeload.github.com/FFmpeg/FFmpeg/tar.gz/refs/tags/$version" \
      -o "$build/ffmpeg-$version.tar.gz"
    tar -xf "$build/ffmpeg-$version.tar.gz" -C "$build/src"
    if [[ -d "$build/src/FFmpeg-$version" ]]; then
      mv "$build/src/FFmpeg-$version" "$src"
    fi
  fi
  (
    cd "$src"
    if [[ -f Makefile ]]; then
      make distclean >/dev/null 2>&1 || true
    fi
    ./configure \
      --prefix="$prefix" \
      --cc="$cc" \
      --cxx="$cxx" \
      --disable-programs \
      --disable-doc \
      --disable-network \
      --disable-autodetect \
      --disable-asm \
      --enable-static \
      --disable-shared \
      --enable-pic \
      --enable-avcodec \
      --enable-avformat \
      --enable-swresample \
      --disable-everything \
      --enable-decoder=flac,mp3,aac,alac,vorbis,opus,pcm_s16le,pcm_s24le,pcm_s32le,pcm_f32le,pcm_s16be,pcm_s24be,pcm_s32be,pcm_s8,pcm_u8,pcm_alaw,pcm_mulaw \
      --enable-demuxer=flac,mp3,aac,mov,ogg,wav,matroska,aiff,au \
      --enable-parser=flac,mpegaudio,aac,vorbis,opus \
      --enable-protocol=file \
      > "$build/configure-$platform.log" 2>&1
    make -j"$jobs" > "$build/make-$platform.log" 2>&1
    make install > "$build/install-$platform.log" 2>&1
  )
fi

java_home="${JAVA_HOME:-}"
if [[ -z "$java_home" ]]; then
  java_cmd="$(command -v java || true)"
  if [[ -n "$java_cmd" ]]; then
    java_home="$("$java_cmd" -XshowSettings:properties -version 2>&1 \
      | awk -F' = ' '/java.home =/{print $2; exit}')"
  fi
fi
if [[ -z "$java_home" || ! -d "$java_home/include" ]]; then
  echo "JAVA_HOME is not set and java.home could not be detected." >&2
  exit 1
fi

# FFmpeg configure 可能把宿主系统库写进 EXTRALIBS；一并带上。
# FFmpeg may record host system libraries in EXTRALIBS; include them.
extra_libs="$(sed -n 's/^EXTRALIBS=//p' "$src/ffbuild/config.mak" 2>/dev/null | head -1 || true)"
extra_lib_args=()
if [[ -n "$extra_libs" ]]; then
  # shellcheck disable=SC2206
  extra_lib_args=($extra_libs)
fi

link_command=(
  "$cxx" -std=c++17 -O2 -shared -fPIC -Wl,-soname,"$lib_name"
  -I"$java_home/include" -I"$java_home/include/linux" -I"$prefix/include"
  "$root/ffmpeg_bridge.cpp" -o "$prefix/$lib_name"
  "$prefix/lib/libavformat.a" "$prefix/lib/libavcodec.a" "$prefix/lib/libavutil.a" "$prefix/lib/libswresample.a"
  -lm -lpthread -ldl
)
# bash 3.2 在 set -u 下展开空数组会报 unbound；按长度判断后再追加。
# bash 3.2 errors on empty array expansion under set -u; append only when non-empty.
if [[ ${#extra_lib_args[@]} -gt 0 ]]; then
  link_command+=("${extra_lib_args[@]}")
fi
"${link_command[@]}"
# 不链接 zlib：configure 已关闭 autodetect，JNI 也不需要它。
# No zlib: autodetect is disabled and the JNI does not use it.
echo "FFmpeg JNI: $prefix/$lib_name"
