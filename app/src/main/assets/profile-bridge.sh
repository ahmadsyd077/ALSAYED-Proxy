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
case "${1:-}" in
 list)
  for f in "$P"/*.profile; do
   [ -f "$f" ] || continue
   id=${f##*/}; id=${id%.profile}
   valid_id "$id" || continue
   name=$(sed -n '1p' "$f")
   raw=$(sed -n '2p' "$f")
   host=${raw%%:*}; tail=${raw#*:}; port=${tail%%:*}
   case "$name:$host:$port" in *'|'*) continue;; esac
   printf '%s|%s|%s:%s\n' "$id" "$name" "$host" "$port"
  done;;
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
  [ "$port" -ge 1 ] && [ "$port" -le 65535 ] || exit 1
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
  tmp="$P/$id.tmp"
  printf '%s\n%s\n' "$name" "$raw" > "$tmp"
  chmod 600 "$tmp"
  mv -f "$tmp" "$P/$id.profile"
  echo "PROFILE_SAVED";;
 duplicate)
  id=${2:-}
  valid_id "$id" || exit 1
  [ -f "$P/$id.profile" ] || exit 1
  new=$(od -An -tx1 -N12 /dev/urandom | tr -d ' \n')
  valid_id "$new" || exit 1
  cp "$P/$id.profile" "$P/$new.profile"
  chmod 600 "$P/$new.profile"
  echo "PROFILE_DUPLICATED";;
 test)
  id=${2:-}
  valid_id "$id" || exit 1
  f="$P/$id.profile"
  [ -f "$f" ] || exit 1
  raw=$(sed -n '2p' "$f")
  host=${raw%%:*}
  tail=${raw#*:}
  port=${tail%%:*}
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
  } | "$B/bin/curl.real" -q --config - --noproxy "" --connect-timeout 15 --max-time 30 -fsS -w '\nASPT_TIME=%{time_total}\n' https://1.1.1.1/cdn-cgi/trace 2>/dev/null) || { echo "TEST_FAILED"; exit 1; }
  printf '%s\n' "$trace" | awk '
   /^ASPT_TIME=[0-9]+[.][0-9]+$/ {sub(/^ASPT_TIME=/,"");printf "LATENCY_MS=%.0f\n",$0*1000; ok=1}
   /^ip=[0-9a-fA-F:.]+$/ && length($0)<=48 {sub(/^ip=/,"");print "EXIT_IP=" $0}
   /^loc=[A-Z][A-Z]$/ {sub(/^loc=/,"");print "EXIT_COUNTRY=" $0}
   END{if(!ok)exit 1}';;
 connect)
  id=${2:-}
  valid_id "$id" || exit 1
  f="$P/$id.profile"
  [ -f "$f" ] || { echo "Profile missing"; exit 1; }
  raw=$(sed -n '2p' "$f")
  printf '%s\n' "$raw" | sh "$B/tool.sh" switch-profile;;
 delete)
  [ ! -f "$B/active" ] && [ ! -f "$B/transition" ] || { echo "Disconnect before deleting a profile"; exit 1; }
  id=${2:-}
  valid_id "$id" || exit 1
  [ -f "$P/$id.profile" ] || exit 1
  rm -f "$P/$id.profile"
  echo "PROFILE_DELETED";;
 *) echo "Unsupported operation"; exit 1;;
esac
