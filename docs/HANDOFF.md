# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Branch: `main`
- Latest code commit: `bd26fb4` (`T2: add Test Lab UI in diagnostics tab`)
- Previous milestone: `75ea49f` (`T1: test actions, CLEAR_ALL_LIVE handler, hide reason in diagnostics`)
- Phases 1–3: completed (Phase 3 animation & battery audit green).

## Verification Status
- `T1` verified live in `com.android.systemui`:
  - `ACTION_TEST_CHARGING` (`test_level=77`, `test_fast=true`) logged `NowBar/TEST: TEST_CHARGING pct=77 fast=true`.
  - `ACTION_TEST_CLEAR` logged `NowBar/TEST: TEST_CLEAR removed=1`.
  - Diagnostics report confirmed `Hide reason: no cards` when idle (0 cards), and `Hide reason: visible` when a charging card is active on home screen.
- `T2` pushed to `main` (`bd26fb4`) adding the Test Lab section in `MainActivity.kt` (normal/fast/full charging, system BT event, media, timer, ongoing/incoming call, clear, expected-result line, shown/hidden verdicts, and copyable report).
  - Pending: install APK artifact for `bd26fb4` from GitHub Actions (`Build NowBar APK`) and run manual Test Lab checks.

## Key Technical Notes
- `NowBarState.kt` defines `ACTION_TEST_CHARGING`, `ACTION_TEST_SYSTEM_EVENT`, `ACTION_TEST_CLEAR`, and existing media/call/timer actions.
- `NowBarPillView.kt` provides `removeCardsWhere(pred)`.
- `NowBarModule.kt` handles T1/T2 actions, `ACTION_CLEAR_ALL_LIVE`, and reports `Hide reason:` in `ACTION_DIAGNOSTICS_REPLY`.
- Safety rules live in `docs/S-1.md`.

## Next Steps
1. Verify `T2` APK (`bd26fb4`) on device.
2. Plan and implement `BroadcastReceiver` hardening in `NowBarModule.kt` (signature permission + kill switch).
3. Plan Phase 4 (unify `SpringTokens`).
4. Plan Phase 5 (`MorphIslandView`).
