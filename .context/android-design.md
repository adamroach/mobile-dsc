# Android design

Layout (`P` = `io/github/adamroach/alarmpanel`):
- `android/panel/`: plain Kotlin library, the counterpart of DSCKit, with the same rules (ios-design.md). No Android code.
- `android/app/src/main/kotlin/P`: `data/` (storage, status for surfaces), `ui/` (one package per screen), `widget/`, `tile/`.
- `src/debug`: `DebugSetupReceiver` signs in for `make dev`. `src/androidTest`: UI tests.

- `app/src/test`: unit tests of the session, view models and status, with fakes behind `CodeVault`, `LocalNetwork`, `DataStore`
  and `PanelClient`.

Rules:
- Dependencies are passed by hand through `AppContainer`. One ViewModel per screen; composables take state and lambdas.
- `PanelSession` holds the connection while the app is visible (process lifecycle). A foreground service could hold it instead later.
- Commands, signing in and signing out run in the app's scope, so leaving a screen can't cut one off or hide its failure.
  Signing out erases first and changes the state last: that closes the screen, and the widget then reads what is saved.
- View models start their own work, and expose state with explicit backing fields. Composables below a screen don't take one.
- Setup and the zone search survive Android closing the app; secrets don't.
- Warnings, deprecations and lint findings are errors. `make fmt` before `make check`.
- Codes are never written to saved state. Disarm, panic and arm confirmations ignore touches while another window covers them.
- Exported parts (activity, shortcuts) only ask; an intent can never arm or disarm by itself.
- Status colors are fixed, not dynamic; always with an icon and text.

Storage (nothing is backed up or transferred):
- `configuration`: address and sign-in, encrypted (Tink, key in the Keystore). Unreadable means signed out.
- The Keystore can fail with an unchecked `ProviderException`; wrap storage in `catchingStorageFailure`.
- `access_code`: Keystore key that needs a strong biometric for each use, saving included, and dies on new enrollment.
- `widget_status`: only while a widget is placed. `settings`: preferences.

Surfaces:
- Widget: WorkManager every 15 minutes, plus partition changes and leaving the app. A non-waking alarm redraws it as
  "Out of Date" an hour after the status was true; it is set again when the device restarts. Not offered for lock screens: it names open zones.
- Tile: fetches when Quick Settings opens; hides the status on a locked device.
- Local network permission (API 37): explained and asked for in setup; if denied, connection errors say so.
