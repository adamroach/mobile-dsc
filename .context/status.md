# Status

- Branch: `ios-app`. Steps follow the order below; commit each.
- Done:
  - Development backend (`ios/dev/`, `make backend`). All three auth modes and SSE through the proxy checked with curl.
  - DSCKit (`ios/DSCKit`): models, SSE, client and sign-in, setup probe, `PanelStore`, activity text. Checked with
    `make test` and `make test-integration`; compiles with Swift 6.1 and Xcode 27.3, and for iOS.
- Next:
  1. App target: `project.yml`, `make setup/project/build/run/dev`. Xcode 27.3 and xcodegen are installed; check
     that an iOS simulator runtime is too (`xcrun simctl list runtimes`).
  2. Setup and credential storage (Keychain), Panel and disarm, Zones, Activity, Keypad and panic, Settings, demo mode with UI tests.
  3. Remembered code, widgets, Siri and Shortcuts.
  4. Accessibility and iPad pass, icon, READMEs.
  5. Last: update `ios/privacy-policy.md` for the remembered code, widgets, and Siri and Shortcuts (privacy.md).
- Backend notes:
  - One dscd serves every auth mode, because `it100sim` takes one client. On 18081 the proxy adds dscd's token itself.
  - `it100sim` has one partition, arms with no real exit delay, and doesn't simulate keypad menus.
  - Port 8080 is avoided: go-dsc's notes say it is taken.
- Needed from the author before an App Store submission: developer account, privacy policy URL, final name and bundle ID.
