#!/bin/sh
set -eu
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
A=app/src/main/assets
mkdir -p "$T/bin" "$T/profiles"
printf '#!/bin/sh\necho 0\n' > "$T/bin/id"
chmod +x "$T/bin/id"
export PATH="$T/bin:$PATH"
sed "s|^B=/data/adb/alsayed-proxy$|B=$T|" "$A/profile-bridge.sh" > "$T/bridge"
id=123456789012345678901234
printf 'demo\n192.0.2.1:1080\n' > "$T/profiles/$id.profile"
touch "$T/tool.sh"
sh "$T/bridge" list-modes | grep -q '|both$'
printf 'demo\n192.0.2.1:1080\n\nuot\n' | sh "$T/bridge" save "$id"
sh "$T/bridge" list-modes | grep -q '|uot$'
if sh "$T/bridge" connect "$id"; then exit 1; fi
printf '# switch test\ncase "$1" in\n switch-transport) echo "$2";;\nesac\n' > "$T/tool.sh"
sh "$T/bridge" connect "$id" | grep -qx uot
if printf 'demo\n192.0.2.1:1080\n\nbad\n' | sh "$T/bridge" save "$id"; then exit 1; fi
sh "$T/bridge" export-link "$id" | grep -qx END_PROFILE
sed -n '/^dns_provider(){/,/^policy_load(){/p' "$A"/alsayed-install-*.sh | sed '$d' > "$T/functions"
. "$T/functions"
requirements(){ :; }
install_engine(){ :; }
BASE="$T"
CFG="$T/config"
BIN=true
timeout(){ case "$*" in *stun*) [ "$stun" = ok ];; *) return 0;; esac; }
stun=ok
for transport in both tcp udp uot; do
 TEST_ONLY=2 change <<EOF
192.0.2.1:1080
EOF
 python3 - "$CFG.new" "$transport" <<'PY'
import json, sys
c=json.load(open(sys.argv[1]))
mode=sys.argv[2]
rules=c["route"]["rules"]
assert rules[1]["action"]=="hijack-dns"
assert rules[2:]==([{"network":{"tcp":"udp","udp":"tcp"}[mode],"action":"reject"}] if mode in ("tcp","udp") else [])
assert c["outbounds"][0].get("udp_over_tcp",False) is (mode=="uot")
PY
done
stun=fail
if TEST_ONLY=2 change <<EOF
192.0.2.1:1080
EOF
then exit 1; fi
[ ! -f "$CFG.new" ]
echo "PASS: transport persistence, compatibility, JSON and failed UDP check"

stun=ok
transport=both
for choice in cloudflare quad9 google; do
 dns_save "$choice"
 TEST_ONLY=2 change <<EOF
8.8.8.8:1080
EOF
 python3 - "$CFG.new" "$choice" <<'PY'
import sys,json
c=json.load(open(sys.argv[1]))
d=c['dns']['servers'][0]
assert (d['server'],d['tls']['server_name'])==dict(google=('8.8.8.8','dns.google'),cloudflare=('1.1.1.1','cloudflare-dns.com'),quad9=('9.9.9.9','dns.quad9.net'))[sys.argv[2]]
assert d['detour']=='proxy' and c['outbounds'][0]['server']=='8.8.8.8'
PY
done
if dns_save invalid; then exit 1; fi
touch "$BASE/active"
if dns_save quad9; then exit 1; fi
[ "$(cat "$BASE/dns-provider")" = google ]
echo "PASS: DNS choices, outbound isolation and active guard"
