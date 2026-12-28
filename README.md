# Habit & Focus 2027

Ultra-lightweight, **100% offline** native Kotlin Android app designed to be compiled into a standalone signed release APK and distributed via GitHub Releases.

Zero backend. Zero login. Zero ads. Zero analytics. **Zero `android.permission.INTERNET`.**

## Core Architecture & Security (103-Item Checklist Aligned)

- **Zero Internet Permission**: `AndroidManifest.xml` omits `INTERNET`, `ACCESS_NETWORK_STATE`, and `ACCESS_WIFI_STATE`. GitHub Actions verifies the compiled APK with `aapt dump permissions` and fails if any network permission is ever merged.
- **No Cloud Backup**: `android:allowBackup="false"` with explicit exclusions in `backup_rules.xml` and `data_extraction_rules.xml`.
- **Room SQLite (Local-Only)**:
  - `habits` table with cached `currentStreak`, `bestStreak`, `totalCompletions`, and `lastCompletedDate` for instant cold starts.
  - `habit_completion_log` **append-only** immutable event log (`COMPLETE` / `UNDO`) with foreign-key `ON DELETE CASCADE` and indexed `(habitId, dateIso)`.
  - `focus_sessions` indexed by `dateIso`.
  - `daily_wins` keyed by `dateIso` for `"Aaj ka 1 win"`.
- **Timestamp-Accurate Focus Timer**: Persists `startEpochMs`, `durationMs`, and pause state in `SharedPreferences` so accuracy survives screen locks, app kills, and low-RAM eviction without heavy foreground services.
- **Exact Local Reminders**: `AlarmManager` + `BootReceiver` with safe fallback to `setAndAllowWhileIdle` if exact-alarm permission is denied.
- **Hardened Backup & Export (SAF)**:
  - JSON export/import via Android Storage Access Framework with **5 MB hard limit**, record-count caps, strict date/type bounds, orphan-reference rejection, and dangerous-key filtering (`__proto__`, `constructor`, `prototype`).
  - CSV export with **CWE-1236 formula-injection neutralization** and RFC 4180 escaping.
- **Optional Local App Lock**: AndroidX `BiometricPrompt` supporting device PIN, pattern, or biometrics.
- **Dark & White Mode**: Calm high-contrast Dark Obsidian (default) and crisp Light/White mode toggle.
- **Minimal APK & RAM Footprint**: Pure Kotlin + Views + custom `Canvas` `FocusRingView` and `MonthDotsView`. Release builds enable `isMinifyEnabled = true` and `isShrinkResources = true`.

## Screens

1. **Today (Habits)**: Date selector, `Offline • Local Only` badge, calm streak indicator, 1-tap checkmarks, add/edit/archive/restore, up/down reorder, and empty state with 3 one-tap starter habits (`Drink Water`, `Read 15 Minutes`, `Evening Walk`).
2. **Focus (Pomodoro)**: `25/5`, `50/10`, and `Custom` presets; Start/Pause/Resume/Reset; optional keep-screen-awake toggle; today's completed count and total minutes.
3. **1-Line Log (Daily Win)**: Single-line `"Aaj ka 1 win"` input, debounced search (150ms), and custom-drawn month dot history.
4. **Backup & Safety**: Dark/Light theme toggle, local App Lock, SAF JSON/CSV export & import, storage footprint readout, privacy audit summary, and double-confirmed **Delete All Local Data**.

## Build Signed Release APK Locally

```bash
# 1. Generate a release keystore (one-time)
keytool -genkeypair -v -keystore release.jks -alias habitfocus -keyalg RSA -keysize 2048 -validity 10000

# 2. Export signing env vars
export KEYSTORE_PATH="$(pwd)/release.jks"
export KEYSTORE_PASSWORD="your-store-password"
export KEY_ALIAS="habitfocus"
export KEY_PASSWORD="your-key-password"

# 3. Run unit tests & build shrunk signed release APK
gradle testDebugUnitTest assembleRelease
```

The signed APK is generated at `app/build/outputs/apk/release/app-release.apk`.

## Automated GitHub Actions Releases

Every push to `main` (or tag `v*`) automatically:
1. Runs JUnit unit tests (`CoreLogicTest`).
2. Builds the shrunk, signed release APK (`./gradlew assembleRelease`).
3. Runs `aapt dump permissions` and fails if any network permission exists.
4. Publishes **`Habit-Focus-2027.apk`** directly to **GitHub Releases**.
