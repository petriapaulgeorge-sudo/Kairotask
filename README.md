# Kairotask

**Zero-Cloud, Privacy-First Personal Task Manager & Context-Aware Automation Android App**  
Package: `com.kairotask.app` • Kotlin • Jetpack Compose • Material 3 • Hilt • Room + SQLCipher AES-256

---

## Highlights

- **OS-Enforced Zero-Cloud Privacy:** `AndroidManifest.xml` explicitly removes `android.permission.INTERNET` (`tools:node="remove"`) and disables cloud backup. All tasks, geofences, calls, messages, and encrypted attachments stay 100% on-device.
- **Military-Grade Encryption (Always Active):**
  - **SQLCipher AES-256** (`KairotaskDatabase`) with a 256-bit random passphrase wrapped by **Android Keystore** (`kairotask_sqlcipher_passphrase_key`) in `EncryptedSharedPreferences` (`kt_secure_meta`).
  - **Hardware-Backed File Vault** (`VaultEncryptionManager`) encrypting photos (in-app private `FileProvider` capture without touching `MediaStore`), documents, PDFs, and memos per-file in `filesDir/vault` using **AES-256-GCM** (`kairotask_vault_aes256_master_key`), decrypted strictly in RAM via `CipherInputStream`.
- **Opt-In App Lock, Biometrics & Decoy Duress Mode:**
  - Disabled by default on fresh install for zero onboarding friction while SQLCipher encryption runs automatically.
  - 4–6 digit PIN hashed with **PBKDF2WithHmacSHA256** (120,000 iterations + 16-byte random salt), verified with constant-time `MessageDigest.isEqual`, with progressive brute-force lockout after 5 attempts.
  - Optional **Decoy PIN** switches `DatabaseSessionManager` to an isolated encrypted `decoy_vault.db`.
  - `AppLockLifecycleObserver` on `ProcessLifecycleOwner` with configurable auto-lock timeout (`Immediate`, `30s`, `1m`, `5m`), picker suppression, Step-Up Auth, and dynamic `FLAG_SECURE`.
- **Hybrid Freemium + Offline License Cache (`BillingManager`):**
  - Google Play Billing Library v7.1.1 + hardware-encrypted `kt_entitlement_cache` so Pro licenses work offline in underground garages & airplane mode.
  - Dual-Option Paywall on one screen: **Lifetime** (`$21.99` / **Founder's 48h Offer** `$14.99`) + **Annual** (`$8.99/year` with 7-day free trial) + DEBUG-only Pro override switch.
- **5-Dimensional Context & Compound Rule Engine (`TriggerEvaluationEngine`):**
  - Location (Arrive with Drive-By >15 km/h speed gate & Dwell time, Leave with +50m Hysteresis Buffer, Wi-Fi BSSID anti-drift anchoring, Return-After-Absence, En-Route Corridor 500m detour).
  - Car Bluetooth Head-Unit triggers (Enter/Exit Car + 45s post-disconnect delay + automatic GPS Parking Pin with Walk-to-Car compass & meter countdown timer).
  - Local Calls (`InCallOverlayService` draggable Compose card) & 100% on-device Messaging Keywords (`LocalNotificationListenerService`).
  - NFC Tag Anchors (`NfcAnchorManager`), Offline NOAA Sunrise/Sunset (`SolarCalculator`), Relative-to-Completion & Visit-Counter Modulo recurrence, Compound `AND`/`OR`/`NOT` rules, Cooldowns, Quiet Hours, Vacation/Focus Mode, Smart Task Decay, and Interactive Dry-Run Simulator.
- **Jetpack Glance Home Screen Widgets:** *Here & Now Tasks*, *Quick Capture*, and *Parking Meter Timer*.

---

## Build & Test

```bash
./gradlew :core:model:test :core:engine:test :core:security:testDebugUnitTest :core:billing:testDebugUnitTest
./gradlew assembleDebug
```
