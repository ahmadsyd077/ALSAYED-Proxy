#!/bin/sh
set -eu
installer=app/src/main/assets/alsayed-install-v4.2.3-arm64.sh
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
# Exercise the actual read-only installer path with only fake privileged commands.
# Remove the installation half entirely and redirect all tool candidates to fixtures.
awk '
 /^# Original installation gates/ { exit }
 /^export PATH=/ { print "export PATH=\"$FIXTURE_BIN:$PATH\""; next }
 /^B=\/data\/adb\/alsayed-proxy$/ { print "B=$FIXTURE_BASE"; next }
 /^ for c in "\$BB" \/data\/adb\// { print " for c in \"$BB\"; do"; next }
 /^ for c in \/data\/adb\/ksu\/bin\/curl.real/ { print " for c in \"$B/bin/absent-curl\"; do"; next }
 { print }
 END {print "exit 99"}
' "$installer" > "$tmp/diagnostic"
sh -n "$tmp/diagnostic"
FIXTURE_BIN="$tmp/bin"; FIXTURE_BASE="$tmp/project"; MUTATION="$tmp/mutation"
ROOT_UID=0; SDK=35; ABIS=arm64-v8a; KERNEL=aarch64
NF4=1; NF6=1; TPROXY=1; ROUTE=1
export FIXTURE_BIN FIXTURE_BASE MUTATION ROOT_UID SDK ABIS KERNEL NF4 NF6 TPROXY ROUTE
mkdir "$FIXTURE_BIN"
cat > "$FIXTURE_BIN/id" <<'MOCK'
#!/bin/sh
printf '%s\n' "$ROOT_UID"
MOCK
cat > "$FIXTURE_BIN/getprop" <<'MOCK'
#!/bin/sh
case "$1" in
 ro.build.version.sdk) echo "$SDK";;
 ro.product.cpu.abi|ro.product.cpu.abilist) echo "$ABIS";;
 *) exit 2;;
esac
MOCK
cat > "$FIXTURE_BIN/uname" <<'MOCK'
#!/bin/sh
echo "$KERNEL"
MOCK
cat > "$FIXTURE_BIN/iptables" <<'MOCK'
#!/bin/sh
case "$*" in
 "-t mangle -S"|"-t filter -S") [ "$NF4" = 1 ];;
 "-t mangle -j TPROXY --help") [ "$TPROXY" = 1 ];;
 *) touch "$MUTATION"; exit 90;;
esac
MOCK
cat > "$FIXTURE_BIN/ip6tables" <<'MOCK'
#!/bin/sh
case "$*" in "-t filter -S") [ "$NF6" = 1 ];; *) touch "$MUTATION"; exit 90;; esac
MOCK
cat > "$FIXTURE_BIN/ip" <<'MOCK'
#!/bin/sh
case "$*" in "-4 rule show"|"-4 route show table main") [ "$ROUTE" = 1 ];; *) touch "$MUTATION"; exit 90;; esac
MOCK
chmod 700 "$FIXTURE_BIN/"*
scan(){ sh "$tmp/diagnostic" --compat-check > "$tmp/result"; }
has(){ grep -Fx "COMPAT|$1|$2" "$tmp/result" >/dev/null; }
ROOT_UID=2000; scan
has ROOT FAIL; has PLATFORM UNKNOWN; has ENGINE UNKNOWN
test ! -e "$FIXTURE_BASE"
ROOT_UID=0; scan
has BEGIN 1; has END 1; has ROOT OK; has PLATFORM OK; has ABI arm64-v8a
has NF4 OK; has NF6 OK; has TPROXY OK; has TOOLS OK; has ROUTING OK; has IDLE OK
has BOOTSTRAP DOWNLOAD; has ENGINE MISSING
test ! -e "$FIXTURE_BASE"
# Test pending session and reused tools without executing engine or writing files.
mkdir -p "$FIXTURE_BASE/bin"
cat > "$FIXTURE_BASE/bin/busybox" <<'MOCK'
#!/bin/sh
[ "$1" = --list ] || { touch "$MUTATION"; exit 90; }
printf '%s\n' flock httpd nohup
MOCK
cat > "$FIXTURE_BASE/bin/curl.real" <<'MOCK'
#!/bin/sh
case "$1" in
 --version) echo 'curl 8.24.0 https';;
 --help) echo '--socks5-hostname';;
 *) touch "$MUTATION"; exit 90;;
esac
MOCK
cat > "$FIXTURE_BASE/sing-box" <<'MOCK'
#!/bin/sh
touch "$MUTATION"; exit 90
MOCK
chmod 700 "$FIXTURE_BASE/bin/"* "$FIXTURE_BASE/sing-box"
touch "$FIXTURE_BASE/active"
find "$FIXTURE_BASE" -type f | sort > "$tmp/before"
scan
has IDLE FAIL; has BOOTSTRAP READY; has ENGINE FOUND
NF4=0; NF6=0; TPROXY=0; ROUTE=0; scan
has NF4 FAIL; has NF6 FAIL; has TPROXY FAIL; has ROUTING UNKNOWN
SDK=25; scan
has PLATFORM FAIL; has ABI UNKNOWN; has BOOTSTRAP UNKNOWN
SDK=not-a-number; scan
has PLATFORM UNKNOWN
SDK=35; KERNEL=x86_64; scan
has PLATFORM FAIL
ABIS=x86_64; scan
has PLATFORM OK; has ABI x86_64
find "$FIXTURE_BASE" -type f | sort > "$tmp/after"
cmp "$tmp/before" "$tmp/after"
test ! -e "$MUTATION"
echo 'Compatibility read-only shell fixtures: PASS'
