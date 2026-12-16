#!/usr/bin/env bash
# Build FFmpeg 7.1 static libraries and the plain C decode API for HarmonyOS (OHOS aarch64).
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
build="$root/build"
version="n9.1"
ndk="${OHOS_NDK:-${DEVECO_SDK_HOME:-$HOME/.local/opt/devecostudio/sdk}/default/openharmony/native}"
toolchain="${OHOS_LLVM:-$ndk/llvm}"
sysroot="${OHOS_SYSROOT:-$ndk/sysroot}"
jobs="${OHOS_JOBS:-4}"
prefix="$build/ohos/arm64-v8a"
runtime="$prefix/lib/libclang_rt.builtins.a"

ffmpeg_cached=false
if [[ -s "$prefix/lib/libavcodec.a" && -s "$prefix/lib/libavformat.a" &&
      -s "$prefix/lib/libswresample.a" && -s "$prefix/lib/libavutil.a" &&
      -s "$prefix/lib/libffmpeg_bridge_ohos.a" &&
      ! "$root/ffmpeg_bridge_ohos.c" -nt "$prefix/lib/libffmpeg_bridge_ohos.a" &&
      ! "$root/ffmpeg_bridge_ohos.h" -nt "$prefix/lib/libffmpeg_bridge_ohos.a" ]]; then
  ffmpeg_cached=true
  if [[ -s "$runtime" ]]; then
    echo "== ohos ffmpeg cached =="
    exit 0
  fi
fi

exe=""
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*)
    exe=".exe"
    toolchain="$(cygpath -au "$toolchain")"
    sysroot="$(cygpath -au "$sysroot")"
    ;;
esac
if [[ ! -d "$toolchain/bin" || ! -d "$sysroot/usr/include" ]]; then
  echo "OHOS toolchain or sysroot not found; set OHOS_NDK, or OHOS_LLVM and OHOS_SYSROOT." >&2
  exit 1
fi
toolchain="$(cd "$toolchain" && pwd)"
sysroot="$(cd "$sysroot" && pwd)"
for tool in clang clang++ llvm-ar llvm-ranlib llvm-strip llvm-nm llvm-readelf ld.lld; do
  if [[ ! -x "$toolchain/bin/$tool$exe" ]]; then
    echo "Missing OHOS tool: $toolchain/bin/$tool$exe" >&2
    exit 1
  fi
done
export PATH="$toolchain/bin:$PATH"

wrapper="$build/toolchain/ohos"
mkdir -p "$prefix" "$wrapper"
compiler_sysroot="$sysroot"
if [[ -n "$exe" ]]; then
  compiler_sysroot="$(cygpath -am "$sysroot")"
  export TMPDIR="$build/ohos-tmp"
  mkdir -p "$TMPDIR"
fi

# Keep the target/sysroot inside wrappers because configure splits compiler flags on spaces.
make_wrapper() {
  local name="$1" driver="$2"
  {
    printf '#!/usr/bin/env bash\n'
    printf 'exec %q --target=aarch64-linux-ohos --sysroot=%q -D__MUSL__ "$@"\n' \
      "$toolchain/bin/$driver$exe" "$compiler_sysroot"
  } > "$wrapper/$name"
  chmod +x "$wrapper/$name"
}
make_wrapper cc clang
make_wrapper cxx clang++
cc="$wrapper/cc"
ar="llvm-ar$exe"

# K/N links via ld.lld directly, so it needs the compiler-rt archive normally supplied by clang.
builtins="$("$cc" --rtlib=compiler-rt -print-libgcc-file-name)"
if [[ -n "$exe" ]]; then
  builtins="$(cygpath -au "${builtins%$'\r'}")"
fi
if [[ ! -s "$builtins" ]]; then
  echo "OHOS compiler-rt builtins archive not found: $builtins" >&2
  exit 1
fi
members="$("$ar" t "$builtins" | awk 'END { print NR }')"
if ! "llvm-readelf$exe" -h "$builtins" | awk -v n="$members" '
  { sub(/\r$/, "") }
  $1 == "Class:" && $2 == "ELF64" { elf64++ }
  $1 == "Type:" && $2 == "REL" { rel++ }
  $1 == "Machine:" && $2 == "AArch64" { aarch64++ }
  END { exit !(n > 0 && elf64 == n && rel == n && aarch64 == n) }
'; then
  echo "OHOS compiler-rt archive is not AArch64 ELF64: $builtins" >&2
  exit 1
fi
symbols="$("llvm-nm$exe" --extern-only --defined-only "$builtins")"
for symbol in __floatunsitf __multf3 __addtf3 __trunctfdf2; do
  if ! grep -Eq "[[:space:]]$symbol[[:space:]]*$" <<< "$symbols"; then
    echo "Missing compiler-rt symbol $symbol in $builtins" >&2
    exit 1
  fi
done
mkdir -p "$prefix/lib"
cp "$builtins" "$runtime.tmp"
mv -f "$runtime.tmp" "$runtime"
echo "== installed OHOS compiler-rt builtins: $runtime =="

if $ffmpeg_cached; then
  echo "== ohos ffmpeg cached =="
  exit 0
fi

if [[ ! -d "$build/FFmpeg-$version" ]]; then
  mkdir -p "$build"
  curl -L --fail --max-time 300 \
    "https://codeload.github.com/FFmpeg/FFmpeg/tar.gz/refs/tags/$version" \
    -o "$build/ffmpeg.tar.gz"
  tar -xf "$build/ffmpeg.tar.gz" -C "$build"
fi

src="$build/FFmpeg-$version-ohos"
if [[ ! -d "$src" ]]; then
  cp -a "$build/FFmpeg-$version" "$src"
fi

(
  cd "$src"
  make distclean >/dev/null 2>&1 || true
  echo "== configuring OHOS FFmpeg =="
  ./configure \
    --prefix="$prefix" \
    --target-os=linux \
    --arch=aarch64 \
    --cpu=armv8-a \
    --enable-cross-compile \
    --cc="$cc" \
    --cxx="$wrapper/cxx" \
    --ar="$ar" \
    --ranlib="llvm-ranlib$exe" \
    --strip="llvm-strip$exe" \
    --nm="llvm-nm$exe" \
    --disable-programs --disable-doc --disable-network --disable-autodetect --disable-asm \
    --disable-zlib --disable-iconv \
    --enable-static --disable-shared --enable-pic \
    --enable-avcodec --enable-avformat --enable-swresample \
    --disable-everything \
    --enable-decoder=flac,mp3,aac,alac,vorbis,opus,pcm_s16le,pcm_s24le,pcm_s32le,pcm_f32le \
    --enable-demuxer=flac,mp3,aac,mov,ogg,wav,matroska,aiff,au \
    --enable-parser=flac,mpegaudio,aac,vorbis,opus \
    --enable-protocol=file \
    --extra-cflags="-O2 -fPIC" \
    --extra-ldflags="-fuse-ld=lld" \
    > "$prefix-configure.log" 2>&1 || { tail -n 50 "$prefix-configure.log" >&2; exit 1; }
  echo "== building OHOS FFmpeg (-j$jobs) =="
  make -j"$jobs" > "$prefix-make.log" 2>&1 || { tail -n 50 "$prefix-make.log" >&2; exit 1; }
  echo "== installing OHOS FFmpeg =="
  make install > "$prefix-install.log" 2>&1 || { tail -n 50 "$prefix-install.log" >&2; exit 1; }
)

"$cc" -std=c11 -O2 -fPIC -I"$prefix/include" \
  -c "$root/ffmpeg_bridge_ohos.c" -o "$prefix/lib/ffmpeg_bridge_ohos.o"
"$ar" rcs "$prefix/lib/libffmpeg_bridge_ohos.a" "$prefix/lib/ffmpeg_bridge_ohos.o"
echo "== ohos ffmpeg done: $prefix =="
