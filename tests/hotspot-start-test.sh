#!/bin/sh
# Exercise the actual start wrapper without accessing radios, netfilter or root.
set -eu
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
export T
mkdir "$T/bin"
touch "$T/app.apk" "$T/sing-box"
chmod +x "$T/sing-box"
sed -e 's|^BASE=.*|BASE="$T"|' -e 's|^export PATH=.*|export PATH="$T/bin:/usr/bin:/bin"|' app/src/main/assets/hotspot-start.sh > "$T/start"
sh -n "$T/start"
cat > "$T/bin/dumpsys" <<'MOCK'
#!/bin/sh
[ "$1" = tethering ] || exit 1
case "$(cat "$T/link")" in
 error) exit 1;;
 wifi) echo 'wlan2 - TetheredState';;
 usb) echo 'rndis0 - TetheredState';;
 local) echo 'wlan2 - LocalHotspotState';;
 off) echo 'Tether state:';;
esac
MOCK
cat > "$T/bin/app_process" <<'MOCK'
#!/bin/sh
[ "$CLASSPATH" = "$T/app.apk" ] && [ "$2" = com.alsayed.proxy.HotspotPower ] || exit 1
echo "$3" >> "$T/calls"
case "$3" in
 start)
  [ -e "$T/ipv4" ] && [ -e "$T/ipv6" ] || exit 1
  [ ! -e "$T/deny" ] || exit 1
  if [ ! -e "$T/slow" ]; then echo wifi > "$T/link"; fi;;
 rollback) echo off > "$T/link";;
 *) exit 1;;
esac
MOCK
echo '#!/bin/sh
cat "$T/offload"' > "$T/bin/settings"
echo '#!/bin/sh
exit 0' > "$T/bin/sleep"
cat > "$T/bin/iptables" <<'MOCK'
#!/bin/sh
marker="$T/ipv4"
if [ "$(basename "$0")" = ip6tables ]; then
 marker="$T/ipv6"
 if [ -e "$T/guard-error" ]; then exit 1; fi
fi
case "$3" in
 -I) touch "$marker";;
 -D) rm "$marker";;
esac
exit 0
MOCK
cp "$T/bin/iptables" "$T/bin/ip6tables"
chmod +x "$T/bin/"*
cat > "$T/tool.sh" <<'MOCK'
[ "$*" = 'hs-start tun3' ] && [ "$(cat "$T/link")" = wifi ] || exit 1
cmp - "$T/policy" || exit 1
echo route >> "$T/calls"
[ ! -e "$T/fail" ]
MOCK
printf '1 vpn\n02:00:00:00:00:0A direct\n' > "$T/policy"
echo 1 > "$T/offload"
run() {
 echo "$1" > "$T/link"
 : > "$T/calls"
 rc=0
 sh -c "$(cat "$T/start")" hs-start "$T/app.apk" tun3 < "$T/policy" > "$T/result" || rc=$?
 [ "$rc" = "$2" ] && [ "$(paste -sd, "$T/calls")" = "$3" ] && [ ! -e "$T/ipv4" ] && [ ! -e "$T/ipv6" ] ||
  { echo "FAIL: state=$1 rc=$rc"; cat "$T/result" "$T/calls"; exit 1; }
}
run wifi 0 route
run off 0 start,route
for state in usb local error; do run "$state" 1 ''; done
touch "$T/fail"
run wifi 1 route
run off 1 start,route,rollback
rm "$T/fail"
touch "$T/slow"
run off 1 start,rollback
rm "$T/slow"
touch "$T/deny"
run off 1 start
grep -qx HS_AUTO_UNAVAILABLE "$T/result"
rm "$T/deny"
touch "$T/guard-error"
run off 1 ''
rm "$T/guard-error"
echo 0 > "$T/offload"
run off 1 ''
grep -qx HS_OFFLOAD "$T/result"
echo 'PASS: hotspot auto-start, guard ordering, earlier AP ownership, failures, timeout and rollback'
