# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Branch: `main`
- Latest commit: One UI 7 Lock Screen Glass Deck + test-card interaction persistence polish:
  1. **`NowBarModule.kt`**:
     - `onUserInteraction` now refreshes `smartPeekUntilMs` (minimum `8s`) so test/preview cards no longer vanish while you tap/interact with them.
     - `onExpandedChanged(false)` extends peek to `maxOf(eventHideSec, 5) * 1000L` (instead of `2500L`).
     - Removed concurrent `view.collapse()` call inside `updateVisibility()` when hiding.
  2. **`MainActivity.kt`**:
     - Aligned `event_hide_sec` default to `5` (matching slider).
  3. **`NowBarPillView.kt`**:
     - Upgraded Lock Screen background to a translucent tinted glass `LayerDrawable` with a crisp `1dp` top specular highlight (while keeping Home `isSlimMini` pure `#000000` AMOLED).
     - Unified `currentCornerRadiusPx(expanded)` across `outlineProvider`, `createPillBackground`, and `createMediaGradientBackground`.
     - Set Lock Screen collapsed `minimumHeight = dp(54)` + bold `14sp` tabular numerals (`tnum`) on `compactTitle`/`compactSub`.
     - Aligned `cardPeekBaseColor(Call)` to green (`#B012261A`) and `Media` to purple (`#B0221638`).
     - Fixed `splitPill2` pull distance (`-dp(74)`) in `animateSatelliteSwap` and added `scheduleAutoCollapseIfExpanded()` on `ACTION_MOVE` and satellite clicks.

## Next Steps
1. Install the latest GitHub Actions APK (`Build NowBar APK`), restart SystemUI, and verify:
   - Tapping `▶` keeps cards alive while interacting/tapping/swiping.
   - Lock screen displays the `54dp` tinted glass deck with specular top rim, bold tabular text, and clean subtle `stackPeek` underneath.
