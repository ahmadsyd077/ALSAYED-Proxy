#!/bin/sh
set -eu
installer=app/src/main/assets/alsayed-install-v4.2.3-arm64.sh
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
awk -v dir="$tmp" '
 /^select_platform\(\)\{/ { n++; active=1 }
 active { print > (dir "/platform-" n) }
 active && /^}$/ { active=0 }
 END { if(n!=2 || active) exit 1 }
' "$installer"
cmp "$tmp/platform-1" "$tmp/platform-2"
. "$tmp/platform-1"
ok(){
 expected=$1; shift
 select_platform "$@" || { echo "Unexpected rejection: $*"; exit 1; }
 actual="$ABI:$ARCH:$LINUX_ARCH"
 [ "$actual" = "$expected" ] || { echo "Expected $expected, got $actual"; exit 1; }
}
bad(){
 if select_platform "$@" 2>/dev/null; then echo "Unexpected acceptance: $*"; exit 1; fi
}
ok arm64-v8a:arm64:arm64 35 arm64-v8a arm64-v8a,armeabi-v7a aarch64
ok arm64-v8a:arm64:arm64 26 arm64-v8a arm64-v8a aarch64
ok arm64-v8a:arm64:arm64 36 armeabi-v7a armeabi-v7a,arm64-v8a aarch64
ok arm64-v8a:arm64:arm64 37 arm64-v8a '' aarch64
ok armeabi-v7a:arm:armv7 26 armeabi-v7a armeabi-v7a armv7l
ok armeabi-v7a:arm:armv7 29 armeabi-v7a armeabi-v7a armv8l
ok armeabi-v7a:arm:armv7 30 armeabi-v7a armeabi-v7a aarch64
ok x86_64:amd64:amd64 34 x86_64 x86_64,x86 x86_64
ok x86:386:386 26 x86 x86 i686
ok x86:386:386 30 x86 x86 x86_64
ok x86_64:amd64:amd64 35 arm64-v8a arm64-v8a,x86_64 x86_64
bad 25 arm64-v8a arm64-v8a aarch64
bad '' arm64-v8a arm64-v8a aarch64
bad invalid arm64-v8a arm64-v8a aarch64
bad 35 arm64-v8a arm64-v8a x86_64
bad 35 x86_64 x86_64 aarch64
bad 35 armeabi-v7a armeabi-v7a armv6l
bad 35 riscv64 riscv64 riscv64
bad 35 arm64-v8a fake-arm64-v8a aarch64
bad 35 arm64-v8a arm64-v8a armv7l
# Validate syntax of the generated shell payloads, not just the installer.
for marker in ASPT_CURL ASPT_INVENTORY ASPT_ICON ASPT_ONLINE ASPT_PAYLOAD_0 ASPT_PAYLOAD_1 ASPT_PAYLOAD_3; do
 awk -v m="$marker" '
  $0==m { if(active){ ended=1; exit } }
  active { print }
  index($0,"<<\047" m "\047")>0 { active=1 }
  END {if(!ended) exit 1}
 ' "$installer" > "$tmp/$marker"
 test -s "$tmp/$marker"
 sh -n "$tmp/$marker"
done
echo "Installer compatibility fixtures: PASS"
