---
name: install-opencv
description: Install the OpenCV 4.9.0 native Java library (libopencv_java490) that grocery-expenses-pipeline needs, and work out the -Djava.library.path to run it with. Use when the pipeline fails with "UnsatisfiedLinkError: no opencv_java490 in java.library.path", or when the user asks to install or set up OpenCV for this project.
argument-hint: [install-dir]
---

# Install OpenCV for grocery-expenses-pipeline

Arguments from the user: `$ARGUMENTS`
- 1st: directory to install the native library into (optional, Linux only, default `~/.local/lib/opencv-4.9.0`)

All commands run from the repository root.

## Background

- The app depends on `org.openpnp:opencv:4.9.0-0` (see `pom.xml`). That jar supplies the Java classes.
- `ReceiptOCR` calls `System.loadLibrary(Core.NATIVE_LIBRARY_NAME)`, so the JVM looks for the native library on `java.library.path`. On Linux the file is `libopencv_java490.so`, on macOS `libopencv_java490.dylib`.
- **The native version must match the Java classes exactly (4.9.0).** Don't use packages with a different version. For example, Ubuntu 24.04's `libopencv-java` is 4.6.0 (`libopencv_java460.so`). It won't load under the `opencv_java490` name, and its API doesn't match the 4.9.0 classes either.

## 1. Identify the OS

```bash
uname -s
```

- `Linux` → follow "Linux" below.
- `Darwin` → follow "macOS (MacPorts)" below.
- Anything else → stop and tell the user this platform isn't supported by the skill.

## Linux

The openpnp jar bundles prebuilt, self-contained native libraries under `nu/pattern/opencv/<os>/<arch>/`. Extracting the matching one is the preferred install method. Nothing gets compiled and no root access is needed.

### L1. Check whether it's already installed

```bash
DIR="${1:-$HOME/.local/lib/opencv-4.9.0}"
ls "$DIR"/libopencv_java490.so 2>/dev/null
```

If the library is already there, skip to "Verify with the real app".

### L2. Find the bundled library

The jar is in the local Maven repository. If it's missing, run `mvn -q dependency:resolve` (or build the project) first.

```bash
JAR=$(find ~/.m2/repository/org/openpnp/opencv/4.9.0-0 -name 'opencv-4.9.0-0.jar' | head -1)
unzip -l "$JAR" | grep -E 'nu/pattern/opencv/linux/.*/libopencv_java490\.so'
```

Pick the entry that matches `uname -m`:

| `uname -m` | jar entry |
|---|---|
| x86_64 | `nu/pattern/opencv/linux/x86_64/libopencv_java490.so` |
| aarch64 | `nu/pattern/opencv/linux/ARMv8/libopencv_java490.so` |
| armv7l | `nu/pattern/opencv/linux/ARMv7/libopencv_java490.so` |

If there's no matching entry, see "Fallback: build from source" below.

### L3. Extract it

```bash
mkdir -p "$DIR"
unzip -o -j "$JAR" "<entry from L2>" -d "$DIR"
```

Check that all of the library's own dependencies resolve:

```bash
ldd "$DIR"/libopencv_java490.so | grep 'not found'
```

The output should be empty. If something is missing, tell the user which library it is and which package probably provides it. Don't install system packages without asking.

Continue with "Verify with the real app".

## macOS (MacPorts)

On macOS, use the MacPorts `opencv4` port built with the `+java` variant. It installs the JNI library at:

```
/opt/local/libexec/opencv4/java/jni/libopencv_java490.dylib
```

### M1. Check whether it's already installed

```bash
DIR=/opt/local/libexec/opencv4/java/jni
ls "$DIR"/libopencv_java490.dylib 2>/dev/null
port installed opencv4
```

- If the `.dylib` exists, skip to "Verify with the real app".
- If `port` isn't found, MacPorts isn't installed. Stop and tell the user to install MacPorts (https://www.macports.org/install.php) first.
- If `opencv4` is installed but without `+java`, or its version isn't 4.9.0, tell the user. A different version produces a differently named library (for example `libopencv_java4100.dylib`) that won't load as `opencv_java490`.

### M2. Install it

This needs sudo, so ask the user before running it, or give them the command to run themselves:

```bash
sudo port install opencv4 +java
```

If `opencv4` is already installed without `+java`, the variant has to be added with `sudo port upgrade --enforce-variants opencv4 +java`.

### M3. Check the dependencies

```bash
otool -L "$DIR"/libopencv_java490.dylib
```

Every `/opt/local/lib/opencv4/libopencv_*.409.dylib` it lists must exist. If one is missing, the port install is broken. Tell the user, and suggest `sudo port -f activate opencv4` or reinstalling the port.

Continue with "Verify with the real app".

## Verify with the real app

Run the sample receipt with the library path set:

```bash
java -Djava.library.path="$DIR" -jar target/grocery-expenses-pipeline-1.0-SNAPSHOT.jar \
  -file src/test/resources/samples/IMG_5213.jpeg -storeName Undefined 2>&1 | tail -20
```

- If the `UnsatisfiedLinkError ... opencv_java490` is gone, OpenCV works. This command doesn't pass `-Djna.library.path`, so a later `Unable to load library 'tesseract'` error is expected and still means OpenCV loaded. Point the user to `/install-tesseract` only if Tesseract isn't actually installed.
- If the error is still there, check that the path is absolute and that the file name is exactly `libopencv_java490.so` (or `.dylib`).

## Report

Tell the user:
- where the library is (`$DIR`),
- the flag to use: `-Djava.library.path=<DIR>`,
- that the `parse-receipt` skill needs this flag on its `java` command line. Its `check-prereqs.sh` looks in both the Linux default directory and the MacPorts directory, so it should find the library automatically.

## Fallback: build from source (Linux)

Use this only if the jar has no library for the platform. Ask the user before starting, because it takes a long time and needs build tools (cmake, a C++ compiler, ant, a JDK).

```bash
git clone --depth 1 --branch 4.9.0 https://github.com/opencv/opencv.git /tmp/opencv-src
cmake -S /tmp/opencv-src -B /tmp/opencv-build -DBUILD_SHARED_LIBS=OFF -DBUILD_JAVA=ON \
  -DBUILD_TESTS=OFF -DBUILD_PERF_TESTS=OFF -DBUILD_opencv_python3=OFF
cmake --build /tmp/opencv-build -j"$(nproc)"
cp /tmp/opencv-build/lib/libopencv_java490.* "$DIR"/
```

Check the cmake output for `Java: ... YES` before building. If Java bindings are disabled, ant or `JAVA_HOME` is missing.
