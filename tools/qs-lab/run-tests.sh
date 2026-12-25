#!/bin/sh
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT HUP INT TERM
javac -d "$TMP" "$ROOT/java/MethodResolver.java" "$ROOT/java/MethodResolverHostTest.java"
java -cp "$TMP" MethodResolverHostTest
python3 -m unittest discover -s "$ROOT/tests" -v
