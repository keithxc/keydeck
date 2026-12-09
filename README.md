# KeyDeck (v0.1.0)

BlackBerry-style fixed lower QWERTY keyboard deck and constrained upper app viewport for non-rooted Android phones, starting with Samsung Galaxy S24 Ultra (Android 17 / One UI 9.0).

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
