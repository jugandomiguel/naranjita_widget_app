#!/usr/bin/env bash
# Uso: ./release.sh "notas de la versión"   (requiere gh autenticado y subir antes versionCode/versionName)
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/jdk/jdk-21.0.13.1+2}"
NOTES="${1:-Mejoras y correcciones}"
CODE=$(grep -oP 'versionCode = \K[0-9]+' app/build.gradle.kts)
NAME=$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts)
./gradlew assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
~/Android/Sdk/build-tools/36.0.0/apksigner verify "$APK"
SHA=$(sha256sum "$APK" | cut -d' ' -f1)
OUT=$(mktemp -d)
cp "$APK" "$OUT/app-release.apk"
printf '{"versionCode":%s,"versionName":"%s","notes":"%s","sha256":"%s"}\n' "$CODE" "$NAME" "$NOTES" "$SHA" > "$OUT/version.json"
gh release create "v$NAME" "$OUT/app-release.apk" "$OUT/version.json" --title "v$NAME" --notes "$NOTES"
