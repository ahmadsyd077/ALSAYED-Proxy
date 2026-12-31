#!/bin/sh
set -eu
installer=app/src/main/assets/alsayed-install-v4.2.3-arm64.sh
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
awk '
 /^(curl_usable|bootstrap_specs|bb_available|find_curl_candidate|bootstrap_plan|bootstrap_sha_ok|validate_bootstrap_stage)\(\)\{/ { active=1; n++ }
 active { print }
 active && /^}$/ { active=0 }
 END { if(n!=7 || active) exit 1 }
' "$installer" > "$tmp/functions"
. "$tmp/functions"
ABI=x86_64
bootstrap_specs
# Plan must request a verified download when either tool cannot be reused.
(
 KBB=
 bb_available(){ [ -n "$1" ]; }
 find_curl_candidate(){ return 1; }
 [ "$(bootstrap_plan)" = BOOTSTRAP_REQUIRED=x86_64 ]
 KBB=existing
 [ "$(bootstrap_plan)" = BOOTSTRAP_REQUIRED=x86_64 ]
 find_curl_candidate(){ echo existing; }
 [ "$(bootstrap_plan)" = BOOTSTRAP_READY ]
 KBB=
 [ "$(bootstrap_plan)" = BOOTSTRAP_REQUIRED=x86_64 ]
)
# Invalid staged bytes must be rejected before executable code can run.
mkdir "$tmp/bad"
printf '#!/bin/sh\ntouch "%s/ran"\n' "$tmp" > "$tmp/bad/busybox"
chmod 700 "$tmp/bad/busybox"
printf bad > "$tmp/bad/curl.tar.xz"
if validate_bootstrap_stage "$tmp/bad"; then echo 'Corrupt BusyBox accepted'; exit 1; fi
test ! -e "$tmp/ran"
# The optional argument is a real, app-style download from the Java test.
if [ "$#" -eq 1 ]; then
 input=$1
 mkdir "$tmp/good"
 cp "$input/busybox" "$input/curl.tar.xz" "$tmp/good/"
 validate_bootstrap_stage "$tmp/good"
 # Verify the staged tool also works under the installer's atomic .new name.
 cp "$tmp/good/busybox" "$tmp/good/busybox.new"
 chmod 700 "$tmp/good/busybox.new"
 bb_available "$tmp/good/busybox.new"
 # Root rechecks must also reject a damaged curl archive before extracting it.
 printf x >> "$tmp/good/curl.tar.xz"
 if validate_bootstrap_stage "$tmp/good"; then echo 'Corrupt curl accepted'; exit 1; fi
 echo 'Verified upstream BusyBox and curl executed on Linux x86_64 runner'
fi
echo 'Bootstrap shell fixtures: PASS'
