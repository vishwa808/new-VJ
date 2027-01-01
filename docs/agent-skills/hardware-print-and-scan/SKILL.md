---
name: hardware-print-and-scan
description: Contracts for future Bluetooth thermal receipt printing and camera QR/barcode crate scanning.
---
# Hardware Print & Scan

1. **Non-Blocking Checkout:** Bluetooth 58mm/80mm ESC/POS thermal printing and camera QR/barcode scanning must always remain optional enhancements — never block cash/order checkout if a printer or camera is disconnected.
2. **Android 12–15 Permissions:** Any future `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`, or `CAMERA` permission or Gradle dependency requires separate user approval before editing `AndroidManifest.xml` or `app/build.gradle.kts`.
