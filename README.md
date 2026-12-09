# Keylio

**Keyboard & Clipboard** — a privacy-first Android keyboard and local text vault.

## Included in the first implementation

- Native Kotlin Android Input Method Editor with German QWERTZ keys, shift, delete, umlauts, numbers and symbols.
- Saved texts and code snippets available directly from the keyboard with one-tap insertion.
- Explicit clipboard capture: the user chooses when to save the current clipboard item.
- Separate library for creating, editing, searching, pinning and deleting entries.
- Search through titles, categories and the full text body.
- AES-256-GCM encryption for saved bodies and library metadata, with a non-exportable Android Keystore key.
- Password-protected portable backup using PBKDF2-HMAC-SHA256 and AES-GCM; backup files can be restored on a different Android device.
- Password / secure input fields disable Keylio's saved-text and clipboard controls.

## Privacy

Keylio is designed to work entirely offline. The manifest does not request the Android INTERNET permission. There are no accounts, cloud services, analytics or ads. Clipboard contents are not collected in the background: saving is an explicit user action. Android may restrict clipboard access depending on OS version and focus state.

Local vault encryption uses the device's Android Keystore. That local key is not included in exports. Portable backups use a separate password-derived key so they can be moved to another device. Keep the backup password safe; without it, the backup cannot be decrypted.

## Important limits

The app does not impose an artificial number-of-entries limit. Practical limits depend on device storage, Android memory, and the receiving app's text-input implementation. Very large code or Base64 entries should be tested on the target device before relying on them for critical workflows.

The current debug build is an early development build, not a Play Store release. Keyboard layout, backup/restore, large-text behavior and device compatibility still need hands-on testing.

## Build

Open the project in Android Studio and build the app module, or use the included GitHub Actions workflow to build a debug APK.