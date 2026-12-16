#!/usr/bin/env bash
# Windows + MSYS2 下交叉编译 Android 四 ABI 的 FFmpeg 静态库与 JNI 动态库。
# Cross-compile the four Android ABI FFmpeg static libraries and the JNI bridge
# on Windows using MSYS2 and the Windows NDK toolchain.
#
# 前置条件 / Prerequisites:
#   - MSYS2，且已安装：pacman -S make diffutils gcc
#   - Android NDK（默认取 ANDROID_NDK_HOME，其次 ANDROID_HOME/ndk/<version>）
#   - 在 MSYS2 bash 中运行 / Run inside MSYS2 bash:
#       export ANDROID_HOME=/c/Users/<you>/AppData/Local/Android/Sdk
#       bash ffmpeg-native/build-android-msys2.sh
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
build="$root/build"
version="n9.1"
api=24

if [[ -n "${ANDROID_NDK_HOME:-}" ]]; then
  ndk="$ANDROID_NDK_HOME"
elif [[ -n "${ANDROID_HOME:-}" ]]; then
  ndk="$ANDROID_HOME/ndk/28.2.13676358"
else
  echo "请设置 ANDROID_HOME 或 ANDROID_NDK_HOME。/ Set ANDROID_HOME or ANDROID_NDK_HOME." >&2
  exit 1
fi

case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) host=windows-x86_64 ;;
  *)                    host=linux-x86_64 ;;
esac
toolchain="$ndk/toolchains/llvm/prebuilt/$host"

if [[ ! -d "$toolchain" ]]; then
  echo "找不到 NDK 工具链：$toolchain / NDK toolchain not found" >&2
  exit 1
fi
for tool in make gcc curl tar; do
  command -v "$tool" >/dev/null 2>&1 || {
    echo "缺少 $tool；请先执行 pacman -S make diffutils gcc / missing $tool" >&2
    exit 1
  }
done

mkdir -p "$build/toolchain"
if [[ ! -d "$build/FFmpeg-$version" ]]; then
  mkdir -p "$build"
  curl -L --fail --max-time 600 \
    "https://codeload.github.com/FFmpeg/FFmpeg/tar.gz/refs/tags/$version" \
    -o "$build/ffmpeg.tar.gz"
  tar -xf "$build/ffmpeg.tar.gz" -C "$build"
fi

# Windows 版 NDK 的 *-clang 是 .cmd，MSYS2 bash 不能直接执行；
# 这里生成 sh 包装脚本，显式带上 --target 与 sysroot。
# The Windows NDK ships *-clang as .cmd files, which MSYS2 bash cannot execute
# directly; generate sh wrappers that pass --target and --sysroot explicitly.
make_wrapper() {
  local name="$1" target="$2" driver="$3"
  cat > "$build/toolchain/$name" <<EOF
#!/bin/sh
exec "$toolchain/bin/$driver" --target=$target --sysroot="$toolchain/sysroot" "\$@"
EOF
  chmod +x "$build/toolchain/$name"
}

build_abi() {
  local abi="$1" arch="$2" cpu="$3" target="$4"
  local prefix="$build/android/$abi"
  mkdir -p "$prefix"
  local src="$build/FFmpeg-$version-$abi"
  if [[ -f "$prefix/lib/libavcodec.a" && -f "$prefix/libffmpeg_bridge_jni.so" ]]; then
    echo "== $abi cached =="
    return
  fi
  make_wrapper "$abi-cc" "$target" clang
  make_wrapper "$abi-cxx" "$target" clang++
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
      --cc="$build/toolchain/$abi-cc" \
      --cxx="$build/toolchain/$abi-cxx" \
      --ar="$toolchain/bin/llvm-ar" \
      --ranlib="$toolchain/bin/llvm-ranlib" \
      --nm="$toolchain/bin/llvm-nm" \
      --strip="$toolchain/bin/llvm-strip" \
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
  "$build/toolchain/$abi-cxx" -std=c++17 -O2 -fPIC -shared \
    -I"$prefix/include" \
    "$root/ffmpeg_bridge.cpp" -o "$prefix/libffmpeg_bridge_jni.so" \
    "$prefix/lib/libavformat.a" "$prefix/lib/libavcodec.a" "$prefix/lib/libavutil.a" "$prefix/lib/libswresample.a" \
    -lm -lz -llog -static-libstdc++ -Wl,-z,max-page-size=16384
  echo "== $abi done =="
}

build_abi arm64-v8a aarch64 armv8-a aarch64-linux-android$api
build_abi armeabi-v7a arm armv7-a armv7a-linux-androideabi$api
build_abi x86 x86 i686 i686-linux-android$api
build_abi x86_64 x86_64 x86-64 x86_64-linux-android$api
