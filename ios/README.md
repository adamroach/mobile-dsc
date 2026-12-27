# Alarm Panel for iOS

An iPhone and iPad client for [go-dsc](https://github.com/adamroach/go-dsc)'s
`dscd`. In development: only the development backend exists so far.

## Development backend

This needs Go and a go-dsc checkout next to this repository (or set `GO_DSC`).
It runs a simulated panel, `dscd`, and macOS's Apache as a reverse proxy, all
on loopback:

```sh
make backend
make panel CMD="open 3"     # CMD=help lists the commands
make backend-stop
```

| Address | Sign in with |
|---|---|
| `http://127.0.0.1:18080/` | token |
| `http://127.0.0.1:18081/alarm/` | Basic auth |
| `http://127.0.0.1:18082/alarm/` | Basic auth and token |

`make backend-status` shows the development credentials. `make help` lists
every target.
