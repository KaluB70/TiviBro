#!/usr/bin/env bash
# A login that allows one connection, on this phone and a TV at once, on an emulator after this-phone-tv.sh (a TV named
# SHIELD paired, This phone added).  The TV is tests/mock/other_tv.js, with a real stream from a provider that answers a
# second one with 458 (MOCK_ONE_REQUEST, port 8087).  Asked before the TV is stopped; the provider never refuses the
# phone; a TV started with its remote takes over; coming back to the app doesn't take the stream from it.
#   bash tests/android/one-connection.sh <out dir> <the provider's log> <the TV's log>
set -uo pipefail
OUT=$1; PROV=$2; TVLOG=$3; PKG=${PKG:-app.tivibro.phone.debug}; ACT=$PKG/app.tivibro.phone.MainActivity; FLAG=/tmp/tv-on
. "$(dirname "$0")/lib.sh"
refused() { grep -c refused "$PROV"; }
tv_plays() { for i in $(seq 1 "${1:-15}"); do [ -f $FLAG ] && [ "$(grep -E "^tv: (playing|refused|stopped)" "$TVLOG" | tail -1)" = "tv: playing" ] && return 0; sleep 1; done; return 1; }
small() { moving 0.05 0.12 0.95 0.30; }
adb logcat -c; rm -f $FLAG
adb shell am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'http://10.0.2.2:8087/get.php?username=demo\&password=demo\&type=m3u_plus'" -n $ACT
await "Add to the TV" || fail "no Add a playlist"
tap "This phone"; sleep 1; shot one-0-add
tap "Add to the TV"; await "Done" 90 || fail "the playlist was not added"
tap "Done"; sleep 4; shot one-1-home
[ -n "$(find_text "Channels")" ] || { adb shell input swipe 950 1500 100 1500 200; sleep 3; }
tap "Channels"; sleep 8; shot one-2-channels; find_text x >/dev/null
CH=$(grep -E "Nova News|Metro Report|Global Desk|Capitol Wire" "$OUT/ui.xml.txt" | head -1); [ -n "$CH" ] || fail "no channels on the list"
touch $FLAG; tv_plays || fail "the TV stand-in does not play"
tap "$CH"; await "Stop SHIELD?" 20 || fail "not asked before the TV is stopped"
shot one-3-ask; tap "Cancel"; sleep 5
tv_plays 1 || fail "Cancel stopped the TV"
small && fail "Cancel, and it plays all the same"
echo "ok: asked first, and Cancel leaves the TV playing"
tap "$CH"; tap "Stop and play"
picture 0.05 0.12 0.95 0.30 || fail "no picture after Stop and play"
shot one-4-plays; [ ! -f $FLAG ] || fail "the TV still plays"
grep "tv: stopped for" "$TVLOG" | tail -1
[ "$(refused)" = 0 ] || fail "the provider refused a stream ($(refused) times)"
echo "ok: the TV let go first, never refused"
sleep 6; small || fail "the phone stopped by itself"
touch $FLAG; tv_plays 25 || fail "a TV started with its remote did not get the stream"
sleep 3; shot one-5-yielded; small && fail "the phone plays beside the TV"
echo "ok: a TV started with its remote takes over (refused $(refused) times meanwhile)"
# Paused and left on the phone, then the TV: opening the app again leaves the TV playing.
rm -f $FLAG; sleep 4; tap "$CH"; picture 0.05 0.12 0.95 0.30 || fail "no picture with the TV off"
press "Pause"; sleep 2; adb shell input keyevent KEYCODE_HOME; sleep 5
touch $FLAG; tv_plays 25 || fail "the TV did not get the stream from a phone left paused"
adb shell am start -W -n $ACT; sleep 12; shot one-6-back
tv_plays 1 || fail "opening the app took the stream from the TV"
small && fail "the phone went on playing beside the TV"
echo "ok: coming back leaves the TV playing"
rm -f $FLAG; adb logcat -d > "$OUT/logcat-one.txt"
grep -E "AndroidRuntime: Process: $PKG" "$OUT/logcat-one.txt" && fail "the app crashed"
echo "all one connection checks passed"
