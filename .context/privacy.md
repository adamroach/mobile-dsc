# Privacy policies

`ios/privacy-policy.md` is public: App Store Connect and the app link to it. **It must always match the code.** Update it,
with its effective date, in the same commit as any change to:
- what is stored, where, or for how long (Keychain, defaults, widget timelines, files);
- what is sent, to whom, or when (new endpoints, background or widget requests, Siri);
- permissions and usage descriptions in `ios/project.yml`;
- third-party code, analytics, crash reporting, notifications, or any server the developer runs.

Keep these in step with it: the Privacy text in `ios/App/Settings/SettingsView.swift`, `ios/App/PrivacyInfo.xcprivacy`, and
the privacy answers in App Store Connect.

Android's is `android/privacy-policy.md`, with the same rules. What can change it: `app/src/main/AndroidManifest.xml`
(permissions), `data/`, `widget/`, `tile/`, and new libraries. Keep `settings_privacy_help` in `strings.xml` and Play's Data
safety form in step.

Rules: state only what the code does today, not what is planned. No email address; contact is the repo's issues page.

Address: https://github.com/adamroach/mobile-dsc/blob/main/ios/privacy-policy.md, and the same under `android/`. They work
only once the files are on `main` and the repo is public with Issues on (on 2026-12-27 the repo gave a 404 when signed out).
