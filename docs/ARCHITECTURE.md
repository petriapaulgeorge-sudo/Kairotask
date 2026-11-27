# Kairotask — Zero-Cloud Architecture Specification

**Application ID:** `com.kairotask.app`  
**Application Class:** `KairotaskApp` (`@HiltAndroidApp`, `Configuration.Provider`)  
**Material 3 Theme:** `Theme.Kairotask` (`Theme.Kairotask.Splash` for Android 12+ SplashScreen API)

---

## 1. Module Topology (Clean Architecture + Multi-Module MVVM)

```
:app                  — KairotaskApp, MainActivity (FragmentActivity), VoiceCaptureActivity,
                        KairotaskVoiceTileService, DriveSyncWorker, Glance Widgets (4x2/4x3, 1x1, 2x1),
                        Adaptive Icons, SplashScreen, Background Services, Receivers, WorkManager
├── :feature:onboarding — Guided skippable Onboarding, Smart Places presets, Hardware Anchors, Permission Wizard
├── :feature:dashboard  — Tab 1 ("Here & Now"), Energy/Duration chips, NLP Quick-Add, Rich Editor, RAM Audio Player
├── :feature:calendar   — Tab 2 ("Calendar & Timeline"), My Day, Interactive Month Grid, Week, Agenda, History
├── :feature:birthdays  — Smart Birthdays Hub, Local ContactsContract Importer, Gift Alert & Trigger Context Editor
├── :feature:map        — Tab 3 ("Map & Places"), MapLibre offline geofence canvas, Auto-Parking Pin & Walk-to-Car
├── :feature:stats      — Motivational Productivity Charts (7D/30D/12M) & Context-Fair Streaks
├── :feature:system     — Tab 4 ("Vault & System"), Pro Status, App Lock, Widget Privacy Masking,
│                         Zero-Knowledge Google Drive Sync (Pro), .kairotask Offline Backup & QR P2P Share
├── :core:sync          — DriveEncryptedSyncManager (PBKDF2 150k + AES-256-GCM), DriveAuthManager
│                         (Credential Manager + Identity Authorization drive.appdata), HttpsDriveAppDataClient
├── :core:ui            — KairotaskTheme, Adaptive Icon vectors, KairotaskEmblem, AuthLockScreen,
│                         PinEntryDialog, SecuritySettingsSection, ProPaywallScreen, OfflineQrCodeView
├── :core:map           — MapRepository & MapLibreMapRepository (offline style JSON, GeoJSON geofences + hysteresis)
├── :core:engine        — Pure Kotlin TriggerEvaluationEngine, HysteresisGeofenceTracker, RecurrenceCalculator,
│                         DashboardPrioritizer, StreakAnalyticsEngine, HybridVoiceTaskProcessor, BirthdaySyncManager
├── :core:billing       — Play Billing v7.1.1 (BillingManager), Encrypted Offline Entitlement Cache
│                         (kt_entitlement_cache), Free Tier Quotas, 48h Founder Offer, Debug Override
├── :core:database      — Room v3 + SQLCipher AES-256 (KairotaskDatabase, MIGRATION_1_2, MIGRATION_2_3),
│                         DatabaseSessionManager (Primary + Duress decoy_vault.db), SeedDataProvider
├── :core:security      — SecureMetaStore (kt_secure_meta), VaultEncryptionManager (AES-256-GCM Keystore),
│                         PinSecurityManager (PBKDF2-HMAC-SHA256 120k + Decoy PIN + Lockout),
│                         BiometricAuthManager, AppLockLifecycleObserver, BackupCrypto (.kairotask & .ktask)
└── :core:model         — Pure Kotlin Domain Models (Task, Birthday, Places, Anchors), RuleNode AST,
                          QuickAddParser, MultilingualEmojiSuggester, GeoMath, SolarCalculator
```

---

## 2. Privacy-First Security Pipeline

1. **Zero-Cloud by Default (Optional Pro E2EE Drive Sync):** Core task storage, triggers, NLP, emoji suggestion, contacts birthday parsing, and notification listening run 100% locally with zero backend servers and `android:allowBackup="false"`. `android.permission.INTERNET` is used exclusively when the user explicitly opts in to Pro **Zero-Knowledge Google Drive Sync** (`drive.appdata` hidden folder over HTTPS).
2. **Always-Active SQLCipher AES-256 Database:** `KairotaskDatabase` (schema v3) encrypts all tasks, birthdays, places, triggers, and logs with a 256-bit random passphrase stored inside `EncryptedSharedPreferences` (`kt_secure_meta`) wrapped by Android Keystore key alias `kairotask_sqlcipher_passphrase_key`.
3. **Hardware-Backed File Vault (`VaultEncryptionManager`):** All camera scans (captured via private `FileProvider`, never touching public `MediaStore`), documents, PDFs, and `.m4a` voice memos are encrypted per-file in `context.filesDir/vault` using Android Keystore alias `kairotask_vault_aes256_master_key` (`AES/GCM/NoPadding`, random 12-byte IV header) and decrypted strictly in RAM via `CipherInputStream` / `MediaDataSource`.
4. **Opt-In App Lock & Decoy Duress Mode (`PinSecurityManager`):**
   - Disabled by default on fresh install for zero onboarding friction while SQLCipher + Keystore remain active.
   - 4–6 digit PINs hashed via `PBKDF2WithHmacSHA256` (120,000 iterations, 16-byte random salt), verified with constant-time `MessageDigest.isEqual`.
   - Progressive brute-force lockout starting on the 5th failed attempt (`30s → 60s → 5m → 15m → 30m`).
   - Disabling App Lock requires verifying current Biometric (`BIOMETRIC_STRONG`) or Primary PIN.
   - Entering the optional **Decoy PIN** routes `DatabaseSessionManager` to isolated `decoy_vault.db`.
   - `AppLockLifecycleObserver` on `ProcessLifecycleOwner` enforces auto-lock timeouts (`Immediate`, `30s`, `1m`, `5m`) with `suppressNextBackgroundLock()` for camera/file pickers and `VoiceCaptureActivity`, and `MainActivity` enforces `FLAG_SECURE` on lock and private screens.

---

## 3. Hybrid Freemium & Offline License Cache (`BillingManager`)

| Tier / SKU | Product ID | Pricing / Terms |
|---|---|---|
| **Free Tier** | — | Unlimited tasks/checklists/calendar/birthdays/voice capture, 2 Smart Places, 5 Vault attachments, local `.kairotask` export, full SQLCipher encryption |
| **Founder's Lifetime (first 48h)** | `kairotask_pro_founder_lifetime` | `$14.99` one-time (auto-surfaced for first 48h after install) |
| **Lifetime License** | `kairotask_pro_lifetime` | `$21.99` one-time (*Best Value • Pay Once, Own Forever*) |
| **Annual Subscription** | `kairotask_pro_annual` | `$8.99/year` with 7-day free trial |

Entitlements persist in hardware-encrypted `kt_entitlement_cache` so Pro licenses remain unlocked offline.

---

## 4. Multi-Dimensional Trigger Evaluation State Machine

`TriggerEvaluationEngine` evaluates tasks deterministically against a `ContextSnapshot`:
1. Task status & dynamic context snooze (`snoozeTargetPlaceId`, `snoozeUntilCar`)
2. Global Vacation / Focus Mode gate (`isWorkRelated || isCommuteOrSchool`)
3. Quiet Hours gate (supports overnight wrap)
4. Per-rule anti-spam Cooldown gate
5. Recursive `RuleNode` AST (`AllOf` / `AnyOf` / `Not` / `Leaf`):
   - **Drive-By Protection:** suppresses `LocationArrive` if `IN_VEHICLE` at `> 15 km/h` unless confirmed by anchored Wi-Fi BSSID.
   - **Hysteresis Buffer:** `exitRadiusMeters = entryRadiusMeters + 50f` eliminates GPS boundary jitter.
   - **En-Route Corridor:** cross-track forward detour `<= 500m` along active vehicle heading while Car BT connected.
   - **Car Exit Delay:** honors post-disconnect delay (default `45s`) + optional `WALKING` transition.
   - **Offline NOAA Solar Events:** Sunrise/Sunset calculation with zero network access.
   - **Recurrence Modes:** Fixed Interval, Days of Week, Relative-to-Completion, Visit-Counter Modulo, Solar Daily + task-level & per-subtask `resetOnRecurrence` auto-reset.

---

## 5. Kairotask v2 Product Enhancements

- **Live Multilingual Emoji Suggester (`MultilingualEmojiSuggester`):** Sub-millisecond (`< 1 ms`), offline keyword-to-emoji engine supporting the top 10 global languages (English, Mandarin Chinese 简体/繁體, Hindi, Spanish, French, Standard Arabic, Bengali, Portuguese, Russian, Indonesian) with Unicode-safe boundary & CJK substring matching. Backed by Room `MIGRATION_1_2` (`emoji`, `isEmojiUserLocked`).
- **Hybrid "Timeline of My Day" (`:feature:calendar`):** Default Tab 2 view combining a collapsible *Anytime Today* tray, chronological vertical spine with live glowing *Now* indicator, and interleaved exact-time & contextual blocks with inline check-off.
- **Enhanced Subtasks & Interactive Rich Notes (`:feature:dashboard`, `:core:ui`):** Drag-to-reorder subtasks, collapsed card progress bars, per-subtask `resetOnRecurrence`, and `LinkifiedNotesText` for 1-tap URL, phone, and address actions.
- **To-Do (Inbox) vs. Smart Reminders:** Dedicated filter pills, clear `To-Do` vs. trigger-glyph `Reminder` badges (`📍`, `🚗`, `📞`, `💬`, `🏷️`, `🌅`, `⏰`), and 1-tap *Add Trigger / Make Reminder* promotion.
- **Motivational Statistics & Context-Fair Streaks (`StreakAnalyticsEngine`, `:feature:stats`):** Custom Compose `Canvas` interactive 7D/30D/12M bar+area charts with tap-to-inspect, Context-Fair Streak Freeze logic (Vacation Mode + zero-task days), and Most Productive Day / Week / Context breakdown insights.
- **Theming & AMOLED Pitch Black (`KairotaskTheme`, Tab 4 Appearance):** 3-way `System / Light / Dark` selector, true `#000000` AMOLED Pure Black OLED mode for night driving, and Android 12+ Material You dynamic color toggle.

---

## 6. Kairotask v3 Modules (Widgets, Instant Voice, Birthdays, Month Grid & Pro E2EE Drive Sync)

- **Database Schema v3 (`BirthdayEntity`, `MIGRATION_2_3`):** Non-destructive Room migration adding `birthdays` table (`id`, `personName`, `contactLookupKey`, `phoneNumber`, `birthMonth`, `birthDay`, `birthYear`, `giftReminderDaysBefore`, `preferredTriggerContext`, `notes`, `lastWishedYear`) plus repository `localMutationsFlow` broadcast.
- **Jetpack Glance Home Screen Widgets (`KairotaskWidgets.kt`):**
  - *Here & Now (`4x2`/`4x3` resizable):* Mirrors live `DashboardPrioritizer` context (`@Car`, active Smart Place, or top tasks), 1-tap check-off (`CompleteTaskWidgetAction`), `+` & `🎙` quick actions, AMOLED support, and configurable privacy masking (`"🔒 Private Task (Tap to unlock)"`) when App Lock is active or `task.isPrivate == true`.
  - *Quick-Voice Microphone (`1x1`):* High-contrast Deep Sapphire & Amber-Gold squircle button launching `VoiceCaptureActivity`.
  - *Auto-Parking & Meter Timer (`2x1`):* Live elapsed time, remaining meter countdown, and 1-tap **Walk to Car** deep link opening Tab 3's compass view.
- **Instant Voice Capture (`VoiceCaptureActivity`, `HybridVoiceTaskProcessor`, `KairotaskVoiceTileService`):** Transparent bottom-sheet overlay accessible from 1x1 widget, Quick Settings Tile, and FAB. Dual pipeline combining `SpeechRecognizer` (`EXTRA_PREFER_OFFLINE`) with AAC `.m4a` encrypted straight into `VaultEncryptionManager`, 2.5s silence auto-stop, `suppressNextBackgroundLock()` integration, offline `"🎙️ Voice Task (HH:mm)"` fallback, and RAM-only `MediaDataSource` playback in `DashboardScreen`.
- **Smart Birthdays & Contextual Gift Alerts (`BirthdaySyncManager`, `:feature:birthdays`):** 100% local `ContactsContract` (`Event.TYPE_BIRTHDAY`) importer handling `YYYY-MM-DD`, `--MM-DD`, and Feb 29 leap-year mapping, turning-age computation, context-aware delivery (`CAR_OR_MORNING`, `MORNING_TIME`, `CAR_ENTER`, `HOME_ARRIVE`) with `📞 Call`, `💬 WhatsApp`, and `Mark Wished` notification actions, plus automatic pre-birthday `@Market`/`@Mall` gift tasks.
- **Interactive Month Calendar View (`:feature:calendar`):** Seamless `My Day / Month / Week / Agenda` switcher with horizontal month swipe, up to 3 color-coded indicator dots per day (**Sapphire** = timed reminders, **Emerald** = birthdays, **Amber-Gold** = context/car/projected recurring tasks), synchronized agenda preview, and 1-tap **Open Day Timeline**.
- **Optional Zero-Knowledge Google Drive Sync (`:core:sync`, Pro Feature):** Modern Android Credential Manager + `Identity.getAuthorizationClient` requesting **only** `https://www.googleapis.com/auth/drive.appdata`. Encrypts SQLCipher DB snapshot + `filesDir/vault/` + `manifest.json` client-side with **PBKDF2WithHmacSHA256 (150,000 iterations)** + **AES-256-GCM** into opaque `kairotask_sync_vault.enc`. Debounced background `DriveSyncWorker` defaults to `NetworkType.UNMETERED` (Wi-Fi only) with optional mobile data toggle and remote-newer conflict prompting. Local `.kairotask` export remains free.

---

## 7. Kairotask v4 Modules (Free-Time Gaps, Kanban Layouts, Rule Rollover, Focus Timer & Wear OS)

- **Database Schema v4 (`MIGRATION_3_4`):** Non-destructive Room migration extending `tasks` (`schedulingMode`, `scheduledStartMinute`, `colorHex`, `actualMinutesSpent`) and adding `trigger_groups` (`postTriggerAction`, `actionPayload`).
- **Free-Time Gap Detection & Smart Fill (`TimelineGapCalculator`):** Detects every `>= 20 min` open window between `PLANNED` timeline blocks (or between current time and next block) on Tab 2's *My Day* spine, rendering dashed interactive gap cards (`"3h 15min free • + Create a task"`) with an expandable **Fit from Inbox** pill for 1-tap duration & context-matched task slotting.
- **Display Layout Switcher & Kanban Board (`DisplaySettingsBottomSheet`, `KanbanBoardView`):** Accessible from Tab 1 and Tab 2 top bars, switching instantaneously between `List`, horizontal `Board` (Kanban with column transfer), and `Calendar`, grouped by `Context / Smart Place` or `Status` and sorted by `Smart Context Score`, `Priority`, `Deadline`, or `Duration` (persisted per tab).
- **Streamlined 3-Mode Task Editor, Color Coding & `Copy Task`:** Top pill switcher (`Planned` / `All-day` / `Inbox`), 8-swatch Material-harmonized `TaskColorSwatchPicker` rendered as left accent bars across cards and timeline blocks, and 1-tap `Copy Task` (`Task.duplicateForReuse()`) cloning subtasks, color, emoji, and trigger rules cleanly.
- **Automated Post-Trigger Rule Actions & Built-In Focus Timer (`RuleActionExecutor`, `TaskFocusTimerManager`):** Supports `AUTO_RESCHEDULE_NEXT_WORKDAY` (e.g., Fri 18:00 -> Mon 09:00), `AUTO_MOVE_TO_TODAY`, `UPDATE_PRIORITY_HIGH`, and `APPEND_TAG` logged to `TriggerAuditLogEntity`, plus a built-in ticking Focus Timer with ongoing notification persisting minutes to `TaskEntity.actualMinutesSpent` and `StatsScreen`.
- **Offline Bluetooth Wear OS Companion (`:wear` & `WearDataLayerBridge`):** Zero-internet companion sharing `com.kairotask.app` over Google Wearable Data Layer (`DataClient` & `MessageClient`). Phone pushes top-5 "Here & Now" context tasks while strictly masking `isPrivate == true` titles as `"🔒 Private Task"`; watch provides a Wear Compose checklist screen (`/task/complete`) and minimalist Sapphire/Amber `KairotaskMicTileService` Tile piping spoken tasks to the phone's `HybridVoiceTaskProcessor` (`/task/voice_create`).

---

## 8. Kairotask v5 Multi-Language Localization, RTL & Runtime Switching

- **11 Complete Offline Languages (`res/values-*` across `:app`, `:core:ui`, and `:wear`):**
  - Full natural, context-accurate translations for English (`en`, default), Mandarin Chinese Simplified (`zh-CN` / `values-zh-rCN`), Hindi (`hi`), Spanish (`es`), French (`fr`), Standard Arabic (`ar` — full RTL), Bengali (`bn`), Portuguese (`pt`), Russian (`ru`), Indonesian (`in` — normalized seamlessly with JDK `id`), and Romanian (`ro`).
- **Android Per-App Language Configuration (`AppCompatDelegate`):**
  - `MainActivity` and `VoiceCaptureActivity` extend `AppCompatActivity` (preserving `FragmentActivity` compatibility for `BiometricPrompt`).
  - `res/xml/locales_config.xml` declares all 11 supported locale tags, linked via `android:localeConfig="@xml/locales_config"` and `AppLocalesMetadataHolderService` (`autoStoreLocales = true`) in `AndroidManifest.xml`.
  - `@Singleton LanguageManager` (`:core:security`) exposes `currentLanguageTag: StateFlow<String>`, `currentLanguage: StateFlow<SupportedLanguage>`, and `hasCompletedLanguageSelection`, auto-detecting `Locale.getDefault()` (falling back to `en` for unsupported locales) and persisting user overrides locally across cold restarts.
- **First-Launch Language Selection (`LanguageOnboardingScreen`) & Runtime Switcher:**
  - Step 0 right after the Android 12+ Splash Screen auto-detects the device language, highlights a primary **"Continue in [Native Language Name]"** button, and displays all 11 languages with native endonyms, English subtitles, RTL badges, and live localized task preview chips. Tapping any language invokes `AppCompatDelegate.setApplicationLocales(...)` immediately for zero-friction live preview.
  - Runtime switching is always accessible in **Tab 4 ("Vault & System") -> Appearance & Language -> App Language**.
- **Deep Cross-Module Locale Synchronization & RTL Polish:**
  - **Voice Capture (`VoiceCaptureActivity`, `WearVoiceInputActivity`, `HybridVoiceTaskProcessor`):** Passes the active `SupportedLanguage.speechLocaleTag` into `RecognizerIntent.EXTRA_LANGUAGE` & `EXTRA_LANGUAGE_PREFERENCE`, and passes `currentLanguageTag` into `MultilingualEmojiSuggester`.
  - **Emoji Priority Boost (`MultilingualEmojiSuggester`):** Adds an active-language keyword ranking boost (`+45`) across all 11 languages including Romanian, accurately disambiguating short cross-language words (e.g., `"pan"` -> `🍞` in `es` vs `🍳` in `en`).
  - **Glance Widgets, Notifications & Wear OS Companion:** Changing language fires `LanguageManager`'s listener inside `KairotaskApp`, immediately refreshing all 3 Jetpack Glance widgets (`localizedForTag`) and pushing the updated `languageTag` inside `WearHereNowSnapshot` over Bluetooth so `:wear` (`WearMainActivity`, `KairotaskMicTileService`, `WearVoiceInputActivity`) refreshes its labels, speech locale, and RTL `LocalLayoutDirection` (for Arabic).
  - **RTL Layout Audit:** Both phone and watch manifests declare `android:supportsRtl="true"`, Compose screens use logical `start`/`end` spacing exclusively, and directional icons use `Icons.AutoMirrored.Rounded.*`.

---

## 9. Kairotask v6 Visual Polish & Tactile Bento Minimalism

- **Centralized Design Tokens (`KairotaskDesignTokens`, `LocalKairotaskSurfaces`, `Theme.Kairotask`):**
  - **Surface Elevation & `1.dp` Hairline Borders:** Light Mode (`#F8FAFC` canvas / `#FFFFFF` Bento cards / `#E2E8F0` border / `#0F172A` ink), Obsidian Dark (`#0B1120` canvas / `#131C31` cards / `#1E293B` inner-glow border / `#F8FAFC` ink), AMOLED Pitch Black (`#000000` canvas / `#0C0C0E` cards / `#1F1F23` borders), plus 14% alpha semantic container tints (`#4F46E5`, `#F59E0B`, `#10B981`, `#EF4444`).
  - **Strict Geometry & Spacing Scale:** `20.dp` Bento cards, `14.dp` task rows / pills / emoji tiles, `28.dp` top-corner modal bottom sheets, `16.dp` screen margin, `12.dp` Bento grid gap, `16.dp` card padding, and OpenType tabular numerals (`fontFeatureSettings = "tnum"`) across all clocks, durations, focus timers, parking meter countdowns, and streak counters.
- **Tab 1 ("Here & Now") Bento Grid (`DashboardBentoWidgets.kt`, `DashboardScreen.kt`):**
  - Top Context Hero Bento card with animated `LivePulseDot` (`📍 At Home • Wi-Fi Anchored`, `🚗 In Car • Hands-Free Mode`, `✨ Anytime & Focus`) and trailing `CircularDayProgressRing` (`4/7`).
  - Dynamic 2-column Quick-Glance Bento row pairing a live Parking Timer / *Walk to Car* card (or next scheduled task `<= 2h` countdown) beside a 2×2 Quick Filter Bento (`< 15m`, `Low Energy`, `To-Do`, `Reminders`).
  - Tactile task cards (`42.dp` `14%`-tinted rounded-square emoji tile, crisp 2-line title + single clean metadata row with subtask bar & `🔒` badge, trailing `26.dp` `TactileSpringCheckbox` inside a `48.dp` touch target).
- **Tab 2 ("My Day") Structured-Style Spatial Flow (`StructuredTimelineComponents.kt`, `CalendarScreen.kt`):**
  - Interactive 7-day horizontal strip with per-day circular completion rings (`completionRatioByDate`) around tabular date numbers.
  - Continuous `2.dp` vertical rail linking `44.dp` rounded-square tinted emoji nodes with tabular time-range cards (`09:00 – 09:45 • 45m`), glowing Kairos Amber (`#F59E0B`) live current-time line + pill, and `14.dp` dashed free-time gap cards (`+ Schedule` & `Fit from Inbox`).
- **Thumb-Zone Ergonomics & Progressive Disclosure (`MainActivity.kt`, `TaskEditorSheet.kt`, `DashboardScreen.kt`):**
  - Dual thumb-zone floating action dock pairing `+ New Task` pill side-by-side with compact `🎙️` Voice Capture above the hairline-bordered navigation bar.
  - Streamlined Quick-Add & Task Editor bottom sheets (`Title` + live 5-emoji bar + `Inbox`/`All-day`/`Planned` pills + 1-tap `@Home`/`@Car`/`@Market`/`@Call` chips) hiding advanced controls behind expandable `ProgressiveAccordionPill` accordions (`+ Trigger`, `+ Repeat`, `+ Subtasks`, `+ Vault`, `+ Notes`).
- **Tactile Micro-Animations, Bidirectional Swipes & Haptics (`BentoComponents.kt`, `DashboardBentoWidgets.kt`):**
  - Spring-animated checkbox fill & Canvas checkmark stroke draw (`dampingRatio = 0.55f, stiffness = 420f`), `Modifier.animateItem()`, `HapticFeedbackType.LongPress`, Canvas Kairos spark celebration banner (`AllClearCelebrationBanner`), and RTL-safe `SwipeToDismissBox` (Start → End Emerald complete, End → Start Kairos Amber **Quick Context Snooze Sheet**).


