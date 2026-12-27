#!/bin/bash
# Development backend, on loopback only: it100sim, dscd, and Apache as a
# reverse proxy with Basic auth. Run it through the Makefile.
#
#   http://127.0.0.1:18080/        dscd, token
#   http://127.0.0.1:18081/alarm/  proxy, Basic auth
#   http://127.0.0.1:18082/alarm/  proxy, Basic auth and token
#
# The credentials below protect nothing but the simulator.
set -euo pipefail

cd "$(dirname "$0")/.."
GO_DSC="${GO_DSC:-$PWD/../../go-dsc}"
BIN="$PWD/build/bin"
export RUN_DIR="$PWD/build/backend"
export DSCD_ADDR=127.0.0.1:18080 BASIC_PORT=18081 BOTH_PORT=18082
export DEV_TOKEN=development-token
DEV_USER=dev DEV_PASSWORD=development
SIM_ADDR=127.0.0.1:53282 CONTROL_PORT=53283

die() { echo "backend: $*" >&2; exit 1; }

# running NAME: whether the process recorded for NAME is alive and still ours.
running() {
  local pid
  pid="$(cat "$RUN_DIR/$1.pid" 2>/dev/null)" || return 1
  ps -p "$pid" -o command= 2>/dev/null | grep -q "$1"
}

stop() {
  local name
  # dscd first: that ends the event streams httpd would wait for.
  for name in dscd it100sim httpd; do
    if running "$name"; then
      kill "$(cat "$RUN_DIR/$name.pid")"
      for _ in $(seq 150); do running "$name" || break; sleep 0.1; done
      if running "$name"; then die "$name doesn't stop"; fi
    fi
    rm -f "$RUN_DIR/$name.pid"
  done
}

start() {
  [ -d "$GO_DSC" ] || die "go-dsc not found at $GO_DSC (set GO_DSC)"
  mkdir -p "$BIN" "$RUN_DIR"
  (cd "$GO_DSC" && go build -o "$BIN/" ./cmd/dscd ./cmd/it100sim)
  stop

  "$BIN/it100sim" --listen "$SIM_ADDR" --control "127.0.0.1:$CONTROL_PORT" \
    --label 1="Front Door" --label 2="Garage Door" --label 3="Back Door" \
    --label 4="Kitchen Window" --label 5="Living Room Motion" --label 6="Basement Smoke" \
    --label 101="Home" --label 120="Alex" \
    </dev/null >"$RUN_DIR/it100sim.log" 2>&1 &
  echo $! >"$RUN_DIR/it100sim.pid"

  DSC_HTTP_TOKEN="$DEV_TOKEN" "$BIN/dscd" serve --address "$SIM_ADDR" \
    --listen "$DSCD_ADDR" --grpc-listen "" </dev/null >"$RUN_DIR/dscd.log" 2>&1 &
  echo $! >"$RUN_DIR/dscd.pid"

  htpasswd -bc "$RUN_DIR/htpasswd" "$DEV_USER" "$DEV_PASSWORD" 2>/dev/null
  /usr/sbin/httpd -f "$PWD/dev/httpd.conf"

  for _ in $(seq 100); do
    if curl -sf -o /dev/null "http://$DSCD_ADDR/readyz" &&
      curl -sf -o /dev/null -u "$DEV_USER:$DEV_PASSWORD" "http://127.0.0.1:$BASIC_PORT/alarm/readyz"; then
      status
      return
    fi
    sleep 0.1
  done
  die "not ready after 10s; see the logs in $RUN_DIR"
}

status() {
  local name
  for name in it100sim dscd httpd; do
    if running "$name"; then echo "$name: running"; else echo "$name: stopped"; fi
  done
  cat <<END
Token  http://$DSCD_ADDR/  ($DEV_TOKEN)
Basic  http://127.0.0.1:$BASIC_PORT/alarm/  ($DEV_USER / $DEV_PASSWORD)
Both   http://127.0.0.1:$BOTH_PORT/alarm/
Access code 1234. Logs: $RUN_DIR
END
}

case "${1:-}" in
  start | stop | status) "$1" ;;
  panel)
    shift
    [ $# -gt 0 ] || die "usage: backend.sh panel COMMAND, e.g. open 3"
    printf '%s\nquit\n' "$*" | nc -w 2 127.0.0.1 "$CONTROL_PORT"
    ;;
  *) die "usage: backend.sh start|stop|status|panel COMMAND" ;;
esac
