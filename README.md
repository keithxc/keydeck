# KeyDeck (v0.5.0)

> **Software cosplaying as a BlackBerry / Unihertz Titan 2 physical keyboard on a glass slab — no root required.**

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-80CBC4.svg)](LICENSE)
[![Release](https://img.shields.io/badge/Release-v0.5.0-blue.svg)](https://github.com/keithxc/keydeck/releases/latest)
[![Pages](https://img.shields.io/badge/Site-keithxc.github.io%2Fkeydeck-10b981.svg)](https://keithxc.github.io/keydeck/)

**[Live Showcase & Interactive Overview → https://keithxc.github.io/keydeck/](https://keithxc.github.io/keydeck/)**

KeyDeck turns a tall, non-rooted Android phone into a keyboard-first handheld: your foreground app lives cleanly in the **upper 67% Display-0 native `mode=6` viewport** (no Freeform title bars, intact bottom navigation bars, native 120Hz & `FLAG_SECURE`), while a permanent lower QWERTY deck emulates a **real Linux kernel `/dev/uhid` physical keyboard** so Gboard, Fcitx5, or Rime switch into hardware-keyboard mode automatically.

<p align="center">
  <img src="docs/assets/hero-chrome-mode6.webp" width="240" alt="Chrome in mode=6 above KeyDeck" />
  <img src="docs/assets/feature-wave-home.webp" width="240" alt="OLED Home Launcher with Niagara-style wave scrubber" />
  <img src="docs/assets/feature-uhid-termux.webp" width="240" alt="Termux receiving real /dev/uhid physical keyboard input" />
</p>

## Highlights in v0.5.0

- **Display-0 Native `mode=6` Constrained Upper Viewport (`KeyDeckDaemon`, `uid=2000`)**:
  - Uses `IWindowOrganizerController.applyTransaction` to give foreground apps real `[0, 0 - width, splitY]` bounds on Display 0 — zero Freeform popup chrome, native status bar, native `FLAG_SECURE`, and background task Z-order reordering below Home to prevent overlay poisoning.
- **Kernel `/dev/uhid` Virtual Physical Keyboard (`UhidKeyboard` + `HidKeyMap`)**:
  - Registers a real Linux HID Bluetooth keyboard (`KEYBOARD | ALPHAKEY | EXTERNAL`). Gboard / Fcitx5 / Rime automatically switch to physical-keyboard mode: no full-height soft keyboard popup, slim Chinese (Xiaohe Shuangpin / Pinyin) candidate bar, `Ctrl+C/V/X/A/Z/L`, `Esc`, `Tab`, and arrow keys.
- **Automatic `/dev/uhid` Detach → Native Gboard Handoff**:
  - Whenever KeyDeck steps aside (Settings, SAF file picker, manual `FULL` mode, or landscape), it cleanly detaches `/dev/uhid` and sets `show_ime_with_hard_keyboard=1` so full native Gboard pops up on demand — then re-attaches automatically when you return to a `mode=6` app.
- **Unihertz Titan 2 Style Interactions**:
  - **Capacitive Keyboard-Surface Scrolling**: Swipe right across the QWERTY keys to scroll the upper browser, feed, or terminal with inertial momentum fling (`SOURCE_MOUSE ACTION_SCROLL`).
  - **Spacebar Cursor Scrubbing**: Slide left/right across the Spacebar for tactile haptic cursor stepping.
  - **A–Z Long-Press Speed Launch**: Hold letters on Home (`W`=WeChat, `C`=Chrome, `T`=Termux, `X`=X, `O`=Obsidian, `D`=DeskPort, `N`=Silex, etc.).
- **Keyboard-First OLED Home Launcher + Niagara-Style Wave Scrubber**:
  - Zero-latency Spotlight type-to-launch directly from the resting deck (with ICU Pinyin grouping & aliases) + right-edge Gaussian A–Z haptic wave scrubber with letter-locked picking.
- **Per-App Escape Hatch**:
  - Tap `FULL` for temporary fullscreen, long-press `FULL` to persist a per-app allowlist rule, and tap the corner `⌨ DECK` pill to snap back into `mode=6`.

## Honest Compatibility & OS Boundaries (200-App Live Audit)

Stress-tested across **200 installed apps + 20 system surfaces** on Samsung Galaxy S24 Ultra (Android 17 / One UI 9.0, locked bootloader, non-rooted) and cross-verified on stock AOSP Android 17:

| Surface / Category | Result | Why |
| --- | --- | --- |
| **177 / 200 Normal & System Apps** (Chrome, Termux, WeChat, X, Telegram, Obsidian, Gallery, Files, Clock, Calendar, Calculator, DeskPort, Silex…) | **`mode=6` + Permanent Deck** | Clean upper bounds on Display 0; zero TransitionChain stall across 200 launches. |
| **Recents / Task Switcher** (One UI / AOSP Overview) | **Auto-Hide Fullscreen** | `mActivityType=recents` is owned by the system launcher; deck hides so cards & controls stay unobstructed. |
| **System Settings, SAF Files (`documentsui`), Permissions, Share Sheet, Package Installer, STK** | **Auto-Full + Native Gboard** | Protected by `HIDE_NON_SYSTEM_OVERLAY_WINDOWS`. Non-root `uid=2000` can draw via SurfaceFlinger, but Android 17 blocks touch channels (`INPUT_CONSUMER`), so KeyDeck steps aside and detaches `/dev/uhid` for native Gboard. |
| **Samsung Camera, Expert RAW, AR Drawing, Smart Switch, Samsung Pay** | **Auto-Hide Fullscreen** | Actively refuse Multi-Window in OEM/app code. |
| **Biometric App Lock** (Wallet, Telegram Lock, Ente Auth, X-plore) | **Native Unlock → `mode=6`** | `BiometricPromptRoot` renders above KeyDeck (`mBaseLayer=181000 > 111000`), unlocking directly into `mode=6`. |
| **Google Play Store** | **GitHub Releases Only** | Uses privileged ADB/Shizuku `uid=2000` APIs & `/dev/uhid`; open-sourced under GPL-3.0 instead. |

## Quick Start (ADB · No Root)

Requirements: JDK 11+, Android SDK (`aapt2`, `d8`, `zipalign`, `apksigner`, `adb`), and USB Debugging enabled on your Android 12+ phone.

```bash
# 1. Clone and build + install + start uid=2000 daemon + set KeyDeck Home
git clone https://github.com/keithxc/keydeck.git
cd keydeck
./scripts/build-and-run.sh --deploy --set-home

# Or download the prebuilt APK from GitHub Releases, install it, and start KeyDeckDaemon via ADB/Shizuku.

# 2. Cleanly stop KeyDeck, restore all apps to fullscreen, and restore original Home & IME
./scripts/stop-keydeck.sh
```

Set `ANDROID_SDK_ROOT` (or `ANDROID_HOME`) if your Android SDK is not in `$HOME/Library/Android/sdk` or `$HOME/Android/Sdk`. Build outputs stay outside the repository (`$KEYDECK_BUILD_ROOT` or `${TMPDIR:-/tmp}/keydeck-build`).

## Host JVM Tests

```bash
./scripts/test-jvm.sh
```

Compiles production Java and runs all **63 JUnit 4 host tests** (`ViewportPolicyTest`, `KeyboardInputControllerTest`, `UhidKeyboardTest`, `HidKeyMapTest`, `HomeLogicTest`, `HomeBridgeTest`, `AppIndexTest`, `KeyDeckGeometryTest`).

## Documentation & Architecture

- [docs/FEASIBILITY_S24U_ANDROID17.md](docs/FEASIBILITY_S24U_ANDROID17.md): Live ADB / `uid=2000` feasibility findings on SM-S9280 (Android 17 / One UI 9.0).
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): Display-0 window Z-order, daemon IPC, and state machine.
- [probes/adb/](probes/adb/): Non-destructive ADB capability probe (`./probes/adb/run-probe.sh --mode inspect`).

## License

GNU General Public License v3.0 — see [LICENSE](LICENSE).
