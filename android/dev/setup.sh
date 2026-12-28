#!/bin/bash
# Installs the parts of the Android SDK that the app needs, and makes emulators for the newest and
# the oldest Android it supports. Needs the SDK's command-line tools:
# https://developer.android.com/studio#command-line-tools-only
set -euo pipefail
tools="$ANDROID_HOME/cmdline-tools/latest/bin"

if [ ! -x "$tools/sdkmanager" ]; then
  echo "Unpack the command-line tools to $ANDROID_HOME/cmdline-tools/latest first:" >&2
  echo "https://developer.android.com/studio#command-line-tools-only" >&2
  exit 1
fi
if [ -z "${JAVA_HOME:-}" ]; then
  echo "Install a JDK first: brew install openjdk" >&2
  exit 1
fi

"$tools/sdkmanager" --licenses
"$tools/sdkmanager" platform-tools emulator "platforms;android-37.2" \
  "system-images;android-37.0;google_apis;arm64-v8a" "system-images;android-31;google_apis;arm64-v8a"

make_emulator() {
  if [ ! -d "$HOME/.android/avd/$1.avd" ]; then
    echo no | "$tools/avdmanager" create avd -n "$1" -k "system-images;$2;google_apis;arm64-v8a" -d "$3"
  fi
}
make_emulator alarm37 "android-37.0" pixel_9
make_emulator alarm31 "android-31" pixel_5
