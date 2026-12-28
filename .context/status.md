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

## Android

- The approved plan is done: library, app, widget, tile, shortcuts, remembered code, privacy policy, README.
- Checked on emulators (API 31 and 37): `make check`, `test-integration`, `test-ui`; by hand: fingerprint (wrong finger, new
  enrollment, sign-out), local network permission denied and granted, private CA, dark, largest text, landscape, tablet,
  alarm, offline, and the minified release build with a real sign-in and the widget refreshing in the background.
- Two reviews (correctness; idiomatic Kotlin) on 2026-12-27; their findings are fixed. Left out on purpose: the event parser
  as a sequence, a `SharedFlow` in the demo, and other enum decoding. iOS got two of the fixes (202 only, emergency confirmation).
- Not tested: any physical device, a real panel, listening with TalkBack, the widget's wide layout, `.local` names, and whether
  the local network permission covers VPNs and background refreshes.
- Needed from the author before publishing: final application ID, upload key, Play account, public repo (play-rules.md).
- With several emulators, set `ANDROID_SERIAL`. Homebrew's JDK isn't on the PATH; use the Makefile.
