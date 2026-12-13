# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Branch: `main`
- All phases + deep audit root-cause fixes completed.
  - Latest fixes (from full subagent codebase audit):
    1. **`NowBarPillView.kt`**:
       - Fixed `setMiniMode(mini)` (was hardcoded `miniMode = true`, which forced lock-screen cards into mini mode and hid `compactSub`, `stackPeek`, `stackPeek2`).
       - Fixed `isSlimMini = miniMode && !isExpanded && !isAodMode`.
       - Stopped `render()` from clobbering in-flight `container` transforms (`alpha/translationY/scaleX/scaleY` now only reset when leaving `View.GONE`).
       - Fixed `setAllowedVisible(true)` open race by tracking & cancelling `pendingOpenRunnable`.
       - Removed duplicate manual alpha fade in `toggleExpanded()`.
       - Upgraded `springView(...)` to cancel prior `SpringAnimation`s per `(view, prop)` and respect `isPowerSaveMode` / `romAnimScale` / `animSpeedPct` (`docs/S-1.md`).
    2. **`NowBarModule.kt`**:
       - Extended `ACTION_TEST_CHARGING` and `ACTION_TEST_SYSTEM_EVENT` to at least `10s` (`triggerSmartPeek(minSec = 10)` / `overrideSec = 10`) so test cards stay visible long enough to inspect.
       - Removed redundant `smartPopUntilMs` / `smartPeekClearRunnable` overwrite in `ACTION_LIVE_APP_UPDATE`.
       - Tracked `lastLpCutoutMode` in `applyWindowPosition()`.
    3. **`MainActivity.kt`**:
       - Separated `testLabHandler` from `diagHandler` so `onPause()` no longer drops delayed Test Lab broadcasts when locking the screen.

## Next Steps
1. Install the latest GitHub Actions APK (`Build NowBar APK`), restart SystemUI, and verify:
   - Lock screen shows crisp **white** text on the black pill (fixed dark-on-black `followLight` bug).
   - Lock screen hides `splitPill`/`splitPill2` and shows clean centered `stackPeek`/`stackPeek2` glass deck (`14dp`/`8dp`).
   - Home screen keeps `splitPill`/`splitPill2` with `Pull & Merge` swap.
