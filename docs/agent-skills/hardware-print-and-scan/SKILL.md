---
name: hardware-print-and-scan
description: Contracts for future 58mm/80mm Bluetooth thermal printing and camera QR/barcode crate scanning.
---
# Hardware Print & Scan

1. 58mm/80mm Bluetooth thermal printing and camera QR/barcode crate scanning must gracefully fall back offline without blocking checkout when hardware is disconnected.
2. Handle Android 12–15 permissions (`BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`, `CAMERA`) safely and obtain separate approval before modifying `app/build.gradle.kts` or `AndroidManifest.xml`.
