#!/bin/sh
# Compile-checks the Android probe against android.jar. Not a test: it only
# proves the POC compiles. Run from the OpenRCS root.
set -eu
SDK="${ANDROID_SDK:-$HOME/Android/Sdk}"
JAR="$SDK/platforms/android-34/android.jar"
OUT="/tmp/opencode/probe-classes"
rm -rf "$OUT"
mkdir -p "$OUT" /tmp/opencode
javac -cp "$JAR" -d "$OUT" $(find transport/probe -name '*.java')
echo "probe compiles OK"
