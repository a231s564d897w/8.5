#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
REPO_ROOT=$(CDPATH= cd -- "$ROOT/../.." && pwd)
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT HUP INT TERM

javac -d "$TMP" \
    "$REPO_ROOT/app/src/main/java/io/github/hyeokyoo/tabqp/GridColumns.java" \
    "$ROOT/java/MethodResolver.java" \
    "$ROOT/java/MethodResolverHostTest.java" \
    "$ROOT/java/GridColumnsHostTest.java"

java -cp "$TMP" MethodResolverHostTest
java -cp "$TMP" io.github.hyeokyoo.tabqp.GridColumnsHostTest
python3 -m unittest discover -s "$ROOT/tests" -v
