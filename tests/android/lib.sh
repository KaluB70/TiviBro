# Shared by the tests of the phone's own player on an emulator (this-phone.sh, one-connection.sh).  Needs OUT, a folder.
shot() { adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1"; }
fail() { echo "FAIL $1"; shot fail; adb shell dumpsys window displays | grep -iE "mCurrentRotation|mLastOrientation|mUserRotation|mProposedRotation|mCurrentAppOrientation|mSensorRotation" | head; adb logcat -d > "$OUT/logcat.txt"; grep -E "TiviBro|chromium|AndroidRuntime|nodejs" "$OUT/logcat.txt" | tail -80; exit 1; }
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
  local at=${2:-540 430}         # a part of the picture with no button on it
  # The wait grows, so the taps fall out of step with the buttons' own four seconds.
  for i in 1 2 3 4 5 6 7 8; do w=$(find_text "$1"); [ -n "$w" ] && break; adb shell input tap $at; sleep 0.$i; done
  [ -n "$w" ] || fail "no $1 button"
  sleep 6; adb shell "input tap $at; sleep 0.5; input tap $w"
}
