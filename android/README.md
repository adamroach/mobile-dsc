# Alarm Panel for Android

An Android app for DSC PowerSeries alarm panels, through your own
[go-dsc](https://github.com/adamroach/go-dsc) `dscd` server. It runs on
Android 12 and later, on phones and tablets.

> [!WARNING]
> **The app doesn't alert you when it's closed.** It has no notifications, so
> don't rely on it to tell you about an alarm.

| Panel | Zones | Keypad | Activity |
|---|---|---|---|
| ![Panel](docs/panel.png) | ![Zones](docs/zones.png) | ![Keypad](docs/keypad.png) | ![Activity](docs/activity.png) |

- **Panel:** each partition's status; arm Stay, Away or Night; disarm;
  command outputs, troubles and thermostats.
- **Zones:** search and filter, recently opened zones, and each zone's history.
- **Keypad:** the panel's display, lights and keys. Fire, medical and police
  alarms need a three-second hold.
- **Activity:** what happened, filtered by importance or zone.
- **Home screen widget:** read-only. Android decides when it refreshes, at most
  about every 15 minutes, so it shows the time of its information.
- **Quick Settings tile:** the status, hidden while the device is locked.
- **Shortcuts:** touch and hold the app's icon to arm or disarm. Arming asks
  you to confirm, and disarming asks for the code.
- **Demo mode:** try everything without a server.

The app shows a command as done only when the panel confirms it, and never
sends one twice. If the connection is lost, it dims the last known state and
turns off the controls.

## Quick start

With the [tools installed](#setting-up-a-mac-to-build):

```sh
cd android
make dev
```

This starts a simulated alarm panel and a real `dscd`, builds the app, and
opens it in an emulator, already signed in. The access code is `1234`.

```sh
make panel CMD="open 3"         # open a zone; CMD=help lists the commands
make dev AUTH=both              # sign in another way: token, basic or both
make run                        # without signing in
make backend-stop
```

`make help` lists every target. If several devices or emulators are connected,
choose one by setting `ANDROID_SERIAL` to its name in `adb devices`.

## Connecting to your server

Enter the server's address, including any path, such as
`https://example.net/alarm/`. The app finds out how the server wants you to
sign in:

| Server | Sign in with |
|---|---|
| `dscd` with a token | the token |
| A reverse proxy with Basic auth that adds `dscd`'s token itself, as in go-dsc's README | user name and password |
| A reverse proxy with Basic auth, and a token in `dscd` | both |

With both, the app exchanges the token for `dscd`'s session cookie, because
Basic auth and the token would need the same header.

**Use HTTPS.** The app allows plain HTTP only for IP addresses, `.local` names
and names without a dot. It warns you, because others on the network could read
your sign-in and access codes.

**Servers at home.** From Android 17, apps need your permission to connect to
devices on your local network. Android calls it "Nearby devices", and the app
asks for it during setup.

**Private certificates.** The app has no option to ignore certificate errors.
If your server uses your own certificate authority, install the CA's
certificate in Android's settings. Searching them for "CA certificate" finds
the place.

## Security

- Your sign-in is encrypted with a key in the Android Keystore, is left out of
  backups, and is sent only to the server you entered.
- You type your access code each time you disarm. If you ask the app to
  remember it, only your fingerprint or face can release it, and enrolling a
  new one erases it. The widget and the tile can't read it.
- The widget, the tile and the shortcuts can't arm, disarm, press keypad keys
  or set off an emergency alarm by themselves. Neither can other apps.
- The emergency keys signal your alarm panel. They don't call emergency
  services themselves.

See also the [privacy policy](privacy-policy.md).

## Setting up a Mac to build

You need a Mac with Apple silicon and [Homebrew](https://brew.sh). Android
Studio is optional.

1. Install a JDK. The Makefile finds it by itself:

   ```sh
   brew install openjdk
   ```

2. Download Google's
   [command-line tools](https://developer.android.com/studio#command-line-tools-only),
   and unpack them so that `sdkmanager` ends up at
   `~/Library/Android/sdk/cmdline-tools/latest/bin/sdkmanager`.

3. Install the rest of the SDK and create two emulators, for the newest and the
   oldest supported Android. This asks you to accept Google's licenses, and is
   a large download:

   ```sh
   cd android
   make setup
   ```

The development backend also needs Go, and a go-dsc checkout next to this
repository (or set `GO_DSC` to its path):

```sh
brew install go
```

The backend is shared with the iOS app;
[its README](../ios/README.md#development-backend) describes it.

## Running on a device

1. On the device, turn on Developer options and USB debugging, as described in
   [Google's instructions](https://developer.android.com/studio/debug/dev-options).
2. Connect it to the Mac, and allow USB debugging when it asks.
3. Run `make run`, or `make dev` to use the development backend, which the
   device reaches through the cable.

**On your own server, everything is real**, including the emergency buttons.

## Sideloading

To install the app without Google Play, build an APK:

```sh
make apk
```

This makes `build/alarm-panel.apk`, a release build without the development
sign-in that `make dev` uses. There are two ways to install it.

**From the Mac.** Connect the device as in
[Running on a device](#running-on-a-device), then:

```sh
~/Library/Android/sdk/platform-tools/adb install -r build/alarm-panel.apk
```

**On the device itself.** Copy the APK to it, for example through a cloud drive,
and open it there. Android asks you to allow installs from the app you opened
it with, such as Files or Chrome. You can turn that off again afterward.

> [!NOTE]
> Google is introducing
> [developer verification](https://developer.android.com/developer-verification/guides/faq)
> for apps from outside Google Play. Where it applies, opening an APK from a
> developer who isn't registered first needs a one-time setup on the device,
> with a one-day wait. Installing with `adb` doesn't.

**Updates.** Build and install again; your sign-in stays. Raise `versionCode`
in `app/build.gradle.kts` if you want to tell versions apart. Android accepts
an update only if it's signed with the same key. `make apk` uses your upload
key if you [set one up](#releasing), or else the debug key that the Android
tools made on this Mac, in `~/.android/debug.keystore`. If the key changes, or
to switch to the version from Google Play, uninstall the app first, which
removes your sign-in.

Don't publish an APK signed with the debug key.

## Releasing

Your own values go in `local.properties`, a file that isn't in git:

```properties
alarmpanel.applicationId=com.example.alarmpanel
alarmpanel.keystore=/path/to/upload-key.jks
alarmpanel.keystorePassword=...
alarmpanel.keyAlias=upload
alarmpanel.keyPassword=...
```

Google Play identifies an app by its application ID, which can't change after
the first upload. Google explains
[how to make an upload key](https://developer.android.com/studio/publish/app-signing).
Raise `versionCode` in `app/build.gradle.kts` for each upload, then build the
app bundle:

```sh
make release
```

Without a keystore, the bundle isn't signed, and Play won't accept it.

## Code

| Path | Contents |
|---|---|
| `panel/` | Kotlin library for `dscd`'s API: models, sign-in, live updates, commands and the demo panel. No Android code |
| `app/` | The Jetpack Compose app, by feature, with the widget, tile and shortcuts |
| `app/src/debug/` | Signs in for `make dev`; not in release builds |
| `app/src/androidTest/` | UI tests and the accessibility checks |
| `dev/` | Scripts for the SDK and emulators |

## Testing

```sh
make check              # formatting, unit tests, Android lint, and builds without warnings, the minified release included
make test-integration   # the library against the development backend, each way of signing in
make test-ui            # the app in the emulator or on a device; signs it out
```

`make fmt` formats the code.

The simulated panel has one partition and no keypad menus; the demo panel has
more than one partition. The app has run only in emulators: a real phone and a
real alarm panel haven't been tested.
