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
    "$REPO_ROOT/app/src/main/java/io/github/hyeokyoo/tabqp/GridLayout.java" \
    "$ROOT/java/MethodResolver.java" \
    "$ROOT/java/MethodResolverHostTest.java" \
    "$ROOT/java/GridColumnsHostTest.java" \
    "$ROOT/java/GridLayoutHostTest.java"

java -cp "$TMP" MethodResolverHostTest
java -cp "$TMP" io.github.hyeokyoo.tabqp.GridColumnsHostTest
java -cp "$TMP" io.github.hyeokyoo.tabqp.GridLayoutHostTest
python3 -m unittest discover -s "$ROOT/tests" -v
