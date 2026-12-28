# Google Play rules that shaped the app (checked 2026-12-27)

`G` = https://support.google.com/googleplay/android-developer/answer

- New apps must target API 36 or later (G/11926878). We target 37.
- Personal accounts created after November 13, 2023 need a closed test with 12 testers for 14 days in a row before
  publishing (G/14151465). Organization accounts are exempt according to third parties only.
- App access (G/9859455): reviewers must be able to use everything. Point them to "Try the Demo" on the first screen.
  Google doesn't say that a demo is enough; the fallback is a temporary public `dscd` with `it100sim`.
- Data safety form (G/10787469): sending data to the user's own server may literally count as "collected"; no exemption was
  found. Answer conservatively, and read the form again when submitting. Must agree with the privacy policy.
- User data policy (G/10144311): policy link in the app and in Play Console. Account deletion shouldn't apply, since the
  app creates no accounts.
- Permissions in the release manifest: INTERNET, ACCESS_LOCAL_NETWORK, USE_BIOMETRIC; and from WorkManager WAKE_LOCK,
  ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED. Check again after updating libraries:
  `aapt2 dump permissions` on the release APK.
- [Local network permission](https://developer.android.com/privacy-and-security/local-network-permission): needed at
  runtime when targeting 37.
- Listing: no DSC trademark in name or icon; say that it needs your own server, doesn't alert when closed, and doesn't
  call emergency services.
- Phase two (alerts through a foreground service) needs a declaration with a video (G/13392821), the notification
  permission, and changes to the policy and the "doesn't alert you" text.
- Sideloading (`make apk`): [developer verification](https://developer.android.com/developer-verification/guides/faq)
  exempts `adb` installs. So far it covers participating stores in four countries; worldwide from 2027.
  A free limited account allows 50 devices.
