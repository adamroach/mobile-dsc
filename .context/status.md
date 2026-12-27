# Status

- Branch: `main`, pushed 2026-12-27. The approved iOS plan is done: app, demo mode, widgets, Siri and Shortcuts, remembered code,
  icon, String Catalog, READMEs, privacy policy.
- Two reviews (correctness; Swift and Apple guidelines) on 2026-12-27; their findings are fixed. Left out on purpose:
  previews of app screens, and `safeAreaBar` for the connection notice.
- Checked in the simulator (`make check`, `test-integration`, `test-ui`, `test-faceid`; widget and Shortcuts actions by
  hand). Installed and opened on an iPhone (iOS 27.2) on 2026-12-27 with `make device` and a free account.
  Not tested: Face ID hardware, the local network prompt, a real panel, spoken Siri phrases, Lock Screen widgets on a device.
- Needed from the author before an App Store submission: developer account, final name and bundle ID (`Config/Shared.xcconfig`
  has a placeholder), the repo public with the policy on `main` (privacy.md), and Apple's approval of demo mode (apple-rules.md).
- Backend notes:
  - One dscd serves every auth mode, because `it100sim` takes one client. On 18081 the proxy adds dscd's token itself.
  - `it100sim` has one partition, arms with no real exit delay, and doesn't simulate keypad menus.
  - Port 8080 is avoided: go-dsc's notes say it is taken.
- Test notes:
  - `test-ui` skips `FaceIDTests`, which need the simulated face that `make test-faceid` presents.
  - Driving the Shortcuts app from XCTest: tap "Editor" first, and pause, since its animations keep XCTest from idling.
- Device builds: team and a test bundle ID are in the gitignored `ios/Config/Local.xcconfig`, which simulator builds use
  too. Free-account installs expire after 7 days. `ios/dev/device.sh` finds the device and explains failures.

## Android (branch `android`)

- Done: `android/panel`, the client library (models, sign-in, event stream, store, demo). Unit tests, and integration
  tests in all three sign-in modes, pass.
- Next: `android/app`. It needs the Android SDK, whose license the author must accept.
- Homebrew's JDK 24 builds it; `java` isn't on the PATH, so use the Makefile.
