---
name: parse-receipt
description: Parse grocery receipt images (jpeg/png) into item/price lists using this repo's grocery-expenses-pipeline OCR app (Tesseract + OpenCV, Java). Use when the user wants to scan, OCR, parse, or extract expenses from a receipt photo, or process a folder of receipts.
argument-hint: <image-or-folder> [storeName] [restEndpoint]
---

# Parse grocery receipts

Arguments from the user: `$ARGUMENTS`
- 1st: path to a receipt image, or a folder of receipts (required — ask if missing)
- 2nd: store name (optional, default `Undefined`)
- 3rd: REST endpoint to POST the JSON result to (optional — only send if given or asked)

All commands run from the repository root.

## 1. Check prerequisites (OpenCV and Tesseract)

Run the check script:

```bash
bash .claude/skills/parse-receipt/check-prereqs.sh
```

It prints three values. A value of `MISSING` means that prerequisite isn't installed:

| Value | What it is | Used as |
|---|---|---|
| `OPENCV_DIR` | directory containing `libopencv_java490.so` / `.dylib` | `-Djava.library.path=<OPENCV_DIR>` |
| `JNA_PATH` | directory containing `libtesseract.so*` / `.dylib` | `-Djna.library.path=<JNA_PATH>` |
| `TESSDATA` | tessdata directory containing `eng.traineddata` | `-tessdataPath <TESSDATA>` |

If something is missing, call the matching skill through the Skill tool, let it finish, then run the check script again:
- `OPENCV_DIR=MISSING` → `install-opencv`
- `JNA_PATH=MISSING` or `TESSDATA=MISSING` → `install-tesseract`

Continue only when the script exits with 0 and all three values are set. If a skill can't install its library (for example, the user declines sudo), stop and report what's still missing. Don't run the jar without these paths.

Shell variables don't carry over between commands, so write the detected paths into the `java` command literally.

## 2. Build the jar if needed

Jar: `target/grocery-expenses-pipeline-1.0-SNAPSHOT.jar`

Rebuild if the jar is missing, or any file under `src/main` is newer than it:

```bash
find src/main -newer target/grocery-expenses-pipeline-1.0-SNAPSHOT.jar -type f | head -1
mvn -q clean package -DskipTests
```

## 3. Run the pipeline

### Single image

Use the paths found in step 1:

```bash
java -Djava.library.path=<OPENCV_DIR> \
  -Djna.library.path=<JNA_PATH> \
  -jar target/grocery-expenses-pipeline-1.0-SNAPSHOT.jar \
  -file <image> \
  -storeName <storeName> \
  -tessdataPath <TESSDATA> \
  2>&1 | tee /tmp/parse-receipt.log
```

Optional flags:
- `-restEndpoint <url>`: POST the resulting JSON to a REST service. Only add it when the user supplied an endpoint or asked to send the result.
- `-debugImages`: save the preprocessed image after each stage (grayscale, blur, deskew, adaptive threshold). Use when OCR output is poor.

If the run still fails with `UnsatisfiedLinkError` or another native library load error, the detected path is wrong or the library is broken. Stop, tell the user which library failed to load, and point them to the matching setup skill (`opencv_java490` → `install-opencv`; `tesseract`, tessdata or `traineddata` → `install-tesseract`). Don't guess paths.

### Folder of receipts

If the argument is a directory, process every image in it (`*.jpg`, `*.jpeg`, `*.png`, case-insensitive). If it has subfolders, treat each subfolder name as the `storeName` for the images inside it (the `<folder>/<storeName>/<images>` layout that `run_pipeline.sh` uses). Run the jar once per image, as above. Run the prerequisite check once, not once per image. Don't use `run_pipeline.sh` directly, because its paths are hardcoded for macOS.

## 4. Extract the result

`MainCLI` prints the JSON only when `-restEndpoint` is used. Otherwise you have to rebuild the result from the log:

- **Items:** between the lines `===> Parsing and converting started` and `<=== Parsing and converting finished`, each log line has the form `   <item> = <price>`. A price of `null` means the parser found no price for that line.
- **JSON (if an endpoint was used):** the line `Sending json {...} to REST-service` contains the exact JSON payload: `{"storeName": ..., "items": [{"item": ..., "price": ...}]}`.
- **Raw OCR text:** after `===> OCR result:`. Useful for explaining missing or garbled items.

## 5. Report to the user

For each receipt, show:
1. File name and store name.
2. A markdown table with the columns Item | Price.
3. The sum of all parsed prices. If the receipt has a TOTAL/BALANCE line, compare the two and point out any mismatch.
4. Items with no price, or obvious OCR noise (random symbols, broken words). List these separately as "needs review". Don't silently fix them.

For several receipts, finish with a summary table: store | receipt count | total.

Mention whether the result was sent to the REST endpoint and what the response status was (from the `Response from REST-service ... statusCode=` log line).

## Troubleshooting

- `No input file provided`: the `-file` argument is missing.
- `Illegal name of argument`: an unknown flag was passed. Valid flags are `-file`, `-storeName`, `-restEndpoint`, `-tessdataPath`, `-debugImages`.
- Empty or garbled OCR output: rerun with `-debugImages` and look at the dumped stage images to find which preprocessing stage degraded the image.
- `Failed to communicate with REST-service`: the endpoint is unreachable. The parsing result is still valid, so report it anyway.
