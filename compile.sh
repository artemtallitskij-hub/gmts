#!/bin/sh
# Сборка APK на ПК/Linux/Mac/Termux. Нужны: Java 17, Android SDK (ANDROID_HOME), gradle 8.7+
set -e
cd "$(dirname "$0")"
if [ -x ./gradlew ]; then G=./gradlew; elif command -v gradle >/dev/null; then G=gradle; else echo "Нет gradle. Поставь gradle или собери через GitHub (см. README.txt)"; exit 1; fi
if [ -z "$ANDROID_HOME" ] && [ -z "$ANDROID_SDK_ROOT" ]; then echo "Задай ANDROID_HOME (путь к Android SDK)"; exit 1; fi
$G assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk ./gamemaker-ts.apk
echo "ГОТОВО: gamemaker-ts.apk"
