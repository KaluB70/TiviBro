#!/usr/bin/env bash
# TiviBro on the phone itself, on an Android emulator against the mock provider on the host (10.0.2.2:8077):
# Watch on this phone, a playlist added, a channel played with a moving picture, full screen, another channel, picture in
# picture, the phone locked and unlocked, audio only, mobile data, the app left for long, and Stop.  Fails when one of them doesn't happen.
#   bash tests/android/this-phone.sh <debug apk with the TV face> <out dir>
set -uo pipefail
APK=$1; OUT=$2; PKG=${PKG:-app.tivibro.phone.debug}; ACT=$PKG/app.tivibro.phone.MainActivity
mkdir -p "$OUT"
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

sleep 20
adb install -r "$APK" || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
# "Pixel Launcher isn't responding" on a slow machine would take a tap meant for the app.
adb shell settings put global hide_error_dialogs 1
# Android's own "Viewing full screen" hint, shown once, would take the first Back.
adb shell settings put secure immersive_mode_confirmations confirmed
# Wi-Fi first: until the emulator has it, it is on mobile data, which the app asks about.
adb shell svc wifi enable
for i in $(seq 1 45); do adb shell dumpsys connectivity | grep -E "Active default network|NetworkAgentInfo" | grep -q "WIFI CONNECTED" && break; sleep 2; done; echo "Wi-Fi after $((i * 2)) s"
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
adb shell input tap 1200 150; sleep 1; shot 7-controls
press "Channels" "1200 150"; sleep 4; shot 7-list
[ -n "$(find_text "Channel or programme")" ] || fail "no channel list over the full screen"
adb shell input keyevent KEYCODE_BACK; sleep 2
press "More" "1200 150"; await "Sleep timer" 20 || fail "no quick buttons in the player"
shot 7-more; adb shell input keyevent KEYCODE_BACK; sleep 2
echo "ok: the player's controls"
adb shell input keyevent KEYCODE_BACK; sleep 4
picture 0.05 0.12 0.95 0.30 || fail "no picture after full screen"
shot 8-back
# Turned by hand: sideways is full screen, upright the app again; left by Back while held sideways, it stays upright.
wide() { adb exec-out screencap -p > /tmp/w.png; python3 -c "from PIL import Image;import sys;w,h=Image.open('/tmp/w.png').size;sys.exit(0 if w>h else 1)"; }
# A slow emulator can take longer than usual to turn: up to 20 seconds for it.
sideways() { for i in 1 2 3 4 5 6 7 8; do wide && return 0; sleep 2; done; return 1; }
hold() { adb emu sensor set acceleration "$1" >/dev/null; sleep 6; }
adb shell settings put system accelerometer_rotation 1
hold 0:9.81:0; wide && fail "upright, but the screen is sideways"
hold 9.81:0:0; sideways || fail "turned sideways, the screen did not turn"
picture 0.2 0.2 0.8 0.8 || fail "no full screen after turning the phone"; shot 8-turned
hold 0:9.81:0; wide && fail "turned upright, the full screen stays"
picture 0.05 0.12 0.95 0.30 || fail "no picture after turning the phone upright"
hold 9.81:0:0; sideways || fail "the second turn did nothing"
adb shell input keyevent KEYCODE_BACK; sleep 5; wide && fail "Back while held sideways did not leave the full screen"
hold 0:9.81:0; sleep 2; hold 9.81:0:0; sideways || fail "after Back the phone no longer turns"
# Slides: brightness on the left, volume on the right.
light() { adb shell dumpsys window windows | grep -oE "(sbrt|screenBrightness)=[0-9.]+" | head -1; }
vol() { adb shell cmd media_session volume --stream 3 --get | grep -oE "volume is [0-9]+" | grep -oE "[0-9]+"; }
adb shell cmd media_session volume --stream 3 --set 5 >/dev/null; sleep 5; V0=$(vol)
adb shell input swipe 1800 800 1800 400 600; shot 8-volume; V1=$(vol); echo "volume $V0 -> $V1"
[ "$V1" -gt "$V0" ] || fail "sliding up on the right did not raise the volume"
adb shell input swipe 600 400 600 800 600; shot 8-brightness; L=$(light); echo "brightness: $L"
[ -n "$L" ] || fail "sliding on the left did not set the brightness"
# Locked: a slide and Back do nothing, Unlock brings the buttons back.
press "Lock the buttons" "1200 150"; sleep 2; V0=$(vol); adb shell input swipe 1800 400 1800 800 600
[ "$(vol)" = "$V0" ] || fail "the volume moved while locked"
adb shell input keyevent KEYCODE_BACK; sleep 1; wide || fail "Back left the locked full screen"; shot 8-locked
press "Unlock" "1200 150"; sleep 5
press "Fill the screen" "1200 150"; sleep 6; shot 8-filled
picture 0.0 0.2 0.05 0.8 || fail "Fill the screen left the sides black"
press "Whole picture" "1200 150"; sleep 5
hold 0:9.81:0; wide && fail "the full screen stays after unlocking and turning upright"
[ -z "$(light)" ] || fail "the brightness stays set after the full screen"
echo "ok: turning the phone, slides, lock and fill"
press "Channel up"; sleep 5
picture 0.05 0.12 0.95 0.30 || fail "no picture after changing the channel"
shot 9-next; echo "ok: the next channel plays"
echo "streams while playing: $(streams)"
one() { n=$(streams); echo "streams $1: $n"; [ "$n" = 1 ] || fail "$2"; }
none() { n=$(streams); echo "streams $1: $n"; [ "$n" = 0 ] || fail "$2"; }
session() { adb shell dumpsys media_session | grep -A25 "TiviBro.*$PKG\|$PKG/TiviBro" | head -40; }
pinned() { adb shell dumpsys activity activities | grep -qE "(mWindowingMode|windowingMode|mode)=pinned"; }
# Home: a small window goes on playing.
adb shell input keyevent KEYCODE_HOME; sleep 8
shot 10-small; pinned || fail "no picture in picture"
one "in the small window" "the small window does not play"; echo "ok: picture in picture"
adb shell am start -W -n $ACT; sleep 5
picture 0.05 0.12 0.95 0.30 || fail "no picture after the small window"
# Locked: the sound goes on, with buttons on the lock screen.
adb shell input keyevent KEYCODE_SLEEP; sleep 15
one "with the phone locked" "the sound stopped with the phone locked"
session | grep -qE "state=(PLAYING|3)|PLAYING\(3\)" || { session; fail "nothing plays for Android with the phone locked"; }
# (Several of the mock's channels have the same name, so by what the player opens, not by the title.)
opened() { adb logcat -d | grep -c 'tivibro:player\] Start "'; }
T1=$(opened); adb shell cmd media_session dispatch next; sleep 12; T2=$(opened); echo "opened $T1 -> $T2"
[ "$T2" -gt "$T1" ] || fail "the next button did not change the channel with the phone locked"
one "after the next button" "the next channel does not play with the phone locked"
adb shell input keyevent KEYCODE_WAKEUP; sleep 3; shot 11-locked
adb shell wm dismiss-keyguard; sleep 5
picture 0.05 0.12 0.95 0.30 || fail "no picture after unlocking"
echo "ok: locked and unlocked"
# Audio only: goes on without a window.
press "Audio only"; sleep 3; shot 12-audio
adb shell input keyevent KEYCODE_HOME; sleep 15
pinned && fail "a small window with the sound alone"
one "audio only, app left" "audio only stopped with the app left"
adb shell cmd media_session dispatch pause; sleep 4; session | grep -qE "state=(PAUSED|2)|PAUSED\(2\)" || { session; fail "pause does nothing"; }
adb shell cmd media_session dispatch play; sleep 4; session | grep -qE "state=(PLAYING|3)|PLAYING\(3\)" || { session; fail "play does nothing"; }
adb shell am start -W -n $ACT; sleep 3
press "Show the picture"; sleep 3
picture 0.05 0.12 0.95 0.30 || fail "the picture did not come back after audio only"
echo "ok: audio only"
# Wi-Fi lost: asked before mobile data is used.
adb shell svc wifi disable
await "Play over mobile data?" 40 || fail "not asked about mobile data"
shot 13-data; tap "Play"; sleep 6
picture 0.05 0.12 0.95 0.30 || fail "no picture after yes to mobile data"
adb shell svc wifi enable; sleep 12; echo "ok: mobile data is asked about"
# Paused, then left: Play on the notification brings the sound back, the picture is there on return, and with nothing used
# for a while (15 s here) everything ends.
press "Pause"; sleep 3
adb shell setprop log.tag.TiviBroIdle VERBOSE
adb shell input keyevent KEYCODE_HOME; sleep 7
# (Paused live TV goes on being kept by the helper, to be watched from there: one stream at most, until the idle end below.)
n=$(streams); echo "streams paused and left: $n"; [ "$n" -le 1 ] || fail "more than one stream with the app left"
adb shell cmd media_session dispatch play; sleep 9
session | grep -qE "state=(PLAYING|3)|PLAYING\(3\)" || { session; fail "play on the notification does nothing with the app left"; }
one "played again with the app left" "no stream after play with the app left"
adb shell am start -W -n $ACT; sleep 5
picture 0.05 0.12 0.95 0.30 || fail "no picture after playing on from the notification"
press "Pause"; sleep 3; adb shell input keyevent KEYCODE_HOME; sleep 40
none "paused, left and not used" "the stream stays open when not used"
adb shell ps -A | grep -F "$PKG:helper" && fail "the helper is still there"
echo "ok: ended when not used"
adb shell setprop log.tag.TiviBroIdle INFO
adb shell am start -W -n $ACT; sleep 20; shot 14-again
tap "$CH" 60
picture 0.05 0.12 0.95 0.30 || fail "nothing plays after it had ended"
press "Stop"; sleep 9
none "after Stop" "Stop left the stream open"
adb shell dumpsys activity services $PKG | grep -q PhonePlayService && fail "the playing notification stays after Stop"
shot 15-stopped; echo "ok: Stop"
# A movie from a provider that takes nine seconds to answer (MOCK_MOVIE_WAIT): opened once, by one connection at a time, and
# its button does what it shows, also while it loads and tapped twice.
state() { session | grep -oE "state=PlaybackState \{state=[A-Z0-9()]+" | head -1; }
tap "Library"; sleep 8; shot 16-movies; find_text x >/dev/null
MV=$(grep -E "Lighthouse Keeper|Midnight Express|Paper Planes|Iron Orchard|Copper Canyon|Breakpoint" "$OUT/ui.xml.txt" | head -1)
[ -n "$MV" ] || fail "no movies"
tap "$MV"; await "Play" 30 || fail "no Play for the movie"; T0=$SECONDS; tap "Play"
sleep 3; shot 17-loading
picture 0.05 0.12 0.95 0.30 || fail "the movie does not play"
echo "movie: picture after $((SECONDS - T0)) s; $(grep 'movie opened' /tmp/mock.txt | tail -1)"; shot 18-movie
grep -q "most 1$" <(grep 'movie opened' /tmp/mock.txt | tail -1) || fail "the movie was read by two connections at once"
[ "$(adb logcat -d | grep -cE "tivibro:player\] Start \"($MV)")" -le 1 ] || fail "the movie was started more than once"
# (While paused the buttons stay, so Play is tapped at once.)
for i in 1 2 3; do
  press "Pause"; sleep 2; state | grep -qE "PAUSED|state=2" || { state; fail "Pause did not pause the movie ($i)"; }
  tap "Play"; sleep 3; state | grep -qE "PLAYING|state=3" || { state; fail "Play did not play the movie ($i)"; }
done
adb shell cmd media_session dispatch pause; adb shell cmd media_session dispatch pause; sleep 2
state | grep -qE "PAUSED|state=2" || { state; fail "pause asked twice did not pause"; }
adb shell cmd media_session dispatch play; adb shell cmd media_session dispatch play; sleep 3
state | grep -qE "PLAYING|state=3" || { state; fail "play asked twice did not play"; }
# A double tap on the left skips back, which the lock screen's bar follows; and that bar can be moved.
at() { session | grep -oE " position=[0-9]+" | head -1 | grep -oE "[0-9]+"; }
# (How far apart two taps land depends on the machine: tried a few times.)
for i in 1 2 3 4 5 6; do
  P0=$(at)
  if [ $((i % 2)) = 1 ]; then adb shell "input tap 180 430; input tap 180 430"; else adb shell "input tap 180 430 & sleep 0.1; input tap 180 430"; fi
  shot 19-skip; sleep 4; P1=$(at); echo "position $P0 -> $P1"
  [ -n "$P0" ] && [ -n "$P1" ] && [ "$P1" -lt "$P0" ] && break
done
[ -n "$P0" ] && [ -n "$P1" ] && [ "$P1" -lt "$P0" ] || fail "a double tap did not skip back"
[ $((P0 - P1)) -le 31000 ] || fail "a double tap skipped back more than once"
session | grep -qE "actions=[0-9]+" || fail "no actions for Android"
adb shell input keyevent KEYCODE_HOME; sleep 6; pinned || fail "no small window for the movie"
adb shell am start -W -n $ACT; sleep 4; press "Stop"; sleep 3; echo "ok: a movie"
adb logcat -d > "$OUT/logcat.txt"
if grep -E "AndroidRuntime: Process: $PKG" "$OUT/logcat.txt"; then fail "the app crashed"; fi
echo "all this-phone checks passed"
