# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Branch: `main`
- Phases 1–5 + Animation Audit + Multi-Capsule + One UI 7 Lock Deck Polish: completed.
  - Phase 3: animation & battery audit green.
  - Phase 4 (`9f29803`, `0286c6f`): unified `SpringTokens` (`SpringTokens.kt`).
  - Animation Audit (`c99eeef`): removed `TransitionManager` vs `container.animate()` conflicts, fixed `ACTION_UP` overshoot, scaled all durations via `SpringTokens.durationScale(...)`, uniform close (`scaleX == scaleY = 0.28f`).
  - Multi-Capsule System (`5347f82`): added `splitPill2` (`3rd` icon or `+N` badge), fixed `splitPill` click listener, extracted `bindSatelliteIcon(...)`.
  - Satellite Pull & Merge + Lock Deck Polish (latest):
    - Added `animateSatelliteSwap(dot, targetIndex)` combining horizontal swap + pull & merge on `splitPill`/`splitPill2`.
    - Lowered lock-screen `pillRow` `bottomMargin` (`10dp`/`6dp`/`2dp`) and softened `stackPeek`/`stackPeek2` (`alpha 0.72/0.42`, `scaleX 0.96/0.91`) for a subtle One UI 7 glass deck.
- Side track T (Test Lab): `T1` (`75ea49f`), `T2` (`bd26fb4`), `da2e5f4` — all 8 scenarios confirmed working on device.
- Security hardening (`205d65d`): `com.sweet.nowbar.permission.INTERNAL_IPC` (`signature`) protects `ipcReceiver` in `NowBarModule.kt`.

## Next Steps
1. Install the latest GitHub Actions APK (`Build NowBar APK`) and verify Satellite Pull & Merge swap + subtle Lock Screen deck spacing on POCO F3.
