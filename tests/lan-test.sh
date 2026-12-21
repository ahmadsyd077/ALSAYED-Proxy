#!/bin/sh
set -eu
BASE=$(mktemp -d)
trap 'rm -rf "$BASE"' EXIT
sed -n '/^lan_read(){/,/^guard_start(){/p' app/src/main/assets/alsayed-install-*.sh | sed '$d' > "$BASE/lib"
. "$BASE/lib"
ip(){
 cat <<'EOF'
192.168.1.0/24 dev wlan0 table wlan0 proto kernel scope link src 192.168.1.5
192.168.1.0/24 dev wlan0 proto kernel scope link src 192.168.1.5
10.2.0.0/16 dev eth0 proto kernel scope link src 10.2.0.5
172.16.2.0/24 dev wlan1 proto kernel scope link src 172.16.2.4
192.168.0.0/15 dev wlan0 proto kernel scope link src 192.168.1.5
10.3.0.0/16 dev wlan0 proto kernel scope link src 10.4.0.1
10.0.0.0/8 dev rmnet_data2 proto kernel scope link src 10.0.0.2
192.168.43.0/24 dev ap0 proto kernel scope link src 192.168.43.1
8.8.8.0/24 dev wlan0 proto kernel scope link src 8.8.8.2
172.32.1.0/24 dev eth0 proto kernel scope link src 172.32.1.2
10.1.0.0/16 via 10.2.0.1 dev eth0 proto kernel scope link src 10.1.0.4
EOF
}
iptables(){ echo "$*" >> "$BASE/log"; }
lan_load
lan_rules filter ASPT_KILL
[ ! -e "$BASE/log" ]
lan_save on
lan_load
lan_rules filter ASPT_KILL
lan_rules mangle ASPT_OUT
[ "$(wc -l < "$BASE/log")" -eq 12 ]
[ "$(grep -c '! --dports 53,853 -j RETURN' "$BASE/log")" -eq 12 ]
grep -q 'ASPT_OUT -o wlan0 -s 192.168.1.5 -d 192.168.1.0/24 -p tcp' "$BASE/log"
grep -q 'ASPT_KILL -o eth0 -s 10.2.0.5 -d 10.2.0.0/16 -p udp' "$BASE/log"
touch "$BASE/active"
if lan_save off; then exit 1; fi
rm "$BASE/active"
if lan_save invalid; then exit 1; fi
lan_save off
lan_load
[ -z "$LAN_ROUTES" ]
echo 'PASS: default off, scoped private LANs, DNS exceptions and persistence'
