#!/system/bin/sh
# Read-only P0 diagnosis. No rule, settings, profile or engine mutations.
# --probe explicitly performs engine-side requests through the configured outbound.
umask 077
B=/data/adb/alsayed-proxy
export PATH="$B/bin:/data/adb/ksu/bin:/system/bin:/system/xbin"
BIN="$B/sing-box"
CFG="$B/config.json"
mode="$1"
case "$mode" in ''|--snapshot|--probe|--compare) ;; *) echo 'ERROR=invalid_mode'; exit 2;; esac
[ "$(id -u)" = 0 ] || { echo 'ERROR=root_required'; exit 1; }
field(){ printf '%s=%s\n' "$1" "$2"; }
flag(){
 key="$1"; shift
 if "$@" >/dev/null 2>&1; then field "$key" yes; else field "$key" not_confirmed; fi
}
count(){
 printf '%s\n' "$1" | awk -v p="$2" '$0 ~ p {n++} END {print n+0}'
}
# Read-only comparison. Only counters and fixed status labels reach the report.
if [ "$mode" = --compare ]; then
 google_mode(){
  case "$(settings get global private_dns_mode 2>/dev/null)" in
   off) echo off;;
   hostname) if [ "$(settings get global private_dns_specifier 2>/dev/null)" = dns.google ]; then echo google; else echo other; fi;;
   *) echo other;;
  esac
 }
 connected(){
  [ -f "$B/active" ] && [ ! -f "$B/transition" ] &&
   iptables -t mangle -C OUTPUT -j ASPT_OUT 2>/dev/null
 }
 # Read only the server statistics block. Keep server keys in memory to detect
 # counter resets, server changes and incompatible dumpsys formats.
 resolver(){
  dumpsys dnsresolver 2>/dev/null | awk '
   $1=="NetId:" {network=$2; stats=0; next}
   /DNS servers:.*total.*successes.*errors.*timeouts.*internal/ {stats=1; next}
   stats && NF {
    if ($1 !~ /^[0-9a-fA-F:.]+$/ || network !~ /^[0-9]+$/) {stats=0; next}
    server=$1
    if (!sub(/^[^(]*\(/,"")) {print "invalid"; next}
    gsub(/[,)]/," ")
    for (i=1;i<=5;i++) if ($i !~ /^[0-9]+$/) {print "invalid"; next}
    print network "/" server, $1, $2, $3, $4, $5
   }'
 }
 dns_delta(){
  { printf '%s\n' "$start_dns"; echo AFTER; printf '%s\n' "$end_dns"; } | awk '
   /^AFTER$/ {after=1; next}
   NF==0 {next}
   NF!=6 {bad=1; next}
   !after {if ($1 in old) bad=1; old[$1]=1; n++; for(i=2;i<=6;i++) val[$1,i]=$i; next}
   {
    if (!($1 in old)) bad=1
    delete old[$1]; n--
    for(i=2;i<=6;i++) {
     d=$i-val[$1,i]; if(d<0) bad=1
     sum[i]+=d
    }
    rows++
   }
   END {
    if(bad || n!=0) print "resolver=changed"
    else if(!rows) print "resolver=unavailable"
    else {
     print "resolver=measured"
     print "dns_delta=" (sum[2]+0) "/" (sum[3]+0) "/" (sum[4]+0) "/" (sum[5]+0) "/" (sum[6]+0)
    }
   }'
 }
 before=$(google_mode)
 field dns_mode "$before"
 case "$before" in off|google) ;; *) exit 1;; esac
 [ -z "$2" ] || [ "$2" = "$before" ] || exit 1
 connected || { field status disconnected; exit 1; }
 users=$(pm list users 2>/dev/null | sed -n 's/.*UserInfo{\([0-9][0-9]*\):.*/\1/p')
 ids=$(
  for u in $users; do
   pm list packages -U --user "$u" 2>/dev/null
  done | awk '
   $1=="package:com.android.vending" {label="store"}
   $1=="package:com.android.providers.downloads" {label="downloads"}
   $1=="package:com.google.android.gms" || $1=="package:com.google.android.gsf" {label="services"}
   {
    if(label!="") for(i=2;i<=NF;i++) if($i ~ /^uid:[0-9]+$/) {
     sub(/^uid:/,"",$i); print "UID", $i, label
    }
    label=""
   }'
 )
 # No multiline -v arguments. Send the mapping and the samples over stdin.
 # If procfs is restricted, use ss extended output only when UID tags exist.
 samples(){
  printf '%s\n' "$ids"
  for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16; do
   echo SAMPLE
   valid=yes
   for f in tcp tcp6 udp udp6; do
    echo "TABLE $f"
    cat "/proc/net/$f" 2>/dev/null || valid=no
   done
   if [ "$valid" = no ]; then
    echo FALLBACK
    ss -tunae 2>/dev/null || echo UNREADABLE
   fi
   [ "$i" = 16 ] || sleep 1
  done
 }
 aggregate(){
  awk '
   function record(id,kind,st,   g,k) {
    if(!(id in owner)) return
    g=owner[id]
    k=g ":" sample ":" src
    if(kind=="udp") udp[k]++
    else if(st=="01" || st=="ESTAB" || st=="ESTABLISHED") est[k]++
    else if(st=="02" || st=="SYN-SENT") syn[k]++
   }
   $1=="UID" {owner[$2]=$3; known[$3]=1; next}
   $1=="SAMPLE" {sample++; src="proc"; next}
   $1=="TABLE" {proto=substr($2,1,3); next}
   $1=="FALLBACK" {src="ss"; fallback[sample]=1; next}
   $1=="UNREADABLE" {failed[sample]=1; next}
   src=="proc" && $1=="sl" {headers[sample]++; next}
   src=="proc" && $1 ~ /^[0-9]+:$/ && $8 ~ /^[0-9]+$/ {record($8,proto,$4); next}
   src=="ss" && $1 ~ /^(tcp|udp)6?$/ {
    for(i=3;i<=NF;i++) if($i ~ /^uid:[0-9]+$/) {
     sub(/^uid:/,"",$i); tagged[sample]=1
     record($i,substr($1,1,3),$2); break
    }
   }
   END {
    for(i=1;i<=sample;i++) {
     if(failed[i]) continue
     if(fallback[i]) {if(!tagged[i]) continue; src="ss"; used++}
     else {if(headers[i]!=4) continue; src="proc"}
     good++
     for(g in known) {
      k=g ":" i ":" src
      if(est[k]+0>peak[g]+0) peak[g]=est[k]
      if(syn[k]+0>pending[g]+0) pending[g]=syn[k]
      if(udp[k]+0>datagrams[g]+0) datagrams[g]=udp[k]
     }
    }
    print "samples=" (good+0)
    if(!good) {print "socket_source=unavailable"; exit}
    if(used==good) print "socket_source=ss"
    else if(used) print "socket_source=mixed"
    else print "socket_source=proc"
    for(g in known) print g "=" (peak[g]+0) "/" (pending[g]+0) "/" (datagrams[g]+0)
   }'
 }
 start_dns=$(resolver) || start_dns=invalid
 echo READY
 readings=$(samples | aggregate 2>/dev/null) || readings=""
 end_dns=$(resolver) || end_dns=invalid
 [ "$before" = "$(google_mode)" ] && connected || exit 1
 dns=$(dns_delta 2>/dev/null) || dns=""
 case "$dns" in resolver=*) printf '%s\n' "$dns";; *) field resolver unavailable;; esac
 case "$readings" in
  samples=*) printf '%s\n' "$readings";;
  *) field socket_source parser_error; field samples 0;;
 esac
 complete=yes
 for key in store services downloads; do
  printf '%s\n' "$readings" | grep -q "^$key=" || complete=no
 done
 printf '%s\n' "$readings" | grep -qx 'samples=16' || complete=no
 if [ "$complete" = yes ]; then field socket_tables complete; else field socket_tables partial; fi
 if [ -z "$ids" ]; then field uid_map unavailable; fi
 if [ "$complete" = yes ] && printf '%s\n' "$dns" | grep -q '^dns_delta='; then
  field status complete
 else
  field status partial
 fi
 exit 0
fi
echo 'ALSayED P0 REPORT v1'
field 'mode' "$mode"
field 'android_sdk' "$(getprop ro.build.version.sdk)"
field 'abi' "$(getprop ro.product.cpu.abi)"
field 'kernel' "$(uname -r)"
field 'selinux' "$(getenforce 2>/dev/null || echo unknown)"
field 'private_dns_mode' "$(settings get global private_dns_mode 2>/dev/null || echo unknown)"
dnsname=$(settings get global private_dns_specifier 2>/dev/null)
case "$dnsname" in dns.google) field private_dns_hostname dns.google;; ''|null) field private_dns_hostname unset;; *) field private_dns_hostname other_redacted;; esac
field 'offload_disabled' "$(settings get global tether_offload_disabled 2>/dev/null || echo unknown)"
flag core_present test -x "$BIN"
flag active_marker test -f "$B/active"
flag transition_marker test -f "$B/transition"
pid=
[ ! -f "$B/pid" ] || read -r pid < "$B/pid"
case "$pid" in
 ''|*[!0-9]*) field engine_identity not_confirmed;;
 *) if [ "$pid" -gt 1 ] 2>/dev/null && kill -0 "$pid" 2>/dev/null && [ "$(readlink "/proc/$pid/exe" 2>/dev/null)" = "$BIN" ]; then field engine_identity verified; else field engine_identity not_confirmed; fi;;
esac
if [ -x "$BIN" ]; then
 "$BIN" version 2>/dev/null | head -n 1
 if [ -f "$CFG" ]; then flag config_valid "$BIN" check -c "$CFG"; else field config_valid missing; fi
fi
if [ -f "$CFG" ]; then
 flag config_doh grep -Eq '"type"[[:space:]]*:[[:space:]]*"https"' "$CFG"
 flag config_dns_proxy_detour grep -Eq '"detour"[[:space:]]*:[[:space:]]*"proxy"' "$CFG"
 flag config_ipv4_only grep -Eq '"strategy"[[:space:]]*:[[:space:]]*"ipv4_only"' "$CFG"
 flag config_dns_port53 grep -Fq '{"port":53,"action":"hijack-dns"}' "$CFG"
 flag config_dns_hijack grep -Eq '"action"[[:space:]]*:[[:space:]]*"hijack-dns"' "$CFG"
fi
echo '[Routing: presence checks, not end-to-end verification]'
flag phone_output_hook iptables -t mangle -C OUTPUT -j ASPT_OUT
flag phone_prerouting_hook iptables -t mangle -C PREROUTING -j ASPT_IN
flag phone_guard_hook iptables -t filter -C OUTPUT -j ASPT_KILL
flag phone_ipv6_hook ip6tables -t filter -C OUTPUT -j ASPT_V6
flag root_excluded_from_capture iptables -t mangle -C ASPT_OUT -m owner --uid-owner 0 -j RETURN
flag hotspot_guard_v4 iptables -t filter -C FORWARD -j ASPT_HOT_FWD
flag hotspot_guard_v6 ip6tables -t filter -C FORWARD -j ASPT_HOT_FWD
flag transition_guard iptables -t filter -C OUTPUT -j ASPT_SW_OUTPUT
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
routing_load "$B" || exit 1
mark_hex=$(printf '%x' "$MARK")
rules=$(ip -4 rule show 2>/dev/null)
field policy_rule_count "$(count "$rules" "^$TABLE:.*fwmark 0x0*$mark_hex/0x0*$mark_hex.*lookup $TABLE([[:space:]]|$)")"
routes=$(ip -4 route show table "$TABLE" 2>/dev/null)
field local_route_count "$(count "$routes" '^local (default|0[.]0[.]0[.]0/0).*dev lo')"
for family in 4 6; do
 if defaults=$(ip "-$family" route show table all 2>/dev/null); then
  field "default_ipv$family" "$(count "$defaults" '^default ')"
 else field "default_ipv$family" unavailable; fi
done
if interfaces=$(ip -brief link 2>/dev/null); then
 printf '%s\n' "$interfaces" | awk 'NF>=2 {print "interface=" $1 "," $2}'
else field interfaces unavailable; fi
if tether=$(dumpsys tethering 2>/dev/null); then
 printf '%s\n' "$tether" | awk '$2=="-" && $3=="TetheredState" && $1 ~ /^[a-zA-Z0-9_.-]+$/ {print "tethered_interface=" $1}'
else field tethering unavailable; fi
policy=all
[ ! -f "$B/app-mode" ] || read -r policy < "$B/app-mode"
case "$policy" in all|only|exclude) field app_policy "$policy";; *) field app_policy invalid;; esac
echo '[Google package UID inventory]'
# Resolve per-user package UID without dumping all installed apps or account data.
users=$(pm list users 2>/dev/null | sed -n 's/.*UserInfo{\([0-9][0-9]*\):.*/\1/p')
for u in $users; do
 case "$u" in ''|*[!0-9]*) continue;; esac
 for pkg in com.android.vending com.google.android.gms com.google.android.gsf com.android.providers.downloads; do
  info=$(pm list packages -U --user "$u" "$pkg" 2>/dev/null)
  uid=$(printf '%s\n' "$info" | awk -v p="package:$pkg" '$1==p && $2 ~ /^uid:[0-9]+$/ {sub(/^uid:/,"",$2);print $2;exit}')
  [ -n "$uid" ] || continue
  shared=$(pm list packages -U --uid "$uid" --user "$u" 2>/dev/null | awk -v uid="uid:$uid" '$2==uid {n++} END {print n+0}')
  selected=no
  if [ "$policy" = only ] || [ "$policy" = exclude ]; then
   if [ -r "$B/apps-$policy" ] && grep -Fxq "$u|$pkg" "$B/apps-$policy"; then selected=yes; fi
  fi
  # Selection is not effective routing: shared UIDs and system delegation matter.
  printf 'package=%s user=%s uid=%s policy_selected=%s matching_uid_packages=%s\n' "$pkg" "$u" "$uid" "$selected" "$shared"
 done
done
echo '[Resolver and socket snapshot: no raw logs or addresses]'
if resolver=$(dumpsys dnsresolver 2>/dev/null); then
 field resolver_snapshot available
 field resolver_tls_mentions "$(count "$resolver" '[Tt][Ll][Ss]|[Dd][Oo][Tt]')"
 field resolver_validation_mentions "$(count "$resolver" '[Vv]alidat')"
 # Only report counts; raw dumps may contain application query history.
else field resolver_snapshot unavailable; fi
if sockets=$(ss -tunap 2>/dev/null); then
 for port in 53 853 443; do
  pat=":$port([[:space:]]|$)"
  field "socket_port_$port" "$(count "$sockets" "$pat")"
  field "socket_port_$port.netd" "$(printf '%s\n' "$sockets" | awk -v p="$pat" '$0 ~ p && /"netd"/ {n++} END {print n+0}')"
  field "socket_port_$port.udp" "$(printf '%s\n' "$sockets" | awk -v p="$pat" '$0 ~ p && $1=="udp" {n++} END {print n+0}')"
 done
else field socket_snapshot unavailable; fi
echo 'NOTE: socket counts are instantaneous, not packet capture or proof of no leakage.'
if [ "$mode" = --probe ]; then
 echo '[Explicit engine-side probes: no direct fallback is requested]'
 if [ ! -x "$BIN" ] || [ ! -r "$CFG" ] || ! "$BIN" check -c "$CFG" >/dev/null 2>&1; then
  field probes skipped_invalid_core
 else
  probe(){
   key="$1"; url="$2"
   # Never print response bodies or tool logs; config includes credentials.
   if timeout 40 "$BIN" -c "$CFG" -o proxy tools fetch "$url" >/dev/null 2>&1; then
    field "$key" success
   else field "$key" "failed_exit_$?"; fi
  }
  probe proxy_https_ip https://1.1.1.1/cdn-cgi/trace
  probe proxy_https_google_play https://play.google.com/store
  probe proxy_https_google_dns https://dns.google/resolve?name=example.com
  if timeout 40 "$BIN" -c "$CFG" -o proxy tools stun >/dev/null 2>&1; then
   field proxy_stun success
  else field proxy_stun "failed_exit_$?"; fi
 fi
fi
echo 'GOOGLE_PLAY_REAL_ACCEPTANCE=NOT_TESTED_BY_THIS_SCRIPT'
echo 'DNS_LEAK_ACCEPTANCE=NOT_TESTED_BY_THIS_SCRIPT'
echo 'IPV6_LEAK_ACCEPTANCE=NOT_TESTED_BY_THIS_SCRIPT'
echo 'END_P0_REPORT'
