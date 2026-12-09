# Keylio roadmap

## Milestone 0 — foundation
- [x] Kotlin Android project
- [x] No INTERNET permission in the manifest
- [x] Android input-method service registration
- [x] Local library screen and entry CRUD
- [x] AES-GCM encryption for saved text files
- [x] GitHub Actions debug APK workflow

## Milestone 1 — keyboard and text vault
- [x] German QWERTZ layout, shift, delete, umlauts, symbols and number layer
- [x] Saved text insertion directly from the keyboard
- [x] Explicit clipboard capture with a user-controlled save action
- [x] Search across titles, categories and text contents
- [x] Encrypted title/category metadata and text bodies
- [x] Disable vault and clipboard controls in password input fields
- [ ] Large-text insertion tests across common Android apps
- [ ] Keyboard sizing, landscape and accessibility tests

## Milestone 2 — portable encrypted backup
- [x] Versioned portable backup format
- [x] Password-based key derivation and authenticated encryption
- [x] Export via Android Storage Access Framework
- [x] Restore from a backup on a different device
- [ ] Restore validation and corruption tests
- [ ] Backup compatibility tests across app versions

## Milestone 3 — hardening and release
- [ ] Automated unit/instrumentation tests
- [ ] Crash-safe database/file consistency and recovery tests
- [ ] Large clipboard payload and long-code stress tests
- [ ] Security review and privacy documentation
- [ ] Landscape and accessibility verification
- [ ] Signed release APK and release process

The project intentionally does not include translation, GIF, sticker, cloud sync, analytics or advertising features in the initial scope.