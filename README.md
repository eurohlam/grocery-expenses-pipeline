# grocery-expenses-pipeline

The idea of this project is to create a simple command-line pipeline that parses grocery receipts and converts them into
a key-value table that can be represented as a HashTable or a JSON.
The project is implemented in Java 21 and uses:

- [Tesseract](https://github.com/tesseract-ocr/) 5.x as the OCR engine, through [tess4j](https://github.com/nguyenq/tess4j) 5.23.0
- [OpenCV 4.9.0](https://opencv.org/) (`org.openpnp:opencv:4.9.0-0`) to prepare the receipt image before OCR

Before OCR the image is upscaled so its shorter side is at least 1000 pixels, converted to grayscale, and deskewed.
`ReceiptOCR` also has a bilateral blur and an adaptive threshold step. They are not part of the default chain, because
on photographed receipts they make Tesseract's prices worse.

> [!NOTE]
> There are plenty of similar projects on GitHub. Most of them are implemented in Python, a few in Java. Modern AI assistants can parse
> receipts very well, but the free versions are usually limited to a few images per day.
> So I decided to do my own implementation in Java.

The native libraries have to match the Java dependencies exactly: OpenCV **4.9.0** (`libopencv_java490`) and Tesseract **5.x**.
tess4j 5.23.0 loads both `libtesseract` and `libleptonica` through JNA, so the directory given to `-Djna.library.path`
must contain both.

## macOS (MacPorts)

```bash
sudo port install tesseract tesseract-eng
sudo port install opencv4 +java
```

Check the result:

```bash
tesseract --version
port contents opencv4 | grep java
```

OpenCV installs:

```
/opt/local/libexec/opencv4/java/jni/libopencv_java490.dylib
```

Tesseract installs `libtesseract.dylib` and its dependency `libleptonica.dylib` in `/opt/local/lib`, and the language
data in `/opt/local/share/tessdata/` (the app's default). Use `/opt/local/lib` for `-Djna.library.path`. The MacPorts
archive directory of the tesseract port (`/opt/local/var/macports/software/tesseract/.../opt/local/lib`) contains only
`libtesseract` and the run fails with `Unable to load library 'leptonica'`.

## Linux

Tesseract 5.x from the distribution, with the English language data:

```bash
# Debian / Ubuntu
sudo apt-get install -y tesseract-ocr tesseract-ocr-eng libtesseract-dev
# Fedora / RHEL
sudo dnf install -y tesseract tesseract-langpack-eng tesseract-devel
```

`tesseract --list-langs` prints the tessdata directory, for example `/usr/share/tesseract-ocr/5/tessdata`. Pass it as
`-tessdataPath`. `libtesseract` in `/usr/lib` needs no `-Djna.library.path`.

Don't install OpenCV from the distribution: its version won't be 4.9.0, and `libopencv_java460` will not load as
`opencv_java490`. The OpenCV jar already bundles the matching native library. Extract it:

```bash
JAR=$(find ~/.m2/repository/org/openpnp/opencv/4.9.0-0 -name 'opencv-4.9.0-0.jar' | head -1)
# linux/x86_64, linux/ARMv8 or linux/ARMv7, matching `uname -m`
mkdir -p ~/.local/lib/opencv-4.9.0
unzip -o -j "$JAR" nu/pattern/opencv/linux/x86_64/libopencv_java490.so -d ~/.local/lib/opencv-4.9.0
```

Use `-Djava.library.path=$HOME/.local/lib/opencv-4.9.0`.

## Build

```bash
mvn clean package
```

## Run

macOS, with the libraries above:

```bash
java \
    -Djna.library.path=/opt/local/lib \
    -Djava.library.path=/opt/local/libexec/opencv4/java/jni/ \
    -jar target/grocery-expenses-pipeline-1.0-SNAPSHOT.jar \
    -file src/test/resources/samples/IMG_5213.jpeg \
    -storeName PackNSave \
    -tessdataPath /opt/local/share/tessdata/ \
    -restEndpoint http://localhost:7080/api/receipt/
```

Arguments:

| Argument | Required | Meaning |
|---|---|---|
| `-file <path>` | yes | receipt image to process |
| `-storeName <name>` | no | store the receipt came from. Default `Undefined` |
| `-tessdataPath <dir>` | no | directory containing `eng.traineddata`. Default `/opt/local/share/tessdata/` |
| `-restEndpoint <url>` | no | POST the result JSON (`{"storeName", "items": [{"item", "price"}]}`) here |
| `-debugImages` | no | write each preprocessing stage to `output/NN_<stage>.jpg` |

`ReceiptOCR` calls `System.loadLibrary(Core.NATIVE_LIBRARY_NAME)`, so OpenCV is found only through `-Djava.library.path`.

## A folder of receipts

Lay images out as `input/<storeName>/*.jpeg`. `run_pipeline.sh` walks that layout and posts every result to
`http://localhost:7080/api/receipt/`. Its library paths are hardcoded for one MacPorts install; `TESSERACT_LIB_PATH`
must be `/opt/local/lib` (see above) or the run fails loading Leptonica.

## Run it with an AI assistant

The repository ships agent skills in `.claude/skills/`. Claude Code and Cursor pick them up, so you can ask in chat
instead of assembling the `java` command yourself.

Parse one receipt, or every image in a folder:

```text
/parse-receipt input/woolworths/IMG_5649.jpeg
/parse-receipt input/packnsave
/parse-receipt input/woolworths/IMG_5649.jpeg woolworths http://localhost:7080/api/receipt/
```

The arguments are the image or folder (required), the store name (optional, default `Undefined`) and a REST endpoint
(optional; the result is only sent when you give one). A folder laid out as `<folder>/<storeName>/<images>` uses each
subfolder name as the store name. A plain request such as "parse the receipts in input/woolworths" runs the same skill.

The `parse-receipt` skill then:

1. Runs `.claude/skills/parse-receipt/check-prereqs.sh`, which prints the OpenCV, Tesseract and tessdata directories.
   If one is missing it follows `install-opencv` or `install-tesseract` and checks again.
2. Rebuilds the jar when `pom.xml` or anything under `src/main` is newer than it.
3. Runs the pipeline once per image and reads the items back out of the log.
4. Reports a table of item and price, the sum of the item prices, and how that sum compares with the receipt total.
   Lines such as SUBTOTAL, TOTAL, BALANCE and EFTPOS are left out of the sum. Items with no price, lines the parser
   dropped, and obvious OCR noise are listed separately as "needs review". When the sum and the total disagree, it
   reads the receipt photo and shows what the photo says next to the parser's values. It does not change the parser
   output.

`install-opencv` and `install-tesseract` can also be run on their own, for example `/install-opencv` or
`/install-tesseract`, when the pipeline fails to load a native library.
