#!/bin/sh
# Compile the pure-Java classes (no Android) plus the tests, run them. Non-zero exit on failure.
set -e
cd "$(dirname "$0")"
OUT=out
rm -rf "$OUT"; mkdir -p "$OUT"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -d "$OUT" ../src/com/jack/tvgames/UpdateInfo.java ./*Test.java
for t in ./*Test.java; do
  java -Dfile.encoding=UTF-8 -cp "$OUT" "com.jack.tvgames.$(basename "$t" .java)"
done
