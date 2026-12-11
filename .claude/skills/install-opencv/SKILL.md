---
name: install-opencv
description: Install the OpenCV 4.9.0 native Java library (libopencv_java490) that grocery-expenses-pipeline needs, and work out the -Djava.library.path to run it with. Use when the pipeline fails with "UnsatisfiedLinkError: no opencv_java490 in java.library.path", or when the user asks to install or set up OpenCV for this project.
argument-hint: [install-dir]
---

# Install OpenCV for grocery-expenses-pipeline

Arguments from the user: `$ARGUMENTS`
- 1st: directory to install the native library into (optional, default `~/.local/lib/opencv-4.9.0`)

All commands run from the repository root.

## Background

- The app depends on `org.openpnp:opencv:4.9.0-0` (see `pom.xml`). That jar supplies the Java classes.
- `ReceiptOCR` calls `System.loadLibrary(Core.NATIVE_LIBRARY_NAME)`, so the JVM looks for the native library on `java.library.path`. On Linux the file is `libopencv_java490.so`, on macOS `libopencv_java490.dylib`.
- **The native version must match the Java classes exactly (4.9.0).** Don't use distro packages with a different version. For example, Ubuntu 24.04's `libopencv-java` is 4.6.0 (`libopencv_java460.so`). It won't load under the `opencv_java490` name, and its API doesn't match the 4.9.0 classes either.
- The openpnp jar bundles prebuilt, self-contained native libraries under `nu/pattern/opencv/<os>/<arch>/`. Extracting the matching one is the preferred install method. Nothing gets compiled and no root access is needed.

## 1. Check whether it's already installed

```bash
DIR="${1:-$HOME/.local/lib/opencv-4.9.0}"
ls "$DIR"/libopencv_java490.* 2>/dev/null
```

If the library is already there, skip to step 4 (verify).

## 2. Find the bundled library

The jar is in the local Maven repository. If it's missing, run `mvn -q dependency:resolve` (or build the project) first.

```bash
JAR=$(find ~/.m2/repository/org/openpnp/opencv/4.9.0-0 -name 'opencv-4.9.0-0.jar' | head -1)
unzip -l "$JAR" | grep -E 'nu/pattern/opencv/.*/libopencv_java490\.(so|dylib)'
```

Pick the entry that matches the platform:

| `uname -s` / `uname -m` | jar entry |
|---|---|
| Linux / x86_64 | `nu/pattern/opencv/linux/x86_64/libopencv_java490.so` |
| Linux / aarch64 | `nu/pattern/opencv/linux/ARMv8/libopencv_java490.so` |
| Linux / armv7l | `nu/pattern/opencv/linux/ARMv7/libopencv_java490.so` |
| Darwin / x86_64 or arm64 | the `osx/...` entry listed by the command above |

If there's no matching entry, see "Fallback: build from source" below.

## 3. Extract it

```bash
mkdir -p "$DIR"
unzip -o -j "$JAR" "<entry from step 2>" -d "$DIR"
```

Check that all of the library's own dependencies resolve. On Linux run `ldd "$DIR"/libopencv_java490.so | grep 'not found'`, on macOS run `otool -L`. The output should be empty. If something is missing, tell the user which library it is and which package probably provides it. Don't install system packages without asking.

## 4. Verify with the real app

Run the sample receipt with the library path set:

```bash
java -Djava.library.path="$DIR" -jar target/grocery-expenses-pipeline-1.0-SNAPSHOT.jar \
  -file src/test/resources/samples/IMG_5213.jpeg -storeName Undefined 2>&1 | tail -20
```

- If the `UnsatisfiedLinkError ... opencv_java490` is gone, OpenCV works. A later failure that mentions Tesseract or tessdata is a separate problem; point the user to `/install-tesseract`.
- If the error is still there, check that the path is absolute and that the file name is exactly `libopencv_java490.so` (or `.dylib`).

## 5. Report

Tell the user:
- where the library was installed,
- the flag to use: `-Djava.library.path=<DIR>`,
- that the `parse-receipt` skill needs this flag on its `java` command line (offer to add it there, or to the project memory, so later runs pick it up).

## Fallback: build from source

Use this only if the jar has no library for the platform. Ask the user before starting, because it takes a long time and needs build tools (cmake, a C++ compiler, ant, a JDK).

```bash
git clone --depth 1 --branch 4.9.0 https://github.com/opencv/opencv.git /tmp/opencv-src
cmake -S /tmp/opencv-src -B /tmp/opencv-build -DBUILD_SHARED_LIBS=OFF -DBUILD_JAVA=ON \
  -DBUILD_TESTS=OFF -DBUILD_PERF_TESTS=OFF -DBUILD_opencv_python3=OFF
cmake --build /tmp/opencv-build -j"$(nproc)"
cp /tmp/opencv-build/lib/libopencv_java490.* "$DIR"/
```

Check the cmake output for `Java: ... YES` before building. If Java bindings are disabled, ant or `JAVA_HOME` is missing.
