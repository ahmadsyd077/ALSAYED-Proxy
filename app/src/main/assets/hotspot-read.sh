#!/system/bin/sh
# Read-only dashboard adapter, including for already installed versions of tool.sh.
# Routing, saved assignments and traffic counters remain owned by the core.
BASE=/data/adb/alsayed-proxy
export PATH="$BASE/bin:/data/adb/ksu/bin:/system/bin:/system/xbin:/vendor/bin"
BB="$BASE/bin/busybox"

# Prefer the AP association list. An empty successful dump is authoritative.
stations() {
 case "$1" in
  wlan*|ap*|swlan*|softap*|wifi*) ;;
  *) [ -d "/sys/class/net/$1/wireless" ] || return 1;;
 esac
 command -v iw >/dev/null 2>&1 || return 1
 result=$(iw dev "$1" station dump 2>/dev/null) || return 1
 printf '%s\n' "$result" | awk '$1=="Station" {print toupper($2)}'
}

# On ROMs without station access, check only known IPv4 neighbours on the
# tether interface. A cached IP or a reply from its new owner is insufficient.
confirm() {
 if [ "$probe" = yes ]; then
  reply=$("$BB" arping -I "$1" -c 1 -w 1 "$2" 2>/dev/null)
  case "$reply" in
   *'reply from'*|*'Received '*)
    printf '%s\n' "$reply" | awk -v mac="$3" '
     /reply from/ && index(toupper($0),"[" mac "]") {print mac; exit}'
    return;;
  esac
 fi
 # A missing applet or disabled raw sockets must not promote STALE entries.
 if [ "$4" = REACHABLE ]; then echo "$3"; fi
}
neighbours() {
 table=$(ip -4 neigh show dev "$1" 2>/dev/null) || return 1
 probe=no
 if [ -x "$BB" ] && "$BB" --list 2>/dev/null | grep -qx arping; then probe=yes; fi
 printf '%s\n' "$table" | awk '
  $NF~/^(REACHABLE|STALE|PROBE|DELAY|PERMANENT)$/ && $1~/^[0-9.]+$/ {
   if(split($1,ip,".")!=4 || ip[1]<1 || ip[1]>=224 || ip[1]==127) next
   for(i=1;i<=4;i++) if(ip[i]!~/^[0-9]+$/ || ip[i]>255) next
   for(i=2;i<NF;i++) if($i=="lladdr") {
    mac=toupper($(i+1))
    if(length(mac)==17 && mac~/^[0-9A-F][02468ACE]:/ && mac!~/[^0-9A-F:]/ && !seen[$1]++)
     print $1,mac,$NF
   }
  }' | (
   count=0
   while read -r addr mac state; do
    count=$((count+1))
    # Bound work even for a large historical neighbour cache.
    if [ "$count" -gt 36 ]; then probe=no; fi
    if [ "$probe" = yes ]; then
     confirm "$1" "$addr" "$mac" "$state" </dev/null &
     if [ $((count%12)) -eq 0 ]; then wait; fi
    else
     confirm "$1" "$addr" "$mac" "$state"
    fi
   done
   wait
  )
}

read_dashboard() {
 snapshot=$(sh "$BASE/tool.sh" hs-read </dev/null) || return 1
 printf '%s\n' "$snapshot" | awk '$1!="CLIENT"'
 if printf '%s\n' "$snapshot" | grep -qx HS_ON; then
  read -r iface rest < "$BASE/tether-run/context" || return 1
 elif printf '%s\n' "$snapshot" | grep -qx HS_OFF; then
  iface=$(dumpsys tethering 2>/dev/null | awk '$2=="-" && $3=="TetheredState"{print $1}' | sort -u)
 else
  return 0
 fi
 case "$iface" in ''|lo|-*|*[!A-Za-z0-9_.-]*) return 0;; esac
 live=$(stations "$iface") || live=$(neighbours "$iface") || return 1
 # Join by MAC. The meter is optional and can outlive an association.
 {
  printf '%s\n' "$snapshot" | awk '$1=="CLIENT" && NF==4 {print "M",toupper($2),$3,$4}'
  printf '%s\n' "$live"
 } | awk '
  $1=="M" {meter[$2]=$3 " " $4; next}
  NF==1 && length($1)==17 && $1~/^[0-9A-F][02468ACE]:/ && $1!="00:00:00:00:00:00" {
   if(split($1,m,":")!=6) next
   for(i=1;i<=6;i++) if(m[i]!~/^[0-9A-F][0-9A-F]$/) next
   if(!seen[$1]++) print "CLIENT",$1,($1 in meter ? meter[$1] : "- -")
  }'
}
read_dashboard
