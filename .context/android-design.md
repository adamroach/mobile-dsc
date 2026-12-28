# Android design

Layout (`P` = `io/github/adamroach/alarmpanel`):
- `android/panel/`: plain Kotlin library, the counterpart of DSCKit, with the same rules (ios-design.md). No Android code.
- `android/app/src/main/kotlin/P`: `data/` (storage, status for surfaces), `ui/` (one package per screen), `widget/`, `tile/`.
- `src/debug`: `DebugSetupReceiver` signs in for `make dev`. `src/androidTest`: UI tests.

Rules:
- Dependencies are passed by hand through `AppContainer`. One ViewModel per screen; composables take state and lambdas.
- `PanelSession` holds the connection while the app is visible (process lifecycle). A foreground service could hold it instead later.
- Commands run in the app's scope, so leaving a screen can't cut one off.
- Warnings, deprecations and lint findings are errors. `make fmt` before `make check`.
- Codes are never written to saved state. Disarm, panic and arm confirmations ignore touches while another window covers them.
- Exported parts (activity, shortcuts) only ask; an intent can never arm or disarm by itself.
- Status colors are fixed, not dynamic; always with an icon and text.

Storage (nothing is backed up or transferred):
- `configuration`: address and sign-in, encrypted (Tink, key in the Keystore). Unreadable means signed out.
- `access_code`: Keystore key that needs a strong biometric for each use, saving included, and dies on new enrollment.
- `widget_status`: only while a widget is placed. `settings`: preferences.

Surfaces:
- Widget: WorkManager every 15 minutes, plus partition changes and leaving the app. A non-waking alarm redraws it as
  "Out of Date" after an hour. Not offered for lock screens: it names open zones.
- Tile: fetches when Quick Settings opens; hides the status on a locked device.
- Local network permission (API 37): explained and asked for in setup; if denied, connection errors say so.
