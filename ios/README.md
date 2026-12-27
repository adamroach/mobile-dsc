# Alarm Panel for iOS

An iPhone and iPad app for DSC PowerSeries alarm panels, through your own
[go-dsc](https://github.com/adamroach/go-dsc) `dscd` server.

> [!WARNING]
> **The app doesn't alert you when it's closed.** It has no push
> notifications, so don't rely on it to tell you about an alarm.

| Panel | Zones | Keypad | Activity |
|---|---|---|---|
| ![Panel](docs/panel.png) | ![Zones](docs/zones.png) | ![Keypad](docs/keypad.png) | ![Activity](docs/activity.png) |

- **Panel:** each partition's status; arm Stay, Away or Night; disarm;
  command outputs, troubles and thermostats.
- **Zones:** search and filter, recently opened zones, and each zone's history.
- **Keypad:** the panel's display, lights and keys. Fire, ambulance and police
  alarms need a three-second hold.
- **Activity:** what happened, filtered by importance or zone.
- **Widgets** for the Home Screen and Lock Screen. They are read-only, and iOS
  decides when they refresh, so they show the time of their information.
- **Siri and Shortcuts:** get the status, list open zones, arm, and disarm.
  Disarming opens the app to ask for the code.
- **Demo mode:** try everything without a server.

The app shows a command as done only when the panel confirms it, and never
sends one twice. If the connection is lost, it dims the last known state and
turns off the controls.

## Quick start

With the [tools installed](#setting-up-a-mac-to-build):

```sh
cd ios
make dev
```

This starts a simulated alarm panel and a real `dscd`, builds the app, and
opens it in the simulator, already signed in. The access code is `1234`.

```sh
make panel CMD="open 3"         # open a zone; CMD=help lists the commands
make dev AUTH=both              # sign in another way: token, basic or both
make run DEVICE="iPad (A16)"    # use another simulator, without signing in
make backend-stop
```

`make help` lists every target.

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

**Use HTTPS.** iOS allows plain HTTP only for IP addresses, `.local` names and
names without a dot. The app warns you, because others on the network could
read your sign-in and access codes.

**Private certificates.** The app has no option to ignore certificate errors.
If your server uses your own certificate authority, install the CA's
certificate on the device, then turn it on in Settings > General > About >
Certificate Trust Settings.

## Security

- Your sign-in is in the Keychain, on this device only, and is sent only to
  the server you entered.
- You type your access code each time you disarm. If you ask the app to
  remember it, only Face ID or Touch ID can release it, and changing the
  enrolled faces or fingerprints erases it. Widgets can't read it.
- Siri can arm, on an unlocked device, but can't disarm, press keypad keys or
  set off an emergency alarm.
- The emergency keys signal your alarm panel. They don't call emergency
  services themselves.

See also the [privacy policy](privacy-policy.md).

## Setting up a Mac to build

You need macOS 26.6 or later for Xcode 27.3, [Homebrew](https://brew.sh), and
an Apple ID. A paid developer account isn't needed for the simulator. Xcode
and the iOS platform are both large downloads.

1. Install the Xcode downloader and the project generator:

   ```sh
   brew install xcodes xcodegen
   ```

2. Install Xcode. This asks for your Apple ID, probably a two-factor code, and
   your Mac password near the end:

   ```sh
   xcodes install 27.3
   ```

   You can install Xcode from the App Store instead.

3. Make it the active Xcode:

   ```sh
   sudo xcode-select -s /Applications/Xcode-27*.app/Contents/Developer
   ```

   If it came from the App Store:

   ```sh
   sudo xcode-select -s /Applications/Xcode.app/Contents/Developer
   ```

4. Accept the license:

   ```sh
   sudo xcodebuild -license accept
   ```

5. Install Xcode's extra components:

   ```sh
   sudo xcodebuild -runFirstLaunch
   ```

6. Download the iOS platform and simulator:

   ```sh
   xcodebuild -downloadPlatform iOS
   ```

7. Check the result. This should show Xcode's version and an iOS runtime:

   ```sh
   xcodebuild -version && xcrun simctl list runtimes
   ```

The development backend also needs Go, and a go-dsc checkout next to this
repository (or set `GO_DSC` to its path):

```sh
brew install go
```

Go downloads the newer toolchain that go-dsc asks for by itself.

## Development backend

`make backend` runs a simulated panel, `dscd`, and macOS's Apache as a reverse
proxy, all on loopback:

```sh
make backend
make panel CMD="open 3"     # CMD=help lists the commands
make backend-stop
```

| Address | Sign in with |
|---|---|
| `http://127.0.0.1:18080/` | token |
| `http://127.0.0.1:18081/alarm/` | Basic auth |
| `http://127.0.0.1:18082/alarm/` | Basic auth and token |

`make backend-status` shows the development credentials. `make help` lists
every target.

## Running on a device

The device needs iOS or iPadOS 26 or later. Menu names may differ a little
between Xcode versions.

1. Find your **Team ID**, 10 characters that tell Xcode whose certificate
   signs the app.

   - With a paid developer account, it's at
     [developer.apple.com/account](https://developer.apple.com/account), under
     Membership details.
   - With a free Apple ID, add the account in Xcode's settings, under Apple
     Accounts. Select your personal team, open Manage Certificates, and add an
     Apple Development certificate. If the teams never finish loading, sign in
     again there. The Team ID is then the `OU` value that
     this prints, not the code in parentheses after your name:

     ```sh
     security find-certificate -c "Apple Development" -p | openssl x509 -noout -subject
     ```

2. Make up a **bundle ID**, a unique name for your copy of the app. By
   convention it's a domain you control, reversed, plus a name, such as
   `com.example.alarmpanel`. Xcode registers it with Apple for your team, and
   nobody else can then use it. With a free account, don't use an ID that you
   want to publish under later with a paid one.

3. Put both in `Config/Local.xcconfig`, a new file that isn't in git:

   ```
   DEVELOPMENT_TEAM = ABCDE12345
   APP_ID = com.example.alarmpanel
   ```

4. Connect the device to the Mac, unlock it, and tap Trust. Turn on Developer
   Mode in its Settings app, under Privacy & Security. It restarts, and then
   asks you to confirm.

5. Build the app, and install and open it on the device:

   ```sh
   make device
   ```

   With more than one device, choose one with `PHONE="name"`. Once it's
   paired, a device on the same network doesn't need the cable.

6. With a free account, iOS says "Untrusted Developer" the first time. On the
   device, open Settings > General > VPN & Device Management, tap your
   certificate, and tap Trust. The device must be online. Then open the app.

With a free account, the app stops opening after 7 days. Run `make device`
again to renew it.

The development backend accepts connections only from the Mac itself, so on a
device, use the demo or your own server. **On your own server, everything is
real**, including the emergency buttons.

## Code

| Path | Contents |
|---|---|
| `DSCKit/` | Swift package for `dscd`'s API: models, sign-in, live updates, commands and the demo panel. No UI |
| `App/` | The SwiftUI app, by feature, and its Siri and Shortcuts actions |
| `Widgets/` | The widget extension |
| `UITests/` | UI tests and the accessibility audit |
| `Config/`, `project.yml` | Build settings and the [XcodeGen](https://github.com/yonaskolb/XcodeGen) project; `AlarmPanel.xcodeproj` is generated |
| `dev/` | The development backend |

There are no third-party dependencies.

## Testing

```sh
make check              # formatting, unit tests, and a build without warnings
make test-integration   # DSCKit against the development backend, each way of signing in
make test-ui            # the app in the simulator
make test-faceid        # the remembered access code, with a simulated face
```

After changing any text in the app, run `make strings` to update the String
Catalog.

The simulated panel has one partition and no keypad menus; the demo panel has
more than one partition. The app has been installed and opened on an iPhone,
but Face ID hardware, iOS's local network prompt and a real alarm panel
haven't been tested.
