# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Release: **`v1.0.0`** on branch `main`
- App UI (`MainActivity.kt`) reorganized into **3 clean daily-driver tabs**:
  1. **`الأساسي والخصوصية`**: module toggle, notification listener, allowed apps, privacy, display rules, touch/haptics.
  2. **`الشكل والأحداث`**: position & size (with **Preview toggle** to align even when hidden; removed accidental drag-lock switch), **4 app themes** (`AMOLED أسود`, `داكن أزرق`, `أخضر زمردي`, `رمادي زجاجي`), animation/spring settings (dead `themeBtn` removed), system events & Face ID with inline `▶` preview buttons.
  3. **`النظام والنسخ`**: compact status line, native file-picker Save/Restore backup (`exportSettingsLauncher` / `importSettingsLauncher` so the user picks any folder), SystemUI restart, and Reset with `AlertDialog` confirmation.
- Direct **iOS 3-tab segmented bar** right under `SweeT Lock` (replaced the old Hub + `‹ رجوع` navigation), with shortened 1-line switch labels and **collapsible Position sliders** (`📐 تعديل الموضع والمقاس (X/Y/Scale)`).
- Header cleaned to **`SweeT Lock`** (removed `"Dynamic Island & Face ID • Poco F3"` subtitle).
- Code cleanup & polish:
  - Deleted unused `MorphIslandView.kt`.
  - Removed dead `smartPopUntilMs` in `NowBarModule.kt`.
  - Cached `pillScaleCached` and `pillThemeCached` in `NowBarModule.kt` (no `SharedPreferences` reads inside `updateVisibility()`).
  - Unified `createChargingProgressBackground` radius with `currentCornerRadiusPx(...)` in `NowBarPillView.kt`.
- All core features verified on POCO F3 (`alioth`, Project Infinity X v4.1, Android 17 AOSP):
  - `INTERNAL_IPC` signature permission + kill switch + `try/catch` (`docs/S-1.md`).
  - Coordinated multi-capsule satellites (`Pull & Merge`) on Home.
  - One UI 7 translucent frosted-glass deck with `1dp` top specular rim on Lock Screen.
  - Test/preview card persistence during interaction.
