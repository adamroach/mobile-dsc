# Lessons learned from iOS, for the Android client

What building `ios/` taught that isn't specific to Apple. The API itself is in [dscd-api.md](dscd-api.md); privacy rules
are in [privacy.md](privacy.md). iOS sources are named as worked examples (`K` = `ios/DSCKit/Sources/DSCKit`).

## Work order that paid off

1. The simulated backend first (`make -C ios backend`, macOS): `it100sim`, one dscd, and Apache for each way of signing in.
   It isn't iOS-specific; reuse it. Its ports and credentials are in `ios/dev/backend.sh`.
2. A client library with no UI, whose tests run on the development machine, proven against that backend in **all** sign-in
   modes before any screen exists. Both-mode sign-in and redirects would have been costly to change later.
3. An in-memory demo panel behind the same interface as the real client (`K/DemoClient.swift`). It serves UI tests,
   screenshots and store reviewers, and has the second partition that `it100sim` lacks.

`ios/DSCKit/Tests/DSCKitTests/Fixtures/` has JSON and an event stream captured from dscd; reuse them.

## Traps in the protocol

- **202 isn't success.** Register the wait for the panel's answer *before* sending: the event can arrive before the 202.
  Outcomes are confirmed, refused (with a reason) and unconfirmed after 10s. Show all three. (`K/PanelStore.swift`)
- Never resend a command automatically, not even after a timeout. That includes the HTTP library's own retries.
  The one safe repeat is after a 401, which means the request did nothing.
- "Armed" for a wait means `armed` or `exit_delay`. "Disarmed" means none of `armed`, `alarm` and `exit_delay`.
- An open socket doesn't mean live data. State is current only if the stream is up, `link.connected` is true **and**
  there is no `keybus` trouble (the IT-100 answers, but can't reach the panel). Put the rule in one place and use it on
  every surface; iOS first had gaps in the widget and Siri.
- Show the age of the last thing *heard* (pings included), not of the latest failure to connect.
- "No open zones" isn't "everything is closed" until some zone is `seen`. Partitions can be missing at first too.
- An error doesn't mean the command failed: after a timeout, a lost connection or a 5xx it may have worked. Keep
  waiting for the panel, then say "unconfirmed". Exception: dscd's 502 with a message is a real rejection, and so is a
  503 if the link was already down. (`mayHaveWorked` in `K/PanelClient.swift`)
- The stream needs a read timeout longer than the 25s ping (iOS: 60s) and no overall call timeout.
- Fetch `api/v1/activity` *after* the stream's first `state`, then merge without duplicates, or events fall in the gap.
  Entries can share a timestamp, so keep arrival order as the tiebreaker.
- After a reconnect, `state` restates everything. Don't play sounds for it.
- dscd omits zero times, and its fractional seconds vary in length. Decode unknown enum values to a fallback.
- Send keypad keys one at a time, each after the last one finished, or they can arrive out of order. If one fails, drop
  the rest: late or incomplete codes are worse than none.
- Send function keys (a to e) with `hold: true`, as go-dsc's dashboard always does. A hold takes one key per request.

## Signing in

- One `Authorization` header, two users of it: with Basic **and** token, Basic keeps the header and `api/v1/login` gives a
  session cookie. Keep the cookie in memory, share one login among concurrent requests, and renew it once on a 401.
- Read `WWW-Authenticate` on a 401 to tell the user *which* credential was wrong.
- Don't follow redirects for API requests. Only the setup probe follows them, on the same host, and saves the final
  address (`/alarm` becomes `/alarm/`; a missing slash breaks relative paths).
- Probe `api/v1/session` and ask only for the credentials the server wants. Behind Basic, whether the token is needed
  is unknown until Basic succeeds, so setup can take two rounds.
- After a redirect from http to https, probe again at the https address before asking for or sending a password.
- Store the address and credentials together, so neither can be used with another server's.
- Make credential types print as redacted, and commands print without their codes (`K/Server.swift`, `K/PanelClient.swift`).

## UI decisions to keep

- Status is always symbol, text and color together. Stale state is dimmed, shows its age, and disables the controls.
- Clear a typed code after every attempt. Show how many digits were entered, never which.
- Panic needs a 3s hold, with an accessible confirmation dialog as the other way. Say that the app doesn't call
  emergency services. Show "sending", then "sent"; give feedback only after the 202, or people send it twice.
- Say plainly that the app doesn't alert when closed. (The author decided this for iOS; ask again for Android.)
- Widgets show an "as of" time. Voice assistants may read status and arm, but disarming only opens the code screen.
- Remembered code: separate from the sign-in, released only by biometrics, erased when the enrolled biometrics change, on
  sign-out and when the server changes.
- Assistant actions must fail when the panel refuses, or automations carry on as if the house were armed.
- Don't sound anything for `duress_alarm`.

## Testing

- Break the code on purpose to see that a new test fails. Several of ours passed regardless.
- Unit tests inject short timings instead of sleeping. Store tests were repeated 10 times to find races.
- In integration tests: wrong token and wrong password separately, the simulator's `drop`, and a refused code.
- Automated accessibility audits report things that are fine (disabled controls, content under a translucent bar).
  Exempt exact cases, not kinds of issue, and scroll so that everything really gets audited.
- Look at every screen at the largest text size, in dark mode, on a tablet, in alarm, and disconnected.
- Stop dscd before Apache: Apache waits for open event streams.

## Android starting points (from general knowledge, NOT yet checked; confirm in current documentation)

| iOS | Android candidate | Check |
|---|---|---|
| URLSession | OkHttp | Turn off `retryOnConnectionFailure` and redirects; `readTimeout` for the stream; cookie jar in memory |
| Own SSE parser | okhttp-sse | That it reports pings or the read timeout covers them |
| Keychain | Keystore-backed encryption | Exclude the data from backups and device transfer |
| Face ID item | BiometricPrompt with a CryptoObject | Key invalidated by new biometric enrollment |
| Local-HTTP exception | Network security config | It can't list IP ranges, so allowing LAN addresses may need cleartext for all, checked in our own code |
| Private CA | User certificates | Apps ignore user-installed CAs unless the network security config trusts them |
| WidgetKit, App Intents | Glance, app shortcuts | What can run while the device is locked |

- An emulator reaches the Mac's loopback at `10.0.2.2`, which matters because the backend listens only on loopback.
- `ios/privacy-policy.md` is written for iOS. Android needs its own, and Google Play's data safety answers.
- Reuse the wording in `K/ActivityText.swift` so both apps describe events alike. Name and icon avoid the DSC trademark.
