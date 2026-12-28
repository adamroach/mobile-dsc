# Requirements and decisions (author, 2026-12-27)

- Full-featured iOS app in Swift, in `ios/`: modern idioms and UI, following Apple's published guidelines.
- Builds from the command line and runs in a local simulator, both through Makefile targets.
- Configuration supports dscd's native token, and the reverse-proxy Basic auth in go-dsc's README.
- Minimum iOS/iPadOS 26.
- Alerts only while the app is open: no push, no background refresh. The app must say so.
- Extras: Home/Lock Screen widgets; Siri and Shortcuts.
  Not included: Live Activities, Control Center control, Watch app, multiple servers.
- Disarm code: typed by default; optionally remembered on the device behind Face ID/Touch ID.
- Git: commit each step, and sub-steps where it makes sense. Push only when asked.
- `ios/privacy-policy.md` is public and must stay in step with the code (privacy.md).
- READMEs: a small top-level one that allows for a future Android client and points to `ios/README.md`,
  which covers the iOS client.
- `CLAUDE.md` and `.context/` follow the pattern in `../tb-archive-this`.
- American English everywhere: app text, docs, comments and commit messages (color, canceled, recognize).

Android (author, 2026-12-27):
- In `android/`: idiomatic, modern Kotlin, following Google Play's rules. Android 12 (API 31) and later. OkHttp for networking.
- Extras: home screen widget, Quick Settings tile, launcher shortcuts. Not AppFunctions (Gemini).
- No alerts when closed in the first version, but keep the connection separate from the UI so that a service can hold it later.
