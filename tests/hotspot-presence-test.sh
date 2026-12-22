#!/bin/sh
# Offline protocol fixtures; on-device callback behavior still requires a real hotspot.
set -eu
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
export T
mkdir "$T/bin"
sed -e 's|^BASE=.*|BASE="$T"|' \
    -e 's|^export PATH=.*|export PATH="$T/bin:/usr/bin:/bin"|' \
    app/src/main/assets/hotspot-read.sh > "$T/read"
touch "$T/alsayed.apk"
export HS_APK="$T/alsayed.apk"
cat > "$T/tool.sh" <<'MOCK'
[ "$1" = hs-read ] || exit 1
cat "$T/core"
MOCK
cat > "$T/bin/app_process" <<'MOCK'
#!/bin/sh
[ "$1" = /system/bin ] && [ "$2" = com.alsayed.proxy.HotspotClients ] || exit 2
[ ! -f "$T/fail" ] || { echo "SOFTAP_ERROR registration"; exit 1; }
cat "$T/softap"
MOCK
for command in iw ip dumpsys busybox; do
 cat > "$T/bin/$command" <<'MOCK'
#!/bin/sh
echo legacy-discovery-called > "$T/legacy"
exit 12
MOCK
done
chmod +x "$T/bin/"*
a=02:00:00:00:00:0A
b=02:00:00:00:00:0B
c=02:00:00:00:00:0C
cat > "$T/core" <<EOF
HS_V1
HS_VPN_SUPPORTED
RULE 1 block
RULE $a vpn
RULE $b direct
HS_ON
CLIENT $a 120 230
CLIENT $b 10 99
CLIENT $c 50 50
EOF
run() {
 HS_COMPARE=1 sh -s < "$T/read" > "$T/result"
 grep -Fxq HS_END "$T/result"
 grep -Fxq 'HS_SOURCE softap' "$T/result"
 grep -Fxq 'RULE 1 block' "$T/result"
 grep -Fxq "RULE $a vpn" "$T/result"
 grep -Fxq "HS_TOTAL $1" "$T/result"
 grep -Fxq "HS_ANDROID $1" "$T/result"
 [ "$(awk '$1=="CLIENT"{n++}END{print n+0}' "$T/result")" -eq "$1" ]
 [ ! -e "$T/legacy" ]
}
printf 'SOFTAP_V1\nMAC %s\nMAC %s\nSOFTAP_END\n' "$a" "$b" > "$T/softap"
run 2
grep -Fxq "CLIENT $a 120 230" "$T/result"
! grep -Fq "CLIENT $c" "$T/result"
printf 'SOFTAP_V1\nMAC %s\nSOFTAP_END\n' "$a" > "$T/softap"
run 1
! grep -Fq "CLIENT $b" "$T/result"
printf 'SOFTAP_V1\nSOFTAP_END\n' > "$T/softap"
run 0
! grep -q '^CLIENT ' "$T/result"
printf 'SOFTAP_V1\nMAC %s\nMAC %s\nMAC %s\nSOFTAP_END\n' "$a" "$a" "$c" > "$T/softap"
run 2
grep -Fxq "CLIENT $c 50 50" "$T/result"
sed -i s/HS_ON/HS_OFF/ "$T/core"
run 2
echo 'SOFTAP_V1' > "$T/softap"
sh -s < "$T/read" > "$T/result"
grep -Fxq HS_CLIENTS_UNAVAILABLE "$T/result"
grep -Fxq HS_END "$T/result"
grep -Fxq 'HS_AP_ERROR invalid' "$T/result"
! grep -q '^CLIENT ' "$T/result"
grep -Fxq "RULE $a vpn" "$T/result"
printf 'SOFTAP_V1\nMAC 00:00:00:00:00:00\nSOFTAP_END\n' > "$T/softap"
sh -s < "$T/read" > "$T/result"
grep -Fxq HS_CLIENTS_UNAVAILABLE "$T/result"
touch "$T/fail"
sh -s < "$T/read" > "$T/result"
grep -Fxq 'HS_AP_ERROR registration' "$T/result"
grep -Fxq HS_CLIENTS_UNAVAILABLE "$T/result"
rm "$T/fail" "$T/softap"
sh -s < "$T/read" > "$T/result"
grep -Fxq 'HS_AP_ERROR launch' "$T/result"
grep -Fxq HS_CLIENTS_UNAVAILABLE "$T/result"
echo 'PASS: callback snapshot, disconnect, zero, reconnect, saved policies, failure and no legacy discovery'
sh tests/hotspot-start-test.sh
