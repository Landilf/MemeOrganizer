"""Check the shared Sherpa runtime in a packaged Android APK, including cache hits."""

import os
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile


def check_apk(path):
    with zipfile.ZipFile(path) as apk, tempfile.TemporaryDirectory() as work:
        for abi, machine in (("arm64-v8a", 183), ("armeabi-v7a", 40), ("x86_64", 62)):
            for name in ("libonnxruntime.so", "libsherpa-onnx-jni.so"):
                entry = f"lib/{abi}/{name}"
                if apk.namelist().count(entry) != 1:
                    raise SystemExit(f"Expected exactly one {entry} in {path}")
                data = apk.read(entry)
                # ELF little-endian e_machine identifies the actual instruction set.
                if (
                    data[:4] != b"\x7fELF"
                    or int.from_bytes(data[18:20], "little") != machine
                ):
                    raise SystemExit(f"Wrong ELF architecture in {entry}")
                library = Path(work) / name
                library.write_bytes(data)
                dynamic = subprocess.check_output(
                    ["readelf", "-d", library], text=True, env={**os.environ, "LC_ALL": "C"}
                )
                if name == "libsherpa-onnx-jni.so" and not any(
                    "(NEEDED)" in line and "[libonnxruntime.so]" in line
                    for line in dynamic.splitlines()
                ):
                    raise SystemExit(f"{entry} does not depend on shared ONNX Runtime")
            print(f"{abi}: shared Sherpa and ONNX Runtime verified")


if __name__ == "__main__":
    check_apk(sys.argv[1])
