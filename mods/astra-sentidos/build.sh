#!/bin/sh
# Compila o Astra Sentidos sem Gradle: o código só usa classes do Forge por nome e o Minecraft por reflexão.
set -eu
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/stubs build/classes
javac --release 8 -d build/stubs $(find stubs -name '*.java')
javac --release 8 -cp build/stubs -d build/classes $(find src -name '*.java')
cp -r resources/. build/classes/
(cd build/classes && find . -exec touch -t 202601010000 {} + && jar --create --file ../astra-sentidos-1.1.jar --date=2026-01-01T00:00:00Z -C . .)
echo build/astra-sentidos-1.1.jar
