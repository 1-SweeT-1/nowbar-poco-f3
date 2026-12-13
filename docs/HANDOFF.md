# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Branch: `main`
- Phases 1–5: completed.
  - Phase 3: animation & battery audit green.
  - Phase 4 (`9f29803`, `0286c6f`): unified `SpringTokens` (`SpringTokens.kt`).
  - Phase 5 fix (latest): removed the conflicting `MATCH_PARENT` `morphIslandView` overlay from `NowBarPillView.kt` and eliminated the duplicate `wasHidden` animation inside `render()`. Water-drop open/close now animates `pillRow` directly from a single owner with zero misalignment between top/bottom positions.
  - `MorphIslandView.kt` remains in `xposed/components/` (unused) in case we want a dedicated canvas layer later.
- Side track T (Test Lab): `T1` (`75ea49f`), `T2` (`bd26fb4`), `da2e5f4` — all 8 scenarios confirmed working on device.
- Security hardening (`205d65d`): `com.sweet.nowbar.permission.INTERNAL_IPC` (`signature`) protects `ipcReceiver` in `NowBarModule.kt`, with `try/catch` (`docs/S-1.md`), `moduleEnabled` kill switch, and explicit package scoping on `ACTION_DIAGNOSTICS_REPLY`.

## Important Note
- `adb shell am broadcast -a com.sweet.nowbar.ACTION_TEST_*` is intentionally blocked by `INTERNAL_IPC`; use the **Test Lab** UI inside `MainActivity`.

## Next Steps
1. Install the latest GitHub Actions APK (`Build NowBar APK`) and verify single-layer water-drop close/open animation and consistent notification positioning.
