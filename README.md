# Jarvis for Android

A voice assistant that talks like J.A.R.V.I.S. and controls your phone: opens apps, calls and texts (after asking you to confirm), alarms and timers, flashlight, volume, music, navigation, settings, and, through the Accessibility permission, taps, scrolls, types and presses back/home in any app. Understands English, Hindi and Hinglish.

## Build the APK without a computer (GitHub Actions)
1. Create a free GitHub account, make a new empty repository.
2. Upload every file from this folder (keep the folder structure, including `.github/workflows/build.yml`).
3. Open the repository's **Actions** tab, wait for "Build APK" to finish (about 5 minutes).
4. Open the finished run, download the **jarvis-apk** artifact, unzip it and install `app-debug.apk` on your phone (allow "install unknown apps" when asked).

(Or open the folder in Android Studio and press Run.)

## First run
1. Open Jarvis, tap **Setup** and allow microphone, phone, SMS, contacts and notifications.
2. Switch on **Display over other apps** and enable **Jarvis** under **Accessibility** (Android may grey it out for a sideloaded app: Settings > Apps > Jarvis > ⋮ > Allow restricted settings).
3. Tap the gear and paste your Anthropic API key. The key is stored only on your phone and sent only to Anthropic.
4. Tap the orb and talk, or switch on **Hands-free** and say "Jarvis, open YouTube".

## Notes
- Hands-free listening runs as a foreground service with a notification. It uses Android's speech recogniser, which may beep when it restarts, and uses some battery.
- Android does not allow apps to flip Wi-Fi/Bluetooth switches directly. Jarvis opens the right settings page and can tap the toggle via Accessibility.
- Calls and texts always require your spoken yes. WhatsApp messages are only prepared, never sent.
- Reading the screen and tapping use Accessibility, so what is on screen is sent to Claude when you ask Jarvis to act on it.
