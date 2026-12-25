#!/bin/sh
# Builds Tini's engine (llama.cpp's server, CPU only) into OUT: llama-server and its libraries.
# One library per CPU generation is built; the engine picks the fastest one the computer can run.
#   sh packaging/build-llama-server.sh SOURCE BUILD OUT [SYSROOT]
# With SYSROOT (see make-sysroot.sh) clang builds against that older system's libraries, so the
# result also runs there; without it the host compiler is used and the result fits this system.
set -eu
[ $# -ge 3 ] || { echo "Kullanım: $0 KAYNAK DERLEME ÇIKTI [SYSROOT]" >&2; exit 2; }
src="$1"; build="$2"; out="$3"; sysroot="${4:-}"
[ -f "$src/CMakeLists.txt" ] || { echo "llama.cpp yok: git submodule update --init android/llama.cpp" >&2; exit 1; }
gen=""
command -v ninja >/dev/null 2>&1 && gen="-GNinja"
if [ ! -f "$build/CMakeCache.txt" ]; then
    set -- -S "$src" -B "$build" $gen -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED_LIBS=ON -DGGML_NATIVE=OFF -DGGML_BACKEND_DL=ON -DGGML_CPU_ALL_VARIANTS=ON \
        -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF -DGGML_CCACHE=OFF -DLLAMA_OPENSSL=OFF \
        -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_TOOLS=ON -DLLAMA_BUILD_SERVER=ON \
        -DLLAMA_BUILD_UI=OFF -DLLAMA_USE_PREBUILT_UI=OFF -DLLAMA_BUILD_APP=OFF -DLLAMA_SUBPROCESS=OFF \
        -DCMAKE_BUILD_WITH_INSTALL_RPATH=ON "-DCMAKE_INSTALL_RPATH=\$ORIGIN"
    if [ -n "$sysroot" ]; then
        set -- "$@" -DCMAKE_C_COMPILER=clang -DCMAKE_CXX_COMPILER=clang++ -DCMAKE_ASM_COMPILER=clang \
            "-DCMAKE_SYSROOT=$sysroot" \
            "-DCMAKE_C_FLAGS=--gcc-install-dir=$sysroot/usr/lib/gcc/x86_64-linux-gnu/11" \
            "-DCMAKE_CXX_FLAGS=--gcc-install-dir=$sysroot/usr/lib/gcc/x86_64-linux-gnu/11"
    fi
    cmake "$@"
fi
cmake --build "$build" --target llama-server -j "$(nproc)"
# The CPU libraries are loaded at run time, so the server target alone does not build them.
cmake --build "$build" -j "$(nproc)" --target $(cmake --build "$build" --target help | grep -oE 'ggml-cpu-[a-z0-9_]+' | sort -u)
rm -rf "$out"
mkdir -p "$out"
# Only the names the programs ask for: no version links, which some archives and file systems lose.
for lib in "$build"/bin/*.so*; do
    [ -L "$lib" ] && continue
    name="$(objdump -p "$lib" | awk '/SONAME/ { print $2 }')"
    cp "$lib" "$out/${name:-$(basename "$lib")}"
done
cp "$build/bin/llama-server" "$out/llama-server"
strip --strip-unneeded "$out"/*
cp "$src/LICENSE" "$out/LICENSE.llama.cpp"
