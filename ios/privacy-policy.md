# Alarm Panel Privacy Policy

**Effective December 27, 2026**

This policy covers Alarm Panel, an app for iPhone and iPad that connects to an alarm server you or someone you trust runs ([`dscd`](https://github.com/adamroach/go-dsc)).

## Summary

- The app sends your information only to the server whose address you enter.
- The developer runs no servers for the app and receives no data from it.
- There are no ads, analytics, tracking or third-party code libraries in the app.
- Your sign-in is kept in the Keychain, the secure storage built into iOS and iPadOS.
- Signing out removes the server address and sign-in from the app.

## What is stored on your device

| What | Where |
| --- | --- |
| Your server sign-in: an access token, a user name and password, or both | The Keychain, in an entry that isn't synced to your other devices |
| Your server's address | The app's local storage |
| App settings, such as whether sounds play and which zones and activity are shown, and whether you're using the demo | The app's local storage |

The app's local storage may be included in your device backups, depending on your backup settings.

The app keeps your alarm system's status and recent activity in memory while it runs, and doesn't save them. It doesn't store the access codes you type.

Some features of iOS and iPadOS work separately from the app. For example, the system may keep an image of the app's last screen for the app switcher, or offer to save a password you type in your password manager.

## What is sent, and to whom

**To your server.** While the app is open, it exchanges this information with your server:

- your sign-in
- your alarm system's status and recent activity, which may include names set up on your system, such as those of zones and users
- the commands you give, such as arming, disarming, pressing keypad keys and setting off an emergency alarm. These include any access code you type.

As with any network connection, your server can also see your device's IP address and basic technical details, such as the app's version.

The server, and any web server or proxy in front of it, may keep its own logs and records. Whoever runs them controls those, and this policy doesn't cover them.

**To the developer.** The app sends nothing to the developer.

**The demo.** The demo runs entirely on your device and doesn't use the network.

### Encryption

Connections to `https` addresses are encrypted. The app also allows unencrypted `http` connections to IP addresses and local network names. The setup screen warns you when the address you enter would use one, because others on the network could read your sign-in and access codes. Use `https` if you can, especially if you connect over the internet.

### GitHub and Apple

- The app has a link to a page on GitHub. If you open it, [GitHub's privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement) applies.
- Apple may give the developer crash reports and usage information if you've chosen to share them with app developers in your device's settings. Apple also provides general App Store figures, such as the number of downloads. [Apple's privacy policy](https://www.apple.com/legal/privacy/) covers what Apple collects.

## Permissions

The app may ask for permission to use your **local network**. It uses this only to reach your server when the server is on that network. You can change this at any time in the Settings app, under Privacy & Security > Local Network.

## Deleting your data

- **To remove your server address and sign-in,** open the app's settings and tap **Sign Out**. Your display and sound settings stay until you delete the app.
- **To remove everything,** sign out first, then delete the app. The order matters because the system may keep Keychain entries after an app is deleted.
- **To remove records on your server,** such as its logs, ask whoever runs it.

The developer has none of your data from the app, so there is nothing for the developer to delete.

## Children

The developer doesn't collect data from anyone through the app, including children.

## Changes to this policy

Any changes will be posted in this file, with a new effective date. You can see earlier versions in the file's [history on GitHub](https://github.com/adamroach/mobile-dsc/commits/main/ios/privacy-policy.md).

## Contact

For questions about this policy, open an issue on the project's [GitHub issues page](https://github.com/adamroach/mobile-dsc/issues).

Issues can be read by others, so **don't post sensitive details** there, such as access codes, passwords, tokens, your server's address or your home address.
