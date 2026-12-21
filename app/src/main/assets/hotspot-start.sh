#!/system/bin/sh
# The only entry is an explicit Start or Apply from the hotspot tab.
BASE=/data/adb/alsayed-proxy
export PATH="$BASE/bin:/data/adb/ksu/bin:/system/bin:/system/xbin:/vendor/bin"
APK=$1
VPN=$2
policy=$(cat) || exit 1

state() {
 dump=$(dumpsys tethering </dev/null 2>/dev/null) || return 1
 printf '%s\n' "$dump" | awk '
  /Tether state:/ {known=1}
  $2=="-" && $3=="LocalHotspotState" {localAP=1}
  $2=="-" && $3=="TetheredState" && !seen[$1]++ {n++; dev=$1}
  END {
   if(localAP || n>1) print "ambiguous"
   else if(n==1 && dev~/^(wlan|swlan|softap|ap|wifi|br_)[A-Za-z0-9_.-]*$/) print "wifi"
   else if(n) print "ambiguous"
   else if(known) print "off"
   else exit 1
  }'
}

route() {
 printf '%s\n' "$policy" | sh "$BASE/tool.sh" hs-start "$VPN"
}
power() {
 CLASSPATH="$APK" timeout 15 app_process /system/bin com.alsayed.proxy.HotspotPower "$1" </dev/null >/dev/null 2>&1
}
now=$(state) || { echo HS_INTERFACE; exit 1; }
case "$now" in
 wifi) route; exit $?;;
 off) ;;
 *) echo HS_INTERFACE; exit 1;;
esac
[ -x "$BASE/sing-box" ] && [ -f "$BASE/tool.sh" ] && [ ! -d "$BASE/tether-run" ] &&
 [ ! -e "$BASE/transition" ] || exit 1
[ "$(settings get global tether_offload_disabled)" = 1 ] || { echo HS_OFFLOAD; exit 1; }
[ -r "$APK" ] && command -v app_process >/dev/null && command -v timeout >/dev/null ||
 { echo HS_AUTO_UNAVAILABLE; exit 1; }

# Block Wi-Fi forwarding while Android is starting the AP. Only remove
# chains created by this invocation. Existing routes never use these chains.
owned=
cleanup() {
 for family in $owned; do
  "$family" -w 3 -D FORWARD -j ASH_START 2>/dev/null || :
  "$family" -w 3 -F ASH_START && "$family" -w 3 -X ASH_START || echo HS_AUTO_CLEANUP
 done
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM
for family in iptables ip6tables; do
 "$family" -w 3 -N ASH_START || exit 1
 owned="$family $owned"
 for prefix in wlan swlan softap ap wifi br_; do
  "$family" -w 3 -A ASH_START -i "$prefix+" -j DROP || exit 1
 done
 "$family" -w 3 -I FORWARD 1 -j ASH_START || exit 1
done
# Re-check after installing the temporary guard, before claiming ownership.
case "$(state)" in
 wifi) route; exit $?;;
 off) ;;
 *) echo HS_INTERFACE; exit 1;;
esac
power start || { echo HS_AUTO_UNAVAILABLE; exit 1; }
tries=0
while [ "$tries" -lt 15 ]; do
 case "$(state)" in
  wifi)
   if route; then exit 0; fi
   power rollback || echo HS_AUTO_CHECK
   exit 1;;
  ambiguous) break;;
 esac
 tries=$((tries+1))
 sleep 1
done
power rollback || echo HS_AUTO_CHECK
echo HS_AUTO_UNAVAILABLE
exit 1
