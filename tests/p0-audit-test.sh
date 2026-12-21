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
for f in tcp6 udp6; do : > "$tmp/net/$f"; done
printf '%s\n' '0: fixture-secret hidden 01 a b c 10001' '1: x y 02 a b c 10001' '2: x y 01 a b c 999' > "$tmp/net/tcp"
echo '0: x y 07 a b c 10001' > "$tmp/net/udp"
sh "$tmp/compare.sh" --compare > "$tmp/result"
grep -Fx 'dns_mode=google' "$tmp/result"
grep -Fx 'store=1/1/1' "$tmp/result"
grep -Fx 'status=complete' "$tmp/result"
if grep -q fixture-secret "$tmp/result"; then exit 1; fi
sed -i 's/echo hostname/echo off/' "$tmp/bin/settings"
sh "$tmp/compare.sh" --compare | grep -Fx 'dns_mode=off'
rm "$tmp/core/active"
if sh "$tmp/compare.sh" --compare; then exit 1; fi
echo 'PASS: fixture snapshot, invalid mode, redaction and non-acceptance labels'
