#!/bin/sh
# Offline Android fixtures. Only mocked inventory and known-neighbour replies.
set -eu
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
export T
mkdir "$T/bin" "$T/tether-run"
sed -e 's|^BASE=.*|BASE="$T"|' -e 's|/sys/class/net/|$T/sys/|g' -e 's|^export PATH=.*|export PATH="$T/bin:/usr/bin:/bin"|' \
 app/src/main/assets/hotspot-read.sh > "$T/read"
echo 'wlan2 0x40000000 9696' > "$T/tether-run/context"
cat > "$T/tool.sh" <<'MOCK'
[ "$1" = hs-read ] || exit 1
cat "$T/snapshot"
MOCK
cat > "$T/bin/iw" <<'MOCK'
#!/bin/sh
case "$2" in
 ap0|ap1) cat "$T/$2"; exit;;
esac
[ "$*" = "dev wlan2 station dump" ] || exit 2
cat "$T/stations" 2>/dev/null
MOCK
cat > "$T/bin/dumpsys" <<'MOCK'
#!/bin/sh
if [ "$1" = wifi ]; then cat "$T/wifi"; exit; fi
[ "$1" = tethering ] || exit 2
cat "$T/links"
MOCK
cat > "$T/bin/ip" <<'MOCK'
#!/bin/sh
[ "$*" = "-4 neigh show dev wlan2" ] || exit 2
cat "$T/neigh"
MOCK
cat > "$T/bin/busybox" <<'MOCK'
#!/bin/sh
if [ "$1" = --list ]; then echo arping; exit 0; fi
[ "$*" = "arping -I wlan2 -f -c 2 -w 2 $9" ] || exit 2
case "$9" in
 192.168.1.2) echo 'Unicast reply from 192.168.1.2 [02:00:00:00:00:0a] 1.03ms';;
 192.168.1.3) if [ -f "$T/replyb" ]; then echo 'Unicast reply from 192.168.1.3 [02:00:00:00:00:0b] 1.10ms'; else echo 'Unicast reply from 192.168.1.3 [02:00:00:00:00:0d] 1.10ms'; fi;;
 *) echo 'Received 0 response(s)'; exit 1;;
esac
MOCK
chmod +x "$T/bin/"*
a=02:00:00:00:00:0A
b=02:00:00:00:00:0B
c=02:00:00:00:00:0C
cat > "$T/snapshot" <<EOF
HS_V1
HS_VPN_SUPPORTED
RULE 1 block
RULE $a vpn
RULE $b direct
HS_ON
CLIENT $a 120 230
CLIENT $b 10 99
CLIENT $c - -
EOF
run(){
 sh -s < "$T/read" > "$T/result"
 grep -Fxq "HS_END" "$T/result"
 grep -Fxq "RULE $a vpn" "$T/result"
 grep -Fxq "RULE $b direct" "$T/result"
 grep -Fxq 'HS_VPN_SUPPORTED' "$T/result"
 [ "$(awk '$1=="CLIENT"{n++}END{print n+0}' "$T/result")" = "$1" ] || { cat "$T/result"; exit 1; }
}
printf 'Station %s (on wlan2)\n' "$a" "$a" "$b" 'ff:ff:ff:ff:ff:ff' > "$T/stations"
run 2
grep -Fxq "CLIENT $a 120 230" "$T/result"
grep -Fxq "CLIENT $b 10 99" "$T/result"
echo "Station $b (on wlan2)" > "$T/stations"
run 1
grep -Fxq "CLIENT $b 10 99" "$T/result"
: > "$T/stations"
run 3
# Build 78 keeps these neighbours visible when this ROM exposes no stations.
grep -Fxq "HS_SOURCE core" "$T/result"
printf 'Station %s (on wlan2)\n' "$a" '02:00:00:00:00:0d' > "$T/stations"
run 2
grep -Fxq "CLIENT $a 120 230" "$T/result"
grep -Fxq "CLIENT 02:00:00:00:00:0D - -" "$T/result"
echo 'PASS: two live clients, stale third, disconnect, empty AP, saved rules and reconnect'
grep -Fxq "HS_SOURCE station" "$T/result"
printf 'Station %s (on wlan2)\n\tassociated: no\nStation %s (on wlan2)\n\tassociated: yes\n' "$a" "$b" > "$T/stations"
run 1
grep -Fxq "CLIENT $b 10 99" "$T/result"
cat > "$T/wifi" <<EOF
Dump of SoftApManager id=7
mApInterfaceName: wlan2
mIfaceIsUp: false
getConnectedClientList().size(): 22
Dump of SoftApManager id=8
mApInterfaceName: wlan2
mIfaceIsUp: true
mCurrentSoftApConfiguration: secret-hotspot
getConnectedClientList().size(): 2
Dump of SoftApManager id=9
mApInterfaceName: wlan3
mIfaceIsUp: true
getConnectedClientList().size(): 9
EOF
export HS_COMPARE=1
run 1
unset HS_COMPARE
grep -Fxq 'HS_ANDROID 2' "$T/result"
if grep -q 'secret-hotspot' "$T/result"; then exit 1; fi
run 1
if grep -q HS_ANDROID "$T/result"; then exit 1; fi
echo 'PASS: disconnected station and on-demand Android count scoped to live AP'
mkdir -p "$T/sys/wlan2/brif/ap0" "$T/sys/wlan2/brif/ap1"
echo "Station $b (on ap0)" > "$T/ap0"
printf 'Station %s (on ap1)\n' "$b" "$c" > "$T/ap1"
run 2
grep -Fxq "CLIENT $c - -" "$T/result"
rm -r "$T/sys"
echo 'PASS: bridged AP deduplicates a station across bands'
rm "$T/stations"
printf '192.168.1.2 lladdr %s STALE\n192.168.1.3 lladdr %s STALE\n192.168.1.4 lladdr %s REACHABLE\n' "$a" "$b" "$c" > "$T/neigh"
run 3
grep -Fxq "CLIENT $a 120 230" "$T/result"
echo 'PASS: build-78 neighbour inventory survives missing station access'
grep -Fxq "HS_SOURCE core" "$T/result"
echo 'driver unavailable' > "$T/stations"
run 3
grep -Fxq "HS_SOURCE core" "$T/result"
touch "$T/replyb"
run 2
grep -Fxq "HS_SOURCE arp" "$T/result"
rm "$T/replyb"
rm "$T/stations"
rm "$T/bin/busybox"
printf '192.168.1.5 lladdr %s REACHABLE router\n192.168.1.6 lladdr %s FAILED\n' "$c" "$b" >> "$T/neigh"
run 3
grep -Fxq "CLIENT $c - -" "$T/result"
sed -i 's/HS_ON/HS_OFF/' "$T/snapshot"
echo 'wlan2 - TetheredState' > "$T/links"
run 3
grep -Fxq "HS_SOURCE core" "$T/result"
echo 'Tether state:' > "$T/links"
run 0
sed -i 's/HS_OFF/HS_CHANGED/' "$T/snapshot"
run 0
echo 'PASS: missing applet, routing off, hotspot disabled and interface changed'
printf 'rndis0 - TetheredState\nwlan2 - TetheredState\n' > "$T/links"
echo "Station $a (on wlan2)" > "$T/stations"
run 1
grep -Fxq "CLIENT $a - -" "$T/result"
sed -i 's/HS_CHANGED/HS_REPAIR/' "$T/snapshot"
run 1
echo 'Dump timeout' > "$T/links"
if sh -s < "$T/read" > "$T/result" || grep -q HS_END "$T/result"; then exit 1; fi
echo 'wlan2 - TetheredState' > "$T/links"
rm "$T/stations" "$T/neigh"
run 3
grep -Fxq "HS_SOURCE core" "$T/result"
sed '/^CLIENT /d' "$T/snapshot" > "$T/empty"
mv "$T/empty" "$T/snapshot"
if sh -s < "$T/read" > "$T/result" || grep -q HS_END "$T/result"; then exit 1; fi
echo 'PASS: USB and AP together, changed and repair states, failed reads distinct from zero'
cat >> "$T/snapshot" <<EOF
CLIENT $a 120 230
CLIENT $b 10 99
CLIENT $c - -
EOF

sed -i 's/HS_REPAIR/HS_ON/' "$T/snapshot"
printf '192.168.1.4 lladdr %s REACHABLE\n' "$a" > "$T/neigh"
: > "$T/stations"
run 3
grep -Fxq "HS_TOTAL 2" "$T/result"
grep -Fxq "HS_SOURCE core" "$T/result"
rm "$T/stations"
sed -i 's/size(): 2$/size(): 0/' "$T/wifi"
run 0
grep -Fxq "HS_TOTAL 0" "$T/result"
sed -i 's/size(): 0$/size(): 1/' "$T/wifi"
run 3
grep -Fxq "CLIENT $a 120 230" "$T/result"
printf '192.168.1.5 lladdr %s REACHABLE\n' "$b" >> "$T/neigh"
run 3
grep -Fxq "HS_TOTAL 1" "$T/result"
echo 'PASS: Android count remains diagnostic when MAC identity is ambiguous'
sh tests/hotspot-start-test.sh
