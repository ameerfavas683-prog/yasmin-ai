#!/data/data/com.termux/files/usr/bin/bash
# Run from the project folder inside Termux:  bash termux-build.sh
set -e
cd "$(dirname "$0")"
pkg install -y openjdk-17 gradle aapt2 git >/dev/null
SDK=${ANDROID_SDK_ROOT:-$HOME/android-sdk}
[ -d "$SDK/platforms" ] || { echo "Android SDK not found at $SDK. See README step 2."; exit 1; }
echo "sdk.dir=$SDK" > local.properties
AAPT2=$(command -v aapt2)
if [ ! -f gradlew ]; then   # create a Gradle 8.9 wrapper from a throwaway folder
  mkdir -p "$HOME/.wrap" && (cd "$HOME/.wrap" && gradle wrapper --gradle-version 8.9)
  cp -r "$HOME/.wrap/gradlew" "$HOME/.wrap/gradlew.bat" "$HOME/.wrap/gradle" .
fi
chmod +x gradlew
./gradlew assembleDebug --no-daemon -Pandroid.aapt2FromMavenOverride="$AAPT2"
APK=app/build/outputs/apk/debug/app-debug.apk
mkdir -p "$HOME/storage/shared/Download" 2>/dev/null || true
cp "$APK" "$HOME/storage/shared/Download/yasmin-ai.apk" 2>/dev/null && echo "Copied to Downloads/yasmin-ai.apk" || echo "APK at $APK"
