# Releasing

Releases are built and signed by GitHub Actions when a version tag is pushed, then published
on the repo's Releases page, which is where Obtainium installs from.

## One-time setup: the signing key

Android only installs an update if it's signed with the same key as the installed app, so
every release must use the same key. Keep it private and keep a backup. If it's lost, people
have to uninstall and reinstall the app (losing its settings).

### 1. Create the key (on your PC)

`keytool` comes with Java, and Android Studio includes it:

- **Windows:** `"C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"`
- **Linux:** `~/android-studio/jbr/bin/keytool`, or install Java (`sudo apt install openjdk-21-jdk-headless`) and use `keytool`.

```sh
keytool -genkeypair -v -keystore jetpad-release.jks -alias jetpad \
  -keyalg RSA -keysize 4096 -validity 36500
```

It asks for a password (use the same one when it asks for the key password, if it does) and
a name. The name can be anything, such as "Jetpad".

### 2. Add it to the repo's secrets

On GitHub: **Settings → Secrets and variables → Actions → New repository secret**. Add four:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | The key file as base64 (see below) |
| `KEYSTORE_PASSWORD` | The password you chose |
| `KEY_PASSWORD` | The same password |
| `KEY_ALIAS` | `jetpad` |

To get the base64 text:

- **Linux:** `base64 -w0 jetpad-release.jks`
- **Windows (PowerShell):** `[Convert]::ToBase64String([IO.File]::ReadAllBytes("jetpad-release.jks"))`

Copy the whole output into the `KEYSTORE_BASE64` secret.

Then store `jetpad-release.jks` and its password somewhere safe (a password manager works),
and delete any other copies.

## Making a release

Either:

- **On GitHub (works from a phone):** open the repo's **Actions** tab, choose **Release** on
  the left, tap **Run workflow**, type the version (for example `v0.1.0`) and run it. It
  releases the latest commit on `main` and creates the tag itself.
- **From a computer:** `git tag v0.1.0 && git push origin v0.1.0`

The **Release** workflow builds `jetpad-v0.1.0.apk`, signs it and publishes the release.
Tags with a dash (`v0.2.0-beta1`) are marked as pre-releases. To get those in Obtainium,
turn on "Include prereleases" for the app.

The version code is worked out from the tag (`v1.2.3` → 10203), so tags must keep going up.
