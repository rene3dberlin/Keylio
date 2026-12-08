# Keylio

**Keyboard & Clipboard** — a privacy-first Android keyboard and local text vault.

## Project goals

- Native Android app written in Kotlin.
- German QWERTZ keyboard as an Android Input Method Editor (IME).
- Persistent local text and code library with no artificial entry-count or text-length limit.
- Separate library management screen for creating, editing, searching, pinning and deleting entries.
- Encrypted local storage and password-protected portable backup/restore.
- No network permission, cloud account, analytics, ads, GIFs, stickers or translation features.

## Privacy

Keylio is designed to work entirely offline. The Android manifest must not request the `INTERNET` permission. Clipboard access is subject to Android platform restrictions; Keylio only saves clipboard contents when the user explicitly chooses to save them or when Android allows access while Keylio's keyboard is active.

## Development status

Initial repository setup. The first milestone is a reliable keyboard + local text vault. Design polish and optional typing assistance come later.

## Build

Open the project in Android Studio and build the `app` module, or use the included GitHub Actions workflow to build a debug APK.
