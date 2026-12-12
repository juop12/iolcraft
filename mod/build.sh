#!/usr/bin/env bash
# Build the IOL Craft mod and copy the jar into ../release/mods/ (what judges install).
# Uses the JDK 25 bundled with the Minecraft launcher, so no Java install is needed.
set -euo pipefail
cd "$(dirname "$0")"

if [[ -z "${JAVA_HOME:-}" ]]; then
	JAVA_HOME="$(ls -d "$HOME/Library/Application Support/minecraft/runtime/java-runtime-epsilon/"*/java-runtime-epsilon/jre.bundle/Contents/Home 2>/dev/null | head -1 || true)"
	[[ -n "$JAVA_HOME" ]] || { echo "No JDK 25 found: launch Minecraft 26.4 once, or set JAVA_HOME." >&2; exit 1; }
fi
export JAVA_HOME
echo "Using JDK: $JAVA_HOME"

./gradlew build

JAR="$(ls build/libs/iolcraft-*.jar | grep -v sources | head -1)"
rm -f ../release/mods/iolcraft-*.jar
cp "$JAR" ../release/mods/
echo
echo "Built: $PWD/$JAR"
echo "Copied to: $(cd ../release/mods && pwd)/$(basename "$JAR")"
