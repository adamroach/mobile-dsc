# Using dscd's API from a client

Authority: go-dsc `internal/httpapi/server.go` (routes), `internal/view/model.go` (JSON), `internal/view/service.go`
(commands). `internal/httpapi/web/app.js` is the reference client.

- URLs are relative to a base that may have a path prefix (`https://example.net/alarm/`).
- Times are Go RFC 3339 with 0 to 9 fractional digits. Zero times are omitted.
- `GET api/v1/events` (SSE): `state` first, and again if dscd dropped events; then `zone`, `partition`, `keypad`,
  `troubles`, `thermostat`, `link`, `activity`. A `: ping` comment arrives every 25s when idle.
- `GET api/v1/activity` is oldest first, up to 200 entries.
- Commands:
  - 202 means the IT-100 acknowledged, not that the panel obeyed. Watch events for the result, as `await` and
    `refusals` in service.go do. Start watching before sending.
  - 503: IT-100 down. 504: no acknowledgement. 502: rejected. Errors are `{"error": "..."}`.
  - A code may be sent only with arm mode `away`. Disarming always needs one (4 or 6 digits).
- Authentication:
  - Token: `Authorization: Bearer`. Basic auth (a proxy in front) needs the same header, so with both, send Basic
    and log in at `api/v1/login` for the session cookie.
  - `api/v1/session` needs no token, but a Basic proxy still protects it.
  - dscd's 401 says `WWW-Authenticate: Bearer`; a Basic proxy's says `Basic`.
  - Failed logins are limited to 10 a minute across all clients.
