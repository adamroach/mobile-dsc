# iOS design

Layout:
- `ios/DSCKit/`: Swift package without UI or third-party dependencies; tests run on macOS. Models, SSE, client, stores.
- `ios/App/`, `ios/Widgets/`, `ios/UITests/`: SwiftUI app, WidgetKit extension, UI tests.
- `ios/project.yml`: XcodeGen spec; the `.xcodeproj` is generated and not in git.
- `ios/dev/`: development backend.

Rules:
- Swift 6 language mode, `@Observable` on the main actor, async/await.
- Parse SSE from bytes: `AsyncBytes.lines` drops the blank lines that end events.
- Reconnect with backoff; about 60s of silence means the stream is dead. Disconnect in the background.
- Never retry a command automatically.
- Unknown statuses, events and severities decode to a fallback, so a newer dscd doesn't break the app.
- Stale state is dimmed, labeled with its age, and disables commands. It must never look live.
- API requests never follow redirects. Only the setup probe does, on the same host (http may become https).
- Credentials go only to the configured origin. No option to ignore certificate errors.

| Auth mode | How |
|---|---|
| Token | Bearer header on each request |
| Basic | URLSession authentication challenge |
| Both | Basic, plus `api/v1/login` for the session cookie; log in again once on a 401 |

DSCKit in short:
- `ServerAddress` normalizes what was typed; `HTTPPanelClient.probe` finds the real address and which sign-in is needed.
- `PanelClient` is the protocol: `HTTPPanelClient` and `DemoClient`.
- `PanelStore`: `state` is live only while `isCurrent`; `lastHeard` is its age. `perform` returns the panel's outcome
  (confirmed, refused, unconfirmed), and throws only if the command can't have worked (`PanelError.mayHaveWorked`).
- The silent-stream limit is the stream request's `timeoutInterval` (it restarts whenever data arrives).
- Texts use `String(localized:)`, looked up in the app's String Catalog. Run `make strings` after changing any text.

Storage:
- Server address and credentials: one Keychain item, this device only, access group shared with the widget.
- Disarm code: separate Keychain item the widget can't read; current biometrics required.
  Forgotten on sign-out and when the server address changes.
- Never log secrets.

UI:
- Tabs: Panel, Zones, Keypad, Activity. Settings in the toolbar.
- Panic needs a 3s hold; a confirmation dialog is the VoiceOver/Switch Control route.
- Widgets are read-only and show an "as of" time. After an hour without a refresh they say so.
  They fetch by themselves, and are reloaded when a partition changes
  or the app leaves the screen.
- Intents throw when the panel refuses or doesn't confirm, so shortcuts stop. They must finish within about 30s.
- Siri can report status and arm (unlocked device). Disarm only opens the app's code sheet. Panic and keys are never exposed.
- Alarm sounds skip `duress_alarm`: it is meant to go unnoticed.
- The icon is `App/AppIcon.icon` (Icon Composer format); iOS derives its dark, clear and tinted looks.
- Demo mode runs in memory with every feature, for reviewers and UI tests.
