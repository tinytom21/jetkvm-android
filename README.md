# Jetpad

A native Android app for controlling a computer through a [JetKVM](https://jetkvm.com).
It's designed for phones: the remote desktop fills the screen, the cursor works like a
precise trackpad, and JetKVM's controls stay out of the way until you need them.

> Unofficial. Not affiliated with or endorsed by JetKVM.

**Status:** early development. See [docs/PLAN.md](docs/PLAN.md) for the goal and the milestones.

| Milestone | State |
|---|---|
| 0 – Project, automatic builds, Obtainium releases | ✅ |
| 1 – Connect and show the remote screen | ✅ needs real-device testing |
| 2 – Trackpad gestures | next |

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
