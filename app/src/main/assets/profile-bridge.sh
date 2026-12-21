#!/system/bin/sh
set -eu
umask 077
B=/data/adb/alsayed-proxy
P=$B/profiles
[ "$(id -u)" = 0 ] || { echo "Root required"; exit 1; }
[ -f "$B/tool.sh" ] || { echo "Core not installed"; exit 1; }
mkdir -p "$P"
valid_id() {
 case "$1" in *[!0-9a-f]*|'') return 1;; esac
 [ "${#1}" = 24 ]
}
# Read only the single SOCKS outbound written by the v7 template. Never send
# credentials to the app or put them in the probe command line.
active_proxy() {
 [ -f "$B/active" ] && [ ! -e "$B/transition" ] || return 1
 current=$(cat "$B/pid" 2>/dev/null) || return 1
 case "$current" in ''|*[!0-9]*) return 1;; esac
 [ "$current" = "$pid" ] && [ "$current" -gt 1 ] || return 1
 [ "$(readlink "/proc/$current/exe" 2>/dev/null)" = "$B/sing-box" ] || return 1
 awk -F'"' '
  /^ "outbounds":\[\{$/ {inside=1; next}
  inside && /^ \}\],$/ {inside=0; next}
  !inside {next}
  /^  "type":"socks",$/ {socks++}
  /^  "tag":"proxy",$/ {tag++}
  /^  "server":"[0-9.]+",$/ {h=$4; hosts++}
  /^  "server_port":[0-9]+,$/ {p=$3; gsub(/[:,]/,"",p); ports++}
  /^  "version":"5",$/ {v++}
  /^  "username":"[a-zA-Z0-9._@%+=\/-]*",$/ {u=$4; users++}
  /^  "password":"[a-zA-Z0-9._@%+=:\/-]*"$/ {pw=$4; passwords++}
  END {
   if(inside || socks!=1 || tag!=1 || hosts!=1 || ports!=1 || v!=1 ||
      users!=1 || passwords!=1 || p+0<1 || p+0>65535 || (u=="" && pw!="")) exit 1
   printf "%s:%s",h,p
   if(u!="") printf ":%s:%s",u,pw
  }' "$B/config.json" 2>/dev/null
}
matching_profile() {
 # Same endpoint with different logins may route to different countries.
 # Ambiguous exact duplicates stay unassigned unless just selected by ID.
 match=
 for file in "$P"/*.profile; do
  [ -f "$file" ] || continue
  key=${file##*/}; key=${key%.profile}
  valid_id "$key" || continue
  [ "$(sed -n '2p' "$file")" = "$raw" ] || continue
  if [ "$key" = "$1" ]; then printf '%s' "$key"; return; fi
  if [ -z "$match" ]; then match=$key; else match=ambiguous; fi
 done
 if [ "$match" != ambiguous ]; then printf '%s' "$match"; fi
}
# Internal sync protocol. Only pass it through private process pipes.
# No addresses, credentials or complete rows on error paths.
shared_read() {
 echo SHARED_V1
 [ -f "$P/.catalog-v1" ] || echo FRESH
 for file in "$P"/*.profile; do
  [ -f "$file" ] || continue
  [ ! -L "$file" ] || exit 1
  id=$(basename "$file" .profile)
  valid_id "$id" || exit 1
  awk -v key="$id" '
   NR==1 {name=$0}
   NR==2 {addr=$0; if(addr~/^[0-9.]+:0/) sub(/:0+/,":",addr)}
   NR==3 {mode=$0}
   END {
    if (NR<2 || NR>3 || length(name)>64 || length(addr)>550 ||
        name~/[^a-zA-Z0-9._ -]/ || addr~/[^a-zA-Z0-9._@%+=:\/-]/) exit 1
    if (!length(mode)) mode="both"
    if (mode!~/^(both|tcp|udp|uot)$/) exit 1
    print "ROW|" key "|" mode "|" name "|" addr
   }' "$file" || exit 1
 done
 if [ -f "$B/tether-policy" ]; then
  awk 'length($2)==24 && $2~/^[a-f0-9]+$/ && !seen[$2]++ {print "BOUND|" $2}' "$B/tether-policy" || exit 1
 fi
 echo END_SHARED
}
shared_apply() {
 # Validate and stage the full batch before any live file changes.
 tmp=$(mktemp -d "$P/.sync.XXXXXX") || exit 1
 trap 'rm -rf "$tmp"' EXIT
 finished=0
 while IFS='|' read -r op id a b c d extra; do
  [ "$finished" = 0 ] && [ -z "$extra" ] || exit 1
  if [ "$op" = END_SYNC ]; then finished=1; continue; fi
  valid_id "$id" || exit 1
  file="$P/$id.profile"
  [ ! -L "$file" ] && [ ! -e "$tmp/$id" ] || exit 1
  : > "$tmp/$id"
  mode=both
  case "$op" in
   NEW) [ ! -e "$file" ] || exit 1; name=$a; raw=$b;;
   EDIT|DEL)
    [ -f "$file" ] && [ "$a" = "$(sed -n '1p' "$file")" ] && [ "$b" = "$(sed -n '2{s/^\([0-9.]*:\)0*/\1/;p;}' "$file")" ] || exit 1
    if [ -f "$B/tether-policy" ] && grep -q " $id$" "$B/tether-policy"; then
     [ "$op" != DEL ] && [ ! -d "$B/tether-run" ] || exit 1
    fi
    if [ "$op" = DEL ]; then
     [ ! -f "$B/active" ] && [ ! -e "$B/transition" ] || exit 1
     echo "$id" >> "$tmp/deletes"
     continue
    fi
    mode=$(sed -n '3p' "$file")
    case "$mode" in '') mode=both;; both|tcp|udp|uot) ;; *) exit 1;; esac
    name=$c; raw=$d;;
   *) exit 1;;
  esac
  printf '%s\n%s\n' "$name" "$raw" | awk '
   NR==1 {if(!length($0)||length($0)>64||/[^a-zA-Z0-9._ -]/)exit 1}
   NR==2 {
    if(length($0)>550 || /[^a-zA-Z0-9._@%+=:\/-]/)exit 1
    n=split($0,v,":")
    if(n!=2 && (n<4 || !length(v[3]) || (n==4 && !length(v[4]))))exit 1
    if(v[2]!~/^[1-9][0-9]*$/ || v[2]>65535 || split(v[1],ip,".")!=4)exit 1
    for(i=1;i<=4;i++) if(ip[i]!~/^(0|[1-9][0-9]?[0-9]?)$/ || ip[i]>255)exit 1
   }
   END{if(NR!=2)exit 1}' || exit 1
  printf '%s\n%s\n%s\n' "$name" "$raw" "$mode" > "$tmp/$id.profile"
 done
 [ "$finished" = 1 ] || exit 1
 for file in "$tmp"/*.profile; do
  [ -f "$file" ] || continue
  mv -f "$file" "$P/"
 done
 if [ -f "$tmp/deletes" ]; then
  while read -r id; do rm -f "$P/$id.profile"; done < "$tmp/deletes"
 fi
 : > "$P/.catalog-v1"
 shared_read
}
case "${1:-}" in
 shared-read) shared_read;;
 shared-apply)
  if [ "${3:-}" != locked ]; then
   exec "$B/bin/busybox" flock -n "$B/operation.lock" /system/bin/sh "$0" shared-apply - locked
  fi
  shared_apply;;
 list|list-modes)
  for f in "$P"/*.profile; do
   [ -f "$f" ] || continue
   id=${f##*/}; id=${id%.profile}
   valid_id "$id" || continue
   name=$(sed -n '1p' "$f")
   raw=$(sed -n '2p' "$f")
   host=${raw%%:*}; tail=${raw#*:}; port=${tail%%:*}
   case "$name:$host:$port" in *'|'*) continue;; esac
   suffix=
   if [ "$1" = list-modes ]; then
    mode=$(sed -n '3p' "$f")
    case "${mode:-both}" in both|tcp|udp|uot) suffix="|${mode:-both}";; *) continue;; esac
   fi
   printf '%s|%s|%s:%s%s\n' "$id" "$name" "$host" "$port" "$suffix"
  done;;
 export-link)
  id=${2:-}
  valid_id "$id" || exit 1
  file="$P/$id.profile"
  [ -f "$file" ] && [ ! -L "$file" ] || exit 1
  # Reject lines exceeding CoreClient's capture limit instead of truncating credentials.
  awk 'NR > 3 || length($0) > 650 {bad=1} {line[NR]=$0}
       END {if (bad || NR<2) exit 1; print line[1]; print line[2]; print "END_PROFILE"}' "$file";;
 save)
  IFS= read -r name || exit 1
  IFS= read -r raw || exit 1
  keep=
  IFS= read -r keep || :
  case "$keep" in ""|keep-auth) ;; *) exit 1;; esac
  case "$name" in ''|*[!a-zA-Z0-9._\ -]*) echo "Invalid name"; exit 1;; esac
  [ "${#name}" -le 64 ] || exit 1
  case "$raw" in ''|*[!a-zA-Z0-9._@%+=:/-]*) echo "Invalid proxy characters"; exit 1;; esac
  host=${raw%%:*}; tail=${raw#*:}
  [ "$raw" != "$tail" ] || exit 1
  port=${tail%%:*}
  case "$port" in ''|*[!0-9]*) echo "Invalid port"; exit 1;; esac
  raw=$(printf '%s\n' "$raw" | sed 's/^\([0-9.]*:\)0*/\1/') || exit 1
  tail=${raw#*:}; port=${tail%%:*}
  [ -n "$port" ] && [ "$port" -ge 1 ] && [ "$port" -le 65535 ] || exit 1
  printf '%s\n' "$host" | awk -F. 'NF!=4{exit 1} {for(i=1;i<=4;i++) if($i !~ /^[0-9]+$/ || $i>255 || length($i)>3) exit 1}' || { echo "Invalid IPv4"; exit 1; }
  id=${2:-}
  if [ -n "$id" ]; then
    valid_id "$id" && [ -f "$P/$id.profile" ] || exit 1
  else
    id=$(od -An -tx1 -N12 /dev/urandom | tr -d ' \n')
    valid_id "$id" || exit 1
  fi
  if [ "$keep" = keep-auth ]; then
   [ -f "$P/$id.profile" ] && [ "$tail" = "$port" ] || exit 1
   oldraw=$(sed -n '2p' "$P/$id.profile")
   oldrest=$(printf '%s' "$oldraw" | cut -d: -f2-)
   oldport=$(printf '%s' "$oldrest" | cut -d: -f1)
   if [ "$oldrest" != "$oldport" ]; then
    auth=$(printf '%s' "$oldrest" | cut -d: -f2-)
    case "$auth" in *[!a-zA-Z0-9._@%+=:/-]*|'' ) exit 1;; esac
    raw="$raw:$auth"
   fi
  fi
  mode=
  IFS= read -r mode || :
  if [ -z "$mode" ] && [ -f "$P/$id.profile" ]; then mode=$(sed -n '3p' "$P/$id.profile"); fi
  case "${mode:-both}" in both|tcp|udp|uot) ;; *) exit 1;; esac
  if [ -d "$B/tether-run" ] && grep -q " $id$" "$B/tether-policy"; then echo "Stop hotspot routing before editing this profile"; exit 1; fi
  tmp="$P/$id.tmp"
  printf '%s\n%s\n%s\n' "$name" "$raw" "${mode:-both}" > "$tmp"
  chmod 600 "$tmp"
  mv -f "$tmp" "$P/$id.profile"
  echo "PROFILE_SAVED $id";;
 duplicate)
  id=${2:-}
  valid_id "$id" || exit 1
  [ -f "$P/$id.profile" ] || exit 1
  new=$(od -An -tx1 -N12 /dev/urandom | tr -d ' \n')
  valid_id "$new" || exit 1
  cp "$P/$id.profile" "$P/$new.profile"
  chmod 600 "$P/$new.profile"
  echo "PROFILE_DUPLICATED";;
 test|active-test)
  id=${2:-}
  if [ "$1" = active-test ]; then
   [ -z "$id" ] || valid_id "$id" || exit 1
   pid=$(cat "$B/pid" 2>/dev/null) || exit 1
   raw=$(active_proxy) || exit 1
  else
   valid_id "$id" || exit 1
   f="$P/$id.profile"
   [ -f "$f" ] || exit 1
   raw=$(sed -n '2p' "$f")
  fi
  case "$raw" in ''|*[!a-zA-Z0-9._@%+=:/-]*) exit 1;; esac
  host=${raw%%:*}
  tail=${raw#*:}
  port=${tail%%:*}
  printf '%s\n' "$host" | awk -F. 'NF!=4{exit 1}{for(i=1;i<=4;i++)if($i!~/^(0|[1-9][0-9]*)$/ || $i>255)exit 1}' || exit 1
  case "$port" in ''|*[!0-9]*) exit 1;; esac
  [ "$port" -ge 1 ] && [ "$port" -le 65535 ] || exit 1
  user=''
  pass=''
  if [ "$tail" != "$port" ]; then
    auth=${tail#*:}
    user=${auth%%:*}
    pass=${auth#*:}
  fi
  [ -x "$B/bin/curl.real" ] || { echo "Curl unavailable"; exit 1; }
  trace=$({
    printf 'proxy = "socks5h://%s:%s"\n' "$host" "$port"
    if [ -n "$user" ]; then printf 'proxy-user = "%s:%s"\n' "$user" "$pass"; fi
  } | "$B/bin/curl.real" -q --config - --noproxy "" --connect-timeout 15 --max-time 30 -fsS -w '\nASPT_TCP=%{time_connect}\nASPT_TIME=%{time_total}\n' https://1.1.1.1/cdn-cgi/trace 2>/dev/null) || { echo "TEST_FAILED"; exit 1; }
  if [ "$1" = active-test ]; then
   owner=$(matching_profile "$id")
   now=$(active_proxy) || exit 1
   [ "$now" = "$raw" ] || exit 1
   printf 'ACTIVE_PROFILE=%s\n' "$owner"
   ticks=$(awk 'NR==1 {print $22}' "/proc/$pid/stat" 2>/dev/null) || ticks=
   case "$ticks" in ''|*[!0-9]*) ;; *) printf 'SAMPLE_SESSION=%s:%s\n' "$pid" "$ticks";; esac
   if [ -n "$owner" ]; then
    # Only the validated display name may leave the profile store.
    name=$(sed -n '1p' "$P/$owner.profile" 2>/dev/null) || name=
    case "$name" in ''|*[!a-zA-Z0-9._\ -]*) ;; *)
     if [ "${#name}" -le 64 ]; then printf 'PROFILE_NAME=%s\n' "$name"; fi;;
    esac
   fi
  fi
  printf '%s\n' "$trace" | awk '
   /^ASPT_TCP=[0-9]+[.][0-9]+$/ {sub(/^ASPT_TCP=/,""); if($0+0>0)printf "TCP_MS=%.0f\n",$0*1000}
   /^ASPT_TIME=[0-9]+[.][0-9]+$/ {sub(/^ASPT_TIME=/,"");printf "LATENCY_MS=%.0f\n",$0*1000; ok++}
   /^ip=[0-9a-fA-F:.]+$/ && length($0)<=48 {sub(/^ip=/,"");print "EXIT_IP=" $0; ips++}
   /^loc=[A-Z][A-Z]$/ {sub(/^loc=/,"");print "EXIT_COUNTRY=" $0}
   END{if(ok!=1 || ips!=1)exit 1}';;
 connect)
  id=${2:-}
  valid_id "$id" || exit 1
  f="$P/$id.profile"
  [ -f "$f" ] || { echo "Profile missing"; exit 1; }
  raw=$(sed -n '2p' "$f")
  mode=$(sed -n '3p' "$f")
  case "${mode:-both}" in
   both) set -- switch-profile;;
   tcp|udp|uot)
    grep -q '^ switch-transport)' "$B/tool.sh" || { echo UPDATE_CORE; exit 1; }
    set -- switch-transport "$mode";;
   *) exit 1;;
  esac
  printf '%s\n' "$raw" | sh "$B/tool.sh" "$@";;
 delete)
  [ ! -f "$B/active" ] && [ ! -f "$B/transition" ] || { echo "Disconnect before deleting a profile"; exit 1; }
  id=${2:-}
  valid_id "$id" || exit 1
  [ -f "$P/$id.profile" ] || exit 1
  if [ -f "$B/tether-policy" ] && grep -q " $id$" "$B/tether-policy"; then echo "Remove hotspot assignments first"; exit 1; fi
  rm -f "$P/$id.profile"
  echo "PROFILE_DELETED";;
 *) echo "Unsupported operation"; exit 1;;
esac
