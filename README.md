# Yasmin AI v0.2

Kotlin + Jetpack Compose, minSdk 26. Brain: Google Gemini REST API. Not compiled by the author: expect to fix small errors on the first build.

## Features
Chat (history saved), live voice (mic, TTS, listening/speaking animations, interrupt, "Live conversation" loop),
wake word "Yasmin" (only while the app is open), Gemini key (encrypted) / model list / connectivity test,
Code Studio (generate, explain, debug, project structure, copy, run in Termux), Device Center (open apps, back/home/recents,
scroll, tap by text, type: tap/type require confirmation), YouTube search + media controls, notes, reminders (notifications),
time/date, calculator, weather (Open-Meteo, no key), translation and web search (via Gemini + Google Search grounding),
clipboard read/summarize, custom voice commands.

## Not implemented / limits
Always-on wake word in the background, reminders surviving a reboot, reading notifications, ADB, auto-playing a specific
YouTube video (Yasmin opens results; say "tap <title>"), per-app deep control of apps that block accessibility.
Search grounding may require a Gemini model/plan that supports it.

## Build with Termux
1. Install Termux from F-Droid (not Play Store). Run `termux-setup-storage`. Needs ~3 GB free RAM and ~4 GB storage.
2. Android SDK (aarch64): Google's SDK tools are x86 only, so use a community aarch64 build (e.g. lzhiyong/android-sdk-tools)
   and place it at ~/android-sdk with `platforms/android-35` and `build-tools/<version>`. (Or set ANDROID_SDK_ROOT.)
   The SDK needs platform android-35 (the android.jar). Accept licences if using sdkmanager.
3. Copy this folder to Termux home, then: `bash termux-build.sh`
   The script installs openjdk-17, gradle, aapt2, creates a Gradle 8.9 wrapper, builds and copies the APK to Downloads.
4. Install `yasmin-ai.apk`, grant microphone + notifications, enable Yasmin under Settings > Accessibility.
   On HONOR/MagicOS also allow "Install unknown apps" for your file manager, and set battery to "no restrictions" for Yasmin.

If the Termux build fails (Compose builds are heavy on phones): push the folder to a GitHub repo; `.github/workflows/build.yml`
builds the APK on GitHub and you download it from the Actions artifacts.

## Termux integration
In Termux: `mkdir -p ~/.termux && echo "allow-external-apps=true" >> ~/.termux/termux.properties` then restart Termux and grant
Yasmin the "Run commands in Termux environment" permission. Code Studio then saves to ~/yasmin-projects and runs .py/.js/.sh files.
