# Feasibility Report: Samsung Galaxy S24 Ultra (Android 17 / One UI 9.0)

- **Version**: `0.1.0`
- **Date**: `2026-12-09`
- **Device Under Test**: Samsung Galaxy S24 Ultra (`SM-S9280`, `e3qzhx`)
- **OS / Firmware**: Android 17 (SDK 37), One UI 9.0 (`ro.build.version.oneui=90000`, SEP `180000`), Build `CP2A.260605.016.S9280ZHU6EZJD`, Security Patch `2026-10-05`
- **Security State**: Locked bootloader (`green / 1`), non-rooted (`su: none`)
- **Display**: `1440 x 3120` physical pixels, `600 dpi` (`sw384dp`), 120Hz VRR, gesture navigation (`navigation_mode=2`, nav bar height `56px`, status bar / cutout height `129px`)
- **Privilege Level Tested**: `uid=2000 (com.android.shell)` via `adb shell app_process` — identical permission set to a Shizuku `UserService` started over Wireless Debugging / ADB.

## 1. Executive Conclusion

**Feasible without root.** Contrary to the common assumption that non-rooted Android can only confine third-party apps via Freeform pop-up windows (which carry unwanted caption bars) or VirtualDisplay mirroring (which breaks on `FLAG_SECURE`), live testing on this S24 Ultra uncovered a substantially cleaner Display-0 mechanism:

Applying `WINDOWING_MODE_MULTI_WINDOW (6)` plus explicit `Rect(0, 0, 1440, 2120)` bounds via `IActivityTaskManager.getWindowOrganizerController().applyTransaction(WindowContainerTransaction)` resizes arbitrary Display-0 tasks to the exact upper viewport with **zero window chrome, zero rounded-corner popup frame, native status bar integration, native `FLAG_SECURE` support, and zero vertical jump when the IME opens below `y = 2120`**.

## 2. Verified `com.android.shell` (`uid=2000`) Permissions

Relevant permissions verified `granted=true` on `SM-S9280` (Android 17):

- **Window & Task Management**: `MANAGE_ACTIVITY_TASKS`, `GET_TASKS`, `REAL_GET_TASKS`, `GET_DETAILED_TASKS`, `REORDER_TASKS`, `REMOVE_TASKS`, `START_TASKS_FROM_RECENTS`, `SET_ACTIVITY_WATCHER`, `INTERNAL_SYSTEM_WINDOW`, `SYSTEM_ALERT_WINDOW`, `SYSTEM_APPLICATION_OVERLAY`, `STATUS_BAR_SERVICE`
- **Input Injection**: `INJECT_EVENTS`, `INJECT_KEY_EVENTS`, `OVERRIDE_SYSTEM_KEY_BEHAVIOR_IN_FOCUSED_WINDOW`, `SET_KEYBOARD_LAYOUT`, `ASSOCIATE_INPUT_DEVICE_TO_DISPLAY`
- **Virtual Display (Fallback)**: `CREATE_VIRTUAL_DEVICE`, `ADD_TRUSTED_DISPLAY`, `ADD_ALWAYS_UNLOCKED_DISPLAY`, `CAPTURE_VIDEO_OUTPUT`, `MANAGE_DISPLAYS`
- **Missing (Confirmed Blocker for Secure VirtualDisplay)**: `CAPTURE_SECURE_VIDEO_OUTPUT` is **not** granted to `com.android.shell`.

Pre-existing device multi-window settings observed:
- `global.force_resizable_activities = 1`
- `global.enable_non_resizable_multi_window = 1`

## 3. Head-to-Head Route Comparison (Live Empirical Results)

### Route 1 (Winner): Display-0 `WINDOWING_MODE_MULTI_WINDOW (6)` + `WindowContainerTransaction`

- **API Call**:
  - `IActivityTaskManager.getWindowOrganizerController().applyTransaction(wct)` with `wct.setWindowingMode(taskToken, 6)` and `wct.setBounds(taskToken, Rect(0, 0, 1440, 2120))`
  - `IActivityTaskManager.registerTaskStackListener(ITaskStackListener)` for real-time task lifecycle callbacks (`onTaskMovedToFront`, `onTaskCreated`, `onTaskFocusChanged`, `onTaskWindowingModeChanged`)
- **Live Verification**:
  - `com.android.settings/.Settings`: Resized immediately to exact `Rect(0, 0 - 1440, 2120)`. Zero Freeform top handle bar, zero rounded corners, native top status bar (`y = 0..129`), bottom floating Search pill completely un-occluded above `y = 2120`.
  - Cross-package child Activity (`com.android.settings.intelligence/.search.SearchActivity`): Inherited `mode=6` and `Rect(0, 0 - 1440, 2120)` automatically. Tapping the search box opened the system IME (`mIsImeShowing=true`, `mImeHeight=971`, occupying `y = 2149..3120`) directly underneath the app with **zero overlap and zero viewport shift**.
  - `com.termux/.app.TermuxActivity`: Resized to exact `Rect(0, 0 - 1440, 2120)`; terminal prompt and Termux extra-keys strip remained fully visible above the keyboard (`mIsImeShowing=true`, `mImeHeight=1065`; with a custom fixed `1000px` IME matching `3120 - 2120`, alignment is exact to the pixel).
  - `registerTaskStackListener` / `unregisterTaskStackListener`: Succeeded without `SecurityException` as `uid=2000`.
  - `IMultiTaskingBinder` (`atm.getMultiTaskingBinder()`): Accessible as `uid=2000` (`getVisibleTasks(0)` succeeded), offering Samsung-specific hooks if needed.
- **Verified Display-0 Z-Order (`dumpsys activity containers`)**:
  1. `Leaf:26:31` -> `type=2032` (`TYPE_ACCESSIBILITY_OVERLAY`)
  2. `Leaf:24:25` -> `type=2019` (`NavigationBar0`, bottom 56px gesture pill)
  3. `ImePlaceholder:13:14` -> `type=2011` (`TYPE_INPUT_METHOD` — real IME)
  4. `Leaf:3:12` -> `type=2038` (`TYPE_APPLICATION_OVERLAY` — Resting Keyboard Deck)
  5. `DefaultTaskDisplayArea_d0` -> Foreground App (`mode=6`, `[0, 0 - 1440, 2120]`)
- **Key Advantages**:
  - 100% native Display-0 execution (`FLAG_SECURE` banking/payment/Bitwarden, biometrics, camera, notifications, 120Hz VRR, direct touch).
  - Pixel-seamless handoff between Resting Keyboard Overlay (`2038`) and active IME (`2011`) with zero flicker.
  - Instant one-tap Fullscreen Toggle back to `mode=1` (`Rect()`).

### Route 2 (Fallback #1): Display-0 `WINDOWING_MODE_FREEFORM (5)` + `resizeTask`

- **API Call**: `am start --windowingMode 5` + `IActivityTaskManager.resizeTask(taskId, Rect(0, 128, 1440, 2120), 0)`
- **Live Verification**:
  - Succeeded on Display 0; actual bounds snapped to `Rect(0, 129 - 1440, 2121)`.
  - **Drawbacks on One UI 9.0**: Samsung forces a ~56px dark caption header bar with a center drag pill, rounded corners, and a 1px window border, plus desktop/freeform policy sets `maxTaskLimit=5`.
- **Verdict**: Strictly inferior to Route 1 (`mode=6`) visually and ergonomically; retain only as a fallback.

### Route 3 (Fallback #2): Trusted `VirtualDisplay` + `DISPLAY_IME_POLICY_FALLBACK_DISPLAY`

- **API Call**: `IDisplayManager.createVirtualDisplay(...)` (`1440x2120`, `600 dpi`, `120Hz`, `PUBLIC | OWN_CONTENT_ONLY | SUPPORTS_TOUCH | DESTROY_CONTENT_ON_REMOVAL | TRUSTED | ALWAYS_UNLOCKED`, `setHomeSupported(false)`, `setIgnoreActivitySizeRestrictions(true)`) + `IWindowManager.setWindowingMode(vdId, 1)` + `IWindowManager.setDisplayImePolicy(vdId, 1)` + `IInputManager.injectInputEvent(...)`.
- **Live Verification**:
  - Created `displayId` cleanly at `120Hz` (`1440x2120`).
  - Note: Passing `setHomeSupported(true)` caused Samsung `SecondaryLauncher` to attach a bottom DeX taskbar; passing `setHomeSupported(false)` eliminated the taskbar completely, rendering a 100% pure `1440x2120` app canvas.
  - Touch and key event injection targeted to `vdId` succeeded (`injectInputEvent = true`).
  - Tapping the Settings Search pill inside `vdId` automatically opened `SearchActivity` on `vdId` **and natively popped Display 0's real IME (`mIsImeShowing=true`, `mImeHeight=971`)** while `vdId` stayed `mIsImeShowing=false, mImeHeight=0`.
  - **Hard Blocker Discovered**: Adding `VIRTUAL_DISPLAY_FLAG_SECURE` threw `SecurityException: Requires CAPTURE_SECURE_VIDEO_OUTPUT or an appropriate MediaProjection token to create a secure virtual display`. Consequently, `FLAG_SECURE` windows (WeChat Pay, banking apps, password managers) render **black** inside the VirtualDisplay.
- **Verdict**: Viable secondary/experimental backend, not recommended as the primary daily-driver architecture due to `FLAG_SECURE` black screens and touch/lifecycle indirection.

### Route 4 (Ruled Out): `wm folded-area` & Fullscreen `setBounds`

- `wm folded-area 0,0,1440,2120`: Only updated the folded-state configuration; unfolded Display 0 on S24 Ultra remained `1440x3120`.
- `WindowContainerTransaction.setBounds` on `WINDOWING_MODE_FULLSCREEN (1)`: Ignored by WMS; bounds remained `Rect(0, 0 - 1440, 3120)`.

## 4. Phase-1 Edge Cases to Verify in the Real App Prototype

While core viewport confinement, Z-order, IME non-overlap, and `ITaskStackListener` are proven, Phase 1 must explicitly test and handle:

1. **System/Samsung resets of `mode=6`**: Verify whether swipe-home, Recents switching, notification shade launch, or picture-in-picture resets a task to `mode=1`, and ensure the `ITaskStackListener` immediately re-applies `mode=6` for non-allowlisted tasks.
2. **Underlying task bleed-through & `SYSTEM_OVERLAY` suppression**: In `mode=6`, the previous task sits behind `[0, splitY - 1440, 3120]`. Our Resting Keyboard Deck (`type=2038`) covers it during normal use; when a sensitive app calls `setHideOverlayWindows(true)` (e.g. Android permission dialogs), verify fallback backdrop behavior (or temporary fullscreen auto-expand for permission/biometric modals).
3. **Apps declaring `resizeableActivity="false"` / fixed orientation**: Verify WeChat, Alipay, Chrome, X, Reddit, Camera, and video players with `force_resizable_activities=1` and per-app fullscreen allowlist.
4. **Landscape / rotation**: Auto-disable or adapt split bounds when display rotation is `90` / `270` (e.g. fullscreen video/games).
5. **Custom IME exact height alignment**: Set KeyDeck IME's `onEvaluateFullscreenMode() = false` and exact total height `= displayHeight - splitY` (including bottom gesture bar inset `56px`) so `imeTop == splitY` down to 1px, eliminating any app resize or bottom gap.
6. **Non-editable hotkey dispatch**: Verify `IInputManager.injectInputEvent` (with `KeyEvent` meta states `META_CTRL_ON`, `META_ALT_ON`, `KEYCODE_TAB`, `KEYCODE_ESCAPE`, DPAD arrows) into Termux and remote desktop clients (`DeskPort`) both from the Resting Deck and from the active IME.
