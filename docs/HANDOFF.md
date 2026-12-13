# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Release: **`v1.2.1`** on branch `main`
- **`NowBarPillView.kt` (Cohesive Visual Polish)**:
  - Fixed empty black gap in `isSlimMini` (`minimumWidth` lowered from `144/168/216dp` to `96dp`, uniform `32dp` height matching satellites).
  - Unified `createMediaGradientBackground` with `createPillBackground` and tinted `splitPill`/`splitPill2` with `createSatelliteBackground(cardBrandColor(...))` so every pill and bubble shares the exact same glass + specular rim recipe.
- **`MainActivity.kt`**:
  - Centered accordion count badges (`minWidth = dp(22)`, `Gravity.CENTER`, `8dp` horizontal padding) so digits never clip.
- **`NowBarPillView.kt` (Unified Per-App Auto-Tinted Glass Cards)**:
  - Every card on **Home**, **Expanded**, and **Lock Screen** shares the exact same glass shape, `1dp` top specular rim, and tinted border, colored automatically from the app's brand/icon color (`appBrandColor(...)` for WhatsApp/Telegram/Spotify/YouTube/Instagram/Facebook/X/Uber/Maps + `getCachedAccent(...)` from icon bitmaps + semantic colors for Charging/Timer/Bluetooth/Battery/Ringer).
  - **AOD** stays pure `#000000` AMOLED for burn-in safety and battery life.
- **`MainActivity.kt` (`v1.1.0`)**:
  - 6 full-app themes (`Liquid Glass`, `iPhone Dark`, `One UI 7`, `Emerald Mist`, `Sunset Glass`, `iPhone Light`) with 2×3 swatch grid, edge-to-edge bar theming, iOS Accordion cards (auto-collapse siblings), saved `last_seg_tab`, native file-picker Save/Restore backup, collapsible Position sliders, and inline `▶ تجربة` buttons.
- **Core Xposed (`NowBarModule.kt`, `SpringTokens.kt`)**:
  - `INTERNAL_IPC` signature permission + kill switch + `try/catch` (`docs/S-1.md`), coordinated multi-capsule satellites (`Pull & Merge`), cached `pillScaleCached`/`pillThemeCached`, unified corner radii.
