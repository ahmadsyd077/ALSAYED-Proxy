#!/bin/sh
# Offline Android fixtures. Only mocked inventory and known-neighbour replies.
set -eu
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
export T
mkdir "$T/bin" "$T/tether-run"
sed -e 's|^BASE=.*|BASE="$T"|' -e 's|^export PATH=.*|export PATH="$T/bin:/usr/bin:/bin"|' \
 app/src/main/assets/hotspot-read.sh > "$T/read"
echo 'wlan2 0x40000000 9696' > "$T/tether-run/context"
cat > "$T/tool.sh" <<'MOCK'
[ "$1" = hs-read ] || exit 1
cat "$T/snapshot"
MOCK
cat > "$T/bin/iw" <<'MOCK'
#!/bin/sh
[ "$*" = "dev wlan2 station dump" ] || exit 2
cat "$T/stations" 2>/dev/null
MOCK
cat > "$T/bin/dumpsys" <<'MOCK'
#!/bin/sh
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
[ "$*" = "arping -I wlan2 -c 1 -w 1 $8" ] || exit 2
case "$8" in
 192.168.1.2) echo 'Unicast reply from 192.168.1.2 [02:00:00:00:00:0a] 1.03ms';;
 192.168.1.3) echo 'Unicast reply from 192.168.1.3 [02:00:00:00:00:0d] 1.10ms';;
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
run 0
printf 'Station %s (on wlan2)\n' "$a" '02:00:00:00:00:0d' > "$T/stations"
run 2
grep -Fxq "CLIENT $a 120 230" "$T/result"
grep -Fxq "CLIENT 02:00:00:00:00:0D - -" "$T/result"
echo 'PASS: two live clients, stale third, disconnect, empty AP, saved rules and reconnect'
rm "$T/stations"
printf '192.168.1.2 lladdr %s STALE\n192.168.1.3 lladdr %s STALE\n192.168.1.4 lladdr %s REACHABLE\n' "$a" "$b" "$c" > "$T/neigh"
run 1
grep -Fxq "CLIENT $a 120 230" "$T/result"
echo 'PASS: idle neighbour confirmed, reassigned IP and disconnected cached neighbour excluded'
rm "$T/bin/busybox"
run 1
grep -Fxq "CLIENT $c - -" "$T/result"
sed -i 's/HS_ON/HS_OFF/' "$T/snapshot"
echo 'wlan2 - TetheredState' > "$T/links"
run 1
: > "$T/links"
run 0
sed -i 's/HS_OFF/HS_CHANGED/' "$T/snapshot"
run 0
echo 'PASS: missing applet, routing off, hotspot disabled and interface changed'
