#!/bin/sh
set -eu
BASE=$(mktemp -d)
trap 'rm -rf "$BASE"' EXIT
a=app/src/main/assets
sed -n '/^routing_values(){/,/^umask 077/p' "$a"/alsayed-install-*.sh | sed "s|/proc/net/|$BASE/|g" > "$BASE/lib"
. "$BASE/lib"
touch "$BASE/tcp" "$BASE/udp"
ip(){
 case "$*" in
  '-4 rule show') echo "$rules";;
  '-4 route show table all') echo "$routes";;
 esac
}
iptables(){ echo "$marks"; }
rules= routes= marks=
routing_load "$BASE"
[ "$PORT $TABLE $MARK" = '1536 2024 0x01000000' ]
save(){ echo "$1" | routing_save; }
reject(){ if save "$1"; then echo "Accepted invalid option: $1"; exit 1; fi; }
candidate='1666 2050 0x02000000'
save "$candidate"
routing_load "$BASE"
[ "$PORT $TABLE $MARK" = "$candidate" ]
for bad in '0 2050 0x02000000' '8787 2050 0x02000000' '1666 255 0x02000000' '1666 2050 0x03000000' '65536 2050 0x02000000'; do reject "$bad"; done
echo '1: 00000000:0682 0 0A' > "$BASE/tcp"
reject "$candidate"
: > "$BASE/tcp"
echo '1: 00000000:0682 0 07' > "$BASE/udp6"
reject "$candidate"
: > "$BASE/udp6"
rules='2050: from all lookup 8888'
reject "$candidate"
rules='2211: from all lookup 2050'
reject "$candidate"
rules='2211: from all fwmark 0x3000000/0x3000000 lookup 5555'
reject "$candidate"
rules=''
routes='local default dev lo table 2050'
reject "$candidate"
routes=''
marks='-A TEST -j MARK --set-xmark 0x2000000/0x2000000'
reject "$candidate"
marks=''
touch "$BASE/active"
reject '1536 2024 0x01000000'
[ "$(cat "$BASE/routing-options")" = "$candidate" ]
BIN=true
printf '%s\n' '  "type":"tproxy",' '  "listen_port":1536' '  "server_port":1536,' > "$BASE/cfg"
apply_port "$BASE/cfg"
grep -q '"listen_port":1666' "$BASE/cfg"
grep -q '"server_port":1536' "$BASE/cfg"
echo 'PASS: port, policy priority, table, mark overlap and active guard'
