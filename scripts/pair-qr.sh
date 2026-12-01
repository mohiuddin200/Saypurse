#!/usr/bin/env bash
# Pair a phone over Wireless debugging by scanning a QR code (Android 11+).
# On the phone: Settings > Developer options > Wireless debugging > On,
# then tap "Pair device with QR code" and scan the code this script prints.
# Phone and computer must be on the same network.
set -uo pipefail
ADB=/data/android/sdk/platform-tools/adb

NAME="saypurse-$(tr -dc 'a-z0-9' </dev/urandom | head -c 6)"
PASS="$(tr -dc 'a-zA-Z0-9' </dev/urandom | head -c 10)"

"$ADB" start-server >/dev/null 2>&1
echo "Scan this with: Wireless debugging > Pair device with QR code"
echo
qrencode -t ansiutf8 -m 2 "WIFI:T:ADB;S:${NAME};P:${PASS};;"
echo
echo "Waiting for the phone (up to 2 minutes)…"

addr_for() { # $1 = service type, $2 = optional instance name
  "$ADB" mdns services 2>/dev/null | awk -v t="$1" -v n="${2:-}" \
    '$0 ~ t && (n == "" || $1 == n) { print $NF; exit }'
}

PAIR_ADDR=""
for _ in $(seq 1 120); do
  PAIR_ADDR="$(addr_for _adb-tls-pairing "$NAME")"
  [ -n "$PAIR_ADDR" ] && break
  sleep 1
done
if [ -z "$PAIR_ADDR" ]; then
  echo "The phone never showed up. Check it is on the same network as this computer (192.168.0.x)."
  exit 1
fi

"$ADB" pair "$PAIR_ADDR" "$PASS" || exit 1

echo "Paired. Connecting…"
for _ in $(seq 1 30); do
  if "$ADB" devices | grep -q -w device; then break; fi
  CONN_ADDR="$(addr_for _adb-tls-connect)"
  [ -n "$CONN_ADDR" ] && "$ADB" connect "$CONN_ADDR" >/dev/null 2>&1
  sleep 1
done
"$ADB" devices -l
