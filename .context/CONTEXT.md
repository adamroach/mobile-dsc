This file is meant to serve as a high-level introduction to the project, with
details in separate markdown files in the same directory. Add files as needed
and ensure all files are kept up to date

Project: native mobile clients for `dscd`, the DSC alarm panel daemon in ../../go-dsc
(its CLAUDE.md has design notes): iOS in ios/, Android in android/.
go-dsc is not modified from here.

Current topics include:
* [status.md](status.md) - The current status of the project, and what to do next
* [requirements.md](requirements.md) - What was asked for and decided; don't change without the author
* [dscd-api.md](dscd-api.md) - How a client uses dscd's API, and its traps (applies to every platform)
* [ios-design.md](ios-design.md) - iOS app: architecture, authentication, UI and security design
* [android-design.md](android-design.md) - Android app: structure, rules, storage, widget and tile
* [privacy.md](privacy.md) - The privacy policies must match the code: when and how to update it
* [apple-rules.md](apple-rules.md) - Apple's requirements that shaped the app, with sources and check dates
* [play-rules.md](play-rules.md) - Google Play's requirements, with sources and check dates; what to do when submitting
* [lessons-learned.md](lessons-learned.md) - What building the clients taught: protocol, sign-in, testing, Android traps
