#!/usr/bin/env bash
set -euo pipefail

echo "======================================================"
echo "  AUTONOMA AI - BUILD SCRIPT (MC 26.3)"
echo "======================================================"

if ! command -v java >/dev/null 2>&1; then
  echo "[GAGAL] Java JDK belum terinstal. Pasang Temurin JDK sesuai gradle.properties."
  exit 1
fi

java -version

if [ -f "gradle/wrapper/gradle-wrapper.jar" ]; then
  chmod +x ./gradlew
  ./gradlew build --no-daemon
elif command -v gradle >/dev/null 2>&1; then
  gradle build --no-daemon
else
  echo "[GAGAL] gradle-wrapper.jar dan Gradle sistem tidak ditemukan."
  echo "Upload proyek ke GitHub dan jalankan workflow .github/workflows/build.yml untuk mendapat .jar otomatis."
  exit 1
fi

mkdir -p dist
rm -f dist/*.jar
for f in build/libs/*.jar; do
  case "$f" in
    *-sources.jar|*-dev.jar) ;;
    *) cp "$f" dist/ && echo "[OK] File JAR siap pakai: dist/$(basename "$f")" ;;
  esac
done

echo "Selesai! Salin file .jar di folder dist/ ke folder mods Minecraft Anda."
