#!/bin/bash
# Builds the app for a paired iPhone or iPad, and installs and opens it.
# Run it through the Makefile: make device [PHONE="name or UDID"]
set -euo pipefail

cd "$(dirname "$0")/.."
PHONE="${1:-}"
LIST="build/devices.json"
APP=build/device/Build/Products/Debug-iphoneos/AlarmPanel.app

die() { echo "device: $*" >&2; exit 1; }

setting() { sed -n "s/^$1 *= *//p" Config/Shared.xcconfig Config/Local.xcconfig 2>/dev/null | tail -1; }

[ -n "$(setting DEVELOPMENT_TEAM)" ] ||
  die "set DEVELOPMENT_TEAM and APP_ID in Config/Local.xcconfig; see README.md"
APP_ID="$(setting APP_ID)"

mkdir -p build
xcrun devicectl list devices --json-output "$LIST" >/dev/null
# One line per device that can be reached: UDID, tab, name.
FOUND="$(python3 - "$LIST" "$PHONE" <<'PY'
import json, sys
path, want = sys.argv[1:]
for d in json.load(open(path))["result"]["devices"]:
    hw, link = d["hardwareProperties"], d["connectionProperties"]
    name = d["deviceProperties"].get("name", "")
    if (hw.get("reality") == "physical" and hw.get("platform") == "iOS"
            and link.get("pairingState") == "paired"
            and link.get("tunnelState") != "unavailable"
            and want in ("", name, hw["udid"])):
        print(hw["udid"], name, sep="\t")
PY
)"
[ -n "$FOUND" ] || die "no ${PHONE:-iPhone or iPad} found. Connect it, unlock it, and trust this Mac"
[ "$(printf '%s\n' "$FOUND" | wc -l)" -eq 1 ] ||
  die "more than one device; choose with PHONE=\"name or UDID\":
$FOUND"
ID="${FOUND%%	*}"
echo "Building for ${FOUND#*	}"

xcodebuild -project AlarmPanel.xcodeproj -scheme AlarmPanel -derivedDataPath build/device \
  -destination "id=$ID" -allowProvisioningUpdates -allowProvisioningDeviceRegistration \
  -skipMacroValidation -quiet build
xcrun devicectl device install app --quiet --device "$ID" "$APP"
echo "Installed $APP_ID"

if ! OUT="$(xcrun devicectl device process launch --terminate-existing --device "$ID" "$APP_ID" 2>&1)"; then
  case "$OUT" in
    *"explicitly trusted"*)
      die "installed, but iOS doesn't trust your certificate yet. On the device, open
Settings > General > VPN & Device Management, tap your certificate, and tap Trust" ;;
    *Locked* | *locked*) die "installed, but the device is locked. Unlock it and open the app" ;;
    *) die "installed, but it couldn't be opened:
$OUT" ;;
  esac
fi
echo "Opened"
