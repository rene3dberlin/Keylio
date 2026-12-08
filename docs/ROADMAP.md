# Keylio roadmap

## Milestone 0 — foundation
- [x] Kotlin Android project
- [x] No INTERNET permission in the manifest
- [x] Android input-method service registration
- [x] Local library screen and entry CRUD
- [x] Encrypted-at-rest text files using Android Keystore AES-GCM
- [x] GitHub Actions debug APK workflow

## Milestone 1 — reliable clipboard and keyboard
- [ ] Full German QWERTZ layout, shift, delete, symbols and numeric layer
- [ ] Clipboard history capture with Android-version-aware behavior and clear user controls
- [ ] One-tap insert from pinned and recent saved entries
- [ ] Robust large-text editor and insertion tests
- [ ] Search across titles, categories and text contents
- [ ] Automated unit/instrumentation tests

## Milestone 2 — portable encrypted backup
- [ ] Versioned backup format
- [ ] Password-based key derivation and authenticated encryption
- [ ] Export via Android Storage Access Framework
- [ ] Restore and validation before replacing local data
- [ ] Backup compatibility tests across app versions

## Milestone 3 — hardening
- [ ] Protect sensitive fields and avoid collecting password input
- [ ] Crash-safe writes and database/file consistency checks
- [ ] Accessibility, keyboard sizing and landscape testing
- [ ] Security review and privacy documentation
- [ ] Release APK and signed release process

The project intentionally does not include translation, GIF, sticker, cloud sync, analytics or advertising features in the initial scope.
