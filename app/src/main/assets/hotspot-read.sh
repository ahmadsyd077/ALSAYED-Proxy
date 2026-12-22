#!/system/bin/sh
# Wi-Fi association snapshot, following VPN Hotspot's Soft AP callback source.
# Saved policies and traffic meters remain in the existing core; its neighbour
# inventory is discarded and cannot make a disconnected station visible.
BASE=/data/adb/alsayed-proxy
export PATH="$BASE/bin:/data/adb/ksu/bin:/system/bin:/system/xbin:/vendor/bin"

read_dashboard() {
 snapshot=$(sh "$BASE/tool.sh" hs-read </dev/null) || return 1
 printf '%s\n' "$snapshot" | grep -qx HS_V1 || return 1
 [ -r "$HS_APK" ] && command -v app_process >/dev/null &&
  command -v timeout >/dev/null || return 1
 association=$(CLASSPATH="$HS_APK" timeout 7 app_process /system/bin \
  com.alsayed.proxy.HotspotClients </dev/null 2>/dev/null) || return 1
 live=$(printf '%s\n' "$association" | awk '
  NR==1 {if($0!="SOFTAP_V1") bad=1; next}
  $0=="SOFTAP_END" {if(end++) bad=1; next}
  {
   if(end || $1!="MAC" || NF!=2 || length($2)!=17 ||
      split($2,bytes,":")!=6 || $2=="00:00:00:00:00:00" ||
      bytes[1]!~/^[0-9A-F][02468ACE]$/) {bad=1; next}
   for(i=1;i<=6;i++) if(bytes[i]!~/^[0-9A-F][0-9A-F]$/) bad=1
   if(!seen[$2]++) clients[++count]=$2
  }
  END {
   if(bad || end!=1 || count>128) exit 1
   print "HS_TOTAL",count+0
   for(i=1;i<=count;i++) print clients[i]
  }') || return 1
 total=$(printf '%s\n' "$live" | awk 'NR==1{print $2}')
 printf '%s\n' "$snapshot" | awk '$1!="CLIENT"'
 [ "$HS_COMPARE" != 1 ] || echo "HS_ANDROID $total"
 echo "HS_SOURCE softap"
 echo "HS_TOTAL $total"
 {
  printf '%s\n' "$snapshot" | awk '$1=="CLIENT" && NF==4 && $3!="-" && $4!="-" {print "M",$2,$3,$4}'
  printf '%s\n' "$live" | awk 'NR>1{print $1}'
 } | awk '
  $1=="M" {meter[$2]=$3 " " $4; next}
  NF==1 && !seen[$1]++ {print "CLIENT",$1,($1 in meter ? meter[$1] : "- -")}'
 echo HS_END
}
read_dashboard
