# HANDOFF — Now Bar (SweeT Lock)

## Current State
- Branch: `main`
- Phases 1–5 + Animation Audit + Multi-Capsule System: completed.
  - Phase 3: animation & battery audit green.
  - Phase 4 (`9f29803`, `0286c6f`): unified `SpringTokens` (`SpringTokens.kt`).
  - Animation Audit (`c99eeef`): removed `TransitionManager` vs `container.animate()` conflicts, fixed `ACTION_UP` overshoot, scaled all durations via `SpringTokens.durationScale(...)`, uniform close (`scaleX == scaleY = 0.28f`).
  - Multi-Capsule System (latest): added `splitPill2` (shows 3rd card icon when 3 cards are active, or `+N` badge when 4+ cards are active), fixed `splitPill` click listener (it previously didn't advance `currentIndex`), and extracted `bindSatelliteIcon(...)`.
- Side track T (Test Lab): `T1` (`75ea49f`), `T2` (`bd26fb4`), `da2e5f4` — all 8 scenarios confirmed working on device.
- Security hardening (`205d65d`): `com.sweet.nowbar.permission.INTERNAL_IPC` (`signature`) protects `ipcReceiver` in `NowBarModule.kt`.

## Next Steps
1. Install the latest GitHub Actions APK (`Build NowBar APK`) and verify coordinated multi-capsule satellites (`2`, `3`, `4+` cards), tapping bubbles to promote cards, up/down swipe switching, and left/right dismiss.
