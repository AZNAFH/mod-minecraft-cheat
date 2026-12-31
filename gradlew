#!/bin/sh
set -e
APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
if [ -f "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" ]; then
    exec java -classpath "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain "$@"
elif command -v gradle >/dev/null 2>&1; then
    exec gradle "$@"
else
    echo "ERROR: gradle-wrapper.jar tidak ditemukan dan Gradle sistem tidak terinstal."
    echo "Jalankan 'gradle wrapper' sekali atau instal Gradle dari https://gradle.org/install/"
    exit 1
fi
