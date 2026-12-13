# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Branch: `main`
- Phases 1–4: completed.
  - Phase 3: animation & battery audit green.
  - Phase 4: unified `SpringTokens` (`SpringTokens.kt`) and wired `NowBarPillView.kt` to use centralized interpolators, overshoot formulas, speed/duration scaling, and spring defaults.
- Side track T (Test Lab):
  - `T1` (`75ea49f`): completed & verified on device.
  - `T2` (`bd26fb4`): completed & pushed (Test Lab UI in Diagnostics tab).
- Security hardening (`205d65d`):
  - Signature permission `com.sweet.nowbar.permission.INTERNAL_IPC` protects `ipcReceiver` in `NowBarModule.kt`, with `try/catch` (`docs/S-1.md`), `moduleEnabled` kill switch, and explicit package scoping on `ACTION_DIAGNOSTICS_REPLY`.

## Important Note
- `adb shell am broadcast -a com.sweet.nowbar.ACTION_TEST_*` is intentionally blocked by `INTERNAL_IPC`; use the **Test Lab** UI inside `MainActivity`.

## Next Steps
1. Install the latest GitHub Actions APK (`Build NowBar APK`) and verify Test Lab, diagnostics reply, and pill animations (expand/collapse/tap/appear/badge pop).
2. Plan Phase 5 (`MorphIslandView`).
