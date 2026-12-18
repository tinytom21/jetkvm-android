# Jetpad

A native Android app for controlling a computer through a [JetKVM](https://jetkvm.com).
It's designed for phones: the remote desktop fills the screen, the cursor works like a
precise trackpad, and JetKVM's controls stay out of the way until you need them.

> Unofficial. Not affiliated with or endorsed by JetKVM.

**Status:** works day to day for its author; still young, so expect rough edges.
Feedback and bug reports are welcome in [Issues](https://github.com/tinytom21/jetkvm-android/issues)
(Menu → **Save debug log** writes a log file to the phone's Downloads folder to attach).
See [docs/PLAN.md](docs/PLAN.md) for the goal and the milestones.

<p>
  <img src="docs/screenshots/desktop.png" width="49%" alt="The remote desktop on the phone, with the key strip">
  <img src="docs/screenshots/menu.png" width="49%" alt="The volume-up menu">
</p>
<p>
  <img src="docs/screenshots/hold.png" width="49%" alt="The hold pop-up beside the thumb">
  <img src="docs/screenshots/settings.png" width="49%" alt="Settings">
</p>
<p>
  <img src="docs/screenshots/video.png" width="49%" alt="The Video and sound page">
  <img src="docs/screenshots/connect.png" width="22%" alt="The connect screen">
</p>

<sub>Screenshots from the Android emulator, connected to a stand-in JetKVM showing a made-up desktop.</sub>

## What's been tested

Tested by the author on a **Samsung Galaxy S23** (Android 17) with a **JetKVM Mini Wireless**
(firmware 0.5.25, on Wi-Fi) reached over **Tailscale**, attached to a **Windows** PC and a
**Linux Mint** PC, with a UK keyboard layout. That's the only JetKVM model it has been tried
on: the original JetKVM and other models use the same firmware and should work, but haven't
been tested. Other phones and setups haven't been tried either; reports either way are useful.

| Feature | Tested? |
|---|---|
| Connecting, the remote screen, reconnecting after leaving the app | ✅ Tested |
| Trackpad: move, tap, two- and three-finger gestures, zoom and pan | ✅ Tested |
| Tap-then-drag | ✅ Tested (Windows) |
| Magnifier | ✅ Tested |
| Phone keyboard, key strip, special keys | ✅ Tested |
| Boot panel: picking Linux or Windows in GRUB | ✅ Tested |
| Video quality, OS Services video resolution and mirror / extra screen | ✅ Tested (resolution on Linux, mirror on Windows; two-screen PC fixed by mirroring on Linux) |
| Clipboard both ways (OS Services) | ✅ Tested |
| Settings, mounting the OS Services installer | ✅ Tested |
| Sound from the PC | ✅ Tested |
| Bluetooth mouse | ✅ Tested |
| Menu and settings pages with back | ✅ Tested |
| Hold pop-up (Hold left / Right click) | ✅ Tested |
| Other Settings: macros, jiggler, Wake-on-LAN, ISO from a web address, updates, restarting the JetKVM | ⚠️ Shown and wired up, not all tried |
| Direct touch mode | ✅ Tested |
| Restart PC (from the boot panel) | ✅ Tested on Linux; not yet on Windows |
| Bluetooth keyboard | ❌ Not tested (no keyboard to hand) |
| JetKVM with a password, fingerprint unlock | ✅ Tested |
| Power control (ATX) | Not built yet |
| Other phones, tablets, older Android (needs Android 9 or newer) | ❌ Not tested on real devices (runs in the Android 14 emulator) |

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
| Rest one finger still, then tap **Hold left** | Keeps the left button down: lift and stroke again as often as you like to drag something a long way; tap the picture to let go. Rest still for a second mid-drag and lift to get the same choice. The pop-up also has **Right click**. |
| Back twice | Disconnect |

When zoomed in, the view follows the cursor as it nears the edge of the phone's screen.
The menu's **Actual size** button zooms to one PC pixel per phone pixel around the cursor,
the sharpest the picture gets; zooming in further than that makes text softer. When zoomed
in, the same button reads **Zoom to fit**.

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
- **Cursor:** trackpad speed, flick boost, what a double tap does (drag or double click), and Bluetooth mouse speed.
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

### OS Services video

With OS Services on the PC, Menu → **Video & sound** can switch the picture from the HDMI
capture to OS Services video (sent over USB, up to 3840 × 2160), pick its size, and choose
what the PC shows: **Mirror main screen** (the JetKVM sees the same desktop as your monitor)
or **Extra screen** (the PC gets an extra monitor of its own, which is the JetKVM's default).

### PC with more than one screen

Jetpad moves the pointer to exact points on the screen. If the PC has its own monitor as well
as the JetKVM's HDMI, and shows them as two screens side by side, the PC spreads those points
across both: the pointer lands in the wrong place and the zoomed view stops following it.
Set the PC to mirror (duplicate) its screens. On Linux Mint: System Settings → Display →
**Mirror displays**. On Windows: **Win + P** → **Duplicate**. With OS Services video on, its
**Mirror main screen** setting does this for you.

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

Works with JetKVMs with or without a password (see [Password](#password)). Builds are for
64-bit ARM phones (nearly every phone from the last several years).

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
