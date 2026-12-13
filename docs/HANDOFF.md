# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Branch: `main`
- Phases 1–3: completed (Phase 3 animation & battery audit green).
- Side track T (Test Lab):
  - `T1` (`75ea49f`): completed & verified on device (`Hide reason: no cards` when idle, `Hide reason: visible` during active charging card).
  - `T2` (`bd26fb4`): completed & pushed (Test Lab UI in Diagnostics tab).
- Security hardening (latest commit after `f8afdd0`):
  - Added signature permission `com.sweet.nowbar.permission.INTERNAL_IPC` in `AndroidManifest.xml` and `NowBarActions.PERMISSION_INTERNAL_IPC` in `NowBarState.kt`.
  - Split `registerReceivers` in `NowBarModule.kt` into `sysReceiver` (system broadcasts, no custom permission) and `ipcReceiver` (NowBar/Test Lab actions, protected by `PERMISSION_INTERNAL_IPC`).
  - Wrapped both receivers and `registerReceiver` calls in `try/catch` (`docs/S-1.md`), enforced `moduleEnabled` kill switch in `ipcReceiver` (while keeping `ACTION_SETTINGS_CHANGED` and `ACTION_PING_DIAGNOSTICS` allowed), and scoped `ACTION_DIAGNOSTICS_REPLY` with `setPackage("com.sweet.nowbar")`.

## Important Note
- Because `PERMISSION_INTERNAL_IPC` is a `signature` permission, `adb shell am broadcast -a com.sweet.nowbar.ACTION_TEST_*` is now intentionally blocked; use the **Test Lab** UI inside `MainActivity` for testing.

## Next Steps
1. Install the latest GitHub Actions APK (`Build NowBar APK`) and verify Test Lab + Diagnostics reply + real notifications still work with `INTERNAL_IPC`.
2. Plan Phase 4 (unify `SpringTokens`).
3. Plan Phase 5 (`MorphIslandView`).
