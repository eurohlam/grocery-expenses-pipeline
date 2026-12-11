---
name: install-tesseract
description: Install Tesseract OCR (native libtesseract plus tessdata language files) for grocery-expenses-pipeline, and work out the -tessdataPath and -Djna.library.path values to run it with. Use when the pipeline fails loading Tesseract (UnsatisfiedLinkError for "tesseract", "Unable to load library", "Error opening data file", "Failed loading language"), or when the user asks to install or set up Tesseract for this project.
argument-hint: [languages, e.g. eng+deu]
---

# Install Tesseract for grocery-expenses-pipeline

Arguments from the user: `$ARGUMENTS`
- 1st: Tesseract languages to make sure are installed, `+`-separated (optional, default `eng`)

All commands run from the repository root.

## Background

- The app uses `net.sourceforge.tess4j:tess4j:5.12.0` (see `pom.xml`), which loads the native `libtesseract` through JNA. It needs Tesseract **5.x** (the 5.3.x/5.4.x/5.5.x releases all work).
- On Linux, tess4j doesn't bundle native libraries, so `libtesseract` has to be installed on the system. JNA searches the standard library directories plus `-Djna.library.path`.
- `ReceiptOCR.setDatapath(...)` points at the **tessdata** directory, the one that contains `eng.traineddata`. The default is `/opt/local/share/tessdata/`, which is a macOS MacPorts path. On other systems, pass `-tessdataPath <dir>`.
- tess4j doesn't call `setLanguage`, so Tesseract uses its default language, `eng`. `eng.traineddata` must therefore be present.

## 1. Check what's already installed

```bash
tesseract --version 2>&1 | head -1
tesseract --list-langs 2>&1
ls /usr/lib/x86_64-linux-gnu/libtesseract.so* /usr/lib/aarch64-linux-gnu/libtesseract.so* /usr/local/lib/libtesseract* /opt/homebrew/lib/libtesseract* /opt/local/lib/libtesseract* 2>/dev/null
```

The first line of `--list-langs` names the tessdata directory, for example `List of available languages in "/usr/share/tesseract-ocr/5/tessdata/"`. If version 5.x is installed and every requested language is listed, skip to step 3 (verify).

## 2. Install what's missing

Show the user the commands first. They need root, so if `sudo` asks for a password, have the user run them with the `! <command>` prefix.

**Debian / Ubuntu**

```bash
sudo apt-get update
sudo apt-get install -y tesseract-ocr tesseract-ocr-eng libtesseract-dev
# extra languages: tesseract-ocr-<lang>, e.g. tesseract-ocr-deu
```

`libtesseract-dev` provides the unversioned `libtesseract.so` symlink. JNA can usually find `libtesseract.so.5` without it, but the symlink makes loading reliable.

**Fedora / RHEL:** `sudo dnf install -y tesseract tesseract-langpack-eng tesseract-devel`

**macOS:** `brew install tesseract`, which puts tessdata in `$(brew --prefix)/share/tessdata`. Or `sudo port install tesseract tesseract-eng`, which puts it in `/opt/local/share/tessdata`, the app's default.

**Missing language with no package available:** download `<lang>.traineddata` from https://github.com/tesseract-ocr/tessdata_best (more accurate) or https://github.com/tesseract-ocr/tessdata_fast into the tessdata directory. Ask the user before downloading.

Afterwards, run step 1 again to confirm.

## 3. Work out the run flags

- `TESSDATA`: the directory printed by `tesseract --list-langs`, for example `/usr/share/tesseract-ocr/5/tessdata`.
- `JNA_PATH`: needed only if `libtesseract` is outside the standard library directories (for example `/usr/local/lib`, `/opt/homebrew/lib` or `/opt/local/lib`). It's the directory that contains `libtesseract.so*` or `libtesseract*.dylib`.

## 4. Verify with the real app

OpenCV must already work for this test; otherwise the run fails earlier with `opencv_java490`. In that case, run `/install-opencv` first and add its `-Djava.library.path`.

```bash
java -Djava.library.path=<opencv dir> [-Djna.library.path=<JNA_PATH>] \
  -jar target/grocery-expenses-pipeline-1.0-SNAPSHOT.jar \
  -file src/test/resources/samples/IMG_5213.jpeg -storeName Undefined \
  -tessdataPath <TESSDATA> 2>&1 | tail -40
```

If the `===> OCR result:` section has readable text, Tesseract works. Common errors:

| Error | Cause |
|---|---|
| `Unable to load library 'tesseract'` | `libtesseract` isn't installed or isn't on the search path. Install it, or pass `-Djna.library.path`. |
| `Error opening data file .../eng.traineddata` / `Failed loading language 'eng'` | `-tessdataPath` points at the wrong directory, or `eng.traineddata` is missing. |
| `Invalid memory access` | The tess4j and native Tesseract versions don't match, for example Tesseract 4.x. Install 5.x. |

## 5. Report

Tell the user:
- the Tesseract version and installed languages,
- the flags to use: `-tessdataPath <TESSDATA>` and, if needed, `-Djna.library.path=<JNA_PATH>`,
- that the `parse-receipt` skill needs these flags on its `java` command line (offer to add them there, or to the project memory, so later runs pick them up).
