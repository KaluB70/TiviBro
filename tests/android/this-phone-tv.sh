#!/usr/bin/env bash
# This phone beside a TV, on an emulator: a TV paired (tests/mock/relay_dev.js on the host), then Watch on this phone, this
# phone removed again, and added once more.  Fails when the app closes or a screen doesn't come.
#   bash tests/android/this-phone-tv.sh <debug apk with the TV face> <out dir>
# OLD: an apk installed first and updated over.  LOC: the app's language (fi-FI), with its words in PAIR, HERE, LATER,
# MORE, STOP and FORGET.  RELAY: the relay's process, ended once paired, as a TV that is asleep.
set -uo pipefail
APK=$1; OUT=$2; PKG=${PKG:-app.tivibro.phone.debug}; ACT=$PKG/app.tivibro.phone.MainActivity; R=http://127.0.0.1:47811
PAIR=${PAIR:-Pair}; HERE=${HERE:-Watch on this phone}; LATER=${LATER:-Not now}; MORE=${MORE:-More}; STOP=${STOP:-Stop using this phone as a player}; FORGET=${FORGET:-Forget}
mkdir -p "$OUT"
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
fail() { echo "FAIL $1"; shot fail; adb logcat -d > "$OUT/logcat.txt"; adb logcat -d -b crash | head -60; exit 1; }
alive() { ! adb logcat -d -b crash | grep -q "Process: $PKG,"; }
# The centre of the first element with this text or description, or nothing.
xy() {
  adb shell rm -f /sdcard/ui.xml; rm -f "$OUT/ui.xml"; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
  python3 - "$1" "$OUT/ui.xml" <<'PY'
import re,sys,xml.etree.ElementTree as E
try: l=list(E.parse(sys.argv[2]).getroot().iter('node'))
except Exception: sys.exit()
for n in l:
    if sys.argv[1] in (n.get('text'),n.get('content-desc')):
        b=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((b[0]+b[2])//2,(b[1]+b[3])//2); break
PY
}
# Waits for a text, about a minute at most, and taps it.
tap() { local i w; for i in $(seq 1 20); do alive || fail "the app closed before \"$1\""; w=$(xy "$1"); [ -n "$w" ] && { adb shell input tap $w; echo "tapped $1"; return; }; sleep 2; done; fail "no \"$1\" on screen"; }
post() { curl -s -XPOST -H 'Content-Type: application/json' -d "$2" $R/companion/$1; }

adb shell settings put global hide_error_dialogs 1
adb uninstall $PKG >/dev/null 2>&1
adb install "${OLD:-$APK}" || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
[ -n "${LOC:-}" ] && adb shell cmd locale set-app-locales $PKG --locales $LOC
post set '{"on":true}' >/dev/null
L=$(post pair '{"open":true}' | python3 -c "import json,sys;j=json.load(sys.stdin);print('tivibro://pair?h=10.0.2.2:%s&id=%s&c=%s&n=SHIELD'%(j['port'],j['id'],j['pairing']['code'].replace('-','')))")
adb logcat -b crash -c
adb shell "am start -W -a android.intent.action.VIEW -d '$L' -n $ACT" >/dev/null; tap "$PAIR"; sleep 8; shot tv-1-paired
if [ -n "${OLD:-}" ]; then adb shell am force-stop $PKG; adb install -r "$APK" || exit 1; adb shell am start -W -n $ACT >/dev/null; sleep 5; tap OK; fi          # OK: what's new
[ -n "${RELAY:-}" ] && kill $RELAY
tap "$HERE"; tap "$LATER"; sleep 3; shot tv-2-added; alive || fail "the app closed"
echo "ok: this phone added beside a TV"
adb shell input swipe 950 1500 100 1500 200; sleep 3; shot tv-3-phone
tap "$MORE"; tap "$STOP"; tap "$FORGET"; sleep 4; shot tv-4-removed; alive || fail "the app closed as this phone was removed"
echo "ok: this phone removed"
tap "$HERE"; tap "$LATER"; sleep 3; shot tv-5-again; alive || fail "the app closed"
echo "ok: added again"; adb logcat -d > "$OUT/logcat-tv.txt"
