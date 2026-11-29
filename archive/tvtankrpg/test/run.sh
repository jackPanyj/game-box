#!/bin/sh
# 纯 Java 自测：地图连通、存档、战斗平衡（不需要 Android）
set -e
cd "$(dirname "$0")/.."
OUT="${TMPDIR:-/tmp}/tvtankrpg-sim"
rm -rf "$OUT" && mkdir -p "$OUT"
S=src/com/jack/tvtankrpg
javac -nowarn -d "$OUT" $S/Data.java $S/MapData.java $S/GameState.java $S/Battle.java test/Sim.java
java -cp "$OUT" com.jack.tvtankrpg.Sim
