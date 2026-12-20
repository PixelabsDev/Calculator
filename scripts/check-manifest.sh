#!/usr/bin/env bash
set -euo pipefail
apk=$1
permissions=$(apkanalyzer manifest permissions "$apk")
printf '%s\n' "$permissions"
grep -Fxq android.permission.VIBRATE <<< "$permissions"
if grep -E 'android\.permission\.(ACCESS_FINE_LOCATION|ACCESS_COARSE_LOCATION|CAMERA|READ_CONTACTS)|com\.google\.android\.gms\.permission\.AD_ID' <<< "$permissions"; then
  echo "::error::Unexpected invasive or advertising permission"
  exit 1
fi
for file in LICENSE NOTICE; do
  unzip -p "$apk" "assets/$file" | cmp - "$file"
done
