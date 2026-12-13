# AGENTS.md — Now Bar (SweeT Lock)

## Identity
- Device: POCO F3 (`alioth`)
- ROM: Project Infinity X v4.1 (Android 17 AOSP)
- Architecture: Xposed module inside `com.android.systemui` + SweeT Lock companion app (Kotlin, programmatic Views, no Compose)

## Working Style
- Communicate in Egyptian Arabic: short, direct, and step by step.
- Before any code change, present the plan for the current phase and wait for `"كمّل"`.

## Editing Rules
- Always read the actual files and verify symbol names and anchors before editing (never edit from memory).
- Preserve UTF-8 (no BOM) and CRLF line endings.
- Make the smallest clean edit and follow `docs/S-1.md` safety rules (`try/catch` + kill switch).

## Git & CI
- After any verified change, `git add app/`, `commit`, and `push` directly to `main` so GitHub Actions (`Build NowBar APK`) builds the APK artifact.
- Also update `docs/HANDOFF.md` at the end of each phase or commit.

## ADB
- Use only `D:\Download\x\ScrcpyGUI\scrcpy-bin\adb.exe`.
- Never run `adb kill-server` or `adb disconnect` without an explicit target address.

## Approved Roadmap (Do Not Renumber)
- Phases 1–3: completed.
- Side track T (Test Lab):
  - `T1`: completed & verified on device.
  - `T2`: completed & pushed (`bd26fb4`).
- Next in order:
  1. Secure `BroadcastReceiver` in `NowBarModule.kt` (signature permission + kill switch).
  2. Phase 4: unify `SpringTokens`.
  3. Phase 5: `MorphIslandView`.
