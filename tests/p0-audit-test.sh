#!/bin/sh
# Host-side fixture: validate passive output and secret suppression, not Android networking.
set -eu
source_file=app/src/main/assets/p0-network-audit.sh
sh -n "$source_file"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/bin" "$tmp/core"
sed -e "s|^B=/data/adb/alsayed-proxy$|B=$tmp/core|" -e "s|^export PATH=.*|export PATH=$tmp/bin:/usr/bin:/bin|" "$source_file" > "$tmp/audit.sh"
for c in id getprop getenforce settings iptables ip6tables ip dumpsys pm ss; do
 cat > "$tmp/bin/$c" <<'MOCK'
#!/bin/sh
case "$(basename "$0")" in
 id) echo 0;;
 getprop) echo fixture;;
 getenforce) echo Enforcing;;
 settings) [ "$1" = get ] || exit 91; case "$3" in private_dns_mode) echo hostname;; private_dns_specifier) echo dns.google;; *) echo 0;; esac;;
 iptables|ip6tables) case "$*" in *" -C "*) exit 0;; *) exit 92;; esac;;
 ip) case "$*" in *"rule show"*) echo '2024: from all fwmark 0x1000000/0x1000000 lookup 2024';; *"table 2024"*) echo 'local default dev lo';; *"link"*) echo 'lo UNKNOWN';; esac;;
 dumpsys) echo 'validation TLS fixture-secret';;
 pm) case "$*" in 'list users') echo 'UserInfo{0:Owner:13}';; 'list packages -U --user 0'|*com.android.vending*) echo 'package:com.android.vending uid:10001';; esac;;
 ss) echo 'tcp ESTAB 0 0 127.0.0.1:444 1.1.1.1:853 users:(("netd",pid=1,fd=3))';;
esac
MOCK
 chmod +x "$tmp/bin/$c"
done
printf '%s\n' '{"password":"fixture-secret","type":"https","detour":"proxy","strategy":"ipv4_only","rules":[{"port":53,"action":"hijack-dns"}]}' > "$tmp/core/config.json"
sh "$tmp/audit.sh" --snapshot > "$tmp/report"
grep -Fx 'config_dns_port53=yes' "$tmp/report"
grep -Fx 'private_dns_hostname=dns.google' "$tmp/report"
grep -Fx 'policy_rule_count=1' "$tmp/report"
grep -Fx 'local_route_count=1' "$tmp/report"
grep -Fx 'socket_port_853.netd=1' "$tmp/report"
grep -F 'package=com.android.vending user=0 uid=10001' "$tmp/report"
grep -Fx 'GOOGLE_PLAY_REAL_ACCEPTANCE=NOT_TESTED_BY_THIS_SCRIPT' "$tmp/report"
grep -Fx 'END_P0_REPORT' "$tmp/report"
if grep -Fq 'fixture-secret' "$tmp/report"; then echo 'Secret exposed'; exit 1; fi
if sh "$tmp/audit.sh" --bad >/dev/null 2>&1; then echo 'Invalid mode accepted'; exit 1; fi
touch "$tmp/core/active"
mkdir -p "$tmp/net"
sed "s|/proc/net/|$tmp/net/|g;s/ || sleep 1/ || true/" "$tmp/audit.sh" > "$tmp/compare.sh"
# Simulate Android multi-user inventory with shared services and different field order.
cat > "$tmp/bin/pm" <<'MOCK'
#!/bin/sh
case "$*" in
 'list users') echo 'UserInfo{0:Owner:13}'; echo 'UserInfo{10:Other:14}';;
 *'--user 0')
  echo 'package:com.android.vending uid:10001'
  echo 'package:com.google.android.gms uid:10002'
  echo 'package:com.google.android.gsf uid:10002'
  echo 'package:com.android.providers.downloads versionCode:1 uid:10003';;
 *'--user 10') echo 'package:com.android.vending uid:1010001';;
esac
MOCK
export AUDIT_FIXTURE="$tmp"
cat > "$tmp/bin/dumpsys" <<'MOCK'
#!/bin/sh
echo 'NetId: 103'
echo '  DNS servers: # IP (total, successes, errors, timeouts, internal errors, RTT avg, last sample)'
if [ -f "$AUDIT_FIXTURE/seen" ]; then
 echo '    192.0.2.1 (17, 12, 1, 3, 1, 48ms, 0s)'
else
 echo '    192.0.2.1 (10, 10, 0, 0, 0, 32ms, 1s)'
 touch "$AUDIT_FIXTURE/seen"
fi
echo '  DNS parameters: fixture-secret'
MOCK
for f in tcp tcp6 udp udp6; do echo ' sl local_address rem_address st' > "$tmp/net/$f"; done
printf '%s\n' '0: fixture-secret hidden 01 a b c 10001' '1: x y 02 a b c 10001' '2: x y 01 a b c 999' >> "$tmp/net/tcp"
echo '0: x y 07 a b c 10001' >> "$tmp/net/udp"
echo '1: x y 01 a b c 1010001' >> "$tmp/net/tcp6"
echo '2: x y 01 a b c 10002' >> "$tmp/net/tcp6"
sh "$tmp/compare.sh" --compare google > "$tmp/result"
for line in READY dns_mode=google store=2/1/1 services=1/0/0 downloads=0/0/0 samples=16 socket_source=proc dns_delta=7/2/1/3/1 status=complete; do
 grep -Fx "$line" "$tmp/result"
done
if grep -Eq 'fixture-secret|192[.]0[.]2[.]1|10001' "$tmp/result"; then exit 1; fi
if sh "$tmp/compare.sh" --compare off; then exit 1; fi
sed -i 's/echo hostname/echo off/' "$tmp/bin/settings"
sh "$tmp/compare.sh" --compare off | grep -Fx 'dns_mode=off'
rm "$tmp/net/tcp6"
cat > "$tmp/bin/ss" <<'MOCK'
#!/bin/sh
echo 'tcp ESTAB 0 0 fixture-secret hidden uid:10001 ino:1'
echo 'udp UNCONN 0 0 fixture-secret hidden uid:10003 ino:2'
MOCK
sh "$tmp/compare.sh" --compare off > "$tmp/result"
grep -Fx 'socket_source=ss' "$tmp/result"
grep -Fx 'store=1/0/0' "$tmp/result"
grep -Fx 'downloads=0/0/1' "$tmp/result"
if grep -q fixture-secret "$tmp/result"; then exit 1; fi
echo 'exit 1' > "$tmp/bin/ss"
echo 'exit 1' > "$tmp/bin/dumpsys"
sh "$tmp/compare.sh" --compare off > "$tmp/result"
grep -Fx 'status=partial' "$tmp/result"
grep -Fx 'resolver=unavailable' "$tmp/result"
grep -Fx 'socket_source=unavailable' "$tmp/result"
if grep -Eq '^(store|services|downloads|dns_delta)=' "$tmp/result"; then exit 1; fi
rm "$tmp/core/active"
if sh "$tmp/compare.sh" --compare; then exit 1; fi
echo 'PASS: DNS deltas, multi-user sockets, fallback, partial readings, mode checks and redaction'
