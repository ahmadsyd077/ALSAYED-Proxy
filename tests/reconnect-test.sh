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
expect check DEAD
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
