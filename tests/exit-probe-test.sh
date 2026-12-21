#!/bin/sh
# Run on a host. No root, external traffic or Android tools.
set -eu
A=app/src/main/assets
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
export T
mkdir -p "$T/bin" "$T/profiles"
touch "$T/active" "$T/tool.sh"
printf '123\n' > "$T/pid"
sed "s|^B=/data/adb/alsayed-proxy$|B=$T|" "$A/profile-bridge.sh" > "$T/bridge"
# Use the actual config template, including a colon in the password.
awk '/cat > "\$CFG.new" <<JSON/{copy=1; next} copy && /^JSON$/{exit} copy' \
 "$A/alsayed-install-v4.2.3-arm64.sh" |
 sed 's/\$host/192.0.2.5/;s/\$port/1080/;s/\$user/name-A/;s/\$pass/secret:part/' > "$T/config.json"
cp "$T/config.json" "$T/original"
cat > "$T/bin/id" <<'MOCK'
#!/bin/sh
echo 0
MOCK
cat > "$T/bin/readlink" <<'MOCK'
#!/bin/sh
[ "$1" = /proc/123/exe ] && echo "$T/sing-box"
MOCK
cat > "$T/bin/curl.real" <<'MOCK'
#!/bin/sh
set -eu
[ "$1 $2 $3 $4 $5" = "-q --config - --noproxy " ]
case "$*" in *secret*|*name-A*) exit 92;; esac
cat > "$T/input"
grep -Fxq 'proxy = "socks5h://192.0.2.5:1080"' "$T/input"
if [ "${ACTION:-}" = noauth ]; then
 ! grep -q proxy-user "$T/input" || exit 94
else
 grep -Fxq 'proxy-user = "name-A:secret:part"' "$T/input"
fi
case "${ACTION:-}" in
 fail) exit 7;;
 switch) sed -i 's/name-A/name-B/' "$T/config.json";;
 stop) rm "$T/active";;
 restart) echo 124 > "$T/pid";;
 noip) echo 'ASPT_TIME=0.120'; exit 0;;
 rotate) printf 'ip=203.0.113.20\nloc=DE\nASPT_TIME=0.250100\n'; exit 0;;
esac
printf 'ip=203.0.113.10\nloc=US\nASPT_TCP=0.024000\nASPT_TIME=0.083900\n'
MOCK
chmod +x "$T/bin/"*
export PATH="$T/bin:$PATH"
a=aaaaaaaaaaaaaaaaaaaaaaaa
b=bbbbbbbbbbbbbbbbbbbbbbbb
printf 'A\n192.0.2.5:1080:name-A:secret:part\n' > "$T/profiles/$a.profile"
printf 'B\n192.0.2.5:1080:name-B:other\n' > "$T/profiles/$b.profile"
run() {
 sh "$T/bridge" "$@" > "$T/out" 2>&1
}
expect() { grep -Fxq "$1" "$T/out" || { echo "Missing $1"; exit 1; }; }
reject() {
 if run active-test; then echo "Unexpected success: ${ACTION:-}"; exit 1; fi
 if grep -Eq 'secret|name-A|EXIT_IP=' "$T/out"; then echo 'Unexpected output'; exit 1; fi
}
run active-test "$b"
expect "ACTIVE_PROFILE=$a"
expect "PROFILE_NAME=A"
expect 'TCP_MS=24'
expect 'LATENCY_MS=84'
expect 'EXIT_IP=203.0.113.10'
expect 'EXIT_COUNTRY=US'
if grep -Eq 'name-A|secret|192[.]0' "$T/out"; then exit 1; fi
ACTION=rotate run active-test
expect 'EXIT_COUNTRY=DE'
expect 'EXIT_IP=203.0.113.20'
expect 'LATENCY_MS=250'
cmp "$T/config.json" "$T/original"
sh "$T/bridge" export-link "$a" > "$T/export"
{ cat "$T/profiles/$a.profile"; echo END_PROFILE; } > "$T/expected"
cmp "$T/export" "$T/expected"
if sh "$T/bridge" export-link "../invalid"; then exit 1; fi
sh "$T/bridge" list > "$T/list"
if grep -q 'secret' "$T/list"; then exit 1; fi
cp "$T/profiles/$a.profile" "$T/profiles/$b.profile"
run active-test
expect 'ACTIVE_PROFILE='
if grep -q PROFILE_NAME= "$T/out"; then exit 1; fi
run active-test "$b"
expect "ACTIVE_PROFILE=$b"
rm "$T/profiles/"*.profile
run active-test
expect 'ACTIVE_PROFILE='
touch "$T/transition"
reject
rm "$T/transition"
for action in fail noip switch restart stop; do
 ACTION=$action reject
 cp "$T/original" "$T/config.json"
 echo 123 > "$T/pid"
 touch "$T/active"
done
sed -i 's/name-A//;s/secret:part//' "$T/config.json"
printf 'A\n192.0.2.5:1080\n' > "$T/profiles/$a.profile"
ACTION=noauth run active-test
expect "ACTIVE_PROFILE=$a"
rm "$T/active"
reject
ACTION=noauth run test "$a"
expect 'LATENCY_MS=84'
echo 'PASS: scoped SOCKS probe, timing, rotation, duplicates, no auth, session changes and manual test'
