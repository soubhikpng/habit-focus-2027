# Changelog

## v1.0.0 — Initial Production Release
- 100% offline native Kotlin Android app (**Habit & Focus 2027**).
- Zero `INTERNET` permission (enforced by automated `aapt` check in GitHub Actions).
- Room SQLite with append-only `habit_completion_log`, cached streaks, and transactional updates.
- Timestamp-accurate Focus Timer (`25/5`, `50/10`, Custom) + keep-screen-awake toggle.
- 1-Line Daily Win (`Aaj ka 1 win`) with 150ms debounced search and custom month dot history.
- Calm high-contrast Dark Obsidian & White (Light) theme toggle.
- Hardened SAF JSON export/import (5 MB cap, strict schema/bounds) and CWE-1236 safe CSV export.
- Optional Biometric / Device PIN App Lock and double-confirmed Delete All Local Data.
- R8 code shrinking + resource shrinking enabled in release builds.
