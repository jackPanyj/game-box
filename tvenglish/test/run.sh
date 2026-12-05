#!/bin/sh
# Compile the pure-Java classes (no Android) plus the tests, run them. Non-zero exit on failure.
set -e
cd "$(dirname "$0")"
SRC=../src/com/jack/tvenglish
OUT=out
rm -rf "$OUT"; mkdir -p "$OUT"
PURE=""
for f in Lessons Quiz; do
  if [ -f "$SRC/$f.java" ]; then PURE="$PURE $SRC/$f.java"; fi
done
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -d "$OUT" $PURE ./*Test.java
for t in ./*Test.java; do
  n=$(basename "$t" .java)
  java -Dfile.encoding=UTF-8 -cp "$OUT" "com.jack.tvenglish.$n" ../assets/tvenglish/content.txt
done
