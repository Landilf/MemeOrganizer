# Shared ONNX Runtime for Sherpa

The app builds Sherpa 2.0.3 against the same Android ONNX Runtime 1.28.0 used by
its other models. The packaged AAR contains Sherpa's JNI library for ARM64,
ARMv7 and x86_64; ONNX Runtime comes from the Android Maven dependency.

Gradle builds the AAR automatically on the first app build using
`scripts/build_sherpa_shared.sh`. It requires Linux, Android NDK 28.2.13676358,
Android CMake 3.22.1, Python 3, `curl`, `sha256sum` and network access. Set
`ANDROID_SDK_ROOT` or `ANDROID_HOME`, or configure `sdk.dir` in
`local.properties`. The script verifies SHA-256 for the pinned Sherpa source,
Sherpa AAR and ONNX Runtime AAR; upstream CMake checks its own dependencies.

Intermediate files and the generated AAR live under the ignored
`build/sherpa-shared/` directory. They can be removed with the Gradle build
output, but the next build will download dependencies and compile all three
architectures again. The script defaults to two parallel compile jobs; set
`SHERPA_JOBS` to change this. CI installs the same NDK and CMake versions.
CI and release workflows cache the generated AAR separately, keyed by runner
platform and build inputs. A cache miss still builds all three architectures;
subsequent runs can reuse the AAR through `SHERPA_CACHED_AAR`.

Both workflows check the resulting APK, including builds that use the AAR cache.
Run `python3 scripts/check_sherpa_apk.py app/build/outputs/apk/debug/app-debug.apk`
with GNU `readelf` available to check ELF architecture, library presence and the
Sherpa dependency on the shared runtime. This does not execute inference.

The shared build has passed ASR smoke tests and a speech-video search check as
reported by the user. Complete validation of every supported ABI and 16 KB
Android devices remains outstanding; the DJL tokenizer has 4 KB ELF alignment.
