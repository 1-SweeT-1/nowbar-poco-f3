> [DEPRECATED — أرشيف قديم لا يُعتمد في ترتيب المراحل أو نوع الروم]

# Now Bar Verification & Phase Plan Report (Phase 1)

## 1. Codebase Verification Report

Based on the actual code inspected in `app/src/main/java/com/sweet/nowbar/`:

- **Architecture Overview**:
  - `NowBarModule.kt`: Central Xposed module initializing hooks, window layout params, status bar integration, battery/charging receivers, media session observers, and notifications synchronization.
  - `NowBarPillView.kt`: The current primary view implementation handling dynamic island pill sizing, animations, nested cards (`NowBarCard`), waveform (`NowBarWaveformView`), Face ID simulation (`AppleFaceIdView`), and expansion states.
  - `MorphIslandView.kt`: A component (`app/src/main/java/com/sweet/nowbar/xposed/components/MorphIslandView.kt`) designed for morphing animations / state container, currently partially integrated or structured as a component.
  - `NowBarNotificationListener.kt`: Bridges active system notifications (timers, calls, live activities) into `NowBarCard` updates.
  - `NowBarState.kt`: Defines sealed classes for `NowBarCard` types (`Media`, `Timer`, `Charging`, `Call`, `Sys`, `Live`).

---

## 2. Phases 2 to 10 Breakdown (Real Files, Risks, & Dependencies)

### Phase 2: Core Layout & Window Management Refinement
- **Real Files Touched**: 
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarModule.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarPillView.kt`
- **Main Risk**: Window layout positioning conflicts with MIUI status bar / notch / camera cutout, or window focus/touch interception issues causing touch blocks on underlying UI.
- **Dependency**: None (Foundation phase).

### Phase 3: Media & Audio Waveform Synchronization
- **Real Files Touched**:
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarPillView.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarWaveformView.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarModule.kt`
- **Main Risk**: MediaController callback leaks or heavy audio visualization polling causing CPU overhead and battery drain in SystemUI.
- **Dependency**: Depends on Phase 2 (View hierarchy & window container).

### Phase 4: Face ID & Authentication Animation Integration
- **Real Files Touched**:
  - `app/src/main/java/com/sweet/nowbar/xposed/AppleFaceIdView.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarPillView.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarModule.kt`
- **Main Risk**: Face ID scanning state overlay mismatch or animation timing desynchronization with biometric callback events.
- **Dependency**: Depends on Phase 2.

### Phase 5: MorphIslandView as the Single State Machine
- **Real Files Touched**:
  - `app/src/main/java/com/sweet/nowbar/xposed/components/MorphIslandView.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarPillView.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarModule.kt`
- **Main Risk**: State machine rewriting could disrupt existing card layout transitions or cause race conditions between notification updates and pill expansion state.
- **Dependency**: Depends on Phase 2 and Phase 3/4 stability.

### Phase 6: Notification Card Rebuild & Live Activities
- **Real Files Touched**:
  - `app/src/main/java/com/sweet/nowbar/service/NowBarNotificationListener.kt`
  - `app/src/main/java/com/sweet/nowbar/model/NowBarState.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarPillView.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarModule.kt`
- **Main Risk**: Notification listener permission loss or duplicate card entries / memory leaks from unhandled active notification maps.
- **Dependency**: **Directly interacts and conflicts with Phase 5** (if MorphIslandView is introduced while notification cards are changing).

### Phase 7: Battery, Charging, & System Event Animations
- **Real Files Touched**:
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarModule.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarPillView.kt`
- **Main Risk**: BroadcastReceiver leaks or missed charging state changes on device lock/unlock cycles.
- **Dependency**: Depends on Phase 2.

### Phase 8: Gesture Navigation & Touch Interception Polish
- **Real Files Touched**:
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarPillView.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarModule.kt`
- **Main Risk**: Interfering with MIUI system gesture navigation (home swipe, back gesture from screen edges).
- **Dependency**: Depends on Phase 2 and Phase 5.

### Phase 9: Settings, Preferences, & Kill-Switch Integration (S-1 Compliance)
- **Real Files Touched**:
  - `app/src/main/java/com/sweet/nowbar/ui/MainActivity.kt`
  - `app/src/main/java/com/sweet/nowbar/xposed/NowBarModule.kt`
  - `app/src/main/res/values/strings.xml`
- **Main Risk**: SharedPreferences synchronization lag between UI app and Xposed SystemUI process (requiring proper IPC or multi-process shared prefs).
- **Dependency**: Depends on all previous feature phases.

### Phase 10: Final Verification, Exception Safety & Build Hardening (S-1 to S-4)
- **Real Files Touched**:
  - All project source files as needed for try/catch wrapping and null safety.
- **Main Risk**: Overlooking an unhandled exception in background hooks leading to SystemUI crash loops.
- **Dependency**: Depends on all phases (1 to 9).

---

## 3. Analysis of Phase 5 vs Notification Card Rebuild

- **Does Phase 5 (`MorphIslandView` as the single state machine) conflict with the notification card rebuild (Phase 6)?**
  - **Yes.** Both phases modify how cards, expansion states, and layouts are rendered and transitioned. If `MorphIslandView` is refactored into the single state machine *before* notification cards are finalized, you risk writing state machine logic that doesn't account for live notification cards, requiring a second rewrite during Phase 6.
- **Recommended Placement in Order:**
  - **Reorder Recommendation**: Perform **Notification Card Rebuild (Phase 6)** *before* or *concurrently* as part of **MorphIslandView (Phase 5)**, or move Phase 5 to come *after* notification cards are fully structured. 
  - Specifically: Let Phase 5 be the integration of `MorphIslandView` *incorporating* the newly structured notification cards from Phase 6, or execute Phase 6 first so the state machine in Phase 5 has the complete, final card model to manage.
