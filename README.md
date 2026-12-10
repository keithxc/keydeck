# KeyDeck (v0.4.0)

BlackBerry / Unihertz Titan 2 style keyboard-first Home Launcher, **kernel-level `/dev/uhid` Virtual Physical Keyboard** (driving real Gboard / Fcitx5 / Rime hardware-keyboard Chinese input), Gboard Material You lower deck, and Display-0 native `mode=6` constrained upper app viewport for non-rooted Android phones — live-verified on Samsung Galaxy S24 Ultra (Android 17 / One UI 9.0).

## Implemented in v0.4.0

- **True Physical Keyboard Emulation (`UhidKeyboard` + `HidKeyMap`, `/dev/uhid`, `uid=2000`)**:
  - Registers a real Linux kernel HID Bluetooth keyboard (`KEYBOARD | ALPHAKEY | EXTERNAL`) with `show_ime_with_hard_keyboard=0`.
  - Real **Gboard / Fcitx5 / Rime** automatically enters Android's native physical-keyboard mode: no full-height software keyboard pop-up, only the slim floating Chinese (Xiaohe Shuangpin / Pinyin) candidate bar right above the `Q–P` row, with full `1–5` candidate pick, `Space` commit, `中/EN` (`Shift+Space`) language toggle, and native `Ctrl+C/V/X/A/Z/L`, `Esc`, `Tab`, and arrow keys.
- **Multi-Resume Focus Fix & Smooth App Scrolling (YouTube / Chrome / WeChat / Termux)**:
  - Fixed Android 10+ Multi-Resume focus tracking in `KeyDeckHomeActivity` (`onTopResumedActivityChanged` + `onWindowFocusChanged`) so keyboard-deck scrolling works seamlessly across YouTube, Chrome, X, WeChat, and Termux.
- **Keyboard-First Home Launcher (`KeyDeckHomeActivity` + `HomeViews`)**:
  - Registers as a full Android `HOME` launcher (`SET_HOME` / `RESTORE_HOME` via `uid=2000` `MANAGE_ROLE_HOLDERS`, preserving the original launcher such as Niagara for one-tap restore).
  - Pure `#000000` OLED upper viewport strictly aligned above `splitY`, featuring clock/date/battery header, 4-column pinned favorites grid with A–Z speed-key badges, and scrollable all-apps index.
  - **Zero-latency Spotlight Type-to-Launch (`HomeBridge`)**: Tap any letter directly on the lower keyboard deck (no IME popup, 0ms latency) with prefix, initials, package, and Chinese/English alias matching (`wx` -> WeChat, `tm` -> Termux, `gpt` -> ChatGPT, etc.); navigate with arrow keys and launch immediately with `Enter`; swipe the keyboard deck to scroll all apps.

- **Display-0 Native `mode=6` Viewport Daemon (`KeyDeckDaemon`, `uid=2000`)**:
  - Confines foreground apps to `[0, 0 - displayWidth, splitY]` via `IWindowOrganizerController.applyTransaction` with zero Freeform chrome, native status bar, native `FLAG_SECURE`, and instant `ITaskStackListener` app-switch tracking.
  - Landscape auto-suspend and one-tap Fullscreen Toggle (`FULL` key + floating `⌨ DECK` restore pill).
- **Dual-Theme Pixel-Matched Keyboard Deck (`KeyDeckView` + `KeyDeckRenderer`)**:
  - **Gboard Material You Dark (default)**: Pure OLED `#000000` canvas, borderless `#2E2E2E` rounded letter keys, `#171717` tonal modifiers, full-capsule `#80CBC4` teal Enter pill, borderless top utility toolbar, and elevated key-press preview popup. Also matches real Gboard visually if you switch IME back to Gboard for Chinese/Xiaohe Shuangpin!
  - **Titan Obsidian**: Matte charcoal deck with metallic horizontal frets and beveled rims.
- **Unihertz Titan 2 / Titan 2 Elite Interactions**:
  - **Scroll Assistant**: Swipe directly across the keyboard surface (single-finger on Resting Deck or `PAD` lock, two-finger during Typing) to smoothly scroll the upper app with inertial momentum fling via collision-free `SOURCE_MOUSE ACTION_SCROLL`.
  - **Cursor Assistant**: Slide left/right across the Spacebar for tactile haptic cursor stepping.
  - **A–Z Long-Press App Shortcuts**: Hold letters on the Resting Deck (`W`=WeChat, `C`=Chrome, `T`=Termux, `X`=X, `R`=Reddit, `G`=ChatGPT, `O`=Obsidian, `D`=DeskPort, `N`=Silex, etc.) to launch apps directly into the upper viewport.
  - **Terminal & Universal Shortcuts**: `ESC`, `TAB`, sticky `CTRL`/`ALT` (`Ctrl+C/V/X/A/Z/L`), arrow keys, `BACK`/`HOME`, continuous hold-to-delete, and long-press `SPACE` to switch IME.

## Quick Build & Live Deploy (ADB)

All build outputs resolve under the external shared build root via `../tools/build-paths.py --project keydeck`.

```bash
# Build signed APK + install + start uid=2000 daemon + activate Resting Deck & IME
./scripts/build-and-run.sh --deploy

# Cleanly stop KeyDeck, restore all windows to fullscreen, and restore Gboard
./scripts/stop-keydeck.sh
```

## Host JVM Tests

Run `./scripts/test-jvm.sh` with JDK 11+, Python 3 and an Android SDK platform.
Set `ANDROID_SDK_ROOT` if your SDK is outside `/Volumes/mm4_2t/data/android/sdk`.
The runner compiles the app and runs every `*Test.java` in `app/src/test/java` with
JUnit 4. On the first run it downloads JUnit, Hamcrest and ICU4J from Maven Central
and verifies their SHA-256 hashes. The shared build resolver places the dependency
cache, fresh class files and test log under the external `sprint-dec12` task directory.

## Verified Feasibility Summary

Empirical ADB / `uid=2000` (Shizuku-equivalent) verification on **Samsung Galaxy S24 Ultra (`SM-S9280`, Android 17 / SDK 37, One UI 9.0, locked bootloader, non-rooted)** confirmed that a true non-occluding upper-viewport + fixed lower-keyboard architecture is **fully achievable without root**.

### Selected Primary Architecture (Display-0 Native Multi-Window)

1. **Viewport Confinement (`keydeck-daemon`, Shizuku `uid=2000`)**:
   - Uses `IActivityTaskManager.getWindowOrganizerController().applyTransaction(WindowContainerTransaction)` to set foreground standard tasks to `WINDOWING_MODE_MULTI_WINDOW (6)` with explicit bounds `Rect(0, 0, displayWidth, splitY)` (e.g. `[0, 0 - 1440, 2120]`).
   - Unlike Freeform (`mode=5`), `mode=6` on One UI 9.0 renders with **zero floating title bar, zero pill handle, zero rounded-corner chrome, and native top status bar integration**.
   - Subscribes to `IActivityTaskManager.registerTaskStackListener(...)` (verified permitted for `uid=2000`) to automatically apply bounds on task creation and app switches.
   - Because apps run natively on **Display 0**, `FLAG_SECURE` screens (banking, payment, password managers), biometrics, camera, share sheets, notifications, and 120Hz LTPO VRR all work natively.
2. **Seamless Zero-Flicker Fixed Keyboard Deck (Display-0 Z-Order)**:
   - Verified Display-0 window layer order on One UI 9.0:
     - `TYPE_INPUT_METHOD (2011)` sits directly above `TYPE_APPLICATION_OVERLAY (2038)`, which sits above `DefaultTaskDisplayArea_d0`.
   - **Resting state (no text input focused)**: A `FLAG_NOT_FOCUSABLE` overlay deck (`TYPE_APPLICATION_OVERLAY`) occupies `[0, splitY - displayWidth, displayHeight]`, covering the bottom region without stealing focus and supporting launcher shortcuts, terminal hotkeys (`Ctrl`/`Alt`/`Esc`/`Tab`/arrows via `IInputManager.injectInputEvent`), and a one-tap Fullscreen Toggle (`mode=1`).
   - **Typing state (text field focused)**: KeyDeck's pixel-matched fixed-height `InputMethodService` (`TYPE_INPUT_METHOD`, height = `displayHeight - splitY`) renders seamlessly directly over the resting deck with full native `InputConnection` (Xiaohe Shuangpin composing, candidate bar, continuous delete, cursor navigation) and zero top-window vertical jump.

See [docs/FEASIBILITY_S24U_ANDROID17.md](docs/FEASIBILITY_S24U_ANDROID17.md) for all four empirically tested routes (including Freeform and Trusted VirtualDisplay comparisons) and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the component design.

## Roadmap

- **Phase 0 (v0.1.0, Complete)**: Live ADB / `uid=2000` feasibility validation on S24 Ultra (Android 17 / One UI 9.0), route comparison, architecture specification, and reusable probe harness.
- **Phase 1 (v0.2.0)**: Minimal Android PoC app — Shizuku `UserService` (`mode=6` auto-tiler + fullscreen toggle), pixel-matched `TYPE_APPLICATION_OVERLAY` resting deck, and fixed-height `InputMethodService` (English + terminal modifier keys), verified across WeChat, Chrome, Termux, Settings, and `FLAG_SECURE` apps.
- **Phase 2 (v0.3.0)**: Chinese input engine integration (Xiaohe Shuangpin via Rime / Fcitx5-compatible architecture), fixed-height candidate strip, long-press / swipe symbols and numbers, continuous backspace and cursor swipe.
- **Phase 3 (v0.4.0)**: Keyboard-first BlackBerry-style Launcher (type-to-search apps, long-press letter speed-launch, arrow/Enter navigation, per-app fullscreen allowlist for camera/video/games).

## Repository Layout

- `VERSION`: Canonical three-part semantic version (`0.1.0`).
- `docs/FEASIBILITY_S24U_ANDROID17.md`: Live ADB test findings on SM-S9280 (Android 17 / One UI 9.0).
- `docs/ARCHITECTURE.md`: Runtime architecture, window Z-order, state machine, and edge-case mitigations.
- `probes/adb/`: Non-destructive ADB/`app_process` verification probe (`KeyDeckProbe.java`, `run-probe.sh`).

## Build & Probe Path Policy

All build artifacts, compiled `.dex` probes, caches, and logs must be placed under the shared workspace build resolver (`../tools/build-paths.py --project keydeck`), never inside this source checkout.

```bash
# Run read-only capability check against a connected device via ADB
./probes/adb/run-probe.sh --mode inspect

# Run live mode=6 viewport + cleanup verification (launches Settings briefly, restores cleanly)
./probes/adb/run-probe.sh --mode mode6
```
