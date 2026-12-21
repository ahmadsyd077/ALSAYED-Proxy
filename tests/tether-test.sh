#!/bin/sh
# Offline policy/config fixtures. No network or host firewall mutations.
set -e
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
installer=app/src/main/assets/alsayed-install-v4.2.3-arm64.sh
sed -n '/^# Alsayed Proxy Tool/,/^ASPT_PAYLOAD_0$/p' "$installer" | sed '$d' > "$T/tool"
sh -n "$T/tool"
sed -n '/^dns_provider(){/,/^policy_load(){/p' "$T/tool" | sed '$d' > "$T/lib"
sed -n '/^HS=\$BASE\/tether-run/,/^# Only read-only status/p' "$T/tool" >> "$T/lib"
BASE=$T
BIN=true
mkdir "$T/profiles" "$T/tether-run"
. "$T/lib"
requirements(){ :; }
install_engine(){ :; }
a=1234567890abcdef12345678
b=abcde123451234567890abcd
printf 'one\n192.0.2.1:1080:user:pass\ntcp\n' > "$T/profiles/$a.profile"
printf 'two\n192.0.2.2:1081\nuot\n' > "$T/profiles/$b.profile"
printf '1 %s\n02:00:00:11:22:33 %s\n02:00:00:11:22:44 block\n02:00:00:11:22:55 direct\n' "$a" "$b" > "$HP"
hs_validate "$HP"
for bad in '1 ../../config.json' '0 invalid' '3 direct' '1 000000000000000000000000' '1 block\n01:00:00:00:00:01 direct' '1 block\n02:00:11:22:33:44 direct\n02:00:11:22:33:44 block'; do
 printf '%b\n' "$bad" > "$T/bad"
 if hs_validate "$T/bad"; then echo "Accepted $bad"; exit 1; fi
done
touch "$BASE/active"
echo unchanged > "$BASE/config.json"
echo 'google|tls|-|-|-|-' > "$BASE/dns-provider"
echo '1|1' > "$BASE/dns-policy"
(hs_render "$a" 26100)
(hs_render "$b" 26101)
(hs_render direct 26102)
grep -Fx unchanged "$BASE/config.json"
python3 - "$HS" "$a" "$b" <<'PY'
import json,sys,pathlib
root=pathlib.Path(sys.argv[1])
for i,name in enumerate([*sys.argv[2:],"direct"]):
 c=json.loads((root/(name+".json")).read_text())
 assert c["inbounds"][0]["listen_port"]==26100+i
 assert c["inbounds"][0]["listen"]=="127.0.0.1"
 dns=c["dns"]["servers"]
 assert dns[0]["server"]=="8.8.8.8" and dns[0]["type"]=="tls" and dns[1]["type"]=="fakeip"
 assert c["route"]["rules"][0]==dict(port=53,action="hijack-dns")
 out=c["outbounds"][0]
 if i==2:
  assert "detour" not in dns[0] and out==dict(type="direct",tag="proxy")
 else:
  assert dns[0]["detour"]=="proxy" and out["server"]=="192.0.2."+str(i+1)
  assert out.get("udp_over_tcp",False)==(i==1)
  assert ("password" in out and out["password"]=="pass")== (i==0)
PY
rm "$BASE/dns-provider" "$BASE/dns-policy"
(hs_render direct 26103)
python3 -m json.tool "$HS/direct.json" >/dev/null
iptables(){ echo "$*" >> "$T/rules"; }
HM=0x40000000
HI=wlan2
printf '%s 26100\n%s 26101\ndirect 26102\n' "$a" "$b" > "$HS/engines"
cp "$HS/engines" "$HS/ports"
hs_rules
grep -F '02:00:00:11:22:33 -p tcp -j TPROXY --on-ip 127.0.0.1 --on-port 26101' "$T/rules"
grep -F '02:00:00:11:22:44 -j DROP' "$T/rules"
grep -F '02:00:00:11:22:55 -p udp -j TPROXY --on-ip 127.0.0.1 --on-port 26102' "$T/rules"
tail -3 "$T/rules" | grep -F -- '--on-port 26100'
hs_alive(){ [ "$1" != "$b" ]; }
hs_hold(){ :; }
hs_unhook(){ :; }
touch "$HS/failed"
: > "$T/rules"
hs_update_ports
if grep -q "$b" "$HS/ports"; then exit 1; fi
grep -F '02:00:00:11:22:33 -j DROP' "$T/rules"
grep -Fx "$a 26100" "$HS/ports"
sed -i '1s/^1 /0 /' "$HP"
hs_update_ports
grep -Fx "$b 26102" "$HS/ports"
ip(){ printf '192.168.1.21 lladdr 02:11:aa:bb:cc:dd REACHABLE\n192.168.1.23 lladdr 02:11:22:33:44:55 FAILED\n'; }
[ "$(hs_devices wlan2)" = "02:11:AA:BB:CC:DD 192.168.1.21" ]
echo 'PASS: independent engines, central DNS, MAC rules, isolation and fallback'

# Exercise the real lifecycle against a simulated Android shell, never the runner firewall.
(
 . "$T/lib"
 rm -rf "$HS"
 mkdir "$BASE/bin"
 printf '#!/bin/sh\nexit 0\n' > "$BASE/bin/busybox"
 chmod 700 "$BASE/bin/busybox"
 BIN="$BASE/bin/busybox"
 TABLE=2024
 PORT=1536
 MARK=0x01000000
 routing_conflicts(){ :; }
 hs_interfaces(){ echo wlan2; }
 settings(){ echo 1; }
 ip(){
  case "$*" in
   '-4 rule show') echo '9696: from all fwmark 0x40000000/0x40000000 lookup 9696';;
   '-4 route show table 9696') echo 'local default dev lo';;
   '-4 neigh show dev wlan2') echo '192.168.44.9 lladdr 02:00:00:11:22:33 REACHABLE';;
   *) echo "$*" >> "$T/ip.calls";;
  esac
 }
 iptables(){
  echo "$*" >> "$T/fw.calls"
  case "$*" in
   *'-S ASH_'*|*'-C '*) [ -f "$HS/context" ];;
   *) return 0;;
  esac
 }
 ip6tables(){ iptables "$@"; }
 hs_engine(){ echo "engine $1 $2" >> "$T/launches"; }
 hs_alive(){ return 0; }
 cp "$HP" "$HP.new"
 hs_run
 hs_read > "$T/status"
 grep -Fx HS_ON "$T/status"
 grep -Fx 'CLIENT 02:00:00:11:22:33 - -' "$T/status"
 [ "$(wc -l < "$T/launches")" -eq 3 ]
 grep -F -- '-I PREROUTING 2 -i wlan2 -j ASH_ROUTE' "$T/fw.calls"
 grep -F -- '-I FORWARD 1 -i wlan2 -j ASH_GUARD' "$T/fw.calls"
 hs_release stop
 [ ! -d "$HS" ]
 [ -f "$BASE/active" ]
 grep -Fx unchanged "$BASE/config.json"
 grep -F -- '-4 rule del pref 9696' "$T/ip.calls"
 if grep -Eq 'ASPT_|OUTPUT' "$T/fw.calls"; then exit 1; fi
 echo 'PASS: guarded tether start, status, cleanup and phone isolation'
)

# Dashboard fallback is read-only and only emits valid, distinct tether MACs.
mkdir -p "$T/visible"
cat > "$T/visible/dumpsys" <<'MOCK'
#!/bin/sh
echo 'wlan2 - TetheredState'
MOCK
cat > "$T/visible/iw" <<'MOCK'
#!/bin/sh
echo 'Station 32:11:22:33:AA:BB (on wlan2)'
echo 'Station ff:ff:ff:ff:ff:ff'
MOCK
cat > "$T/visible/ip" <<'MOCK'
#!/bin/sh
echo 'fe80::1 lladdr 32:11:22:33:aa:bb REACHABLE'
echo 'fe80::2 lladdr 02:01:02:03:04:05 DELAY'
echo 'fe80::3 lladdr 02:01:02:03:04:06 FAILED'
MOCK
chmod +x "$T/visible/"*
printf '%s\n' '192.0.2.7 0x1 0x2 02:AA:BB:CC:DD:EE * wlan2' '192.0.2.8 0x1 0x2 02:BA:BB:CC:DD:EE * wlan0' > "$T/arp"
sed "s|/system/bin:/system/xbin|$T/visible:/usr/bin:/bin|;s|/proc/net/arp|$T/arp|g" app/src/main/assets/tether-visible.sh > "$T/visible.sh"
sh "$T/visible.sh" > "$T/observed"
grep -Fx 'VISIBLE 32:11:22:33:AA:BB' "$T/observed"
grep -Fx 'VISIBLE 02:01:02:03:04:05' "$T/observed"
grep -Fx 'VISIBLE 02:AA:BB:CC:DD:EE' "$T/observed"
[ "$(wc -l < "$T/observed")" -eq 3 ]
echo "echo 'wlan3 - TetheredState'" >> "$T/visible/dumpsys"
[ -z "$(sh "$T/visible.sh")" ]
echo 'PASS: read-only client visibility, duplicates and scope'
