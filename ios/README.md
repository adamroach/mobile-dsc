# Alarm Panel for iOS

An iPhone and iPad client for [go-dsc](https://github.com/adamroach/go-dsc)'s
`dscd`. In development: the networking package and the development
backend exist so far, but not the app.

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

## DSCKit

`DSCKit/` is the app's Swift package for talking to `dscd`: the API's models,
signing in, live updates and commands. It has no UI, so its tests run on macOS:

```sh
make test               # unit tests
make test-integration   # also runs against the development backend
```
