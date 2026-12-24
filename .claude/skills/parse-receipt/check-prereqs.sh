#!/usr/bin/env bash
# Detects the native libraries grocery-expenses-pipeline needs and prints:
#   OPENCV_DIR=<dir with libopencv_java490.*>   -> -Djava.library.path
#   JNA_PATH=<dir with libtesseract.*>          -> -Djna.library.path
#   TESSDATA=<dir with eng.traineddata>         -> -tessdataPath
# A value of MISSING means that prerequisite isn't installed.
# Exit code: 0 if everything was found, 1 otherwise.

find_lib_dir() {  # $1 = file name glob; prints the dir of the first match
  local d f
  for d in /opt/local/libexec/opencv4/java/jni "$HOME/.local/lib/opencv-4.9.0" /usr/local/lib /usr/local/lib64 \
           /usr/lib/x86_64-linux-gnu /usr/lib/aarch64-linux-gnu /usr/lib64 /usr/lib \
           /usr/lib/jni /opt/homebrew/lib /opt/local/lib; do
    f=$(ls "$d"/$1 2>/dev/null | head -1)
    if [ -n "$f" ]; then dirname "$f"; return 0; fi
  done
  return 1
}

OPENCV_DIR=$(find_lib_dir 'libopencv_java490.*')
JNA_PATH=$(find_lib_dir 'libtesseract.*')

TESSDATA=$(tesseract --list-langs 2>&1 | sed -n 's/.*languages in "\(.*\)".*/\1/p' | sed 's:/*$::')
[ -n "$TESSDATA" ] && [ -f "$TESSDATA/eng.traineddata" ] || TESSDATA=

echo "OPENCV_DIR=${OPENCV_DIR:-MISSING}"
echo "JNA_PATH=${JNA_PATH:-MISSING}"
echo "TESSDATA=${TESSDATA:-MISSING}"

[ -n "$OPENCV_DIR" ] && [ -n "$JNA_PATH" ] && [ -n "$TESSDATA" ]
