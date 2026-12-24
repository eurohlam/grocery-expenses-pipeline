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

If something is missing, run the matching skill, let it finish, then run the check script again:
- `OPENCV_DIR=MISSING` → `install-opencv`
- `JNA_PATH=MISSING` or `TESSDATA=MISSING` → `install-tesseract`

Continue only when the script exits with 0 and all three values are set. If a skill can't install its library (for example, the user declines sudo), stop and report what's still missing. Don't run the jar without these paths.

Shell variables don't carry over between commands, so write the detected paths into the `java` command literally.

## 2. Build the jar if needed

Jar: `target/grocery-expenses-pipeline-1.0-SNAPSHOT.jar`

Rebuild if the jar is missing, or `pom.xml` or any file under `src/main` is newer than it:

```bash
find pom.xml src/main -newer target/grocery-expenses-pipeline-1.0-SNAPSHOT.jar -type f | head -1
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

If the argument is a directory, process every image in it (`*.jpg`, `*.jpeg`, `*.png`, case-insensitive). If it has subfolders, treat each subfolder name as the `storeName` for the images inside it (the `<folder>/<storeName>/<images>` layout that `run_pipeline.sh` uses). Run the jar once per image, as above, but `tee` each run to its own log (for example `/tmp/parse-receipt-<storeName>-<image name>.log`) so later runs don't overwrite earlier results. Run the prerequisite check once, not once per image. Don't use `run_pipeline.sh` directly: its library paths are hardcoded for one MacPorts install, and it always posts to `http://localhost:7080/api/receipt/`.

## 4. Extract the result

`MainCLI` prints the JSON only when `-restEndpoint` is used. Otherwise you have to rebuild the result from the log:

- **Items:** between the lines `===> Parsing and converting started` and `<=== Parsing and converting finished`, each log line has the form `   <item> = <price>`. A price of `null` means the parser found no price for that line.
- **JSON (if an endpoint was used):** the line `Sending json {...} to REST-service` contains the exact JSON payload: `{"storeName": ..., "items": [{"item": ..., "price": ...}]}`.
- **Raw OCR text:** after `===> OCR result:`. Useful for explaining missing or garbled items.
- **Merged lines:** the `Found multiline:` lines show which OCR lines the parser joined. A real item joined onto a header line (for example `Tax Invoice ... GST No. ... <item> <price>`) is dropped from the parsed items.

Known parser limitations to check for:
- The SUBTOTAL/TOTAL/BALANCE line is often returned as an item, sometimes merged with the item above it (for example `#Rainbow Youth 0.2 20 SUBTOTAL = 139.00`). It isn't an expense.
- Some item lines that have a valid price in the OCR text are missing from the parsed items. Compare the item lines in the raw OCR text with the parsed list to find them.

## 5. Report to the user

For each receipt, show:
1. File name and store name.
2. A markdown table with the columns Item | Price.
3. The sum of the parsed item prices, excluding any SUBTOTAL/TOTAL/BALANCE entry. Compare it with the receipt total (from that entry or the raw OCR text) and point out any mismatch.
4. List these separately as "needs review". Don't silently fix them:
   - items with no price,
   - item lines from the OCR text that are missing from the parsed list, with their OCR price,
   - the total line if it was parsed as an item,
   - prices that look wrong (for example a single item far more expensive than similar ones),
   - obvious OCR noise in names (random symbols, broken words).
5. If the sum doesn't match the total, look at the receipt image itself to find the misread or missing lines. Report what the image shows next to the parser's values, and keep the parser output unchanged.

For several receipts, finish with a summary table: store | receipt count | total.

Mention whether the result was sent to the REST endpoint and what the response status was (from the `Response from REST-service ... statusCode=` log line).

## Troubleshooting

- `No input file provided`: the `-file` argument is missing.
- `Illegal name of argument`: an unknown flag was passed. Valid flags are `-file`, `-storeName`, `-restEndpoint`, `-tessdataPath`, `-debugImages`.
- Empty or garbled OCR output: rerun with `-debugImages` and look at the dumped stage images to find which preprocessing stage degraded the image.
- `WARNING: ... sun.misc.Unsafe` / `restricted method in java.lang.System` and `SLF4J(W): No SLF4J providers`: harmless on newer JDKs. Ignore them.
- `Failed to communicate with REST-service`: the endpoint is unreachable. The parsing result is still valid, so report it anyway.
