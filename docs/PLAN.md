# JetKVM Android app — plan

Working name: **Jetpad** (easy to change before the first release).

## End goal

A native Android app that makes driving a Windows or Linux PC through a JetKVM from a phone feel good:

- the desktop fills the screen, with no menus in the way;
- a trackpad-style cursor that is precise and feels instant;
- every JetKVM control (power, boot, virtual media, video, keyboard, device settings) is one gesture or button press away, without touching the desktop.

It is open source on GitHub. GitHub builds every release automatically, and the phone installs and updates it through Obtainium.

### Who it's for, and what it assumes

- Galaxy S23 first, both orientations; tablets later, which mostly means testing the layout.
- One JetKVM on the latest firmware, with no password, reached over Tailscale. The Tailscale app on the phone handles the network. **The app never needs a Tailscale API key.**
- Target PCs: Windows and Linux, dual-boot, with a UK keyboard layout.

## How it works (technical summary)

From the JetKVM source (`jetkvm/kvm`, `dev` branch):

| Piece | How |
|---|---|
| Login | No password: connect straight away. Password: `POST /auth/login-local` sets a cookie. |
| Connection | WebSocket to `/webrtc/signaling/client`, then a WebRTC peer connection |
| Video | WebRTC H.264 or H.265 track, decoded in hardware on the phone |
| Keyboard and mouse | `hidrpc` data channel (binary HID reports; held keys need a keepalive every 50 ms or the JetKVM releases them) |
| Settings and controls | `rpc` data channel, JSON-RPC 2.0. About 130 methods: ATX/DC power, Wake-on-LAN, virtual media, EDID, codec, quality, keyboard layout and macros, jiggler, USB, OS Services clipboard, updates, reboot |
| Clipboard and files | OS Services (the experimental helper installed on the PC): `guestClipboardGet` and `guestClipboardSet`, plus file channels |

**Stack**
- Kotlin and Jetpack Compose
- WebRTC Android SDK (`io.github.webrtc-sdk:android`)
- OkHttp for HTTP and WebSocket
- Android Keystore and BiometricPrompt to store a password (only used if one is set)
- minSdk 28, targetSdk 36

**Key design choice: absolute mouse positioning with a trackpad feel.** The app keeps its own cursor position and moves it from your finger movement, like a trackpad. It then sends the JetKVM the exact screen coordinates.
- The app always knows exactly where the cursor is, so edge-follow panning, the magnifier and taps at the cursor all work reliably.
- The app draws the cursor locally, so it moves instantly even if the video lags by about 100 ms.
- The PC's own mouse acceleration doesn't apply.
- A relative-mouse fallback can come later for BIOS screens that ignore absolute positioning.

## Controls

### Gestures (trackpad mode, the default)

| Gesture | Action |
|---|---|
| 1-finger drag | Move the cursor (trackpad, with speed and acceleration settings) |
| Tap | Left click at the cursor |
| Double-tap and hold, then drag | Click-drag (select, move windows) |
| 2-finger pinch or spread | Zoom the view |
| 2-finger tap | Right click |
| 3-finger drag | Scroll wheel at the cursor (vertical and horizontal) |
| 3-finger tap | Middle click |
| Hold still | Magnifier loupe around the cursor, for precise targeting |

- **Edge-follow:** when zoomed in, the view pans automatically to keep the cursor on screen.
- **Direct-touch mode** (toggle in the menu): a tap clicks where your finger is. Pinch-zoom and 3-finger scroll still work.

### Hardware buttons

- **Volume up:** show or hide the menu.
- **Volume down:** show or hide the phone keyboard.

### Modifier and key strip

- A thin, slightly see-through row with **Ctrl, Shift, Alt, Win, Esc, Tab and arrows**. It works **whether or not the phone keyboard is open**, so Ctrl-click and Shift-click work with the trackpad.
- Modifiers are sticky: tap once and it applies to the next key or click; double-tap to lock it on; tap again to release.
- You can hide the strip with the menu, and it remembers that choice.
- Extra pages, reached by swiping the strip: F1–F12, and Home/End/PgUp/PgDn/Del.
- Combo buttons: Ctrl+Alt+Del and Alt+Tab.

### Menu (volume up)

- Takes over the screen until you close it.
- **Quick row:** keyboard, direct-touch toggle, zoom to fit, paste, macros, Boot panel, Power, disconnect.
- **Pages:** Video, Keyboard, Mouse, Virtual Media, Power, Device, App settings.

### Typing

- The phone keyboard (Gboard or Samsung) types live as you press keys.
- The JetKVM's keyboard layout is set to **UK** so text comes out correctly.
- **Paste:** pastes through OS Services when it's running on the PC; otherwise types the text out using the UK layout.

## Boot control (pick Linux or Windows)

**Version 1: no power switch hardware needed.**
1. A **Restart PC** button sends Ctrl+Alt+Del or the OS restart command. Through OS Services, the restart command can be one tap.
2. The app opens the **Boot panel**:
   - big **↑ ↓ Enter Esc** buttons;
   - the BIOS keys **F2, F12 and Del**;
   - one-tap **"Boot Windows"** and **"Boot Linux"** buttons. These send a saved key sequence to the boot menu (for example ↓ ↓ Enter), recorded once for your setup.
3. The video reconnects by itself when the resolution changes during boot.

**Later: once the JetKVM is wired to the PC's power switch (ATX extension).**
- Real power-on, reset and force-off buttons, with power-LED status.
- One-tap "Reboot into Windows/Linux" combines reset with the boot key sequence.

## Releases: GitHub plus Obtainium

- **Obtainium** is a free, open-source Android app that installs apps straight from a GitHub repo's Releases page and checks for updates. There's no Play Store involved. You add the repo URL once, and it then tells you when a new build is out.
- **GitHub Actions** builds on each push and attaches a test APK to the run. Tagging a version (for example `v0.1.0`) builds a **signed release APK** and publishes it to GitHub Releases.
- **Signing:** create a signing key once on your PC and add it to the repo's secret settings. Android only accepts updates signed with the same key. That way the key never goes through this chat, and the open-source code holds no secrets.
- **Licence:** GPL-2.0, the same as JetKVM, so we're free to reuse its code (for example the UK keyboard layout tables).

## Milestones

Each milestone ends with an APK you install and test on the real JetKVM.

| # | Milestone | You can… |
|---|---|---|
| 0 | Repo, CI build, Obtainium install | Install a "hello" app via Obtainium; confirms the whole pipeline |
| 1 | **See the screen** | Add the JetKVM (Tailscale name or IP), connect, see live video full screen in either orientation, with auto-reconnect |
| 2 | **Trackpad** | Full gesture set, local cursor, pinch-zoom, edge-follow, 3-finger scroll, saved zoom and position on reconnect |
| 3 | **Keyboard** | Phone keyboard typing (UK layout), modifier strip, F-keys, combos, volume-button menu and keyboard |
| 4 | **Precision and modes** | Magnifier, direct-touch mode, sensitivity settings |
| 5 | **Boot panel** | Restart and boot-menu keys, recorded Boot Windows/Linux sequences |
| 6 | **OS Services** | Paste through the PC's clipboard, copy from the PC, Restart PC button (types the restart command; OS Services has no restart call) |
| 7 | **JetKVM settings** | Cursor speed, keyboard layout, macros, jiggler, virtual media (OS Services installer, ISO from URL or storage), Wake-on-LAN, version, updates, reboot. Video quality is on the Video page; codec and EDID left to the web UI |
| 8 | **Sound** | The PC's sound on the phone (the JetKVM is a USB sound card), on/off and volume. Maybe later: the phone's microphone to the PC |
| 9 | **Bluetooth keyboard and mouse** | A keyboard and mouse paired with the phone drive the PC |
| 10 | **Menu tidy-up** | Regroup the volume-up menu into clear sections with distinct-looking buttons, keeping them large |
| 11 | **Power (ATX)** | Power, reset and LED status, once the ATX extension is wired up (moved last: can't be tested before then) |

Milestones 1–3 are the "already better than the browser" point.

### Future (not now)

- Tablet layout tuning
- Multiple JetKVMs
- Password and fingerprint unlock, if a password is ever set
- Relative-mouse mode for stubborn BIOS screens

## How we'll work

- I write the code and push to GitHub; GitHub builds the APK; you install and test it on your S23 and report what you see.
  - This cloud session can't reach your JetKVM, so real-device testing is always on your side.
  - Screenshots and screen recordings of problems help a lot.
- Protocol logic (signaling, the HID report format, the RPC client) gets unit tests that run in CI, so only the device-specific behaviour needs your testing.

## What you need to do to start

1. Create an **empty public GitHub repo** (for example `jetpad` or `jetkvm-android`) and tell me its name. I'll connect it to this session.
2. Install **Obtainium** from its GitHub releases page or F-Droid (it isn't on the Play Store).
3. When we reach the first release, create the signing key on your PC. I'll give you the exact command and say which repo secrets to add it to.
4. Optional, now or later: install **JetKVM OS Services** on the PC (in the JetKVM web UI: Settings → OS Services).
