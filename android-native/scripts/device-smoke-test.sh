#!/usr/bin/env bash
set -euo pipefail

APK_PATH="${1:-}"
PACKAGE_NAME="com.mosaabai.fleetcommander"
ACTIVITY_NAME="$PACKAGE_NAME/.MainActivity"

if [[ -z "$APK_PATH" || ! -s "$APK_PATH" ]]; then
  echo "Usage: bash android-native/scripts/device-smoke-test.sh /path/to/app-debug.apk" >&2
  exit 2
fi

command -v adb >/dev/null 2>&1 || {
  echo "adb is required; install Android platform-tools first." >&2
  exit 2
}

adb get-state >/dev/null
echo "Installing debug APK on the connected device..."
adb install -r "$APK_PATH"

# Clear logcat only; this does not clear application data or Keystore keys.
adb logcat -c
adb shell am force-stop "$PACKAGE_NAME"
adb shell am start -n "$ACTIVITY_NAME"

echo "Waiting for the launcher activity..."
sleep 8

if adb logcat -d -v brief | grep -E "FATAL EXCEPTION|Process: ${PACKAGE_NAME}" >/tmp/fc-device-smoke-fatal.log; then
  cat /tmp/fc-device-smoke-fatal.log >&2
  echo "FAIL: Android reported a fatal exception after launch." >&2
  exit 1
fi

adb shell dumpsys activity activities | grep -F "$PACKAGE_NAME/.MainActivity" >/dev/null || {
  echo "FAIL: MainActivity is not present in the activity stack." >&2
  exit 1
}

echo "PASS: APK installed and MainActivity remained in the activity stack."
echo "This smoke script does not verify Uber/DiDi notification access, Accessibility, GPS, or ledger user flows."
