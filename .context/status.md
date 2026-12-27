# Status

- Branch: `ios-app`. Steps follow the order below; commit each.
- Done:
  - Development backend (`ios/dev/`, `make backend`). All three auth modes and SSE through the proxy checked with curl.
- Next:
  1. DSCKit: models, SSE parser, client and authentication, panel store. Testable with `swift test` without Xcode.
  2. App target: `project.yml`, `make setup/project/build/run/dev`. Needs Xcode, which the author is installing.
  3. Setup, Panel and disarm, Zones, Activity, Keypad and panic, Settings, demo mode with UI tests.
  4. Remembered code, widgets, Siri and Shortcuts.
  5. Accessibility and iPad pass, icon, READMEs.
- Backend notes:
  - One dscd serves every auth mode, because `it100sim` takes one client. On 18081 the proxy adds dscd's token itself.
  - `it100sim` has one partition, arms with no real exit delay, and doesn't simulate keypad menus.
  - Port 8080 is avoided: go-dsc's notes say it is taken.
- Needed from the author before an App Store submission: developer account, privacy policy URL, final name and bundle ID.
