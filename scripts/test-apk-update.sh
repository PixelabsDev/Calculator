#!/usr/bin/env bash
# Run on a fresh CI emulator. Keep the old install in place and forbid downgrades.
set -euo pipefail
previous=$1
candidate=$2
code=$(python3 scripts/verify-apk.py "$candidate" --previous "$previous")
adb install "$previous"
python3 scripts/smoke-update.py before
adb install -r "$candidate"
installed=$(adb shell dumpsys package com.aistudio.calculator.gtypxz)
grep -E "versionCode=${code}([[:space:]]|$)" <<< "$installed"
python3 scripts/smoke-update.py after
