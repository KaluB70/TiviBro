#!/usr/bin/env bash
# TiviBro on the phone itself, on an Android emulator against the mock provider on the host (10.0.2.2:8077):
# Watch on this phone, a playlist added, a channel played with a moving picture, full screen, another channel, the
# app left (the stream closes) and opened again (it comes back), and Stop.  Fails when one of them doesn't happen.
#   bash tests/android/this-phone.sh <debug apk with the TV face> <out dir>
set -uo pipefail
APK=$1; OUT=$2; PKG=${PKG:-app.tivibro.phone.debug}; ACT=$PKG/app.tivibro.phone.MainActivity
mkdir -p "$OUT"
shot() { adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1"; }
fail() { echo "FAIL $1"; shot fail; adb logcat -d > "$OUT/logcat.txt"; grep -E "TiviBro|chromium|AndroidRuntime|nodejs" "$OUT/logcat.txt" | tail -80; exit 1; }
# The centre of the first element with this text or description, or nothing.
find_text() {
  # A dump that fails (Android waits for the screen to be still) must not leave the last one to be read again.
  local i r
  for i in 1 2 3; do
    adb shell rm -f /sdcard/ui.xml; rm -f "$OUT/ui.xml" "$OUT/ui.xml.txt"
    r=$(adb shell uiautomator dump /sdcard/ui.xml 2>&1); adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1 && break
    echo "dump: $r" >&2
  done
  # TiviBro's own page runs hidden behind the app (PhoneEngine): what is in a WebView isn't on the screen.
  python3 - "$1" "$OUT/ui.xml" <<'PY'
import re,sys
import xml.etree.ElementTree as E
def nodes(n):
    if n.get('class')=='android.webkit.WebView': return
    yield n
    for c in n: yield from nodes(c)
try: l=list(nodes(E.parse(sys.argv[2]).getroot()))
except Exception: sys.exit()
open(sys.argv[2]+'.txt','w').write('\n'.join(n.get('text') for n in l if n.get('text')))
for a in ('text','content-desc'):
    for n in l:
        if n.get(a)==sys.argv[1]:
            b=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((b[0]+b[2])//2,(b[1]+b[3])//2); sys.exit()
PY
}
# Waits up to $2 seconds (30) for the text $1.
await() {
  local end=$((SECONDS + ${2:-30})) w
  while [ $SECONDS -lt $end ]; do
    [ -n "$(find_text "$1")" ] && return 0
    w=$(find_text "Wait"); [ -n "$w" ] && adb shell input tap $w
    sleep 1
  done
  return 1
}
tap() { await "$1" "${2:-30}" || fail "no \"$1\" on screen"; adb shell input tap $(find_text "$1"); }
# Streams the provider is sending now (connections to it that carry one for a while).
streams() { ss -Htn state established "( sport = :8077 )" | wc -l; }
# Is there a moving picture in this part of the screen (fractions: left top right bottom)?  Two shots a second apart.
moving() {
  adb exec-out screencap -p > /tmp/a.png; sleep 1; adb exec-out screencap -p > /tmp/b.png
  python3 - "$@" <<'PY'
import sys
from PIL import Image, ImageChops, ImageStat
a,b=(Image.open(p).convert('RGB') for p in ('/tmp/a.png','/tmp/b.png'))
l,t,r,bo=map(float,sys.argv[1:5]); W,H=a.size; box=(int(W*l),int(H*t),int(W*r),int(H*bo))
a,b=a.crop(box),b.crop(box)
light=sum(ImageStat.Stat(a).mean)/3; diff=sum(ImageStat.Stat(ImageChops.difference(a,b)).mean)/3
print('light %.1f, change %.2f'%(light,diff)); sys.exit(0 if light>20 and diff>0.5 else 1)
PY
}
picture() { for i in $(seq 1 15); do moving "$@" && return 0; sleep 2; done; return 1; }
# One of the player's buttons (upright, picture on top).  They go away after four seconds and reading the screen takes
# about as long, so: where it is first, then, once they are gone, a tap on the picture and one on the button at once.
press() {
  local i w=""
  for i in 1 2 3 4; do w=$(find_text "$1"); [ -n "$w" ] && break; adb shell input tap 540 430; sleep 1; done
  [ -n "$w" ] || fail "no $1 button"
  sleep 6; adb shell "input tap 540 430; sleep 0.5; input tap $w"
}

sleep 20
adb install -r "$APK" || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
# "Pixel Launcher isn't responding" on a slow machine would take a tap meant for the app.
adb shell settings put global hide_error_dialogs 1
# Android's own "Viewing full screen" hint, shown once, would take the first Back.
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -c
adb shell am start -W -n $ACT
await "Watch on this phone" || fail "no Watch on this phone on the first screen"
shot 1-first
tap "Watch on this phone"
await "Set up This phone" 150 || fail "TiviBro did not start on the phone"
shot 2-setup; echo "ok: started, paired with itself, asks for a playlist"
# Only this phone may reach it: port 47810 (BAC2) on 127.0.0.1 (0100007F).
adb shell cat /proc/net/tcp /proc/net/tcp6 | grep -iE ":(BAC2|2253) " | grep " 0A " | tee /tmp/ports.txt
grep -qi "0100007F:BAC2" /tmp/ports.txt || fail "the helper is not listening on 127.0.0.1"
# (2253 is the web editor's 8787.)
! grep -vqi " 0100007F:" /tmp/ports.txt || fail "the helper listens on the network too"
echo "ok: only this phone reaches it"
adb shell am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'http://10.0.2.2:8077/get.php?username=demo&password=demo&type=m3u_plus'" -n $ACT
tap "Add to the TV"
await "Done" 90 || fail "the playlist was not added"
shot 3-added
tap "Done"
# Back from the set-up screen to the home screen, with This phone's card on it.
sleep 2; [ -n "$(find_text "Set up This phone")" ] && adb shell input keyevent KEYCODE_BACK
sleep 4; shot 4-home
tap "Channels"
sleep 8; shot 5-channels
find_text x >/dev/null
CH=$(grep -E "Nova News|Metro Report|Global Desk|Capitol Wire" "$OUT/ui.xml.txt" | head -1)
[ -n "$CH" ] || fail "no channels on the list"
echo "playing $CH"; tap "$CH"
picture 0.05 0.12 0.95 0.30 || fail "no moving picture"
shot 6-playing; echo "ok: a channel plays"
press "Full screen"; sleep 4
picture 0.2 0.2 0.8 0.8 || fail "no picture on the full screen"
shot 7-full
python3 -c "from PIL import Image;import sys;w,h=Image.open('$OUT/7-full.png').size;sys.exit(0 if w>h else 1)" || fail "full screen did not turn sideways"
echo "ok: full screen"
adb shell input keyevent KEYCODE_BACK; sleep 4
picture 0.05 0.12 0.95 0.30 || fail "no picture after full screen"
shot 8-back
press "Channel up"; sleep 5
picture 0.05 0.12 0.95 0.30 || fail "no picture after changing the channel"
shot 9-next; echo "ok: the next channel plays"
echo "streams while playing: $(streams)"
adb shell input keyevent KEYCODE_HOME; sleep 12
n=$(streams); echo "streams with the app left: $n"
[ "$n" = 0 ] || fail "the stream stays open with the app left"
adb shell am start -W -n $ACT; sleep 4
picture 0.05 0.12 0.95 0.30 || fail "the channel did not come back"
shot 10-returned; echo "ok: left and back"
press "Stop"; sleep 6
[ "$(streams)" = 0 ] || fail "Stop left the stream open"
shot 11-stopped; echo "ok: Stop"
adb logcat -d > "$OUT/logcat.txt"
if grep -E "AndroidRuntime: Process: $PKG" "$OUT/logcat.txt"; then fail "the app crashed"; fi
echo "all this-phone checks passed"
