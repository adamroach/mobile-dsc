# Lessons learned

What building `ios/` taught that isn't specific to Apple, and Android's traps at the end. The API itself is in [dscd-api.md](dscd-api.md); privacy rules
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
- Only 202 means acknowledged. A proxy's sign-in page answers 200.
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
  Once confirmed, always try, even if the connection has just dropped: both apps first did nothing, silently.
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

## Android: checked 2026-12-27

- `okhttp-sse` drops comments, so pings would go unseen: we read the stream ourselves (`SseReader.kt`).
- `retryOnConnectionFailure(false)` doesn't stop OkHttp repeating a request after a 503 with `Retry-After: 0`.
  Command bodies are also `isOneShot`, which stops every repeat (read in 5.5.1's source, and tested).
- `security-crypto` is deprecated; use DataStore with `datastore-tink`.
- The network security config has no documented way to list IP ranges, so our own code limits cleartext.
  User-installed CAs work only if the config trusts them.
- Apps that target API 37 need the runtime permission `ACCESS_LOCAL_NETWORK`. Without it, TCP connections time out.
- Reach the backend with `adb reverse`, not `10.0.2.2`: it also works on a phone, and needs no local network permission.
- Compose's `enableAccessibilityChecks` passed without checking anything (every check `NOT_RUN`). `AccessibilityTest` runs
  Google's framework on the window's real tree instead. An empty `contentDescription` is still a stop for a screen reader.
- In two panes, the list-detail scene gives the focus to the list; a search field there opens the keyboard. Make the pane
  a focus target.
- A nested `ViewModelStoreOwner` shares the activity's saved-state registry, which saves only the activity's own view models.
  Put it in a `SaveableStateProvider`, as Navigation 3 does. To test: go home, `adb shell am kill`, open from the launcher.
- A coroutine in `viewModelScope` ends with its screen, so nothing that must finish belongs there.
- Lazy lists crash on repeated keys: `PanelStore` drops repeated activity.
- kotlinx.serialization throws a plain `IllegalArgumentException` for a bad `Instant`.
- Glance doesn't redraw when only time has passed: make the time part of the state.
- `AlarmManager.set` got a 45-minute window for an alarm an hour away. `setWindow` allows 10 minutes without a permission.
- In tests, don't call `setIntent` in `onNewIntent`: `ActivityScenario` loses track of the activity.
- `uiautomator dump` on API 31 gives empty bounds for navigation labels. The biometric prompt is black in screenshots.
