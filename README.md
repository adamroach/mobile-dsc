# mobile-dsc

> [!WARNING]
> This codebase has been written by Claude with some supervision, and the code has
> been superficially tested to work as intended; but it has not yet been reviewed
> by a human. Use your judgement regarding how you decide to use this code.

Native mobile clients for `dscd`, the DSC PowerSeries alarm panel daemon from
[go-dsc](https://github.com/adamroach/go-dsc). They connect to your own `dscd`
server.

| Platform | Status | Documentation |
|---|---|---|
| iPhone and iPad | Works; lightly tested on a device | [ios/README.md](ios/README.md) |
| Android phones and tablets | Works in emulators; not yet tested on a device | [android/README.md](android/README.md) |

| iPhone | iPad | Android phone |
|:---:|:---:|:---:|
| <img src="ios/docs/panel.png" alt="The Panel tab on an iPhone" height="420"> | <img src="ios/docs/ipad-zones.png" alt="The Zones tab on an iPad" height="420"> | <img src="android/docs/panel.png" alt="The Panel tab on an Android phone" height="420"> |

The screenshots show the built-in demo, which needs no server.

## License

[BSD 2-Clause](LICENSE)
