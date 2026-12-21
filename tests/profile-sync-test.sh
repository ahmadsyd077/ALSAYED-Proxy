#!/bin/sh
# Exercise the APK bridge against isolated fixtures, including the real lock wrapper.
set -eu
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
mkdir "$T/profiles" "$T/bin"
touch "$T/tool.sh"
printf '#!/bin/sh\necho 0\n' > "$T/bin/id"
printf '#!/bin/sh\nexec "$@"\n' > "$T/bin/busybox"
chmod +x "$T/bin/"*
export PATH="$T/bin:$PATH"
sed "s|^B=/data/adb/alsayed-proxy$|B=$T|;s|/system/bin/sh|/bin/sh|g" app/src/main/assets/profile-bridge.sh > "$T/bridge"
a=aaaaaaaaaaaaaaaaaaaaaaaa
b=bbbbbbbbbbbbbbbbbbbbbbbb
c=cccccccccccccccccccccccc
p="$T/profiles"
printf 'NJ\n192.0.2.1:1080:demo:pass:word\nuot\n' > "$p/$a.profile"
echo "1 $a" > "$T/tether-policy"
sh "$T/bridge" shared-read > "$T/result"
grep -qx FRESH "$T/result"
grep -qx "BOUND|$a" "$T/result"
grep -qx "ROW|$a|uot|NJ|192.0.2.1:1080:demo:pass:word" "$T/result"
apply(){ printf '%b' "$1" | sh "$T/bridge" shared-apply > "$T/result"; }
reject(){ if apply "$1"; then echo "Unexpected write"; exit 1; fi; }
new="NEW|$b|Other|192.0.2.2:8000\n"
edit="EDIT|$a|NJ|192.0.2.1:1080:demo:pass:word|Edited NJ|192.0.2.1:1080:demo:new:secret\n"
del="DEL|$a|NJ|192.0.2.1:1080:demo:pass:word\n"
reject "$new"
reject "$new$del""END_SYNC\n"
reject "NEW|../bad|Invalid|192.0.2.1:1234\nEND_SYNC\n"
reject "NEW|$c|Invalid|999.0.2.1:80\nEND_SYNC\n"
mkdir "$T/tether-run"
reject "$edit""END_SYNC\n"
rmdir "$T/tether-run"
[ ! -e "$p/$b.profile" ]
apply "$new$edit""END_SYNC\n"
grep -qx END_SHARED "$T/result"
if grep -qx FRESH "$T/result"; then exit 1; fi
grep -qx "ROW|$a|uot|Edited NJ|192.0.2.1:1080:demo:new:secret" "$T/result"
grep -qx "ROW|$b|both|Other|192.0.2.2:8000" "$T/result"
[ "$(stat -c %a "$p/$b.profile")" = 600 ]
reject "$edit""END_SYNC\n"
remove="DEL|$b|Other|192.0.2.2:8000\nEND_SYNC\n"
touch "$T/active"
reject "$remove"
rm "$T/active"
apply "$remove"
[ ! -e "$p/$b.profile" ]
[ -f "$p/$a.profile" ]
grep -qx "1 $a" "$T/tether-policy"
[ -z "$(find "$p" -name '.sync.*')" ]
echo 'PASS: staged sync, original IDs and transport, auth, stale edits, active and assigned guards'

printf 'Extra\n192.0.2.4:01080:demo:0123\n\nboth\n' | sh "$T/bridge" save > /dev/null
sh "$T/bridge" shared-read > "$T/result"
grep -q '|Extra|192.0.2.4:1080:demo:0123$' "$T/result"
printf 'Old\n192.0.2.3:001234:demo:001\nuot\n' > "$p/$c.profile"
sh "$T/bridge" shared-read > "$T/result"
grep -qx "ROW|$c|uot|Old|192.0.2.3:1234:demo:001" "$T/result"
apply "EDIT|$c|Old|192.0.2.3:1234:demo:001|Renamed|192.0.2.3:1234:demo:001\nEND_SYNC\n"
grep -qx "ROW|$c|uot|Renamed|192.0.2.3:1234:demo:001" "$T/result"
echo 'PASS: padded ports in saved and existing profiles normalize without changing auth or transport'
