#!/usr/bin/env bash
# 构建 Android 四 ABI 的 FFmpeg 静态库与 JNI 动态库。
# Build FFmpeg static libraries and the JNI bridge for the four Android ABIs.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
build="$root/build"
ndk="${ANDROID_NDK_HOME:-${ANDROID_HOME:-$HOME/Android/Sdk}/ndk/28.2.13676358}"
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64"
version="n9.1"
api=24

# CI cache path may be restored without the FFmpeg source tree.
if [[ -s "$build/android/arm64-v8a/libffmpeg_bridge_jni.so" && \
      -s "$build/android/armeabi-v7a/libffmpeg_bridge_jni.so" && \
      -s "$build/android/x86/libffmpeg_bridge_jni.so" && \
      -s "$build/android/x86_64/libffmpeg_bridge_jni.so" ]]; then
  echo "All Android FFmpeg JNI libraries are already present"
  exit 0
fi

if [[ ! -d "$build/FFmpeg-$version" ]]; then
  mkdir -p "$build"
  curl -L --fail --max-time 300 \
    "https://codeload.github.com/FFmpeg/FFmpeg/tar.gz/refs/tags/$version" \
    -o "$build/ffmpeg.tar.gz"
  tar -xf "$build/ffmpeg.tar.gz" -C "$build"
fi

build_abi() {
  abi="$1"; arch="$2"; cpu="$3"; target="$4"; cc="$5"; cxx="$6"
  prefix="$build/android/$abi"
  mkdir -p "$prefix"
  src="$build/FFmpeg-$version-$abi"
  if [[ -f "$prefix/lib/libavcodec.a" && -f "$prefix/libffmpeg_bridge_jni.so" ]]; then
    echo "== $abi cached =="
    return
  fi
  if [[ ! -d "$src" ]]; then
    cp -a "$build/FFmpeg-$version" "$src"
  fi
  (
    cd "$src"
    make distclean >/dev/null 2>&1 || true
    ./configure \
      --prefix="$prefix" \
      --target-os=android --arch="$arch" --cpu="$cpu" \
      --enable-cross-compile --sysroot="$toolchain/sysroot" \
      --cc="$toolchain/bin/$cc" --cxx="$toolchain/bin/$cxx" \
      --disable-programs --disable-doc --disable-network --disable-asm \
      --enable-static --disable-shared --enable-avcodec --enable-avformat --enable-swresample \
      --disable-everything \
      --enable-decoder=flac,mp3,aac,alac,vorbis,opus,pcm_s16le,pcm_s24le,pcm_s32le,pcm_f32le \
      --enable-demuxer=flac,mp3,mov,ogg,wav,matroska \
      --enable-parser=flac,mpegaudio,aac,vorbis,opus \
      --enable-protocol=file \
      > "$prefix-configure.log" 2>&1
    make -j"$(nproc)" > "$prefix-make.log" 2>&1
    make install > "$prefix-install.log" 2>&1
  )
  "$toolchain/bin/$cxx" -std=c++17 -O2 -fPIC -shared \
    -I"$toolchain/sysroot/usr/include" -I"$prefix/include" \
    "$root/ffmpeg_bridge.cpp" -o "$prefix/libffmpeg_bridge_jni.so" \
    "$prefix/lib/libavformat.a" "$prefix/lib/libavcodec.a" "$prefix/lib/libavutil.a" "$prefix/lib/libswresample.a" \
    -lm -lz -llog -Wl,-z,max-page-size=16384
  echo "== $abi done =="
}

build_abi arm64-v8a aarch64 armv8-a aarch64 aarch64-linux-android$api-clang aarch64-linux-android$api-clang++
build_abi armeabi-v7a arm armv7-a armv7a armv7a-linux-androideabi$api-clang armv7a-linux-androideabi$api-clang++
build_abi x86 x86 i686 i686 i686-linux-android$api-clang i686-linux-android$api-clang++
build_abi x86_64 x86_64 x86-64 x86_64 x86_64-linux-android$api-clang x86_64-linux-android$api-clang++
