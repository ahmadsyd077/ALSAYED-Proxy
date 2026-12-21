# Supplement the dashboard only. No addresses are saved or used for routing.
# Restrict observations to the single active tether interface.
(
 export PATH=/system/bin:/system/xbin
 iface=$(dumpsys tethering 2>/dev/null | awk '$2=="-" && $3=="TetheredState" {print $1}' | sort -u)
 case "$iface" in ''|lo|-*|*[!A-Za-z0-9_.-]*) exit 0;; esac
 {
  # Some Android builds expose associated Wi-Fi stations before IPv4 resolution.
  if command -v iw >/dev/null 2>&1; then
   iw dev "$iface" station dump 2>/dev/null | awk '$1=="Station"{print $2}'
  fi
  ip neigh show dev "$iface" 2>/dev/null | awk '
   !/FAILED|INCOMPLETE|NOARP/ && /REACHABLE|DELAY|PROBE/ {
    for(i=1;i<NF;i++) if($i=="lladdr") print $(i+1)
   }'
  # On older builds only completed ARP entries are available.
  if [ -r /proc/net/arp ]; then
   awk -v nic="$iface" '$6==nic && $3=="0x2" {print $4}' /proc/net/arp 2>/dev/null
  fi
 } | awk '
  {
   mac=toupper($1)
   if(mac=="00:00:00:00:00:00" || mac!~/^[0-9A-F][02468ACE]:/ || split(mac,p,":")!=6) next
   for(i=1;i<=6;i++) if(p[i]!~/^[0-9A-F][0-9A-F]$/) next
   if(!seen[mac]++) print "VISIBLE",mac
  }'
) 2>/dev/null || :
