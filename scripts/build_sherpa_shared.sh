#!/usr/bin/env bash
set -euo pipefail

# Build an experimental Sherpa AAR against the same ONNX Runtime as the app.
# Run from any directory; output is deliberately outside version control.
repo_dir="$(cd "$(dirname "$0")/.." && pwd)"
work_dir="${SHERPA_BUILD_DIR:-$repo_dir/build/sherpa-shared}"
if [[ -n "${SHERPA_CACHED_AAR:-}" && -f "$SHERPA_CACHED_AAR" ]]; then
    mkdir -p "$work_dir"
    cp "$SHERPA_CACHED_AAR" "$work_dir/sherpa-shared-2.0.3.aar"
    echo 'Using cached Sherpa AAR'
    exit 0
fi
sdk_dir="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$sdk_dir" && -f "$repo_dir/local.properties" ]]; then
    sdk_dir="$(sed -n 's/^sdk\.dir=//p' "$repo_dir/local.properties" | head -n 1)"
fi
: "${sdk_dir:?Set ANDROID_SDK_ROOT or ANDROID_HOME to the Android SDK path}"
ndk_dir="${ANDROID_NDK_ROOT:-$sdk_dir/ndk/28.2.13676358}"
cmake_bin="$sdk_dir/cmake/3.22.1/bin/cmake"
ninja_bin="$sdk_dir/cmake/3.22.1/bin/ninja"
[[ -x "$cmake_bin" && -x "$ninja_bin" && -f "$ndk_dir/build/cmake/android.toolchain.cmake" ]] || {
    echo 'Android CMake 3.22.1 and NDK 28.2.13676358 are required' >&2; exit 1;
}
mkdir -p "$work_dir/downloads" "$work_dir/ort" "$work_dir/out"
fetch() {
    local url="$1" output="$2" expected="$3"
    if [[ ! -f "$output" ]] || ! printf '%s  %s\n' "$expected" "$output" | sha256sum -c --status; then
        curl --fail --location --retry 3 --output "$output.tmp" "$url"
        printf '%s  %s\n' "$expected" "$output.tmp" | sha256sum -c --status
        mv "$output.tmp" "$output"
    fi
}
fetch 'https://github.com/k2-fsa/sherpa-onnx/archive/refs/tags/v2.0.3.tar.gz' "$work_dir/downloads/sherpa-source.tar.gz" '40e2ded061e16eda9750a49d1dee78ba308d5c37fc544108d8a660611d3b4c8d'
fetch 'https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-static-link-onnxruntime-2.0.3.aar' "$work_dir/downloads/sherpa.aar" '7744a3a8f08f017d59c2d8ed8d9b700345561f5abe9f4e06dc6eaef3a0b977b4'
fetch 'https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.28.0/onnxruntime-android-1.28.0.aar' "$work_dir/downloads/ort.aar" 'f351a0638696f54b35184290dbc001d66daae17281ad0b548d2c70347d53b8a9'
if [[ ! -f "$work_dir/source/sherpa-onnx-2.0.3/CMakeLists.txt" ]]; then
    mkdir -p "$work_dir/source"
    tar -xzf "$work_dir/downloads/sherpa-source.tar.gz" -C "$work_dir/source"
fi
python3 - "$work_dir/downloads/ort.aar" "$work_dir/ort" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as archive:
    for name in archive.namelist():
        if name.startswith(('headers/', 'jni/')):
            archive.extract(name, sys.argv[2])
PY
source_dir="$work_dir/source/sherpa-onnx-2.0.3"
for abi in arm64-v8a armeabi-v7a x86_64; do
    build_dir="$work_dir/build-$abi"
    shared_sources=()
    if [[ "$abi" != arm64-v8a ]]; then
        for pair in 'EIGEN:eigen' 'JSON:json' 'KALDIFST:kaldifst' 'KALDI_DECODER:kaldi_decoder' \
            'KALDI_HMM_GMM:kaldi_hmm_gmm' 'KALDI_NATIVE_FBANK:kaldi_native_fbank' \
            'KALDI_NATIVE_IO:kaldi_native_io' 'KISSFFT:kissfft' 'OPENFST:openfst' \
            'SIMPLE-SENTENCEPIECE:simple-sentencepiece' 'UTF8PROC:utf8proc'; do
            name="${pair%%:*}"
            dir="${pair#*:}"
            shared_sources+=("-DFETCHCONTENT_SOURCE_DIR_${name}=$work_dir/build-arm64-v8a/_deps/$dir-src")
        done
    fi
    env SHERPA_ONNXRUNTIME_INCLUDE_DIR="$work_dir/ort/headers" \
        SHERPA_ONNXRUNTIME_LIB_DIR="$work_dir/ort/jni/$abi" \
        "$cmake_bin" -S "$source_dir" -B "$build_dir" -G Ninja \
        -DCMAKE_MAKE_PROGRAM="$ninja_bin" \
        -DCMAKE_TOOLCHAIN_FILE="$ndk_dir/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-26 -DCMAKE_BUILD_TYPE=Release \
        -DBUILD_SHARED_LIBS=ON -DSHERPA_ONNX_ENABLE_TTS=OFF \
        -DSHERPA_ONNX_ENABLE_SPEAKER_DIARIZATION=OFF -DSHERPA_ONNX_ENABLE_BINARY=OFF \
        -DSHERPA_ONNX_ENABLE_PYTHON=OFF -DSHERPA_ONNX_ENABLE_TESTS=OFF \
        -DSHERPA_ONNX_ENABLE_CHECK=OFF -DSHERPA_ONNX_ENABLE_PORTAUDIO=OFF \
        -DSHERPA_ONNX_ENABLE_JNI=ON -DSHERPA_ONNX_ENABLE_C_API=OFF \
        -DSHERPA_ONNX_ENABLE_WEBSOCKET=OFF "${shared_sources[@]}"
    "$cmake_bin" --build "$build_dir" --target sherpa-onnx-jni --parallel "${SHERPA_JOBS:-2}"
    mkdir -p "$work_dir/out/$abi"
    cp "$build_dir/lib/libsherpa-onnx-jni.so" "$work_dir/out/$abi/libsherpa-onnx-jni.so"
    "$ndk_dir/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$work_dir/out/$abi/libsherpa-onnx-jni.so"
done
python3 - "$work_dir/downloads/sherpa.aar" "$work_dir/out" "$work_dir/sherpa-shared-2.0.3.aar" <<'PY'
import pathlib, sys, zipfile
source, native, target = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3])
with zipfile.ZipFile(source) as src, zipfile.ZipFile(target, 'w', compression=zipfile.ZIP_DEFLATED) as dst:
    for entry in src.infolist():
        if not entry.filename.startswith('jni/'):
            dst.writestr(entry, src.read(entry))
    for abi in ('arm64-v8a', 'armeabi-v7a', 'x86_64'):
        dst.write(native / abi / 'libsherpa-onnx-jni.so', f'jni/{abi}/libsherpa-onnx-jni.so')
print(target)
PY
