# Status

- Branch: `main`, pushed 2026-12-27. The approved iOS plan is done: app, demo mode, widgets, Siri and Shortcuts, remembered code,
  icon, String Catalog, READMEs, privacy policy.
- Two reviews (correctness; Swift and Apple guidelines) on 2026-12-27; their findings are fixed. Left out on purpose:
  previews of app screens, and `safeAreaBar` for the connection notice.
- Checked in the simulator only (`make check`, `test-integration`, `test-ui`, `test-faceid`; widget and Shortcuts actions by
  hand). Not tested: a real device, Face ID hardware, the local network prompt, a real panel, spoken Siri phrases,
  Lock Screen widgets on a device.
- Needed from the author before an App Store submission: developer account, final name and bundle ID (`Config/Shared.xcconfig`
  has a placeholder), the repo public with the policy on `main` (privacy.md), and Apple's approval of demo mode (apple-rules.md).
- Backend notes:
  - One dscd serves every auth mode, because `it100sim` takes one client. On 18081 the proxy adds dscd's token itself.
  - `it100sim` has one partition, arms with no real exit delay, and doesn't simulate keypad menus.
  - Port 8080 is avoided: go-dsc's notes say it is taken.
- Test notes:
  - `test-ui` skips `FaceIDTests`, which need the simulated face that `make test-faceid` presents.
  - Driving the Shortcuts app from XCTest: tap "Editor" first, and pause, since its animations keep XCTest from idling.
