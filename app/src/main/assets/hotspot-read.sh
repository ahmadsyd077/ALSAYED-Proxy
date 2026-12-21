#!/system/bin/sh
# Read-only dashboard adapter, including for already installed versions of tool.sh.
# Routing, saved assignments and traffic counters remain owned by the core.
BASE=/data/adb/alsayed-proxy
export PATH="$BASE/bin:/data/adb/ksu/bin:/system/bin:/system/xbin:/vendor/bin"
BB="$BASE/bin/busybox"

# Never count a malformed or disconnected station as a client. A complete,
# empty station dump is different from an unsupported/failed command.
station_dump() {
 result=$(iw dev "$1" station dump </dev/null 2>/dev/null) || return 1
 printf '%s\n' "$result" | awk '
  function emit() {if (mac && associated) print mac}
  $1=="Station" {
   emit(); mac=toupper($2); associated=1
   if (length(mac)!=17 || split(mac,oct,":")!=6) exit 1
   for(i=1;i<=6;i++) if(oct[i]!~/^[0-9A-F][0-9A-F]$/) exit 1
   next
  }
  NF && !mac {exit 1}
  $1=="associated:" && $2=="no" {associated=0}
  END {emit()}'
}

stations() {
 command -v iw >/dev/null 2>&1 || return 1
 # Dual-band hotspots may expose a bridge rather than one AP interface.
 if [ -d "/sys/class/net/$1/brif" ]; then
  found=no
  for member in "/sys/class/net/$1/brif/"*; do
   [ -e "$member" ] || continue
   station_dump "$(basename "$member")" || return 1
   found=yes
  done
  [ "$found" = yes ]
  return
 fi
 case "$1" in
  wlan*|ap*|swlan*|softap*|wifi*) ;;
  *) [ -d "/sys/class/net/$1/wireless" ] || return 1;;
 esac
 station_dump "$1"
}

# Only validate existing tether neighbours, with one retry for sleeping clients.
# A reply from a different MAC must not resurrect a disconnected device.
confirm() {
 if [ "$probe" = yes ]; then
  reply=$("$BB" arping -I "$1" -f -c 2 -w 2 "$2" 2>/dev/null)
  status=$?
  if printf '%s\n' "$reply" | awk -v mac="$3" -v addr="$2" '
   {line=toupper($0); if (index(line,"REPLY FROM " addr " [" mac "]")) matched=1}
   END {exit !matched}'; then
   echo "VERIFIED $3"; return
  fi
  case "$reply" in
   *'reply from'*|*'Reply from'*|*'Received '*|*'received '*) return;;
  esac
  [ "$status" != 0 ] || return
 fi
 echo FALLBACK
 # Without raw sockets, never promote stale cache entries.
 if [ "$4" = REACHABLE ]; then echo "$3"; fi
}

neighbours() {
 table=$(ip -4 neigh show dev "$1" </dev/null 2>/dev/null) || return 1
 probe=no
 if [ -x "$BB" ] && "$BB" --list 2>/dev/null | grep -qx arping; then probe=yes; fi
 printf '%s\n' "$table" | awk '
  $1~/^[0-9.]+$/ {
   if(split($1,ip,"[.]")!=4 || ip[1]<1 || ip[1]>=224 || ip[1]==127) next
   for(i=1;i<=4;i++) if(ip[i]!~/^[0-9]+$/ || ip[i]>255) next
   mac=state=""
   for(i=2;i<=NF;i++) {
    if($i=="lladdr") mac=toupper($(i+1))
    if($i~/^(REACHABLE|STALE|PROBE|DELAY|PERMANENT)$/) state=$i
    if($i~/^(FAILED|INCOMPLETE|NOARP)$/) next
   }
   if(state=="" || length(mac)!=17 || mac!~/^[0-9A-F][02468ACE]:/ || split(mac,m,":")!=6) next
   for(i=1;i<=6;i++) if(m[i]!~/^[0-9A-F][0-9A-F]$/) next
   if(mac=="00:00:00:00:00:00" || seen[$1]++) next
   if(state=="REACHABLE") print $1,mac,state
   else cached[++n]=$1 " " mac " " state
  }
  END {for(i=1;i<=n;i++) print cached[i]}' | (
   count=0
   while read -r addr mac state; do
    count=$((count+1))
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

# On-demand comparison only. Keep a scalar for the active interface,
# never an SSID, address, historic manager or the raw Wi-Fi dump.
android_count() {
 dumpsys wifi </dev/null 2>/dev/null | awk -v dev="$1" '
  /^ *Dump of SoftApManager / {inside=1; name=""; up=0; next}
  inside && $1=="mApInterfaceName:" {name=$2}
  inside && $1=="mIfaceIsUp:" {up=($2=="true")}
  inside && $1=="getConnectedClientList().size():" {
   if(name==dev && up && $2~/^[0-9]+$/) {n++; size=$2}
   inside=0
  }
  END {print (n==1 ? size : "unknown")}'
}

read_dashboard() {
 snapshot=$(sh "$BASE/tool.sh" hs-read </dev/null) || return 1
 printf '%s\n' "$snapshot" | awk '$1!="CLIENT"'
 if printf '%s\n' "$snapshot" | grep -qx HS_ON; then
  read -r iface rest < "$BASE/tether-run/context" || return 1
 else
  # A changed routing context invalidates meters, not the new AP inventory.
  links=$(dumpsys tethering </dev/null 2>/dev/null) || return 1
  printf '%s\n' "$links" | grep -Eq 'Tether state:| - (Tethered|Available|Unavailable|LocalHotspot)State' || return 1
  ifaces=$(printf '%s\n' "$links" | awk '$2=="-" && $3=="TetheredState" && $1~/^[a-zA-Z0-9_.-]+$/{print $1}' | sort -u)
  iface=$ifaces
  case "$ifaces" in
   *'
'*) iface=$(printf '%s\n' "$ifaces" | grep -E '^(wlan|ap|swlan|softap|wifi|br_)') || return 1;;
  esac
 fi
 case "$iface" in
  '') echo 'HS_SOURCE disabled'; echo HS_END; return 0;;
  lo|.|..|-*|*[!A-Za-z0-9_.-]*) return 1;;
 esac
 if live=$(stations "$iface"); then
  source=station
 else
  live=$(neighbours "$iface") || return 1
  if printf '%s\n' "$live" | grep -qx FALLBACK; then
   source=neighbor
  elif [ -x "$BB" ] && "$BB" --list 2>/dev/null | grep -qx arping; then
   source=arp
  else
   source=neighbor
  fi
 fi
 # Consult Android when identities are missing or depend on the neighbour
 # cache. A count alone never identifies which device owns a saved route.
 total=unknown
 if [ "$HS_COMPARE" = 1 ] || [ "$source" != station ] || [ -z "$live" ]; then
  total=$(android_count "$iface")
 fi
 if [ "$HS_COMPARE" = 1 ]; then echo "HS_ANDROID $total"; fi
 case "$total" in
  ''|*[!0-9]*) total=unknown;;
  0) live=; source=android;;
  *)
   if [ "$source" = station ] && [ -z "$live" ]; then
    # An empty driver response can coexist with an active Android AP.
    # Do not fill missing slots with unverified cached addresses.
    replies=$(neighbours "$iface") || replies=
    live=$(printf '%s\n' "$replies" | awk '$1=="VERIFIED"{print $2}')
    source=android
   fi;;
 esac
 if [ "$total" != unknown ]; then echo "HS_TOTAL $total"; fi
 echo "HS_SOURCE $source"
 # Join by MAC. The meter is optional and can outlive an association.
 {
  if printf '%s\n' "$snapshot" | grep -qx HS_ON; then
   printf '%s\n' "$snapshot" | awk '$1=="CLIENT" && NF==4 {print "M",toupper($2),$3,$4}'
  fi
  printf '%s\n' "$live"
 } | awk -v total="$total" '
  $1=="VERIFIED" {verified[$2]=1; $0=$2}
  $1=="M" {meter[$2]=$3 " " $4; next}
  NF==1 && length($1)==17 && $1~/^[0-9A-F][02468ACE]:/ && $1!="00:00:00:00:00:00" {
   if(split($1,m,":")!=6) next
   for(i=1;i<=6;i++) if(m[i]!~/^[0-9A-F][0-9A-F]$/) next
   if(!seen[$1]++) ids[++count]=$1
  }
  END {
   # Never guess a subset from a list larger than the reported AP count.
   if(total!="unknown" && count>total+0) {
    for(i=1;i<=count;i++) if(ids[i] in verified) confirmed++
    if(confirmed>total+0) exit 0
    onlyVerified=1
   }
   for(i=1;i<=count;i++) {
    key=ids[i]
    if(!onlyVerified || key in verified) print "CLIENT",key,(key in meter ? meter[key] : "- -")
   }
  }' || return 1
 echo HS_END
}
read_dashboard
