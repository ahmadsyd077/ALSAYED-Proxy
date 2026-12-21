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
PORT=1536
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
assert rules.pop(0)==dict(port=53,action='hijack-dns')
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

rm "$BASE/active"
cp "$CFG.new" "$CFG"
for protocol in udp tcp tls https; do
 for resolver in google quad9 cloudflare custom; do
  choice="$resolver|$protocol|-|-|-|-"
  if [ "$resolver" = custom ]; then
   hostname=-; url=-
   case "$protocol" in tls|https) hostname=dns.example.org;; esac
   if [ "$protocol" = https ]; then url=/custom-query; fi
   choice="custom|$protocol|192.0.2.10|5353|$hostname|$url"
  fi
  dns_save "$choice"
  apply_dns "$CFG"
  python3 - "$CFG" "$protocol" "$resolver" <<'PY'
import sys,json
_,file,protocol,resolver=sys.argv
config=json.load(open(file))
s=config["dns"]["servers"][0]
assert s["type"]==protocol and s["detour"]=="proxy"
assert s["server_port"]==(5353 if resolver=="custom" else dict(https=443,tls=853,tcp=53,udp=53)[protocol])
assert ("tls" in s)==(protocol in ["https","tls"])
assert ("path" in s)==(protocol=="https")
if resolver=="custom":
 assert s["server"]=="192.0.2.10"
 if "tls" in s: assert s["tls"]==dict(enabled=True,server_name="dns.example.org")
 if "path" in s: assert s["path"]=="/custom-query"
assert config["outbounds"][0]["server"]=="8.8.8.8"
PY
 done
done
for bad in 'custom|tls|1.1.1.1|853||-' 'custom|udp|300.2.3.4|53|-|-' 'custom|tcp|1.1.1.1|65536|-|-' 'custom|https|1.1.1.1|443|dns.example|bad' 'custom|udp|1.1.1.1|0|-|-' 'google|evil|-|-|-|-'; do
 if dns_save "$bad"; then echo "unexpected acceptance: $bad"; exit 1; fi
done
[ "$(cat "$BASE/dns-provider")" = "$choice" ]
echo "PASS: 16 DNS combinations and invalid settings"

rm -f "$BASE/active" "$BASE/dns-provider"
printf '0|1\nreal|shop.example.org\nblock|example.org\nfresh|test.example\n' | dns_policy_save
apply_dns "$CFG"
apply_dns "$CFG"
python3 - "$CFG" <<'PY'
import json,sys
d=json.load(open(sys.argv[1]))['dns']
assert d['disable_cache'] and len(d['servers'])==2
assert d['servers'][1]['type']=='fakeip'
a,b,c,f=d['rules']
assert a['server']=='remote-dns' and b['action']=='reject' and c['disable_cache']
assert f['query_type']==['A'] and f['server']=='fake-ip'
PY
cp "$BASE/dns-policy" "$T/original-policy"
for bad in 'block|a..b' 'real|-oops.com' 'bad|x.org' 'block|a"b' 'fresh|*.invalid'; do
 if printf '1|0\n%s\n' "$bad" | dns_policy_save; then exit 1; fi
done
if printf '1|0\nblock|abc\nreal|abc\n' | dns_policy_save; then exit 1; fi
cmp "$BASE/dns-policy" "$T/original-policy"
echo '1|0' | dns_policy_save
apply_dns "$CFG"
python3 - "$CFG" <<'PY'
import json,sys
d=json.load(open(sys.argv[1]))['dns']
assert len(d['servers'])==1 and 'rules' not in d and 'disable_cache' not in d
PY
echo "PASS: DNS cache, FakeIP, ordered rules, invalid edits and reset"

options_read
[ "$options" = 010 ]
if options_save 222; then exit 1; fi
for transport in both tcp udp uot; do
 for bits in 000 001 010 011 100 101 110 111; do
  options_save "$bits"
  TEST_ONLY=2 change <<EOF >/dev/null
192.0.2.10:1080
EOF
  cp "$CFG.new" "$T/check"
  apply_options "$CFG.new"
  cmp "$CFG.new" "$T/check"
  python3 - "$CFG.new" "$bits" "$transport" <<'PY'
import json,sys
_,file,bits,mode=sys.argv
block,sniff,fast=map(int,bits)
c=json.load(open(file))
out=c['outbounds'][0]
assert out.get('tcp_fast_open',False)==fast
assert out.get('udp_over_tcp',False)==(mode=='uot')
rules=c['route']['rules']
assert rules.pop(0)==dict(port=53,action='hijack-dns')
if sniff:
 assert rules.pop(0)==dict(action='sniff')
elif block:
 assert rules.pop(0)==dict(network='udp',action='sniff',sniffer=['quic'])
if block: assert rules.pop(0)==dict(protocol='quic',action='reject')
if sniff: assert rules.pop(0)==dict(protocol='dns',action='hijack-dns')
assert rules==([dict(network={'tcp':'udp','udp':'tcp'}[mode],action='reject')] if mode in ['tcp','udp'] else [])
PY
 done
done
options_save 010
apply_options "$CFG.new"
! grep -q 'tcp_fast_open\|"protocol":"quic"' "$CFG.new"
touch "$BASE/active"
if options_save 111; then exit 1; fi
echo 'PASS: 32 transport and network option combinations, reset and active guard'
