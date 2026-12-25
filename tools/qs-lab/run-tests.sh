#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
REPO_ROOT=$(CDPATH= cd -- "$ROOT/../.." && pwd)
if [ ! -f "$REPO_ROOT/app/src/main/java/io/github/hyeokyoo/tabqp/GridColumns.java" ]; then
    REPO_ROOT=$(CDPATH= cd -- "$ROOT/.." && pwd)
fi
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT HUP INT TERM

javac -d "$TMP" \
    "$REPO_ROOT/app/src/main/java/io/github/hyeokyoo/tabqp/GridColumns.java" \
    "$REPO_ROOT/app/src/main/java/io/github/hyeokyoo/tabqp/MultiSimSpanPolicy.java" \
    "$REPO_ROOT/app/src/main/java/io/github/hyeokyoo/tabqp/GridLayout.java" \
    "$REPO_ROOT/app/src/main/java/io/github/hyeokyoo/tabqp/GridTileDataAdapter.java" \
    "$REPO_ROOT/app/src/test/java/com/android/systemui/samsung/quicksetting/domain/model/GridTileData.java" \
    "$REPO_ROOT/app/src/main/java/io/github/hyeokyoo/tabqp/Stock.java" \
    "$REPO_ROOT/app/src/main/java/io/github/hyeokyoo/tabqp/QSPanelItemAdapter.java" \
    "$REPO_ROOT/app/src/test/java/io/github/hyeokyoo/tabqp/FakeQSPanelItem.java" \
    "$REPO_ROOT/app/src/test/java/com/android/systemui/samsung/quicksetting/domain/model/items/QuickTileBox.java" \
    "$REPO_ROOT/app/src/test/java/com/android/systemui/samsung/quicksetting/domain/model/items/MultiSimPreferredBar.java" \
    "$ROOT/java/MethodResolver.java" \
    "$ROOT/java/MethodResolverHostTest.java" \
    "$ROOT/java/GridColumnsHostTest.java" \
    "$ROOT/java/MultiSimSpanPolicyHostTest.java" \
    "$ROOT/java/GridLayoutHostTest.java" \
    "$ROOT/java/GridTileDataAdapterHostTest.java" \
    "$ROOT/java/QSPanelItemAdapterHostTest.java"

java -cp "$TMP" MethodResolverHostTest
java -cp "$TMP" io.github.hyeokyoo.tabqp.GridColumnsHostTest
java -cp "$TMP" io.github.hyeokyoo.tabqp.MultiSimSpanPolicyHostTest
java -cp "$TMP" io.github.hyeokyoo.tabqp.GridLayoutHostTest
java -cp "$TMP" io.github.hyeokyoo.tabqp.GridTileDataAdapterHostTest
java -cp "$TMP" io.github.hyeokyoo.tabqp.QSPanelItemAdapterHostTest
python3 -m unittest discover -s "$ROOT/tests" -v
