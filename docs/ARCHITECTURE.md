# KeyDeck Architecture (v0.1.0)

## Design Goal

Deliver a physical-keyboard-phone feel on a tall slab phone (Galaxy S24 Ultra `1440 x 3120`):
- **Upper Viewport (`[0, 0 - 1440, splitY]`, ~68%)**: Current foreground app runs natively on Display 0 with real window bounds, zero bottom occlusion, and zero popup window chrome.
- **Lower Keyboard Deck (`[0, splitY - 1440, 3120]`, ~32%)**: A single visually continuous QWERTY keyboard (+ fixed candidate bar + terminal modifier row) that stays visually fixed in place across typing, reading, and app switching.

## Module Breakdown

```
+-----------------------------------------------------------------------+
|                       KeyDeck Android App                             |
+-------------------+-------------------+---------------+---------------+
|  keydeck-daemon   |    keydeck-ime    |  keydeck-deck | keydeck-home  |
|  (Shizuku uid2000)| (InputMethodSvc)  | (Overlay 2038)| (Launcher)    |
+-------------------+-------------------+---------------+---------------+
| - WOC mode=6      | - InputConnection | - Same QWERTY | - App search  |
|   setBounds       | - Xiaohe Shuangpin|   visual spec | - Speed keys  |
| - TaskStackListen |   (Rime/Fcitx5)   | - Non-focus   | - Arrow nav   |
| - KeyEvent inject | - Fixed height == | - Hotkeys /   | - Mode toggle |
| - Allowlist mgr   |   deckHeight      |   Launcher    |               |
+-------------------+-------------------+---------------+---------------+
```

### 1. `keydeck-daemon` (Privileged Shizuku `UserService`, `uid=2000`)

Runs inside Shizuku's `shell` process and exposes an AIDL control interface to the KeyDeck app:
- **Task Viewport Controller**:
  - Registers an `ITaskStackListener` with `IActivityTaskManager`.
  - On `onTaskMovedToFront` / `onTaskCreated` / `onTaskFocusChanged`:
    - Ignores system overlays, `Recents`, `KeyDeck` Home (which handles its own layout natively), and packages in the user's **Fullscreen Allowlist** (e.g. Camera, YouTube fullscreen, games, PermissionController).
    - Applies a single `WindowContainerTransaction`:
      ```java
      wct.setWindowingMode(taskToken, WINDOWING_MODE_MULTI_WINDOW); // 6
      wct.setBounds(taskToken, new Rect(0, 0, displayWidth, splitY));
      woc.applyTransaction(wct);
      ```
  - Supports instant **Fullscreen Toggle** (`mode=1`, `Rect()`) for the currently focused task and **Clean Teardown** (restores all tracked tasks to `mode=1`, `Rect()` when KeyDeck mode is disabled).
- **Hardware Key Injector**:
  - Exposes `injectKeyEvent(keyCode, metaState)` via `IInputManager.injectInputEvent` for `Ctrl+X`, `Alt+X`, `Esc`, `Tab`, and DPAD arrows when the target window does not expose a rich `InputConnection` or when pressed from the Resting Deck.

### 2. `keydeck-deck` (Resting Keyboard Overlay, `TYPE_APPLICATION_OVERLAY` / `2038`)

- Anchored to `Gravity.BOTTOM`, exact dimensions `displayWidth x (displayHeight - splitY)` (e.g. `1440 x 1000`).
- Flags: `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS`.
- Renders the **exact same Compose/Canvas keyboard component** (identical key geometry, font metrics, theme, candidate strip height, bottom gesture-bar padding) as `keydeck-ime`.
- Behavior when tapped while IME is hidden:
  - **On KeyDeck Launcher**: Dispatches directly to Launcher search / long-press letter app launch.
  - **In Terminal / Remote Desktop**: Injects key events (`Ctrl`, `Alt`, `Esc`, `Tab`, arrows, letters) via `keydeck-daemon`.
  - **In Normal Apps**: Supports deck utility strip (Fullscreen Toggle, App Switcher / Quick Launch, Navigation arrows, Force-Show IME, Shift/Fn layer).

### 3. `keydeck-ime` (`InputMethodService`, `TYPE_INPUT_METHOD` / `2011`)

- Shares the exact keyboard rendering module with `keydeck-deck`, guaranteeing 0px visual delta between Resting and Typing states.
- Geometry contract:
  - `onEvaluateFullscreenMode()` always returns `false`.
  - Total window height (candidate bar + QWERTY rows + bottom gesture-bar spacer) is locked to `displayHeight - splitY`.
  - Because `TYPE_INPUT_METHOD (2011)` sits directly above `TYPE_APPLICATION_OVERLAY (2038)` in Display 0's window hierarchy, the IME appears cleanly on top of the Resting Deck and hides cleanly back to it with zero flicker and zero top-app resize.
- Input capabilities:
  - Standard text & Chinese composing via `InputConnection` (`setComposingText`, `commitText`, `deleteSurroundingText`, `sendKeyEvent`).
  - Phase 2 integrates Xiaohe Shuangpin (Rime / `librime` JNI or Fcitx5-compatible dictionary engine) inside the fixed-height candidate strip so candidate appearance never shifts keyboard height.
  - Terminal/coding layer: persistent or lockable `Ctrl`, `Alt`, `Tab`, `Esc`, arrow keys, and long-press/swipe symbols & digits.

### 4. `keydeck-home` (BlackBerry-Style Keyboard-First Launcher, Phase 3)

- Fullscreen Activity (`mode=1`) whose upper `[0, 0 - 1440, splitY]` canvas shows pinned apps, notifications/agenda, and live type-to-filter search results.
- Lower `[0, splitY - 1440, 3120]` area either hosts the shared keyboard component inline or relies on the Resting Deck seamlessly.
- Typing immediately filters apps/contacts; long-pressing any letter launches its bound shortcut app directly into `mode=6` `[0, 0 - 1440, splitY]`.

## Geometry Single Source of Truth

On Samsung Galaxy S24 Ultra (`1440 x 3120`, `600 dpi`, `density = 3.75`):

| Region | Y Range (px) | Height (px / dp) | Owner |
|---|---|---|---|
| Top Status Bar / Cutout | `0 .. 129` | `129 px` (`34.4 dp`) | System StatusBar (insets inside upper app) |
| Upper App Viewport | `0 .. 2120` | `2120 px` (`565.3 dp`, usable below status bar `1991 px`) | Foreground App (`mode=6`) |
| Fixed Candidate / Utility Strip | `2120 .. 2260` | `140 px` (`37.3 dp`) | Deck / IME shared bar |
| QWERTY + Function Rows | `2260 .. 3064` | `804 px` (`214.4 dp`) | Deck / IME shared keys |
| Bottom Gesture Pill Safe Area | `3064 .. 3120` | `56 px` (`14.9 dp`) | Deck / IME bottom inset spacer |

All heights will be derived dynamically from `WindowMetrics` + `DisplayCutout` + `navigationBars` insets and exposed as user-tunable split ratio (e.g., 66% / 68% / 70%).

## State Machine

1. **ACTIVE_TYPING**: Upper app in `mode=6 [0, 0, W, splitY]`; `keydeck-ime` visible on Layer 2011; `keydeck-deck` underneath on Layer 2038.
2. **ACTIVE_RESTING**: Upper app in `mode=6 [0, 0, W, splitY]`; IME hidden; `keydeck-deck` visible on Layer 2038 (`FLAG_NOT_FOCUSABLE`).
3. **FULLSCREEN_OVERRIDE**: Triggered manually via Deck toggle key, automatically on landscape rotation (`rotation == 90 || 270`), or automatically for allowlisted packages (Camera, PermissionController, video players). Task restored to `mode=1`, `Rect()`; `keydeck-deck` hidden (optional thin floating edge pill to re-enable).
4. **DISABLED**: Shizuku listener unregistered, all managed tasks restored to `mode=1` `Rect()`, `keydeck-deck` removed.
