# Jetpad

A native Android app for controlling a computer through a [JetKVM](https://jetkvm.com).
It's designed for phones: the remote desktop fills the screen, the cursor works like a
precise trackpad, and JetKVM's controls stay out of the way until you need them.

> Unofficial. Not affiliated with or endorsed by JetKVM.

**Status:** early development. See [docs/PLAN.md](docs/PLAN.md) for the goal and the milestones.

| Milestone | State |
|---|---|
| 0 – Project, automatic builds, Obtainium releases | ✅ |
| 1 – Connect and show the remote screen | ✅ |
| 2 – Trackpad gestures | ✅ |
| 3 – Keyboard, key strip, volume-button menu | ✅ |
| 4 – Magnifier, direct touch, cursor speed | ✅ |
| 5 – Boot panel | ✅ |
| 6 – OS Services: clipboard both ways, restart PC | ✅ (restart needs testing) |
| 7 – Settings: cursor speed, layout, macros, jiggler, virtual media, Wake-on-LAN, updates | ✅ |
| 8 – Sound from the PC | ✅ |
| 9 – Bluetooth keyboard and mouse | ✅ (mouse tested) |
| 10 – Menu tidy-up: grouped sections, distinct buttons, pages with back | ✅ needs real-device testing |
| – Password support, unlocked with the fingerprint | ✅ untested (no password set) |
| 11 – Power control (ATX) | once the hardware is wired |

## Controls

| Gesture | Does |
|---|---|
| 1 finger drag | Move the cursor (like a laptop trackpad) |
| Tap | Left click |
| Tap, then touch again and drag | Click and drag (select text, move windows), like a laptop touchpad: the PC sees one press, not a double click. Single taps click after a short pause. Settings → Cursor → Double tap → Double click makes taps instant and a double tap a plain double click instead. |
| 2 fingers: pinch / drag | Zoom / move around the remote screen |
| 2-finger tap | Right click |
| 3 fingers drag | Scroll at the cursor |
| 3-finger tap | Middle click |
| Rest one finger still | Magnifier around the cursor (follows it until you lift) |
| Rest one finger still, then tap **Hold left** | Keeps the left button down: lift and stroke again as often as you like to drag something a long way; tap the picture to let go. Rest still mid double-tap drag and lift to get the same choice. The pop-up also has **Right click**. |
| Back twice | Disconnect |

When zoomed in, the view follows the cursor as it nears the edge of the phone's screen.

| Button | Does |
|---|---|
| Volume up | Open or close the menu (quick actions, PC, switches, pages) |
| Volume down | Show or hide the phone keyboard |

### Boot menu (pick Linux or Windows)

Menu → **Boot menu** opens a panel under the desktop. Restart the PC, and when the boot
menu (GRUB) appears tap **Linux** or **Windows**: the app presses Home, then Down as many
times as set (**Edit** changes it; Linux 0 and Windows 2 to start with), then Enter.
**Stop** halts the countdown; there are also ↑ ↓ Enter Esc, F2/F8/F10/F11/F12 and Del for
BIOS menus.

**Restart PC** (in the panel's top row) types the restart command on the PC: Win+R then
`shutdown /r /t 0` on Windows, or Ctrl+Alt+T then `systemctl reboot` on Linux. It asks
first, and which system to restart (the one OS Services reports comes first). The PC must
be unlocked at its desktop.

### Keyboard

- The phone keyboard types straight onto the PC as you press keys. Text is typed for a
  **UK keyboard layout**, so the PC should be set to English (UK). On JetKVM firmware 0.5.12
  or newer the JetKVM types the text itself with its own layout tables (the app sets its
  keyboard layout to English (UK)); older firmware gets key presses from the app's own UK map.
- The **key strip** along the bottom has Ctrl, Shift, Alt and Win, then a row you can swipe
  sideways: Esc, Tab, arrows, Home/End/PgUp/PgDn/Del/Ins/PrtSc, F1–F12, Ctrl+Alt+Del,
  Alt+Tab and Alt+F4. Arrows, Tab, PgUp/PgDn and Del repeat while held.
- Modifiers are sticky: **tap** Ctrl and it's held for the next key *or click* (Ctrl-click,
  Shift-click, Ctrl-scroll to zoom); **double-tap** to lock it on; tap again to let go.
  Tapping Win twice opens the Start menu.
- The menu can hide the key strip, turn on direct touch, zoom to fit, paste the phone's
  clipboard, copy from the PC, send Ctrl+Alt+Del, and release any stuck keys.

### Settings

Menu → **Settings**:
- **Cursor:** trackpad speed and flick boost.
- **Keyboard:** the JetKVM's keyboard layout (UK to start with; the app sets the chosen one
  each time it connects) and buttons that run the macros made in the JetKVM web UI.
- **Mouse jiggler** on or off.
- **Virtual media:** mount the OS Services installer, an ISO from a web address, or an
  image stored on the JetKVM, as a USB CD-ROM or disk on the PC; eject.
- **Wake-on-LAN:** wake PCs on the JetKVM's network; add or remove them.
- **JetKVM:** version, check for and install updates, automatic updates, restart the JetKVM.

### Password

If the JetKVM has a password, the app asks for it when connecting. Tick **Remember** and it's
kept on the phone, encrypted with a key in the phone's secure hardware that only your
fingerprint (or face unlock) opens; after that the fingerprint prompt appears instead.
The login itself lasts while the app runs, so reconnecting doesn't ask again. Settings →
JetKVM → **Forget the saved password** removes it, as does changing to another JetKVM.

### Bluetooth mouse and keyboard

Pair them with the phone as usual (Android's Bluetooth settings).

- **Mouse:** move it over the picture and it drives the PC's cursor directly (the phone's
  pointer disappears). Left, right and middle buttons and the wheel work; drag works too.
  While the menu or a page is open the mouse works the app's buttons instead. Speed is in
  Settings → Cursor.
- **Keyboard:** every key goes to the PC as pressed, by position, including Ctrl, Alt, Win,
  F-keys and held keys (the PC repeats them itself). Set the PC to the keyboard's layout.
  The phone's volume up still opens the menu. A few shortcuts Android keeps for itself may
  not get through.

### Sound

Menu → **Sound** turns the PC's sound on or off; **Video & sound** also has a volume slider
(the volume buttons open the menu and keyboard instead). The JetKVM shows up on the PC as a
USB sound card: choose "JetKVM" as the PC's sound output. It's phone-call quality (the
JetKVM sends G.722) and plays as media, so through headphones if they're connected.

### Clipboard (OS Services)

With JetKVM OS Services running on the PC (and Clipboard on in its settings):
- **Paste from phone** puts the phone's text on the PC's clipboard and presses paste
  (Ctrl+V; Shift+Insert on Linux, which works in terminals too). Any characters work, up to
  64 KB.
- **Copy from PC** presses copy on the PC (Ctrl+C; Ctrl+Insert on Linux) and puts what was
  selected on the phone's clipboard.

Without OS Services, Paste from phone types the text out instead, and Copy from PC isn't
available. Menu → Video shows whether the PC's clipboard is shared.


## Install

1. Install [Obtainium](https://github.com/ImranR98/Obtainium) on your phone.
2. In Obtainium, tap **Add App** and paste `https://github.com/tinytom21/jetkvm-android`.
3. Install. Obtainium will tell you when a new version is released.

You need to be able to reach the JetKVM from the phone, for example over
[Tailscale](https://tailscale.com). The app talks to the JetKVM directly; it doesn't need a
Tailscale API key or any account.

Currently supports JetKVMs **without a password** (JetKVM's "no password" mode).

## Build it yourself

Needs JDK 17+ and the Android SDK (Android Studio installs both).

```sh
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

Every push is built by GitHub Actions, and the debug APK is attached to the run.
Releases are described in [docs/RELEASING.md](docs/RELEASING.md).

## How it talks to the JetKVM

The same way JetKVM's own web UI does (see the [jetkvm/kvm](https://github.com/jetkvm/kvm)
source): a WebSocket at `/webrtc/signaling/client` to set up a WebRTC connection, H.264/H.265
video, and JSON-RPC and HID messages over WebRTC data channels.

## Licence

GPL-2.0, the same as JetKVM. See [LICENSE](LICENSE).
