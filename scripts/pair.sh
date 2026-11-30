#!/usr/bin/env bash
# Pair and connect a phone over Wireless debugging (Android 11+), no cable needed.
# On the phone: Settings > Developer options > Wireless debugging > On,
# then tap "Pair device with pairing code". Phone and computer must be on the same Wi-Fi.
set -euo pipefail
ADB=/data/android/sdk/platform-tools/adb

echo "On the phone's 'Pair device with pairing code' screen:"
read -rp "  IP address & Port shown there (e.g. 192.168.0.23:37123): " PAIR_ADDR
read -rp "  Wi-Fi pairing code: " CODE
"$ADB" pair "$PAIR_ADDR" "$CODE"

echo
echo "Now close that popup. The main Wireless debugging screen shows another 'IP address & Port'."
read -rp "  That IP address & Port (different port from before): " CONN_ADDR
"$ADB" connect "$CONN_ADDR"
"$ADB" devices -l
