#!/bin/bash
# Starts the newest emulator that `make setup` made, unless a device or emulator is connected.
set -euo pipefail
adb="$ANDROID_HOME/platform-tools/adb"

"$adb" start-server
if "$adb" get-state >/dev/null 2>&1; then exit; fi
if [ -n "$("$adb" devices | grep -w device | head -1)" ]; then
  echo "Several devices are connected. Choose one with ANDROID_SERIAL; see: adb devices" >&2
  exit 1
fi
echo "Starting an emulator..."
nohup "$ANDROID_HOME/emulator/emulator" -avd alarm37 -no-metrics >/dev/null 2>&1 &
"$adb" wait-for-device shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done'
