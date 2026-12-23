#!/usr/bin/env bash
# Builds llama-server for Linux systems older than Ubuntu 22.04. The official build needs glibc 2.34.
# x86-64 only. Runs in a container of the oldest supported system and leaves the files in the folder given as $1:
#   docker run --rm --platform linux/amd64 -v "$PWD":/repo ubuntu:20.04 bash /repo/scripts/build-llama-compat.sh /repo/composeApp/build/llamaCompat
set -euo pipefail
out=$1
# The same version as downloadDesktopLlama; a new version needs a new hash here.
tag=$(grep -o 'llama.cpp/releases/download/b[0-9]*' "$(dirname "$0")/../composeApp/build.gradle.kts" | grep -o 'b[0-9]*$')
hash=4a79ae503113cef1fd0b8d7f27c42f29b6f5ba11fb67728a36f6cb0b4092da35
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq --no-install-recommends binutils ca-certificates curl g++-10 gcc-10 make >/dev/null
work=$(mktemp -d)
curl -fsSL -o "$work/src.tgz" "https://github.com/ggml-org/llama.cpp/archive/refs/tags/$tag.tar.gz"
echo "$hash  $work/src.tgz" | sha256sum -c -
tar xzf "$work/src.tgz" -C "$work"
# The CMake of this system is too old for llama.cpp.
curl -fsSL -o "$work/cmake.tgz" https://github.com/Kitware/CMake/releases/download/v3.28.6/cmake-3.28.6-linux-x86_64.tar.gz
echo "931e3c0d546ee03ca72bb147ccd9b49e3b6252f765f66bf21b9d165519940458  $work/cmake.tgz" | sha256sum -c -
tar xzf "$work/cmake.tgz" -C "$work"
export PATH="$work/cmake-3.28.6-linux-x86_64/bin:$PATH"
cd "$work/llama.cpp-$tag"
# GCC 10 does not know AVX-VNNI and AMX; those processors use the next best variant.
sed -i '/ggml_add_cpu_backend_variant(\(alderlake\|sapphirerapids\) /d' ggml/src/CMakeLists.txt
# This intrinsic came with GCC 11.
kernel=ggml/src/ggml-cpu/tiled/tiled-kernel.cpp
{ cat <<'CPP'; cat "$kernel"; } > "$work/kernel.cpp"
#include <cstring>
#include <immintrin.h>
static inline __m128i _mm_loadu_si32(const void * p) { int v; std::memcpy(&v, p, sizeof(v)); return _mm_cvtsi32_si128(v); }
CPP
mv "$work/kernel.cpp" "$kernel"
# No GPU: the Vulkan tools of this system are too old for llama.cpp.
CC=gcc-10 CXX=g++-10 cmake -B build -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=ON \
  -DGGML_NATIVE=OFF -DGGML_BACKEND_DL=ON -DGGML_CPU_ALL_VARIANTS=ON \
  -DLLAMA_OPENSSL=OFF -DLLAMA_BUILD_UI=OFF -DLLAMA_USE_PREBUILT_UI=OFF -DLLAMA_BUILD_APP=OFF \
  -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_IS_DEV=OFF \
  -DCMAKE_BUILD_RPATH_USE_ORIGIN=ON -DCMAKE_INSTALL_RPATH='$ORIGIN' -DCMAKE_BUILD_WITH_INSTALL_RPATH=ON
cmake --build build --target llama-server -j "$(nproc)"
for backend in $(cmake --build build --target help | grep -o 'ggml-cpu-[a-z0-9]*' | sort -u); do
  cmake --build build --target "$backend" -j "$(nproc)"
done
rm -rf "$out"; mkdir -p "$out"
# Copied under the name the loader asks for; packaging does not keep links.
for file in build/bin/llama-server build/bin/*.so*; do
  if [[ ! -L $file ]]; then
    soname=$(objdump -p "$file" | awk '/SONAME/ {print $2}')
    cp "$file" "$out/${soname:-$(basename "$file")}"
  fi
done
strip --strip-unneeded "$out"/*
cp LICENSE "$out/"
"$out/llama-server" --version
