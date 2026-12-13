# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Release: **`v1.1.0`** on branch `main`
- **`MainActivity.kt`**:
  - **6 full-app themes** (`Liquid Glass`, `iPhone Dark`, `One UI 7`, `Emerald Mist`, `Sunset Glass`, `iPhone Light`) re-theming `statusBarColor`, `navigationBarColor`, system bar icon appearance, `root` gradient/background, segmented bar, accordion cards (with `1dp` specular rim on glass themes), switches, seekbars, buttons, text, and dividers.
  - **2×3 visual theme swatch grid** for 1-tap theme switching.
  - **iOS Accordion cards** inside the 3 tabs (`الأساسي`, `الشكل والأحداث`, `النظام والنسخ`): closed by default (except `النظام والنسخ`), option count badge, rotating chevron, and auto-collapse siblings.
  - Saves `last_seg_tab` across theme changes / `recreate()`.
  - Native file-picker Save/Restore backup (`exportSettingsLauncher` / `importSettingsLauncher`), collapsible Position sliders, inline `▶ تجربة` buttons for Charging/BT/Face ID, `AlertDialog` Reset confirmation.
- **Core Xposed (`NowBarModule.kt`, `NowBarPillView.kt`, `SpringTokens.kt`)**:
  - `INTERNAL_IPC` signature permission + kill switch + `try/catch` (`docs/S-1.md`).
  - Coordinated multi-capsule satellites (`Pull & Merge`) on Home.
  - One UI 7 translucent frosted-glass deck with `1dp` top specular rim on Lock Screen.
  - `MorphIslandView.kt` and `smartPopUntilMs` dead code removed; `pill_scale` & `pill_theme` cached; charging progress corner radius unified.
