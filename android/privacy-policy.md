# Alarm Panel for Android Privacy Policy

**Effective December 27, 2026**

This policy covers Alarm Panel, an Android app that connects to an alarm server you or someone you trust runs ([`dscd`](https://github.com/adamroach/go-dsc)). It is published by the developer of the [mobile-dsc project](https://github.com/adamroach/mobile-dsc), called "the developer" below. The iPhone and iPad app has [its own policy](https://github.com/adamroach/mobile-dsc/blob/main/ios/privacy-policy.md).

## Summary

- The app sends your information only to the server whose address you enter.
- The developer runs no servers for the app and receives no data from it.
- There are no ads, analytics or tracking in the app.
- Your server's address and your sign-in are stored encrypted on your device.
- Your access code is kept only if you ask the app to remember it, and is protected by your fingerprint or face.
- Signing out removes the server address, your sign-in and any remembered access code from the app.

## What is stored on your device

| What | How |
| --- | --- |
| Your server's address, and your sign-in: an access token, a user name and password, or both | Encrypted, with a key in the Android Keystore, the system's protected storage for keys |
| Your access code, only if you choose **Remember Access Code** | Encrypted separately, with a key that works only after your fingerprint or face is recognized. Android destroys the key if you add a new fingerprint or face, and the app then erases the code. |
| Your alarm system's last known status, only if you have added the app's widget | In the app's private storage. It includes the names of zones and partitions, troubles, and who last armed or disarmed, if your server provides them. |
| App settings, such as whether sounds play and which zones and activity are shown, and whether you're using the demo | In the app's private storage |

The app opts out of Android's backups and of transfers to a new device, so you sign in again on a new device.

Otherwise, the app keeps your alarm system's status and recent activity in memory while it runs, and doesn't save them. Unless you ask it to remember one, it doesn't store the access codes you type.

**The widget.** If you add the Alarm Panel widget, it shows your system's status, the time, and the names of open zones, zones in alarm and partitions. Anyone who can see your home screen can read it. You can remove the widget at any time, which also erases its stored status.

**The Quick Settings tile.** If you add the tile, it shows your system's status when you open Quick Settings. While a device with a screen lock is locked, the tile hides the status.

Some features of Android work separately from the app. For example, the system may keep an image of the app's last screen for the list of recent apps, or offer to save a password you type in your password manager.

## What is sent, and to whom

**To your server.** The app connects to your server while it is open. It also asks for the status about every 15 minutes if you have added the widget, and when you open Quick Settings on an unlocked device if you have added the tile. It exchanges this information with your server:

- your sign-in
- your alarm system's status and recent activity, which may include names set up on your system, such as those of zones and users
- the commands you give, such as arming, disarming, pressing keypad keys and setting off an emergency alarm. These include any access code you type or have the app fill in.

As with any network connection, your server can also see your device's IP address and basic technical details, such as the version of the networking software in the app.

The server, and any web server or proxy in front of it, may keep its own logs and records. Whoever runs them controls those, and this policy doesn't cover them.

The widget and the tile only read the status; they don't send commands.

**To the developer.** The app sends nothing to the developer.

**To others.** The app contains open-source software made by others, which is listed in the app's settings under **Open-Source Licenses**. It runs as part of the app, and the app doesn't use it to send information to its makers or anyone else.

**The demo.** The demo runs entirely on your device and doesn't use the network.

### Encryption

Connections to `https` addresses are encrypted. The app also allows unencrypted `http` connections to IP addresses and local network names. The setup screen warns you when the address you enter would use one, because others on the network could read your sign-in and access codes. Use `https` if you can, especially if you connect over the internet.

### GitHub and Google

- The app has a link to a page on GitHub. If you open it, [GitHub's privacy statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement) applies.
- If you got the app from Google Play, Google may give the developer crash reports and general figures, such as the number of installs. [Google's privacy policy](https://policies.google.com/privacy) covers what Google collects.

## Permissions

- **Nearby devices** (Android 17 and later), only to reach your server when the server is on your local network. The app asks for this during setup. It doesn't look for other devices.
- **Biometrics,** only to protect a remembered access code. Android does the check; the app learns only whether it succeeded, and never receives your fingerprint or an image of your face.
- **Network access,** to reach your server and to know when there is a connection.
- **Running at startup and keeping the device awake briefly,** only to refresh the widget.

You can change the Nearby devices permission at any time in your device's settings, on the app's page under Apps.

## Deleting your data

- **To remove only a remembered access code,** open the app's settings and tap **Forget Access Code**. Changing the server's address removes it too.
- **To remove your server address, sign-in and any remembered access code,** open the app's settings and tap **Sign Out**. Your display and sound settings stay until you uninstall the app.
- **To remove everything,** uninstall the app.
- **To remove records on your server,** such as its logs, ask whoever runs it.

The developer has none of your data from the app, so there is nothing for the developer to delete.

## Children

The developer doesn't collect data from anyone through the app, including children.

## Changes to this policy

Any changes will be posted in this file, with a new effective date. You can see earlier versions in the file's [history on GitHub](https://github.com/adamroach/mobile-dsc/commits/main/android/privacy-policy.md).

## Contact

For questions about this policy, open an issue on the project's [GitHub issues page](https://github.com/adamroach/mobile-dsc/issues).

Issues can be read by others, so **don't post sensitive details** there, such as access codes, passwords, tokens, your server's address or your home address.
