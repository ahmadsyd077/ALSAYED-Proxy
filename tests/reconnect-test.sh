#!/bin/sh
# Isolated v7 fixtures only. All root, routing and Internet commands are fakes.
set -eu
T=$(mktemp -d)
export T
trap 'rm -rf "$T"' EXIT
mkdir -p "$T/bin" "$T/proc/net"
touch "$T/active" "$T/proc/net/tcp" "$T/proc/net/udp"
printf 'fixture-token\n' > "$T/permit"
printf 'fixture-secret\n' > "$T/config.json"
echo 98 > "$T/pid"
sed -e "s|^B=/data/adb/alsayed-proxy$|B=$T|" \
    -e 's|^PATH=.*|PATH="$B/bin:/usr/bin:/bin"|' \
    -e "s|/proc/|$T/proc/|g" app/src/main/assets/reconnect.sh > "$T/check"
cat > "$T/bin/mock" <<'MOCK'
#!/bin/sh
case "${0##*/}" in
 id) echo 0;;
 busybox)
  case "$1" in
   flock|ls|sleep) exec "$@";;
   nohup) shift; exec "$@";;
   *) exit 9;;
  esac;;
 iptables|ip6tables)
  if [ "$*" = '-t mangle -S ASPT_IN' ]; then
   [ ! -e "$T/unknown" ] || exit 1
   echo '-N ASPT_IN'
   if [ -e "$T/tethered" ]; then echo '-A ASPT_IN -j ASPT_HOTSPOT'; fi
   exit 0
  fi
  case " $* " in *' -C '*) ;; *) touch "$T/mutation"; exit 92;; esac
  case "$*" in *ASPT_KILL*) [ ! -f "$T/no-guard" ];; *ASPT_HOT_FWD*) [ ! -f "$T/no-hot-guard" ];; esac;;
 ip)
  case "$*" in
   '-4 rule show') echo '2024: from all fwmark 0x1000000/0x1000000 lookup 2024';;
   '-4 route show table 2024') echo 'local default dev lo scope host';;
   *) touch "$T/mutation"; exit 93;;
  esac;;
 pidof) exit 1;;
 sing-box)
  case "$1" in
   check) [ ! -f "$T/bad-config" ];;
   run)
     echo "spawn" >> "$T/spawns"
     d="$T/proc/$$"
     mkdir -p "$d/net" "$d/fd"
     ln -s "$T/sing-box" "$d/exe"
     ln -s 'socket:[1001]' "$d/fd/4"
     ln -s 'socket:[1002]' "$d/fd/5"
     echo '1: 0100007F:0600 0 0A 0 0 0 0 0 1001' > "$d/net/tcp"
     echo '2: 0100007F:0600 0 07 0 0 0 0 0 1002' > "$d/net/udp";;
   -c)
     [ "$3" = -o ] && [ "$4" = proxy ] && [ "$5" = tools ] && [ "$6" = fetch ] || exit 91
     echo probe >> "$T/probes"
     echo fixture-secret
     if [ -f "$T/revoke" ]; then rm -f "$T/permit"; fi
     if [ -f "$T/outage" ]; then exit 1; fi
     if [ -f "$T/no-trace" ] && [ "$7" = https://1.1.1.1/cdn-cgi/trace ]; then exit 1; fi;;
   *) exit 94;;
  esac;;
esac
MOCK
chmod +x "$T/bin/mock"
for tool in id busybox ip iptables ip6tables pidof; do ln -s mock "$T/bin/$tool"; done
ln -s bin/mock "$T/sing-box"
expect() {
 actual=$(sh -s -- "$1" "$T/permit" fixture-token < "$T/check")
 [ "$actual" = "RECOVERY=$2" ] || { echo "$1: $actual, wanted $2"; exit 1; }
}
expect offline WAIT
echo "1666 2050 0x02000000" > "$T/routing-options"
expect check UNSAFE
sed -i 's/2024/2050/g;s/0x1000000/0x2000000/g;s/0600/0682/g' "$T/bin/mock"
expect check DEAD
sed -i 's/2050/2024/g;s/0x2000000/0x1000000/g;s/0682/0600/g' "$T/bin/mock"
rm "$T/routing-options"
expect check DEAD
expect observe DEAD
[ ! -e "$T/probes" ]
touch "$T/no-guard"
expect recover UNSAFE
rm "$T/no-guard"
touch "$T/bad-config"
expect recover UNSAFE
rm "$T/bad-config"
touch "$T/transition"
expect recover BUSY
rm "$T/transition"
echo proxy > "$T/hotspot-mode"
touch "$T/no-hot-guard"
expect recover UNSAFE
rm "$T/no-hot-guard"
( flock -n 8; expect recover BUSY ) 8>>"$T/operation.lock"
rm "$T/active"
expect recover OFF
touch "$T/active"
rm "$T/permit"
expect recover CANCELLED
[ ! -f "$T/spawns" ]
echo fixture-token > "$T/permit"
expect recover OK
p=$(cat "$T/pid")
echo "1666 2050 0x02000000" > "$T/routing-options"
sed -i 's/2024/2050/g;s/0x1000000/0x2000000/g' "$T/bin/mock"
sed -i 's/0600/0682/g' "$T/proc/$p/net/tcp" "$T/proc/$p/net/udp"
expect check OK
sed -i 's/2050/2024/g;s/0x2000000/0x1000000/g' "$T/bin/mock"
sed -i 's/0682/0600/g' "$T/proc/$p/net/tcp" "$T/proc/$p/net/udp"
rm "$T/routing-options"
expect recover OK
touch "$T/no-trace"
expect check OK
touch "$T/outage"
expect check RETRY
expect recover RETRY
rm "$T/outage" "$T/no-trace"
expect check OK
touch "$T/revoke"
expect check CANCELLED
[ "$(wc -l < "$T/spawns")" -eq 1 ]
[ ! -e "$T/mutation" ]
[ "$(cat "$T/config.json")" = fixture-secret ]
echo 'PASS: no direct fallback, one restart, locked, guard, hotspot, cancellation, outage and recovery'

# Explicit notification disconnect is valid only for the displayed session.
rm "$T/revoke"
echo fixture-token > "$T/permit"
p=$(cat "$T/pid")
awk 'BEGIN{for(i=1;i<22;i++)printf "0 ";print 1220}' > "$T/proc/$p/stat"
cat > "$T/tool.sh" <<'MOCK'
[ "$1" = stop ] && [ "$ASPT_LOCKED" = 1 ] || exit 1
if flock -n "$T/operation.lock" true; then exit 1; fi
echo stop >> "$T/actions"
rm "$T/active"
MOCK
cat > "$T/bridge" <<'MOCK'
[ "$1" = active-test ] || exit 1
printf 'SAMPLE_SESSION=%s:1220\nEXIT_IP=203.0.113.9\nLATENCY_MS=95\n' "$(cat "$T/pid")"
MOCK
notice() {
 sh -s -- observe "$T/permit" fixture-token "$T/bridge" < "$T/check" > "$T/out"
 grep -Fxq "SESSION=$p:1220" "$T/out"
 grep -Fxq RECOVERY=OK "$T/out"
 grep -Fxq EXIT_IP=203.0.113.9 "$T/out"
 if grep -q 'fixture-secret' "$T/out"; then exit 1; fi
}
press() {
 actual=$(sh -s -- disconnect "$T/permit" fixture-token "$1" < "$T/check")
 [ "$actual" = "RECOVERY=$2" ] || { echo "Disconnect: $actual, wanted $2"; exit 1; }
}
notice
if grep -q CAN_STOP "$T/out"; then exit 1; fi
press "$p:1220" SHARED
echo direct > "$T/hotspot-mode"
touch "$T/tethered"
press "$p:1220" SHARED
rm "$T/tethered"
touch "$T/unknown"
press "$p:1220" SHARED
rm "$T/unknown"
notice
grep -Fxq CAN_STOP=1 "$T/out"
press "$p:1200" STALE
( flock -n 8; press "$p:1220" BUSY ) 8>>"$T/operation.lock"
echo changed > "$T/permit"
press "$p:1220" CANCELLED
[ ! -e "$T/actions" ]
echo fixture-token > "$T/permit"
fallback() {
 sh -s -- observe "$T/permit" fixture-token '' '' "$1" < "$T/check" > "$T/reply"
 grep -Fxq "RECOVERY=$2" "$T/reply"
}
fallback "$p:1220" OK
touch "$T/outage"
fallback observe RETRY
grep -Fxq "FAILED_SESSION=$p:1220" "$T/reply"
fallback "$p:1200" RETRY
touch "$T/tethered"
fallback "$p:1220" RETRY
rm "$T/tethered"
touch "$T/no-guard"
fallback "$p:1220" UNSAFE
rm "$T/no-guard"
( flock -n 8; fallback "$p:1220" BUSY ) 8>>"$T/operation.lock"
[ ! -e "$T/actions" ]
fallback "$p:1220" DIRECT
[ ! -f "$T/active" ] && [ "$(cat "$T/actions")" = stop ] || exit 1
rm "$T/actions" "$T/outage"
touch "$T/active"
press "$p:1220" STOPPED
press "$p:1220" OFF
[ "$(cat "$T/actions")" = stop ]
[ ! -e "$T/mutation" ]
rm "$T/actions"
touch "$T/active"
echo 98 > "$T/pid"
fallback observe DEAD
grep -Fxq 'FAILED_SESSION=98:0' "$T/reply"
fallback '98:0' DIRECT
[ ! -f "$T/active" ] && [ "$(cat "$T/actions")" = stop ] || exit 1
echo 'PASS: explicit fallback, dead engine and upstream outage'
echo 'PASS: observer, shared hotspot guard, stale action, lock, revoked token and single disconnect'
