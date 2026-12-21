# Keylio V2

**Keyboard & Clipboard** — a privacy-first Android keyboard and local text vault.

## V2 starting point

Keylio V2 starts from the existing native Kotlin Android input-method project. The current repository contains the Keylio keyboard, clipboard vault, offline German suggestions and local encrypted backup. The Samsung Keyboard APK has **not** been included in this public repository; it is proprietary software and requires redistribution permission before it can be published here. The V2 integration work must therefore use code and assets that can legally be redistributed, or a separately authorized Samsung source package.

## Included in the current codebase

- Native Kotlin Android Input Method Editor with German QWERTZ keys, shift, delete, umlauts, numbers and symbols.
- Saved texts and code snippets available directly from the keyboard with one-tap insertion.
- Explicit clipboard capture: the user chooses when to save the current clipboard item.
- Separate library for creating, editing, searching, pinning and deleting entries.
- Search through titles, categories and the full text body.
- AES-256-GCM encryption for saved bodies and library metadata, with a non-exportable Android Keystore key.
- Password-protected portable backup using PBKDF2-HMAC-SHA256 and AES-GCM; backup files can be restored on a different Android device.
- Samsung-inspired keyboard presentation with a SwiftKey-style three-word suggestion row.
- Offline German word completion and next-word prediction backed by bundled 50k word and 50k bigram frequency tables.
- Optional local learning of word combinations; learned counts are encrypted with Android Keystore-backed AES-GCM and never leave the device.
- Spell-checker callbacks are correlated to their original input so delayed results cannot overwrite newer text.
- Password / secure input fields disable Keylio's saved-text, clipboard and prediction-learning controls.

## Smart typing data

The German prediction tables are bundled in the APK and are used entirely on-device. Their third-party origins and licenses are documented in `app/src/main/assets/THIRD_PARTY_NOTICES.txt`. The app does not download language data or send typed text to a service. Local learning can be disabled in the keyboard settings.

## Privacy

Keylio is designed to work entirely offline. The manifest does not request the Android INTERNET permission. There are no accounts, cloud services, analytics or ads. Clipboard contents are not collected in the background: saving is an explicit user action. Android may restrict clipboard access depending on OS version and focus state.

Local vault encryption uses the device's Android Keystore. That local key is not included in exports. Portable backups use a separate password-derived key so they can be moved to another device. Keep the backup password safe; without it, the backup cannot be decrypted.

## Build

The Android application ID remains `de.keylio.app`, with V2 version name `2.0.0` and version code `200`. Build the APK in Android Studio or use the GitHub Actions workflow. CI publishes an artifact named `Keylio-V2-debug`.
