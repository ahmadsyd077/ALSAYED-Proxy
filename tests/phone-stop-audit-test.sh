#!/bin/sh
# Actual explicit-stop postcondition, with synthetic read-only firewall and route snapshots.
set -eu
BASE=$(mktemp -d)
trap 'rm -rf "$BASE"' EXIT
installer=app/src/main/assets/alsayed-install-v4.2.3-arm64.sh
sed -n '/^stop(){/,/^start(){/p' "$installer" | sed '$d' > "$BASE/lib"
sed -n '/^phone_cleanup_verify(){/,/^switch_profile(){/p' "$installer" | sed '$d' >> "$BASE/lib"
sh -n "$BASE/lib"
. "$BASE/lib"
TABLE=2024
MARK=0x01000000
# No real iptables or ip command is permitted.
firewall(){
 family=$1; shift
 [ "$#" = 3 ] && [ "$1" = -t ] && [ "$3" = -S ] || { echo unexpected >> "$BASE/mutations"; return 1; }
 [ ! -e "$BASE/fail-$family-$2" ] || return 1
 cat "$BASE/$family-$2"
}
iptables(){ firewall v4 "$@"; }
ip6tables(){ firewall v6 "$@"; }
ip(){
 case "$*" in
 '-4 rule show') [ ! -e "$BASE/fail-rules" ] && cat "$BASE/rules";;
 '-4 route show table all') [ ! -e "$BASE/fail-routes" ] && cat "$BASE/routes";;
 *) echo unexpected >> "$BASE/mutations"; return 1;;
 esac
}
reset(){
 for table in v4-mangle v4-filter v6-filter; do
  printf '%s\n' '-P OUTPUT ACCEPT' > "$BASE/$table"
 done
 printf '%s\n' '0: from all lookup local' '9696: from all fwmark 0x40000000/0x40000000 lookup 9696' > "$BASE/rules"
 printf '%s\n' 'local default dev lo table 9696 scope host' > "$BASE/routes"
 # A separate hotspot and unrelated app rules must survive and not count as phone residue.
 printf '%s\n' '-N ASH_ROUTE' '-A PREROUTING -i wlan2 -j ASH_ROUTE' '-N OTHER' >> "$BASE/v4-mangle"
 printf '%s\n' '-N ASH_GUARD' '-A FORWARD -i wlan2 -j ASH_GUARD' >> "$BASE/v4-filter"
 rm -f "$BASE"/fail-* "$BASE/active" "$BASE/pid" "$BASE/transition"
}
ok(){
 explicit_stop > "$BASE/result"
 grep -qx STOP_CLEANUP_OK "$BASE/result"
 ! grep -q 'STOP_CLEANUP_\(INCOMPLETE\|UNVERIFIED\)' "$BASE/result"
}
bad(){
 if explicit_stop > "$BASE/result"; then echo "False success: $1"; exit 1; fi
 grep -Fxq "$1" "$BASE/result" || { cat "$BASE/result"; exit 1; }
 ! grep -qx STOP_CLEANUP_OK "$BASE/result"
}
reset; ok
printf '%s\n' '-N ASPT_OUT_SEL' >> "$BASE/v4-mangle"
bad 'STOP_CLEANUP_INCOMPLETE iptables-mangle-chains'
reset
printf '%s\n' '-A OUTPUT -j ASPT_KILL' >> "$BASE/v4-filter"
bad 'STOP_CLEANUP_INCOMPLETE iptables-filter-chains'
reset
printf '%s\n' '-N ASPT_SW_FORWARD' >> "$BASE/v6-filter"
bad 'STOP_CLEANUP_INCOMPLETE ip6tables-filter-chains'
reset
printf '%s\n' '-A POSTROUTING ! -o lo -m mark --mark 0x1000000/0x1000000 -j DROP' >> "$BASE/v4-mangle"
bad 'STOP_CLEANUP_INCOMPLETE iptables-mangle-mark-drop'
reset
printf '%s\n' '2024: from all fwmark 0x01000000/0x1000000 lookup 2024' >> "$BASE/rules"
bad 'STOP_CLEANUP_INCOMPLETE policy-rule'
reset
printf '%s\n' 'local 0.0.0.0/0 dev lo table 2024 scope host' >> "$BASE/routes"
bad 'STOP_CLEANUP_INCOMPLETE local-route'
reset
touch "$BASE/pid"
bad 'STOP_CLEANUP_INCOMPLETE runtime'
reset
touch "$BASE/fail-v6-filter"
bad 'STOP_CLEANUP_UNVERIFIED ip6tables-filter'
reset
: > "$BASE/v4-filter"
bad 'STOP_CLEANUP_UNVERIFIED iptables-filter'
reset
touch "$BASE/fail-rules"
bad 'STOP_CLEANUP_UNVERIFIED policy-rule'
reset
touch "$BASE/fail-routes"
bad 'STOP_CLEANUP_UNVERIFIED local-route'
reset
TABLE=2050 MARK=0x02000000
printf '%s\n' '2050: from all fwmark 0x2000000/0x2000000 table 2050' >> "$BASE/rules"
bad 'STOP_CLEANUP_INCOMPLETE policy-rule'
reset
printf '%s\n' '-A POSTROUTING ! -o lo -m mark --mark 0x1000000/0x1000000 -j DROP' >> "$BASE/v4-mangle"
ok
# Simulate a failed first stop while a transition guard is still owned.
stop(){ return 1; }
transition_stop(){ echo unexpected >> "$BASE/mutations"; return 1; }
touch "$BASE/active" "$BASE/transition"
bad 'STOP_CLEANUP_INCOMPLETE runtime'
[ -e "$BASE/transition" ] && [ ! -e "$BASE/mutations" ]
echo 'PASS: verified phone stop, residual chains/rule/route/mark, unreadable state, custom routing and independent hotspot isolation'
