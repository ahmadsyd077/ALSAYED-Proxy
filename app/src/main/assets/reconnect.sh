#!/system/bin/sh
# Executed from the APK on stdin. Never tear down an active route to recover it.
set -u
umask 077
B=/data/adb/alsayed-proxy
PATH="$B/bin:/data/adb/ksu/bin:/system/bin:/system/xbin"
export PATH
BB=$B/bin/busybox
BIN=$B/sing-box
CFG=$B/config.json
mode=${1:-}
permit=${2:-}
token=${3:-}
result() { printf 'RECOVERY=%s\n' "$1"; exit 0; }
authorized() {
 [ -n "$token" ] && [ -f "$permit" ] && [ "$(cat "$permit" 2>/dev/null)" = "$token" ]
}
session() {
 authorized || result CANCELLED
 [ ! -f "$B/transition" ] || result BUSY
 [ -f "$B/active" ] || result OFF
}
[ "$(id -u)" = 0 ] || result UNSAFE
case "$mode" in offline|check|recover|observe|disconnect) ;; *) result UNSAFE;; esac
session
[ "$mode" != offline ] || result WAIT
[ -x "$BB" ] && [ -x "$BIN" ] && [ -s "$CFG" ] || result UNSAFE
read_pid() {
 p=$(cat "$B/pid" 2>/dev/null) || result UNSAFE
 case "$p" in ''|*[!0-9]*) result UNSAFE;; esac
 [ "$p" -gt 1 ] 2>/dev/null || result UNSAFE
}
session_key() {
 [ "$(readlink "/proc/$p/exe")" = "$BIN" ] || return 1
 ticks=$(awk 'NR==1 {print $22}' "/proc/$p/stat") || return 1
 case "$ticks" in ''|*[!0-9]*) return 1;; esac
 printf '%s:%s' "$p" "$ticks"
}
phone_only() {
 if [ -e "$B/hotspot-mode" ]; then
  [ "$(cat "$B/hotspot-mode")" = direct ] || return 1
 fi
 hooks=$(iptables -t mangle -S ASPT_IN) || return 1
 case "$hooks" in *ASPT_HOTSPOT*|'') return 1;; esac
}
# Only a current, explicit notification action enters this branch. Recheck
# ownership and tethering under the same lock used by the v7 controller.
if [ "$mode" = disconnect ]; then
 exec 9>>"$B/operation.lock"
 "$BB" flock -n 9 || result BUSY
 session
 read_pid
 key=$(session_key 2>/dev/null) || result STALE
 [ "$key" = "${4:-}" ] || result STALE
 phone_only 2>/dev/null || result SHARED
 session
 ASPT_LOCKED=1 sh "$B/tool.sh" stop </dev/null >/dev/null 2>&1 || result UNSAFE
 [ ! -f "$B/active" ] || result UNSAFE
 result STOPPED
fi
bridge=${4:-}
preferred=${5:-}
routing_values(){
 case "$1" in ''|0*|*[!0-9]*) return 1;; esac
 [ "$1" -ge 1024 ] && [ "$1" -le 65535 ] && [ "$1" != 8787 ] || return 1
 case "$2" in [1-9][0-9][0-9][0-9]) ;; *) return 1;; esac
 case "$3" in 0x01000000|0x02000000|0x04000000|0x08000000|0x10000000|0x20000000|0x40000000) ;; *) return 1;; esac
 PORT=$1; TABLE=$2; MARK=$3
}
routing_load(){
 routing_values 1536 2024 0x01000000
 if [ -f "$1/routing-options" ]; then
  read -r rp rt rm_bits extra < "$1/routing-options" || return 1
  [ -z "$extra" ] && routing_values "$rp" "$rt" "$rm_bits" || return 1
 fi
}
routing_load "$B" || result UNSAFE
hex_port=$(printf '%04X' "$PORT")
mark_hex=$(printf '%x' "$MARK")
routing_ok() {
 iptables -t mangle -C OUTPUT -j ASPT_OUT &&
 iptables -t mangle -C PREROUTING -j ASPT_IN &&
 iptables -t filter -C OUTPUT -j ASPT_KILL &&
 ip6tables -t filter -C OUTPUT -j ASPT_V6 &&
 iptables -t mangle -C POSTROUTING -m mark --mark "$MARK/$MARK" ! -o lo -j DROP &&
 ip -4 rule show | grep -Eq "^$TABLE:.*fwmark 0x0*$mark_hex/0x0*$mark_hex .*lookup $TABLE([[:space:]]|$)" &&
 ip -4 route show table "$TABLE" | grep -Eq '^local (default|0\.0\.0\.0/0) dev lo([[:space:]]|$)' || return 1
 case "$(cat "$B/hotspot-mode" 2>/dev/null || echo direct)" in
  direct) return 0;;
  proxy) iptables -C FORWARD -j ASPT_HOT_FWD && ip6tables -C FORWARD -j ASPT_HOT_FWD;;
  *) return 1;;
 esac
}
# Require the engine itself to own the TCP and UDP listeners, not just any PID.
listening() {
 [ "$(readlink "/proc/$p/exe")" = "$BIN" ] || return 1
 inodes=$(awk -v addr="0100007F:$hex_port" '$2==addr && $4=="0A" {t=$10}
               $2==addr && $4=="07" {u=$10}
               END{if(!t||!u)exit 1;print t,u}' "/proc/$p/net/tcp" "/proc/$p/net/udp") || return 1
 set -- $inodes
 sockets=$("$BB" ls -l "/proc/$p/fd/") || return 1
 case "$sockets" in *"socket:[$1]"*) ;; *) return 1;; esac
 case "$sockets" in *"socket:[$2]"*) return 0;; *) return 1;; esac
}
recover_dead() {
 # The existing controller uses this same lock. Do not inherit it in sing-box.
 exec 9>>"$B/operation.lock"
 "$BB" flock -n 9 || result BUSY
 session
 old=$p
 read_pid
 [ "$old" = "$p" ] && [ ! -d "/proc/$p" ] || result BUSY
 routing_ok || result UNSAFE
 # Refuse to launch over a live untracked engine or an occupied port.
 for other in $(pidof sing-box 2>/dev/null); do
  [ "$(readlink "/proc/$other/exe")" != "$BIN" ] || result UNSAFE
 done
 awk -v suffix=":$hex_port" '$2 ~ (suffix "$") && ($4=="0A" || $4=="07"){exit 1}' /proc/net/tcp /proc/net/udp || result UNSAFE
 session
 "$BB" nohup "$BIN" run -c "$CFG" 9>&- </dev/null >>"$B/log" 2>&1 &
 child=$!
 if ! (printf '%s\n' "$child" > "$B/pid.recovery" && mv -f "$B/pid.recovery" "$B/pid"); then
  # Only our own just-spawned child can be signalled here.
  kill "$child" 2>/dev/null || :
  result UNSAFE
 fi
 p=$child
 exec 9>&-
 n=0
 while [ "$n" -lt 25 ]; do
  session
  [ "$(cat "$B/pid")" = "$p" ] && [ -d "/proc/$p" ] || result RETRY
  listening && return 0
  "$BB" sleep 0.2
  n=$((n+1))
 done
 result RETRY
}
probe() {
 timeout 10 "$BIN" -c "$CFG" -o proxy tools fetch "$1" >/dev/null 2>&1
}
# Only release after a fresh failure matching the two prior checks.
fallback=${6:-}
failed_probe() {
 original=$1
 [ -n "$fallback" ] && [ -n "$failure_key" ] || result "$original"
 session
 phone_only || result "$original"
 [ "$(cat "$B/pid")" = "$p" ] || result BUSY
 printf 'FAILED_SESSION=%s\n' "$failure_key"
 [ "$fallback" = "$failure_key" ] || result "$original"
 exec 9>>"$B/operation.lock"
 "$BB" flock -n 9 || result BUSY
 session
 phone_only && routing_ok || result UNSAFE
 [ "$(cat "$B/pid")" = "$p" ] || result BUSY
 if [ "$original" = DEAD ]; then
  [ ! -d "/proc/$p" ] && [ "$failure_key" = "$p:0" ] || result STALE
  for other in $(pidof sing-box 2>/dev/null); do
   [ "$(readlink "/proc/$other/exe")" != "$BIN" ] || result UNSAFE
  done
 else
  listening && [ "$(session_key)" = "$failure_key" ] || result STALE
 fi
 session
 ASPT_LOCKED=1 sh "$B/tool.sh" stop </dev/null >/dev/null 2>&1 || result UNSAFE
 [ ! -f "$B/active" ] || result UNSAFE
 result DIRECT
}
check_session() {
 read_pid
 routing_ok || result UNSAFE
 "$BIN" check -c "$CFG" >/dev/null 2>&1 || result UNSAFE
 if [ ! -d "/proc/$p" ]; then
  failure_key="$p:0"
  if [ "$mode" != recover ] || [ "$fallback" = "$failure_key" ]; then failed_probe DEAD; fi
  recover_dead
 fi
 listening || result UNSAFE
 session
 failure_key=
 if [ -n "$fallback" ]; then failure_key=$(session_key) || result UNSAFE; fi
 details=
 if [ -n "$bridge" ]; then
  key=$(session_key) || result UNSAFE
  printf 'SESSION=%s\n' "$key"
  if phone_only; then echo CAN_STOP=1; fi
  # Reuse the profile HTTPS request instead of also contacting the trace
  # endpoint via tools fetch. No additional socket or local proxy is created.
  if ! details=$(sh "$bridge" active-test "$preferred"); then
   details=
   session
   if ! probe https://www.google.com/generate_204; then
    [ -n "$fallback" ] && probe https://1.1.1.1/cdn-cgi/trace || failed_probe RETRY
   fi
  fi
  [ "$(session_key)" = "$key" ] || result BUSY
 elif ! probe https://1.1.1.1/cdn-cgi/trace; then
  session
  probe https://www.google.com/generate_204 || failed_probe RETRY
 fi
 session
 [ "$(cat "$B/pid")" = "$p" ] && listening && routing_ok || result RETRY
 if [ -n "$details" ]; then printf '%s\n' "$details"; fi
 result OK
}
check_session 2>/dev/null
