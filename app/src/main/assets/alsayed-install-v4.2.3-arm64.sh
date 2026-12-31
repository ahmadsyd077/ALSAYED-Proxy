#!/system/bin/sh
set -eu
umask 077
export PATH=/data/adb/ksu/bin:/system/bin:/system/xbin
B=/data/adb/alsayed-proxy
BB=$B/bin/busybox
root_uid=$(id -u 2>/dev/null) || root_uid=
if [ "${1:-}" != --compat-check ]; then
 [ "$root_uid" = 0 ] || { echo 'Root required'; exit 1; }
fi
# ALSAYED Proxy Manager v4.2.3 v7 compatibility candidate (Google DNS)
# Reuse an existing project directory instead of refusing installation.
# Keep existing user data; replace only installer-managed files below.
BACKUP=
BACKUP_READY=0
INSTALL_COMMITTED=0
BOOTSTRAP_STAGE=
cleanup_bootstrap(){
 if [ -n "$BOOTSTRAP_STAGE" ]; then rm -rf "$BOOTSTRAP_STAGE" || :; fi
}
finish_install(){
 rc=$?
 trap - EXIT
 cleanup_bootstrap
 if [ "$rc" -ne 0 ] && [ "$BACKUP_READY" = 1 ] && [ "$INSTALL_COMMITTED" != 1 ]; then
  echo "Installation failed (exit $rc); restoring the previous installation..."
  if rm -rf "$B" && mkdir -p -m 700 "$B" && cp -pR "$BACKUP/." "$B/" && chmod 700 "$B"; then
   echo "Previous installation restored successfully. Backup retained at: $BACKUP"
  else
   echo "Automatic restore could not complete. Original backup retained at: $BACKUP"
  fi
 elif [ "$rc" -ne 0 ]; then
  echo "Installation failed (exit $rc). No complete previous installation was available for automatic restore."
 fi
 exit "$rc"
}
trap finish_install EXIT
install_idle(){
 [ ! -d "$B/tether-run" ] && [ ! -f "$B/active" ] && [ ! -f "$B/transition" ]
}
if [ "${1:-}" != --compat-check ]; then
 install_idle || { echo "Stop the current connection before updating"; exit 1; }
fi
# Select only a native ABI advertised by Android and compatible with the kernel.
# Kept identical in the installer and the generated engine tool.
select_platform(){
 platform_sdk=$1; platform_primary=$2; platform_abis=$3; platform_kernel=$4
 ABI=; ARCH=; LINUX_ARCH=
 case "$platform_sdk" in ''|*[!0-9]*) echo 'Cannot determine Android SDK' >&2; return 1;; esac
 [ "$platform_sdk" -ge 26 ] || { echo 'Android 8 or newer is required' >&2; return 1; }
 [ -n "$platform_abis" ] || platform_abis=$platform_primary
 case "$platform_kernel" in
  aarch64|arm64)
   case ",$platform_abis," in *,arm64-v8a,*) ABI=arm64-v8a;; *,armeabi-v7a,*) ABI=armeabi-v7a;; esac;;
  armv7*|armv8l)
   case ",$platform_abis," in *,armeabi-v7a,*) ABI=armeabi-v7a;; esac;;
  x86_64|amd64)
   case ",$platform_abis," in *,x86_64,*) ABI=x86_64;; *,x86,*) ABI=x86;; esac;;
  i386|i486|i586|i686|x86)
   case ",$platform_abis," in *,x86,*) ABI=x86;; esac;;
 esac
 case "$ABI" in
  arm64-v8a) ARCH=arm64; LINUX_ARCH=arm64;;
  armeabi-v7a) ARCH=arm; LINUX_ARCH=armv7;;
  x86_64) ARCH=amd64; LINUX_ARCH=amd64;;
  x86) ARCH=386; LINUX_ARCH=386;;
  *) echo 'No supported native Android ABI matches the kernel' >&2; return 1;;
 esac
}
read_platform(){
 SDK=$(getprop ro.build.version.sdk 2>/dev/null) || SDK=
 PRIMARY_ABI=$(getprop ro.product.cpu.abi 2>/dev/null) || PRIMARY_ABI=
 ABIS=$(getprop ro.product.cpu.abilist 2>/dev/null) || ABIS=
 KERNEL=$(uname -m 2>/dev/null) || KERNEL=
 select_platform "$SDK" "$PRIMARY_ABI" "$ABIS" "$KERNEL"
}
netfilter4_ok(){
 iptables -t mangle -S >/dev/null && iptables -t filter -S >/dev/null
}
netfilter6_ok(){
 ip6tables -t filter -S >/dev/null
}
tproxy_help_ok(){
 iptables -t mangle -j TPROXY --help >/dev/null 2>&1
}
tools_available(){
 (
  PATH="$B/bin:$PATH"
  for cmd in ip iptables ip6tables awk grep sed tar sha256sum nohup timeout readlink; do
   command -v "$cmd" >/dev/null 2>&1 || exit 1
  done
 )
}
routing_readable(){
 (
  PATH="$B/bin:$PATH"
  ip -4 rule show >/dev/null && ip -4 route show table main >/dev/null
 )
}
# Private curl bootstrap; never overwrite root manager tools.
discover_busybox(){
 KBB=
 for c in "$BB" /data/adb/ksu/bin/busybox /data/adb/magisk/busybox /data/adb/ap/bin/busybox /data/adb/apatch/bin/busybox /system/bin/busybox /system/xbin/busybox; do
  [ -x "$c" ] && "$c" --list >/dev/null 2>&1 || continue
  KBB=$c; break
 done
}
curl_usable(){
 [ -x "$1" ] || return 1
 # Pin the tested release; older curl builds (including 8.8.0-DEV) are not reused.
 "$1" --version 2>/dev/null | grep -q '^curl 8[.]24[.]0 ' || return 1
 "$1" --version 2>/dev/null | grep -qi 'https' || return 1
 "$1" --help all 2>/dev/null | grep -q -- '--socks5-hostname' || return 1
 return 0
}
bootstrap_specs(){
 case "$ABI" in
  arm64-v8a) arch=aarch64; expected_size=4364088; archive_digest=1ff775b469c890c308c60aa00ce4f1cd418540087ec505ddf3b918515b9c1fe0; binary_digest=da4d3e5d72771f45c864a72fb90c4bbd283339acd5a113a08066de74821c7da4; bb_digest=4d60ab3f5a59ebb2ca863f2f514e6924401b581e9b64f602665c008177626651;;
  armeabi-v7a) arch=armv7; expected_size=3397444; archive_digest=2b52e0ebd995ae2d16f7a6536163b5cec3fe3e9f436bd4a44922a15b8b9e6bb5; binary_digest=0cbf6b126df4dfe153765ce9b8aed0a1d4021bf998f03bafc8633a06d765fc65; bb_digest=7edf6024ed2305dc7bc5d91bad6a8f0ebffbecdd41b8a861d0ced297a5ea1b6d;;
  x86_64) arch=x86_64; expected_size=4263948; archive_digest=baedef270fcafd7aa5cbf45a53848ac50d8ad26478a205bc1eb5c0c79155b7a6; binary_digest=1163713151c5c50a9c0bca1dfc3d9a1789d84fd99177ef81c94fbc6a1b1a885c; bb_digest=060844b0769f7a50262854af027c4d6076a212d160a51309b53057cfb7122900;;
  x86) arch=i686; expected_size=4278864; archive_digest=a10aef2fa5d32737bc4629fb8cb3b2230ae392dc2a3814335466d978d2dbc292; binary_digest=5e15776588568174de456c5b7a956031661f0884c2614f7d206d6cbc7df74ee5; bb_digest=52def0088cd6e55a6fec699e92c5952b4539f7fb68d7be847d8a82003ed21b7b;;
  *) echo 'No verified bootstrap assets for ABI'; return 1;;
 esac
}
bb_available(){
 [ -n "$1" ] && [ -x "$1" ] || return 1
 applets=$("$1" --list 2>/dev/null) || return 1
 for applet in flock httpd nohup; do
  printf '%s\n' "$applets" | grep -qx "$applet" || return 1
 done
}
find_curl_candidate(){
 if curl_usable "$B/bin/curl.real"; then printf '%s\n' "$B/bin/curl.real"; return 0; fi
 for c in /data/adb/ksu/bin/curl.real /data/adb/magisk/curl /data/adb/ap/bin/curl /data/adb/apatch/bin/curl /system/bin/curl /system/xbin/curl; do
  [ -x "$c" ] || continue
  [ "$(od -An -N4 -tx1 "$c" | tr -d ' \n')" = 7f454c46 ] || continue
  curl_usable "$c" || continue
  printf '%s\n' "$c"; return 0
 done
 return 1
}
bootstrap_plan(){
 if bb_available "$KBB" && find_curl_candidate >/dev/null; then
  echo 'BOOTSTRAP_READY'
 else
  printf 'BOOTSTRAP_REQUIRED=%s\n' "$ABI"
 fi
}
bootstrap_sha_ok(){
 [ "$(sha256sum "$1" | awk '{print $1}')" = "$2" ]
}
validate_bootstrap_stage(){
 # All bytes here have been copied into a root-only directory.
 bootstrap_sha_ok "$1/busybox" "$bb_digest" || { echo 'Bootstrap BusyBox checksum mismatch'; return 1; }
 [ "$(wc -c < "$1/curl.tar.xz" | tr -d ' ')" = "$expected_size" ] || { echo 'Bootstrap curl archive size mismatch'; return 1; }
 bootstrap_sha_ok "$1/curl.tar.xz" "$archive_digest" || { echo 'Bootstrap curl archive checksum mismatch'; return 1; }
 chmod 700 "$1/busybox" || return 1
 bb_available "$1/busybox" || { echo 'Bootstrap BusyBox lacks required applets'; return 1; }
 "$1/busybox" tar -xJOf "$1/curl.tar.xz" curl > "$1/curl" || return 1
 bootstrap_sha_ok "$1/curl" "$binary_digest" || { echo 'Bootstrap curl binary checksum mismatch'; return 1; }
 chmod 700 "$1/curl" || return 1
 curl_usable "$1/curl" || { echo 'Bootstrap curl is not usable'; return 1; }
}

# A structured, read-only diagnostic. Never create profiles, write routing rules,
# download dependencies or run the engine. A TPROXY help result is not a kernel test.
compatibility_report(){
 r_root=UNKNOWN; r_platform=UNKNOWN; r_abi=UNKNOWN
 r_nf4=UNKNOWN; r_nf6=UNKNOWN; r_tproxy=UNKNOWN; r_tools=UNKNOWN
 r_routing=UNKNOWN; r_idle=UNKNOWN; r_bootstrap=UNKNOWN; r_engine=UNKNOWN
 if [ "$root_uid" = 0 ]; then
  r_root=OK
  if read_platform >/dev/null 2>&1; then
   r_platform=OK; r_abi=$ABI
   discover_busybox
   plan=$(bootstrap_plan)
   case "$plan" in BOOTSTRAP_READY) r_bootstrap=READY;; BOOTSTRAP_REQUIRED=*) r_bootstrap=DOWNLOAD;; esac
  else
   case "$SDK" in ''|*[!0-9]*) :;; *)
    if [ -n "$KERNEL" ] && { [ -n "$ABIS" ] || [ -n "$PRIMARY_ABI" ]; }; then r_platform=FAIL; fi;;
   esac
  fi
  if netfilter4_ok 2>/dev/null; then r_nf4=OK; else r_nf4=FAIL; fi
  if netfilter6_ok 2>/dev/null; then r_nf6=OK; else r_nf6=FAIL; fi
  if tproxy_help_ok; then r_tproxy=OK; else r_tproxy=FAIL; fi
  if tools_available; then r_tools=OK; else r_tools=FAIL; fi
  if routing_readable 2>/dev/null; then r_routing=OK; fi
  if install_idle; then r_idle=OK; else r_idle=FAIL; fi
  if [ -x "$B/sing-box" ]; then r_engine=FOUND; else r_engine=MISSING; fi
 else
  case "$root_uid" in ''|*[!0-9]*) :;; *) r_root=FAIL;; esac
 fi
 printf 'COMPAT|%s|%s\n' BEGIN 1 ROOT "$r_root" PLATFORM "$r_platform" ABI "$r_abi" \
  NF4 "$r_nf4" NF6 "$r_nf6" TPROXY "$r_tproxy" TOOLS "$r_tools" ROUTING "$r_routing" \
  IDLE "$r_idle" BOOTSTRAP "$r_bootstrap" ENGINE "$r_engine" END 1
}
if [ "${1:-}" = --compat-check ]; then
 compatibility_report
 exit 0
fi
# Original installation gates, rechecked after the diagnostic/confirmation.
read_platform || exit 1
printf 'Android SDK: %s; native ABI: %s; kernel: %s\n' "$SDK" "$ABI" "$KERNEL"
netfilter4_ok && netfilter6_ok || { echo 'Required netfilter tables unavailable'; exit 1; }
tproxy_help_ok || { echo 'TPROXY userspace support unavailable'; exit 1; }
discover_busybox
bootstrap_specs || exit 1
if [ "${1:-}" = --bootstrap-check ]; then
 bootstrap_plan
 exit 0
fi
# App downloads only fixed upstream releases. Recheck copied bytes before any
# execution or changes to the previous installation.
if [ -n "${ALSAYED_BOOTSTRAP_DIR:-}" ]; then
 BOOTSTRAP_STAGE=$(mktemp -d /data/adb/alsayed-bootstrap.XXXXXX)
 chmod 700 "$BOOTSTRAP_STAGE"
 cp "$ALSAYED_BOOTSTRAP_DIR/busybox" "$BOOTSTRAP_STAGE/busybox"
 cp "$ALSAYED_BOOTSTRAP_DIR/curl.tar.xz" "$BOOTSTRAP_STAGE/curl.tar.xz"
 validate_bootstrap_stage "$BOOTSTRAP_STAGE" || exit 1
 echo 'App-provided bootstrap verified'
fi
if [ -f "$B/tool.sh" ]; then
 BACKUP=$(mktemp -d /data/adb/alsayed-backup.XXXXXX)
 chmod 700 "$BACKUP"
 cp -pR "$B/." "$BACKUP/"
 BACKUP_READY=1
 echo "Backup: $BACKUP"
fi
mkdir -p -m 700 "$B/bin"
chmod 700 "$B" "$B/bin"
if ! curl_usable "$B/bin/curl.real"; then
 candidate=$(find_curl_candidate) || candidate=
 if [ -n "$candidate" ]; then
  cp "$candidate" "$B/bin/curl.real.new"
 elif [ -n "$BOOTSTRAP_STAGE" ]; then
  cp "$BOOTSTRAP_STAGE/curl" "$B/bin/curl.real.new"
 else
  [ -n "$KBB" ] || { echo 'No bootstrap BusyBox or usable curl; install a trusted BusyBox or provide curl'; exit 1; }
  (
   set -e
   d=$("$KBB" mktemp -d "$B/curl-download.XXXXXX")
   trap 'rm -rf "$d"' EXIT
   url="https://github.com/stunnel/static-curl/releases/download/8.24.0/curl-linux-$arch-musl-8.24.0.tar.xz"
   echo "Downloading pinned curl 8.24.0 for $ABI (resumable)..."
   downloaded=0
   attempt=1
   while [ "$attempt" -le 6 ]; do
    echo "Download attempt $attempt/6"
    if ! "$KBB" wget -c -T 60 -O "$d/curl.tar.xz" "$url"; then
     echo 'Download interrupted; retaining partial data for resume.'
    fi
    if [ -s "$d/curl.tar.xz" ]; then
     archive_size=$("$KBB" wc -c < "$d/curl.tar.xz" | tr -d ' ')
     if [ "$archive_size" = "$expected_size" ]; then
      actual_archive=$("$KBB" sha256sum "$d/curl.tar.xz" | awk '{print $1}')
      if [ "$actual_archive" = "$archive_digest" ]; then downloaded=1; break; fi
      echo 'Complete archive checksum mismatch; restarting this download.'
      rm -f "$d/curl.tar.xz"
     elif [ "$archive_size" -gt "$expected_size" ]; then
      echo 'Unexpected archive size; restarting this download.'
      rm -f "$d/curl.tar.xz"
     fi
    fi
    attempt=$((attempt+1))
    [ "$attempt" -le 6 ] && sleep 3
   done
   [ "$downloaded" = 1 ] || { echo 'curl archive download failed or checksum mismatch'; exit 1; }
   entry=$("$KBB" tar -tJf "$d/curl.tar.xz" | awk '$0=="curl" {print; exit}')
   [ "$entry" = curl ] || { echo 'curl archive entry missing'; exit 1; }
   "$KBB" tar -xJOf "$d/curl.tar.xz" curl > "$d/curl"
   actual_binary=$("$KBB" sha256sum "$d/curl" | awk '{print $1}')
   [ "$actual_binary" = "$binary_digest" ] || { echo 'curl binary checksum mismatch'; exit 1; }
   chmod 700 "$d/curl"
   "$d/curl" --version > "$d/version"
   grep -q '^curl 8[.]24[.]0 ' "$d/version" || { echo 'Unexpected curl version'; exit 1; }
   grep -qi 'https' "$d/version" || { echo 'curl HTTPS support missing'; exit 1; }
   "$d/curl" --help all | grep -q -- '--socks5-hostname' || { echo 'curl SOCKS5H support missing'; exit 1; }
   cp "$d/curl" "$B/bin/curl.real.new"
  )
 fi
 chmod 700 "$B/bin/curl.real.new"
 curl_usable "$B/bin/curl.real.new" || { rm -f "$B/bin/curl.real.new"; echo 'Downloaded curl is not usable'; exit 1; }
 mv -f "$B/bin/curl.real.new" "$B/bin/curl.real"
fi

cat > "$B/bin/curl.new" <<'ASPT_CURL'
#!/system/bin/sh
B=/data/adb/alsayed-proxy
REAL=$B/bin/curl.real
BB=$B/bin/busybox
[ -x "$BB" ] || exec "$REAL" "$@"
# v6: invoke nslookup directly, sequentially. Do not wrap it with BusyBox timeout.
# Keep Fake-IP DNS answers when returned by the active network; TLS stays enabled.
hosts=
for arg in "$@"; do
 case "$arg" in
 https://*) h=${arg#https://}; h=${h%%/*}; h=${h%%\?*}; h=${h%%\#*}
  case "$h" in ''|*[!a-zA-Z0-9.-]*|localhost|127.*) continue;; esac
  case "$h" in *[!0-9.]*) ;; *) continue;; esac
  hosts="$hosts $h"
  case "$h" in github.com) hosts="$hosts release-assets.githubusercontent.com objects.githubusercontent.com";; esac;;
 esac
done
parse_ip(){
 awk '/^Name:/{f=1;next} f && /^Address/ {for(j=1;j<=NF;j++){v=$j;if(v !~ /^[0-9]+[.][0-9]+[.][0-9]+[.][0-9]+$/)continue;n=split(v,a,".");ok=(n==4);for(i=1;i<=4;i++)if(a[i]>255)ok=0;if(ok){print v;exit}}}'
}
seen=' '
for h in $hosts; do
 case "$seen" in *" $h "*) continue;; esac
 seen="$seen$h "
 ip=
 for dns in 8.8.8.8 8.8.4.4 system; do
  echo "Resolving $h via $dns (direct nslookup)..." >&2
  if [ "$dns" = system ]; then
   answer=$("$BB" nslookup "$h" 2>/dev/null) || answer=
  else
   answer=$("$BB" nslookup "$h" "$dns" 2>/dev/null) || answer=
  fi
  ip=$(printf '%s\n' "$answer" | parse_ip)
  [ -z "$ip" ] || break
 done
 if [ -z "$ip" ]; then
  echo "Trying HTTPS DNS for $h..." >&2
  for resolver in 8.8.8.8 8.8.4.4; do
   response=$("$REAL" -q --noproxy '*' --resolve "dns.google:443:$resolver" -fsS --connect-timeout 15 --max-time 25 -H 'accept: application/dns-json' "https://dns.google/resolve?name=$h&type=A" 2>/dev/null) || response=
   ip=$(printf '%s' "$response" | tr ',' '\n' | grep -oE '"data"[[:space:]]*:[[:space:]]*"[0-9]+[.][0-9]+[.][0-9]+[.][0-9]+"' | head -n 1 | sed -E 's/.*"([0-9.]+)"/\1/')
   case "$ip" in ''|*[!0-9.]*) ip=;; esac
   [ -z "$ip" ] || break
  done
 fi
 if [ -n "$ip" ]; then
  echo "Resolved $h -> $ip" >&2
  set -- --resolve "$h:443:$ip" "$@"
 else
  echo "No IPv4 answer for $h; native curl resolver will be tried." >&2
 fi
done
exec "$REAL" -q "$@"
ASPT_CURL
chmod 700 "$B/bin/curl.new"
mv -f "$B/bin/curl.new" "$B/bin/curl"
export PATH="$B/bin:$PATH"
"$B/bin/curl" --version >/dev/null

compatible(){
 [ -x "$1" ] && "$1" flock -n "$B/probe.lock" /system/bin/true &&
 "$1" --list | grep -qx httpd && "$1" --list | grep -qx nohup
}
if [ -n "$KBB" ] && compatible "$KBB"; then
 cp "$KBB" "$BB.new"
elif [ -n "$BOOTSTRAP_STAGE" ]; then
 cp "$BOOTSTRAP_STAGE/busybox" "$BB.new"
else
 echo 'Downloading private BusyBox from pinned official Magisk v31.1 release...'
 for c in curl awk sha256sum; do command -v "$c" >/dev/null || { echo "Missing bootstrap tool: $c"; exit 1; }; done
 if ! command -v unzip >/dev/null && { [ -z "$KBB" ] || ! "$KBB" --list | grep -qx unzip; }; then
  echo 'Missing bootstrap tool: unzip'; exit 1
 fi
 (
  set -e
  d=$(mktemp -d "$B/busybox-download.XXXXXX")
  trap 'rm -rf "$d"' EXIT
  curl -fsSL --connect-timeout 15 --max-time 180 https://github.com/topjohnwu/Magisk/releases/download/v31.1/Magisk-v31.1.apk -o "$d/dependency.apk"
  [ "$(wc -c < "$d/dependency.apk" | tr -d ' ')" = 10679283 ] || { echo 'Dependency size mismatch'; exit 1; }
  [ "$(sha256sum "$d/dependency.apk" | awk '{print $1}')" = 89cefac0a318afa39fb3880c45c87b036c05bc1ebf02a7a715b7f8d7c26ac6e7 ] || { echo 'Dependency checksum mismatch'; exit 1; }
  if command -v unzip >/dev/null; then
   unzip -p "$d/dependency.apk" "lib/$ABI/libbusybox.so" > "$d/busybox"
  else
   "$KBB" unzip -p "$d/dependency.apk" "lib/$ABI/libbusybox.so" > "$d/busybox"
  fi
  [ "$(sha256sum "$d/busybox" | awk '{print $1}')" = "$bb_digest" ] || { echo 'BusyBox binary checksum mismatch'; exit 1; }
  cp "$d/busybox" "$BB.new"
 )
fi
chmod 700 "$BB.new"
compatible "$BB.new" || exit 1
mv -f "$BB.new" "$BB"
compatible "$BB" || { echo 'Private BusyBox lacks required applets'; exit 1; }
rm -f "$B/probe.lock"
for c in curl ip iptables ip6tables awk grep sed tar sha256sum nohup timeout readlink; do command -v "$c" >/dev/null || { echo "Missing $c"; exit 1; }; done
mkdir -p "$B/web/cgi-bin"
cat > "$B/app-inventory.sh" <<'ASPT_INVENTORY'
#!/system/bin/sh
set -eu
B=/data/adb/alsayed-proxy
export PATH="$B/bin:/data/adb/ksu/bin:/system/bin:/system/xbin"
umask 077
[ "$(id -u)" = 0 ] || exit 1
case "${1:-}" in
 inventory|metadata)
  rawusers=$(/system/bin/pm list users 2>&1) || { echo 'ERROR: Cannot list Android users' >&2; exit 1; }
  users=$(printf '%s\n' "$rawusers" | sed -n 's/.*UserInfo{\([0-9][0-9]*\):.*/\1/p')
  [ -n "$users" ] || exit 1
  for u in $users; do
   if [ "$1" = metadata ]; then
    third=$(/system/bin/pm list packages -3 --user "$u" 2>&1) || { echo "ERROR: Cannot classify user $u" >&2; exit 1; }
    printf '%s\n' "$third" | awk -v u="$u" '$1 ~ /^package:[a-zA-Z0-9_.]+$/ {sub(/^package:/,"",$1);print "APP|" u "|" $1}'
    continue
   fi
   rows=$(/system/bin/pm list packages -U --user "$u" 2>&1) || { echo "ERROR: Package Manager failed for user $u" >&2; exit 1; }
   case "$rows" in *package:*) ;; *) echo "ERROR: Empty package inventory for user $u" >&2; exit 1;; esac
   printf '%s\n' "$rows" | awk -v u="$u" '$1 ~ /^package:[a-zA-Z0-9_.]+$/ && $2 ~ /^uid:[0-9,]+$/ {sub(/^package:/,"",$1);sub(/^uid:/,"",$2);n=split($2,a,",");for(i=1;i<=n;i++)if(a[i] ~ /^[0-9]+$/ && int(a[i]/100000)==u)print u "|" $1 "|" a[i]}'
  done
  ;;
 *) exit 1;;
esac
ASPT_INVENTORY
chmod 700 "$B/app-inventory.sh"
cat > "$B/app-icon.sh" <<'ASPT_ICON'
#!/system/bin/sh
set -eu
B=/data/adb/alsayed-proxy
umask 077
u=${1:-}; pkg=${2:-}
case "$u" in ''|*[!0-9]*) exit 1;; esac
case "$pkg" in ''|*[!a-zA-Z0-9_.]*) exit 1;; esac
cache="$B/icon-cache"; mkdir -p "$cache"
permanent="$cache/pkg-$pkg.txt"
if [ -s "$permanent" ]; then cat "$permanent"; exit 0; fi
paths=$(/system/bin/pm path --user "$u" "$pkg") || exit 1
# APK paths change on update; include file metadata for cache invalidation.
key=$(printf '%s\n' "$paths" | "$B/bin/busybox" sha256sum | cut -d ' ' -f1)
f="$cache/$key.txt"
if [ -s "$f" ]; then cp "$f" "$permanent"; cat "$f"; exit 0; fi
for apk in $(printf '%s\n' "$paths" | sed -n 's/^package://p'); do
 [ -f "$apk" ] || continue
 entry=$(/system/bin/unzip -l "$apk" 2>/dev/null | awk '$1 ~ /^[0-9]+$/ && $1<=65536 && $4 ~ /^res\/(mipmap|drawable)[^\/]*\/(ic_launcher|ic_launcher_round|app_icon|icon)\.(png|webp)$/ {score=1;if($4 ~ /xxhdpi/)score=4;else if($4 ~ /xhdpi/)score=3;else if($4 ~ /hdpi/)score=2;if($4 ~ /xxxhdpi/)score=5;if(score>best){best=score;path=$4}} END{print path}')
 [ -n "$entry" ] || continue
 tmp=$(mktemp "$cache/tmp.XXXXXX") || exit 1
 if /system/bin/unzip -p "$apk" "$entry" > "$tmp" 2>/dev/null && [ -s "$tmp" ] && [ "$(wc -c < "$tmp")" -le 65536 ]; then
  case "$entry" in *.png) mime=image/png;; *.webp) mime=image/webp;; esac
  { printf 'data:%s;base64,' "$mime"; /system/bin/base64 "$tmp" | tr -d '\r\n'; printf '\n'; } > "$tmp.txt"
  mv "$tmp.txt" "$f"; cp "$f" "$permanent"; rm -f "$tmp"; cat "$f"; exit 0
 fi
 rm -f "$tmp"
done
exit 1
ASPT_ICON
chmod 700 "$B/app-icon.sh"
cat > "$B/app-online.sh" <<'ASPT_ONLINE'
#!/system/bin/sh
set -eu
B=/data/adb/alsayed-proxy
umask 077
pkg=${1:-}
case "$pkg" in ''|*[!a-zA-Z0-9_.]*) exit 1;; esac
[ ${#pkg} -le 255 ] || exit 1
D="$B/app-info-cache"; mkdir -p "$D"
F="$D/$pkg.txt"
if [ -s "$F" ] && grep -q '^data:image/' "$F"; then cat "$F"; exit 0; fi
# Preserve a previously cached label if the network fails.

T=$(mktemp -d "$D/tmp.XXXXXX")
trap 'rm -rf "$T"' EXIT
# HTTPS only, bounded downloads; no credentials or local access token sent.
"$B/bin/curl" -fsS --proto '=https' --connect-timeout 5 --max-time 12 --max-filesize 4194304 --noproxy '*' "https://play.google.com/store/apps/details?id=$pkg&hl=en" > "$T/page" || { [ -s "$F" ] && cat "$F"; exit 0; }
# Split HTML tags without executing remote HTML.
tr '>' '\n' < "$T/page" > "$T/tags"
name=$(sed -n 's/.*<meta[^<]*property="og:title"[^<]*content="\([^"]*\)".*/\1/p; s/.*<meta[^<]*content="\([^"]*\)"[^<]*property="og:title".*/\1/p' "$T/tags" | head -n 1)
[ -n "$name" ] && [ ${#name} -le 300 ] || { [ -s "$F" ] && cat "$F"; exit 0; }
if [ -s "$F" ]; then head -n 1 "$F" > "$T/result"; else printf '%s\n' "$name" > "$T/result"; fi
url=$(sed -n 's/.*<meta[^<]*property="og:image"[^<]*content="\([^"]*\)".*/\1/p; s/.*<meta[^<]*content="\([^"]*\)"[^<]*property="og:image".*/\1/p' "$T/tags" | head -n 1)
case "$url" in
 https://play-lh.googleusercontent.com/*)
 if "$B/bin/curl" -fsS --proto '=https' --connect-timeout 5 --max-time 10 --max-filesize 262144 --noproxy '*' "$url" > "$T/icon"; then
  sig=$(od -An -tx1 -N12 "$T/icon" | tr -d ' \n')
  mime=''; case "$sig" in 89504e470d0a1a0a*) mime=image/png;; 52494646????????57454250*) mime=image/webp;; ffd8ff*) mime=image/jpeg;; esac
  if [ -n "$mime" ]; then { printf 'data:%s;base64,' "$mime"; /system/bin/base64 "$T/icon" | tr -d '\r\n'; printf '\n'; } >> "$T/result"; fi
 fi;;
esac
mv "$T/result" "$F"; cat "$F"
ASPT_ONLINE
chmod 700 "$B/app-online.sh"
cat > "$B/tool.sh" <<'ASPT_PAYLOAD_0'
#!/system/bin/sh
# Alsayed Proxy Tool v4.2.3 FINAL ARM64 v7 (Google DNS)
BASE=/data/adb/alsayed-proxy
export PATH="$BASE/bin:/data/adb/ksu/bin:/system/bin:/system/xbin"
BIN=$BASE/sing-box
CFG=$BASE/config.json
OUT=ASPT_OUT
IN=ASPT_IN
V6=ASPT_V6
GUARD=ASPT_KILL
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
routing_conflicts(){
 hex_port=$(printf '%04X' "$PORT") || return 1
 set -- /proc/net/tcp /proc/net/udp
 for sock in /proc/net/tcp6 /proc/net/udp6; do
  if [ -f "$sock" ]; then set -- "$@" "$sock"; fi
 done
 awk -v suffix=":$hex_port" '$2 ~ (suffix "$") && ($4=="0A" || $4=="07"){exit 1}' "$@" ||
  { echo PORT_BUSY; return 1; }
 existing=$(ip -4 route show table all) || return 1
 if [ -n "$(ip -4 route show table "$TABLE" 2>/dev/null)" ] ||
    printf '%s\n' "$existing" | grep -Eq " table $TABLE( |$)"; then echo TABLE_BUSY; return 1; fi
 rules=$(ip -4 rule show) || return 1
 if printf '%s\n' "$rules" | grep -Eq "^$TABLE:|(lookup|table) $TABLE( |$)"; then echo TABLE_BUSY; return 1; fi
 firewall=$(iptables -t mangle -S) || return 1
 marks=$(printf '%s\n%s\n' "$rules" "$firewall" | awk '{
  for(i=1;i<NF;i++) if($i=="fwmark" || $i=="--mark" || $i=="--set-mark" || $i=="--set-xmark" || $i=="--or-mark" || $i=="--tproxy-mark") print $(i+1)
 }') || return 1
 for pair in $marks; do
  value=${pair%%/*}
  case "$value" in 0x*) digits=${value#0x};; *) continue;; esac
  case "$digits" in ''|*[!0-9a-fA-F]*) continue;; esac
  if [ "$((value & MARK))" -ne 0 ]; then echo MARK_BUSY; return 1; fi
 done
}
routing_save(){
 [ ! -e "$BASE/active" ] && [ ! -e "$BASE/transition" ] || return 1
 read -r rp rt rm_bits extra || return 1
 [ -z "$extra" ] && routing_values "$rp" "$rt" "$rm_bits" || return 1
 routing_conflicts || return 1
 printf '%s %s %s\n' "$PORT" "$TABLE" "$MARK" > "$BASE/routing-options.tmp" &&
  mv "$BASE/routing-options.tmp" "$BASE/routing-options"
}
apply_port(){
 grep -q "^  \"listen_port\":$PORT$" "$1" && return 0
 awk -v port="$PORT" '
 /^  "type":"tproxy",$/ {seen++}
 /^  "listen_port":[0-9]+$/ && seen==1 {n++; $0="  \"listen_port\":" port}
 {print}
 END{if(n!=1 || seen!=1) exit 1}
 ' "$1" > "$1.port" && "$BIN" check -c "$1.port" && mv "$1.port" "$1" || {
  rm -f "$1.port"; return 1
 }
}

umask 077

err(){ echo "ERROR: $*" >&2; return 1; }

[ "$(id -u)" = 0 ] || { err 'Root required'; exit 1; }
mkdir -p "$BASE" || exit 1
chmod 700 "$BASE"

lock(){
 [ "$ASPT_LOCKED" = 1 ] && return 0
 exec "$BASE/bin/busybox" flock -n "$BASE/operation.lock" /system/bin/env ASPT_LOCKED=1 /system/bin/sh "$BASE/tool.sh" "$@"
}

# Select only a native ABI advertised by Android and compatible with the kernel.
# Kept identical in the installer and the generated engine tool.
select_platform(){
 platform_sdk=$1; platform_primary=$2; platform_abis=$3; platform_kernel=$4
 ABI=; ARCH=; LINUX_ARCH=
 case "$platform_sdk" in ''|*[!0-9]*) echo 'Cannot determine Android SDK' >&2; return 1;; esac
 [ "$platform_sdk" -ge 26 ] || { echo 'Android 8 or newer is required' >&2; return 1; }
 [ -n "$platform_abis" ] || platform_abis=$platform_primary
 case "$platform_kernel" in
  aarch64|arm64)
   case ",$platform_abis," in *,arm64-v8a,*) ABI=arm64-v8a;; *,armeabi-v7a,*) ABI=armeabi-v7a;; esac;;
  armv7*|armv8l)
   case ",$platform_abis," in *,armeabi-v7a,*) ABI=armeabi-v7a;; esac;;
  x86_64|amd64)
   case ",$platform_abis," in *,x86_64,*) ABI=x86_64;; *,x86,*) ABI=x86;; esac;;
  i386|i486|i586|i686|x86)
   case ",$platform_abis," in *,x86,*) ABI=x86;; esac;;
 esac
 case "$ABI" in
  arm64-v8a) ARCH=arm64; LINUX_ARCH=arm64;;
  armeabi-v7a) ARCH=arm; LINUX_ARCH=armv7;;
  x86_64) ARCH=amd64; LINUX_ARCH=amd64;;
  x86) ARCH=386; LINUX_ARCH=386;;
  *) echo 'No supported native Android ABI matches the kernel' >&2; return 1;;
 esac
}

requirements(){
 for c in ip iptables ip6tables curl awk grep sed tar sha256sum nohup timeout readlink; do
 command -v "$c" >/dev/null 2>&1 || {
 err "Missing $c"
 return 1
 }
 done
 iptables -t mangle -S >/dev/null && ip6tables -t filter -S >/dev/null || return 1
 select_platform "$(getprop ro.build.version.sdk)" "$(getprop ro.product.cpu.abi)" "$(getprop ro.product.cpu.abilist)" "$(uname -m)"
}

download_checked(){
 url=$1; dest=$2; expected=$3
 part="$dest.part"
 attempt=1
 while [ "$attempt" -le 6 ]; do
  echo "Download attempt $attempt/6: $(basename "$dest")"
  if [ -s "$part" ]; then
   curl -fL --connect-timeout 15 --max-time 180 -C - -o "$part" "$url" || :
  else
   curl -fL --connect-timeout 15 --max-time 180 --retry 2 --retry-all-errors --retry-delay 2 -o "$part" "$url" || :
  fi
  if [ -s "$part" ] && [ "$(sha256sum "$part" | awk '{print $1}')" = "$expected" ]; then
   mv -f "$part" "$dest"
   return 0
  fi
  attempt=$((attempt+1))
  if [ "$attempt" -eq 4 ]; then rm -f "$part"; fi
  [ "$attempt" -le 6 ] && sleep 3
 done
 rm -f "$part"
 return 1
}

install_engine(){
 [ ! -x "$BIN" ] || { "$BIN" version; return $?; }
 echo 'Fetching official stable sing-box release metadata...'
 d=$(mktemp -d "$BASE/download.XXXXXX") || return 1

 if ! curl -fsSL --retry 4 --retry-all-errors --retry-delay 2 --connect-timeout 15 --max-time 60 https://api.github.com/repos/SagerNet/sing-box/releases/latest > "$d/release"; then
 rm -rf "$d"
 return 1
 fi

 for os in android linux; do
 asset_arch=$ARCH
 [ "$os" != linux ] || asset_arch=$LINUX_ARCH
 asset=$(grep -oE '"(name|digest|browser_download_url)"[[:space:]]*:[[:space:]]*"[^"]*"' "$d/release" | awk -v suffix="-$os-$asset_arch.tar.gz" '
 /"name":/ {
 n=$0
 sub(/^.*"name": *"/,"",n)
 sub(/".*$/,"",n)
 dig=""
 }
 /"digest":/ {
 dig=$0
 sub(/^.*"digest": *"sha256:/,"",dig)
 sub(/".*$/,"",dig)
 }
 /"browser_download_url":/ {
 if(length(n)>=length(suffix)&&substr(n,length(n)-length(suffix)+1)==suffix){
 u=$0
 sub(/^.*"browser_download_url": *"/,"",u)
 sub(/".*$/,"",u)
 print u, dig
 exit
 }
 }')
 [ -z "$asset" ] || break
 done

 url=${asset%% *}
 digest=${asset#* }

 case "$url" in
 https://github.com/SagerNet/sing-box/releases/download/*) ;;
 *) rm -rf "$d"; err 'No compatible official archive'; return 1;;
 esac

 case "$digest" in
 *[!0-9a-f]*|'')
 rm -rf "$d"
 err 'Missing official SHA256'
 return 1;;
 esac

 [ ${#digest} = 64 ] || { rm -rf "$d"; return 1; }

 if ! download_checked "$url" "$d/engine.tar.gz" "$digest"; then
 rm -rf "$d"
 err 'Download or checksum failed after resumable retries'
 return 1
 fi

 tar -xzf "$d/engine.tar.gz" -C "$d" || {
 rm -rf "$d"
 return 1
 }

 engine=$(find "$d" -type f -name sing-box | head -n 1)

 if [ -z "$engine" ] || ! chmod 700 "$engine" || ! "$engine" version; then
 rm -rf "$d"
 err 'Binary incompatible with Android'
 return 1
 fi

 mv "$engine" "$BIN" || { rm -rf "$d"; return 1; }
 rm -rf "$d"
}

# Called under the installer lock, with the previous core backed up.
migrate_default_dns(){
 [ ! -f "$BASE/dns-provider" ] && [ ! -f "$BASE/dns-policy" ] || return 0
 [ -f "$CFG" ] || return 0
 [ ! -f "$BASE/active" ] && [ ! -f "$BASE/transition" ] || return 1
 # Only replace the stock v7 DNS stanza. Never rewrite SOCKS endpoints.
 dns_block=$(sed -n '/^ "dns":{$/,/^ },$/p' "$CFG") || return 1
 [ "$dns_block" = ' "dns":{
  "servers":[{
   "type":"https",
   "tag":"remote-dns",
   "server":"1.1.1.1",
   "server_port":443,
   "path":"/dns-query",
   "tls":{
    "enabled":true,
    "server_name":"cloudflare-dns.com"
   },
   "detour":"proxy"
  }],
  "final":"remote-dns",
  "strategy":"ipv4_only"
 },' ] || return 0
 candidate=$("$BASE/bin/busybox" mktemp "$BASE/dns.XXXXXX") || return 1
 if sed '/^ "dns":{$/,/^ },$/ {
   s/"server":"1[.]1[.]1[.]1"/"server":"8.8.8.8"/
   s/"server_name":"cloudflare-dns[.]com"/"server_name":"dns.google"/
 }' "$CFG" > "$candidate" && chmod 600 "$candidate" &&
    "$BIN" check -c "$candidate" >/dev/null 2>&1 && mv -f "$candidate" "$CFG"; then
  return 0
 fi
 rm -f "$candidate"
 err 'Could not validate Google DNS configuration'
}

engine_test(){
 timeout 30 "$BIN" -c "$1" -o proxy tools fetch https://1.1.1.1/cdn-cgi/trace
}

# Restrict forwarded application traffic only. DNS and control probes still use proxy TCP.
dns_provider(){
 spec=google
 if [ "$#" -gt 0 ]; then spec=$1
 elif [ -f "$BASE/dns-provider" ]; then spec=$(cat "$BASE/dns-provider") || return 1
 fi
 case "$spec" in google|cloudflare|quad9) spec="$spec|https|-|-|-|-";; esac
 case "$spec" in *[!a-zA-Z0-9._/\|\-]*) return 1;; esac
 IFS='|' read -r provider proto dns_ip dns_port dns_host dns_path <<END_SPEC
$spec
END_SPEC
 case "$proto" in https) default_port=443;; tls) default_port=853;; udp|tcp) default_port=53;; *) return 1;; esac
 if [ "$provider" = custom ]; then
  printf '%s\n' "$spec" | awk -F'[|]' '
   NF!=6 || $4 !~ /^[1-9][0-9]*$/ || length($4)>5 || $4+0>65535 {exit 1}
   split($3,ip,"[.]")!=4 {exit 1}
   {for(i=1;i<=4;i++) if(ip[i]!~/^(0|[1-9][0-9]*)$/ || length(ip[i])>3 || ip[i]+0>255) exit 1}
   $2=="tls" || $2=="https" {
    if(length($5)<1 || length($5)>253) exit 1
    n=split($5,h,"[.]")
    for(i=1;i<=n;i++) if(length(h[i])>63 || h[i]!~/^[a-zA-Z0-9][a-zA-Z0-9-]*$/ || h[i]~/-$/) exit 1
   }
   $2=="https" && ($6 !~ /^\/[a-zA-Z0-9._\/-]*$/ || length($6)>200) {exit 1}
   $2!="https" && $6!="-" {exit 1}
   ($2=="udp" || $2=="tcp") && $5!="-" {exit 1}
  ' || return 1
 else
  [ "$spec" = "$provider|$proto|-|-|-|-" ] || return 1
  dns_port=$default_port
  dns_path=/dns-query
  case "$provider" in
   google) dns_ip=8.8.8.8; dns_host=dns.google;;
   cloudflare) dns_ip=1.1.1.1; dns_host=cloudflare-dns.com;;
   quad9) dns_ip=9.9.9.9; dns_host=dns.quad9.net;;
   *) return 1;;
  esac
 fi
}
dns_save(){
 [ ! -e "$BASE/active" ] && [ ! -e "$BASE/transition" ] || return 1
 dns_provider "$1" || return 1
 printf '%s\n' "$1" > "$BASE/dns-provider.tmp" && mv "$BASE/dns-provider.tmp" "$BASE/dns-provider"
}
dns_policy_save(){
 [ ! -e "$BASE/active" ] && [ ! -e "$BASE/transition" ] || return 1
 cat > "$BASE/dns-policy.tmp" || return 1
 if dns_render "$BASE/dns-policy.tmp" /dev/null validate &&
    mv "$BASE/dns-policy.tmp" "$BASE/dns-policy"; then return 0; fi
 rm -f "$BASE/dns-policy.tmp"
 return 1
}
dns_render(){
 awk -v policy="$1" -v mode="$3" -v ip="$dns_ip" -v host="$dns_host" -v proto="$proto" -v port="$dns_port" -v path="$dns_path" '
 function rule(v) {rules=rules (rules=="" ? "" : ",") v}
 BEGIN {
  if(policy!="/dev/null"){
   if((getline line < policy)!=1 || line!~/^[01][|][01]$/) exit 1
   disabled=substr(line,1,1)=="0"
   fake=substr(line,3,1)=="1"
   while((status=(getline line < policy))>0){
    if(++count>32 || split(line,p,"[|]")!=2 || p[1]!~/^(real|block|fresh)$/) exit 1
    domain=p[2]
    if(length(domain)>253 || domain!~/^[a-z0-9.-]+$/ || seen[domain]++) exit 1
    labels=split(domain,a,"[.]")
    for(i=1;i<=labels;i++) if(length(a[i])<1 || length(a[i])>63 || a[i]~/^-|-$/) exit 1
    action=(p[1]=="block" ? "\"action\":\"reject\"" : "\"action\":\"route\",\"server\":\"remote-dns\"")
    if(p[1]=="fresh") action=action ",\"disable_cache\":true"
    rule("{\"domain_suffix\":[\"" domain "\"]," action "}")
   }
   close(policy)
   if(status<0) exit 1
  }
  if(fake) rule("{\"inbound\":[\"tproxy-in\"],\"query_type\":[\"A\"],\"action\":\"route\",\"server\":\"fake-ip\"}")
 }
 /^ "dns":\{$/ {d=1}
 /^ },$/ {d=0}
 d && /^  "servers":\[\{$/ {inside=1; n++; print; next}
 inside && /^  "final":"remote-dns",$/ {
  inside=0
  print "   \"type\":\"" proto "\","
  print "   \"tag\":\"remote-dns\","
  print "   \"server\":\"" ip "\","
  print "   \"server_port\":" port ","
  if(proto=="https") print "   \"path\":\"" path "\","
  if(proto=="https" || proto=="tls") print "   \"tls\":{\"enabled\":true,\"server_name\":\"" host "\"},"
  print "   \"detour\":\"proxy\""
  if(fake) print "  },{\"type\":\"fakeip\",\"tag\":\"fake-ip\",\"inet4_range\":\"198.18.0.0/15\"}],"
  else print "  }],"
  if(disabled) print "  \"disable_cache\":true,"
  if(rules!="") print "  \"rules\":[" rules "],"
 }
 inside {if($0~/\"tag\":\"remote-dns\"/) tag++; next}
 {print}
 END {if(mode!="validate" && (tag!=1 || n!=1 || inside)) exit 1}
 ' "$2"
}
apply_dns(){
 [ -f "$BASE/dns-provider" ] || [ -f "$BASE/dns-policy" ] || return 0
 dns_provider || return 1
 policy_file=/dev/null
 [ ! -f "$BASE/dns-policy" ] || policy_file="$BASE/dns-policy"
 dns_render "$policy_file" "$1" render > "$1.dns" && "$BIN" check -c "$1.dns" && mv "$1.dns" "$1" || {
  rm -f "$1.dns"; return 1
 }
}
# Three bits: block detected QUIC, general sniffing, TCP Fast Open.
options_read(){
 options=010
 if [ -f "$BASE/network-options" ]; then options=$(cat "$BASE/network-options") || return 1; fi
 case "$options" in [01][01][01]) return 0;; *) return 1;; esac
}
options_save(){
 [ ! -e "$BASE/active" ] && [ ! -e "$BASE/transition" ] || return 1
 case "$1" in [01][01][01]) ;; *) return 1;; esac
 printf '%s\n' "$1" > "$BASE/network-options.tmp" && mv "$BASE/network-options.tmp" "$BASE/network-options"
}
apply_options(){
 options_read || return 1
 awk -v bits="$options" -v transportReject="$(grep -Ec '^   \{"network":"(udp|tcp)","action":"reject"\}' "$1")" '
 BEGIN {block=substr(bits,1,1)+0; sniff=substr(bits,2,1)+0; fast=substr(bits,3,1)+0}
 /^  "tcp_fast_open":true,$/ {next}
 /^  "version":"5",$/ {
  socks++; print
  if(fast) print "  \"tcp_fast_open\":true,"
  next
 }
 /^   \{"action":"sniff"\},$/ {next}
 /^   \{"network":"udp","action":"sniff","sniffer":\["quic"\]\},$/ {next}
 /^   \{"protocol":"quic","action":"reject"\},?$/ {next}
 /^   \{("protocol":"dns"|"port":53),"action":"hijack-dns"\},?$/ {
  # Rebuild legacy and current rule sets once, including after reconnect.
  if(dns && /"protocol":"dns"/) next
  dns++
  tail=(transportReject ? "," : "")
  print "   {\"port\":53,\"action\":\"hijack-dns\"}" ((sniff || block) ? "," : tail)
  if(sniff) print "   {\"action\":\"sniff\"},"
  else if(block) print "   {\"network\":\"udp\",\"action\":\"sniff\",\"sniffer\":[\"quic\"]},"
  if(block) print "   {\"protocol\":\"quic\",\"action\":\"reject\"}" (sniff ? "," : tail)
  if(sniff) print "   {\"protocol\":\"dns\",\"action\":\"hijack-dns\"}" tail
  next
 }
 {print}
 END {if(socks!=1 || dns!=1) exit 1}
 ' "$1" > "$1.options" && "$BIN" check -c "$1.options" && mv "$1.options" "$1" || {
  rm -f "$1.options"; return 1
 }
}
apply_transport(){
 case "$transport" in
  both) return 0;;
  tcp) blocked=udp;;
  udp) blocked=tcp;;
  uot)
   sed '/^  "version":"5",$/a\
  "udp_over_tcp":true,
' "$CFG.new" > "$CFG.transport" &&
    grep -q '"udp_over_tcp":true' "$CFG.transport" &&
    mv "$CFG.transport" "$CFG.new"
   return $?;;
  *) return 1;;
 esac
 sed '/"action":"hijack-dns"/s/$/,\
   {"network":"'"$blocked"'","action":"reject"}/' "$CFG.new" > "$CFG.transport" &&
  grep -q '"action":"reject"' "$CFG.transport" &&
  mv "$CFG.transport" "$CFG.new"
}
transport=both
change(){
 requirements && install_engine || return 1

 [ "${TEST_ONLY:-0}" != 0 ] || [ ! -f "$BASE/active" ] || {
 err 'Stop proxy before changing'
 return 1
 }

 printf 'IPv4:PORT:USERNAME:PASSWORD (or IPv4:PORT): '

 if [ -t 0 ]; then
 stty -echo
 read -r raw
 rc=$?
 stty echo
 echo
 else
 read -r raw
 rc=$?
 fi

 [ "$rc" = 0 ] || return 1

 host=${raw%%:*}
 rest=${raw#*:}
 port=${rest%%:*}
 user=
 pass=

 [ "$raw" != "$rest" ] || return 1

 if [ "$rest" != "$port" ]; then
 rest=${rest#*:}
 user=${rest%%:*}
 pass=${rest#*:}
 [ "$rest" != "$user" ] || return 1
 fi

 printf '%s\n' "$host" | awk -F. 'NF!=4{exit 1}{for(i=1;i<=4;i++)if($i !~ /^(0|[1-9][0-9]*)$/ || $i>255)exit 1}' || {
 err 'Invalid IPv4'
 return 1
 }

 case "$port" in
 ''|*[!0-9]*|0*) err 'Invalid port'; return 1;;
 esac

 [ "$port" -le 65535 ] 2>/dev/null || return 1

 case "$user$pass" in
 *[!a-zA-Z0-9._@%+=:/-]*)
 err 'Unsupported credential character'
 return 1;;
 esac

 cat > "$CFG.new" <<JSON
{
 "log":{"level":"warn"},
 "dns":{
  "servers":[{
   "type":"https",
   "tag":"remote-dns",
   "server":"8.8.8.8",
   "server_port":443,
   "path":"/dns-query",
   "tls":{
    "enabled":true,
    "server_name":"dns.google"
   },
   "detour":"proxy"
  }],
  "final":"remote-dns",
  "strategy":"ipv4_only"
 },
 "inbounds":[{
  "type":"tproxy",
  "tag":"tproxy-in",
  "listen":"127.0.0.1",
  "listen_port":$PORT
 }],
 "outbounds":[{
  "type":"socks",
  "tag":"proxy",
  "server":"$host",
  "server_port":$port,
  "version":"5",
  "username":"$user",
  "password":"$pass"
 }],
 "route":{
  "rules":[
   {"action":"sniff"},
   {"protocol":"dns","action":"hijack-dns"}
  ],
  "final":"proxy",
  "default_domain_resolver":"remote-dns"
 }
}
JSON
 apply_dns "$CFG.new" && apply_transport && apply_options "$CFG.new" || { rm -f "$CFG.new" "$CFG.transport"; return 1; }

 if [ "${HS_RENDER:-0}" = 1 ]; then return 0; fi
 if [ "${TEST_ONLY:-0}" = 2 ]; then
 if "$BIN" check -c "$CFG.new" && timeout 30 "$BIN" -c "$CFG.new" -o proxy tools fetch https://1.1.1.1/cdn-cgi/trace &&
    { [ "$transport" != uot ] && [ "$transport" != udp ] || timeout 30 "$BIN" -c "$CFG.new" -o proxy tools stun; }; then
  printf '%s:%s\n' "$host" "$port" > "$CFG.new.server" || return 1
  return 0
 fi
 rm -f "$CFG.new" "$CFG.new.server"
 return 1
 fi
 if "$BIN" check -c "$CFG.new" && engine_test "$CFG.new" && (timeout 30 "$BIN" -c "$CFG.new" -o proxy tools stun || timeout 30 "$BIN" -c "$CFG.new" -o proxy tools stun); then
 if [ "${TEST_ONLY:-0}" = 1 ]; then rm -f "$CFG.new"; echo 'TCP and UDP passed'; return 0; fi
 [ ! -f "$CFG" ] || cp -p "$CFG" "$CFG.bak" || return 1
 mv "$CFG.new" "$CFG" && printf '%s:%s\n' "$host" "$port" > "$BASE/server" || return 1
 echo 'Proxy saved.'
 else
 rm -f "$CFG.new"
 err 'New proxy rejected'
 fi
}

policy_load(){
 POLICY=all
 [ ! -f "$BASE/app-mode" ] || POLICY=$(cat "$BASE/app-mode")
 case "$POLICY" in all) UIDS=; return 0;; exclude|only);; *) return 1;; esac
 [ -f "$BASE/apps-$POLICY" ] || return 1
 inventory=$(sh "$BASE/app-inventory.sh" inventory) || return 1
 UIDS=$(printf '%s\n' "$inventory" | awk -F'|' 'FILENAME!= "-" {wanted[$0]=1;next} (($1 "|" $2) in wanted) && $3>0 {print $3}' "$BASE/apps-$POLICY" - | sort -nu) || return 1
}
policy_rules(){
 family=$1; table=$2; chain=$3
 case "$POLICY" in
 all) return 0;;
 exclude) for uid in $UIDS; do "$family" -t "$table" -A "$chain" -m owner --uid-owner "$uid" -j RETURN || return 1; done;;
 only)
 # Match selected UIDs in a child chain; nonselected traffic returns from parent.
 child=${chain}_SEL
 "$family" -t "$table" -N "$child" || return 1
 for uid in $UIDS; do "$family" -t "$table" -A "$chain" -m owner --uid-owner "$uid" -j "$child" || return 1; done
 "$family" -t "$table" -A "$chain" -j RETURN || return 1
 ;;
 esac
}
policy_target(){ if [ "$POLICY" = only ]; then printf '%s_SEL' "$1"; else printf '%s' "$1"; fi; }
policy_cleanup(){
 for spec in 'iptables mangle ASPT_OUT_SEL' 'iptables filter ASPT_KILL_SEL' 'ip6tables filter ASPT_V6_SEL'; do
  set -- $spec
  if "$1" -t "$2" -S "$3" >/dev/null 2>&1; then "$1" -t "$2" -F "$3" && "$1" -t "$2" -X "$3" || return 1; fi
 done
}

hotspot_load(){
 HOTMODE=direct
 [ ! -f "$BASE/hotspot-mode" ] || HOTMODE=$(cat "$BASE/hotspot-mode")
 case "$HOTMODE" in direct|proxy);; *) return 1;; esac
 HOTIFS=$(dumpsys tethering | awk '$2=="-" && $3=="TetheredState" && $1 ~ /^[a-zA-Z0-9_.-]+$/ {print $1}' | sort -u)
 if [ "$HOTMODE" = proxy ]; then
  [ -n "$HOTIFS" ] || { err 'Enable hotspot before connecting in Proxy Mode'; return 1; }
  [ "$(settings get global tether_offload_disabled)" = 1 ] || { err 'Disable tether hardware offload first'; return 1; }
 fi
}
hotspot_exceptions(){
 ht=$1; hc=$2
 for hi in $HOTIFS; do
  iptables -t "$ht" -A "$hc" -o "$hi" -p udp --sport 67 --dport 68 -j RETURN || return 1
  for hn in $(ip -4 route show dev "$hi" scope link | awk '$1 ~ /^[0-9.]+\/[0-9]+$/ {print $1}'); do
   for hp in tcp udp; do
    iptables -t "$ht" -A "$hc" -o "$hi" -d "$hn" -p "$hp" --sport 53 -j RETURN || return 1
   done
  done
 done
}
hotspot_start(){
 [ "$HOTMODE" = proxy ] || return 0
 iptables -t mangle -N ASPT_HOTSPOT || return 1
 iptables -N ASPT_HOT_FWD || return 1
 ip6tables -N ASPT_HOT_FWD || return 1
 for hi in $HOTIFS; do
  iptables -A ASPT_HOT_FWD -i "$hi" -j REJECT || return 1
  ip6tables -A ASPT_HOT_FWD -i "$hi" -j REJECT || return 1
  ip6tables -A ASPT_HOT_FWD -o "$hi" -j REJECT || return 1
 done
 iptables -I FORWARD 1 -j ASPT_HOT_FWD || return 1
 ip6tables -I FORWARD 1 -j ASPT_HOT_FWD || return 1
 iptables -t mangle -A ASPT_HOTSPOT -p udp --sport 68 --dport 67 -j RETURN || return 1
 for hp in tcp udp; do
  iptables -t mangle -A ASPT_HOTSPOT -p "$hp" --dport 53 -j TPROXY --on-ip 127.0.0.1 --on-port "$PORT" --tproxy-mark "$MARK/$MARK" || return 1
 done
 for hn in 127.0.0.0/8 169.254.0.0/16 224.0.0.0/4 255.255.255.255/32; do
  iptables -t mangle -A ASPT_HOTSPOT -d "$hn" -j RETURN || return 1
 done
 for hi in $HOTIFS; do
  for hn in $(ip -4 route show dev "$hi" scope link | awk '$1 ~ /^[0-9.]+\/[0-9]+$/ {print $1}'); do
   iptables -t mangle -A ASPT_HOTSPOT -i "$hi" -d "$hn" -j RETURN || return 1
  done
 done
 for hp in tcp udp; do
  iptables -t mangle -A ASPT_HOTSPOT -p "$hp" -j TPROXY --on-ip 127.0.0.1 --on-port "$PORT" --tproxy-mark "$MARK/$MARK" || return 1
 done
 for hi in $HOTIFS; do
  iptables -t mangle -I "$IN" 1 -i "$hi" -j ASPT_HOTSPOT || return 1
 done
}
hotspot_cleanup(){
 for hf in iptables ip6tables; do
  if "$hf" -C FORWARD -j ASPT_HOT_FWD 2>/dev/null; then "$hf" -D FORWARD -j ASPT_HOT_FWD || return 1; fi
  if "$hf" -S ASPT_HOT_FWD >/dev/null 2>&1; then "$hf" -F ASPT_HOT_FWD && "$hf" -X ASPT_HOT_FWD || return 1; fi
 done
 if iptables -t mangle -S ASPT_HOTSPOT >/dev/null 2>&1; then
  iptables -t mangle -F ASPT_HOTSPOT && iptables -t mangle -X ASPT_HOTSPOT || return 1
 fi
}
hotspot_save(){
 [ ! -f "$BASE/active" ] || { err 'Disconnect before changing hotspot mode'; return 1; }
 IFS= read -r hm || return 1
 case "$hm" in direct|proxy);; *) return 1;; esac
 printf '%s\n' "$hm" > "$BASE/hotspot-mode.new" && mv -f "$BASE/hotspot-mode.new" "$BASE/hotspot-mode"
}

lan_read(){
 LAN_MODE=off
 if [ -f "$BASE/lan-bypass" ]; then LAN_MODE=$(cat "$BASE/lan-bypass") || return 1; fi
 case "$LAN_MODE" in on|off) return 0;; *) return 1;; esac
}
lan_save(){
 case "$1" in on|off) ;; *) return 1;; esac
 [ ! -e "$BASE/active" ] && [ ! -e "$BASE/transition" ] || return 1
 printf '%s\n' "$1" > "$BASE/lan-bypass.tmp" && mv "$BASE/lan-bypass.tmp" "$BASE/lan-bypass"
}
lan_load(){
 LAN_ROUTES=
 lan_read || return 1
 [ "$LAN_MODE" = on ] || return 0
 # Snapshot only connected private subnets. Never exempt whole address classes.
 lan_raw=$(ip -4 route show table all 2>/dev/null) || return 1
 LAN_ROUTES=$(printf '%s\n' "$lan_raw" | awk '
 function address(x,a, i) {
  if(split(x,a,"[.]")!=4) return -1
  for(i=1;i<=4;i++) if(a[i]!~/^[0-9]+$/ || a[i]+0>255) return -1
  return ((a[1]*256+a[2])*256+a[3])*256+a[4]
 }
 {
  dev=src=scope=origin=""; gateway=0
  for(i=2;i<=NF;i++){
   if($i=="dev")dev=$(i+1)
   if($i=="src")src=$(i+1)
   if($i=="scope")scope=$(i+1)
   if($i=="proto")origin=$(i+1)
   if($i=="via")gateway=1
  }
  if(gateway || scope!="link" || origin!="kernel" || dev!~/^(wlan|eth)[0-9]+$/) next
  if(split($1,c,"/")!=2 || c[2]!~/^[0-9]+$/ || c[2]+0>32) next
  net=address(c[1],a); localip=address(src,b)
  if(net<0 || localip<0) next
  minprefix=(a[1]==10 ? 8 : a[1]==172 && a[2]>=16 && a[2]<=31 ? 12 : a[1]==192 && a[2]==168 ? 16 : 33)
  if(c[2]+0<minprefix) next
  size=2^(32-c[2])
  if(net%size!=0 || localip<net || localip>=net+size) next
  row=dev " " src " " $1
  if(!seen[row]++) print row
 }') || return 1
}
lan_rules(){
 [ -n "$LAN_ROUTES" ] || return 0
 while read -r lan_dev lan_src lan_net; do
  for lan_proto in tcp udp; do
   iptables -t "$1" -A "$2" -o "$lan_dev" -s "$lan_src" -d "$lan_net" \
    -p "$lan_proto" -m multiport ! --dports 53,853 -j RETURN || return 1
  done
 done <<LAN_END
$LAN_ROUTES
LAN_END
}
guard_start(){
 iptables -N "$GUARD" &&
 iptables -A "$GUARD" -m owner --uid-owner 0 -j RETURN &&
 iptables -A "$GUARD" -o lo -j RETURN &&
 hotspot_exceptions filter "$GUARD" &&
 lan_rules filter "$GUARD" &&
 iptables -t mangle -I POSTROUTING 1 -m mark --mark "$MARK/$MARK" ! -o lo -j DROP &&
 policy_rules iptables filter "$GUARD" &&
 iptables -A "$(policy_target "$GUARD")" -m mark --mark "$MARK/$MARK" -j RETURN &&
 iptables -A "$(policy_target "$GUARD")" -j REJECT &&
 iptables -I OUTPUT 1 -j "$GUARD"
}

guard_stop(){
 if iptables -C OUTPUT -j "$GUARD" 2>/dev/null; then
 iptables -D OUTPUT -j "$GUARD" || return 1
 fi

 if iptables -S "$GUARD" >/dev/null 2>&1; then
 iptables -F "$GUARD" && iptables -X "$GUARD" || return 1
 fi
 if iptables -t mangle -C POSTROUTING -m mark --mark "$MARK/$MARK" ! -o lo -j DROP 2>/dev/null; then
  iptables -t mangle -D POSTROUTING -m mark --mark "$MARK/$MARK" ! -o lo -j DROP || return 1
 fi
}

stop(){
 [ -f "$BASE/active" ] || return 0

 bad=0

 for spec in "mangle OUTPUT $OUT" "mangle PREROUTING $IN"; do
 set -- $spec
 if iptables -t "$1" -C "$2" -j "$3" 2>/dev/null; then
 iptables -t "$1" -D "$2" -j "$3" || bad=1
 fi
 done

 if ip6tables -C OUTPUT -j "$V6" 2>/dev/null; then
 ip6tables -D OUTPUT -j "$V6" || bad=1
 fi

 for c in "$OUT" "$IN"; do
 if iptables -t mangle -S "$c" >/dev/null 2>&1; then
 iptables -t mangle -F "$c" && iptables -t mangle -X "$c" || bad=1
 fi
 done

 if ip6tables -S "$V6" >/dev/null 2>&1; then
 ip6tables -F "$V6" && ip6tables -X "$V6" || bad=1
 fi

 if ip -4 rule show | grep -q "^$TABLE:"; then
 ip -4 rule del pref "$TABLE" fwmark "$MARK/$MARK" lookup "$TABLE" || bad=1
 fi

 if [ -n "$(ip -4 route show table "$TABLE" 2>/dev/null)" ]; then
 ip -4 route del local default dev lo table "$TABLE" || bad=1
 fi

 [ "$bad" = 0 ] || {
 err 'Cleanup incomplete; retry stop'
 return 1
 }

 if [ -f "$BASE/pid" ]; then
 p=$(cat "$BASE/pid")
 case "$p" in
 ''|*[!0-9]*) ;;
 *)
 if [ "$(readlink /proc/$p/exe)" = "$BIN" ]; then
 kill "$p" || return 1
 fi;;
 esac
 fi

 guard_stop || {
 err 'Kill switch cleanup failed; retry stop'
 return 1
 }

 policy_cleanup || return 1
 hotspot_cleanup || return 1
 rm -f "$BASE/pid" "$BASE/active"
}

start(){
 if [ -f "$BASE/transition" ] && [ "${PRECHECKED:-0}" != 1 ]; then err "Pending transition; use Stop first"; return 1; fi
 requirements && install_engine || return 1

 [ ! -f "$BASE/active" ] || {
 err 'Already active or interrupted; use stop first'
 return 1
 }

 [ -f "$CFG" ] || change || return 1
 apply_dns "$CFG" && apply_options "$CFG" && apply_port "$CFG" || return 1

 "$BIN" check -c "$CFG" || return 1
 [ "${PRECHECKED:-0}" = 1 ] || timeout 30 "$BIN" -c "$CFG" -o proxy tools fetch https://1.1.1.1/cdn-cgi/trace || return 1

 routing_conflicts || return 1

 for c in "$OUT" "$IN"; do
 if iptables -t mangle -S "$c" >/dev/null 2>&1; then
 err 'Chain conflict'
 return 1
 fi
 done

 if ip6tables -S "$V6" >/dev/null 2>&1; then
 err 'IPv6 chain conflict'
 return 1
 fi

 if iptables -t mangle -S ASPT_HOTSPOT >/dev/null 2>&1; then
  if iptables -t mangle -S | grep -Eq -- '-j ASPT_HOTSPOT( |$)'; then err 'Hotspot chain still referenced'; return 1; fi
  iptables -t mangle -F ASPT_HOTSPOT && iptables -t mangle -X ASPT_HOTSPOT || return 1
 fi
 if iptables -t mangle -S | grep -v '^-A ASH_ROUTE ' | grep -Eq 'TPROXY|BOX_LOCAL|BOX_EXTERNAL'; then
 err 'Existing transparent proxy detected; stop it first'
 return 1
 fi

 if iptables -S "$GUARD" >/dev/null 2>&1; then
 err 'Kill switch chain conflict'
 return 1
 fi

 policy_load || { err "App policy resolution failed"; return 1; }
 hotspot_load || return 1
 lan_load || return 1
 touch "$BASE/active" || return 1

 trap 'echo Interrupted; use explicit stop to restore connectivity; exit 1' INT TERM HUP

 (
  for fdpath in /proc/self/fd/*; do
   fd=${fdpath##*/}
   case "$fd" in 0|1|2|*[!0-9]*) continue;; esac
   if [ "$(readlink "$fdpath" 2>/dev/null)" = "$BASE/operation.lock" ]; then
    eval "exec $fd>&-"
   fi
  done
  exec "$BASE/bin/busybox" nohup "$BIN" run -c "$CFG"
 ) > "$BASE/log" 2>&1 </dev/null &
 echo $! > "$BASE/pid"

 # Wait for actual listener readiness rather than a fixed three seconds.
 p=$(cat "$BASE/pid")
 porthex=$(printf '%04X' "$PORT")
 ready=0
 n=0
 while [ "$n" -lt 50 ]; do
  kill -0 "$p" 2>/dev/null || break
  if [ "$(readlink "/proc/$p/exe" 2>/dev/null)" = "$BIN" ] &&
   awk -v a="0100007F:$porthex" '$2==a && $4=="0A" {ok=1} END {exit !ok}' "/proc/$p/net/tcp" 2>/dev/null &&
   awk -v a="0100007F:$porthex" '$2==a && $4=="07" {ok=1} END {exit !ok}' "/proc/$p/net/udp" 2>/dev/null; then
   ready=1
   break
  fi
  "$BASE/bin/busybox" sleep 0.1
  n=$((n+1))
 done
 if [ "$ready" != 1 ]; then
  err 'Engine listener readiness not confirmed'
  stop
  return 1
 fi

 if ! (
 set -e

 ip -4 route add local default dev lo table "$TABLE"
 ip -4 rule add pref "$TABLE" fwmark "$MARK/$MARK" lookup "$TABLE"

 iptables -t mangle -N "$OUT"
 iptables -t mangle -N "$IN"
 ip6tables -N "$V6"

 iptables -t mangle -A "$OUT" -m owner --uid-owner 0 -j RETURN
 iptables -t mangle -A "$OUT" -d 127.0.0.0/8 -j RETURN
 iptables -t mangle -A "$OUT" -d 224.0.0.0/4 -j RETURN
 iptables -t mangle -A "$OUT" -d 255.255.255.255/32 -j RETURN

 hotspot_exceptions mangle "$OUT"
 lan_rules mangle "$OUT" || exit 1
 policy_rules iptables mangle "$OUT"
 for proto in tcp udp; do
 iptables -t mangle -A "$(policy_target "$OUT")" -p "$proto" -j MARK --set-xmark "$MARK/$MARK"
 iptables -t mangle -A "$IN" -i lo -m mark --mark "$MARK/$MARK" -p "$proto" -j TPROXY --on-ip 127.0.0.1 --on-port "$PORT" --tproxy-mark "$MARK/$MARK"
 done

 ip6tables -A "$V6" -m owner --uid-owner 0 -j RETURN
 ip6tables -A "$V6" -o lo -j RETURN
 policy_rules ip6tables filter "$V6"
 ip6tables -A "$(policy_target "$V6")" -j REJECT

 iptables -t mangle -I "$IN" 1 -i lo -m conntrack --ctdir REPLY -m mark --mark "$MARK/$MARK" -j RETURN
 hotspot_start
 iptables -t mangle -I PREROUTING 1 -j "$IN"
 ip6tables -I OUTPUT 1 -j "$V6"

 guard_start

 iptables -t mangle -I OUTPUT 1 -j "$OUT"

 ); then
 err 'Routing setup failed; use Stop to clean up'
 return 1
 fi

 trap - INT TERM HUP

 echo 'Kill switch enabled for non-root external IPv4 traffic.'
 echo 'Started: non-root local TCP/UDP; non-root external IPv6 blocked. Root excluded; hotspot policy applied at connection start.'
}

check(){
 echo '===== ALSAYED PROXY CHECK ====='
 [ ! -f "$BASE/transition" ] || echo 'Transition guard pending; use Stop if switch failed.'

 if [ -f "$BASE/active" ] && [ -f "$BASE/pid" ] && [ "$(readlink /proc/$(cat "$BASE/pid")/exe)" = "$BIN" ]; then
 echo 'Engine: running'
 else
 echo 'Engine: stopped or unhealthy'
 fi

 [ ! -f "$BASE/server" ] || {
 printf 'Proxy server: '
 cat "$BASE/server"
 }

 [ -f "$CFG" ] && [ -x "$BIN" ] || return 1

 echo 'Proxy public IP and country (engine outbound test):'

 engine_test "$CFG" && echo 'TCP: PASS' || echo 'TCP: FAIL'

 timeout 30 "$BIN" -c "$CFG" -o proxy tools stun && echo 'UDP: PASS' || echo 'UDP: FAIL'

 echo 'DNS leak: NOT VERIFIED; run extended DNS leak test in a non-root browser.'

 if ip6tables -C OUTPUT -j "$V6" 2>/dev/null && { ip6tables -C "$V6" -j REJECT 2>/dev/null || ip6tables -C "${V6}_SEL" -j REJECT 2>/dev/null; }; then
 echo 'IPv6: non-root blocking rules present; end-to-end leak NOT VERIFIED.'
 else
 echo 'IPv6: NOT VERIFIED / blocking inactive'
 fi

 if iptables -C OUTPUT -j "$GUARD" 2>/dev/null && { iptables -C "$GUARD" -j REJECT 2>/dev/null || iptables -C "${GUARD}_SEL" -j REJECT 2>/dev/null; }; then
 echo 'Kill switch: rules present (non-root IPv4; not an end-to-end test)'
 else
 echo 'Kill switch: inactive or incomplete'
 fi

 echo 'Root traffic excluded; hotspot coverage depends on configured mode and detected interfaces. Protection does not persist across reboot.'

 iptables -t mangle -L "$OUT" -nv 2>/dev/null
 iptables -t mangle -L "$IN" -nv 2>/dev/null

 return 0
}

transition_stop(){
 for f in iptables ip6tables; do
  for hook in OUTPUT FORWARD; do
   c=ASPT_SW_$hook
   if "$f" -C "$hook" -j "$c" 2>/dev/null; then "$f" -D "$hook" -j "$c" || return 1; fi
   if "$f" -S "$c" >/dev/null 2>&1; then "$f" -F "$c" && "$f" -X "$c" || return 1; fi
  done
 done
 rm -f "$BASE/transition"
}
transition_start(){
 [ ! -f "$BASE/transition" ] || return 1
 for f in iptables ip6tables; do
  for hook in OUTPUT FORWARD; do
   if "$f" -S "ASPT_SW_$hook" >/dev/null 2>&1; then return 1; fi
  done
 done
 touch "$BASE/transition" || return 1
 for f in iptables ip6tables; do
  for hook in OUTPUT FORWARD; do
   if [ "$hook" = FORWARD ] && [ -s "$BASE/tether-run/token" ]; then continue; fi
   c=ASPT_SW_$hook
   "$f" -N "$c" || return 1
   if [ "$hook" = OUTPUT ]; then
    "$f" -A "$c" -m owner --uid-owner 0 -j RETURN || return 1
    "$f" -A "$c" -o lo -j RETURN || return 1
   fi
   "$f" -A "$c" -j REJECT || return 1
   "$f" -I "$hook" 1 -j "$c" || return 1
  done
 done
}
# Read-only postcondition for the explicit phone stop, under the operation lock.
# ASH_* and its separate routing table belong to the independent hotspot.
phone_cleanup_verify(){
 sc_bad=0
 sc_unknown=0
 if [ -e "$BASE/active" ] || [ -e "$BASE/transition" ] || [ -e "$BASE/pid" ]; then
  echo STOP_CLEANUP_INCOMPLETE runtime
  sc_bad=1
 fi
 sc_mark=$(printf '0x%x' "$MARK") || { echo STOP_CLEANUP_UNVERIFIED mark; return 1; }
 for sc_spec in 'iptables mangle' 'iptables filter' 'ip6tables filter'; do
  set -- $sc_spec
  if sc_list=$("$1" -t "$2" -S 2>/dev/null); then
   sc_flags=$(printf '%s\n' "$sc_list" | awk -v mark="$sc_mark" '
    function norm(s){s=tolower(s); sub(/^0x0*/,"0x",s); return s}
    $1=="-P" {policies++}
    ($1=="-N" || $1=="-A") && $2~/^ASPT_[A-Z0-9_]+$/ {chains=1}
    {
     hitmark=drop=notlo=0
     for(i=1;i<NF;i++){
      if(($i=="-j" || $i=="-g") && $(i+1)~/^ASPT_[A-Z0-9_]+$/) chains=1
      if($i=="--mark" && split($(i+1),a,"/")==2 && norm(a[1])==mark && norm(a[2])==mark) hitmark=1
      if($i=="-j" && $(i+1)=="DROP") drop=1
      if($i=="!" && $(i+1)=="-o" && $(i+2)=="lo") notlo=1
     }
     if($1=="-A" && $2=="POSTROUTING" && hitmark && drop && notlo) markdrop=1
    }
    END {
     if(!policies) exit 1
     if(chains) print "chains"
     if(markdrop) print "mark-drop"
    }') || { echo "STOP_CLEANUP_UNVERIFIED $1-$2"; sc_unknown=1; continue; }
   for sc_flag in $sc_flags; do
    echo "STOP_CLEANUP_INCOMPLETE $1-$2-$sc_flag"
    sc_bad=1
   done
  else
   echo "STOP_CLEANUP_UNVERIFIED $1-$2"
   sc_unknown=1
  fi
 done
 if sc_rules=$(ip -4 rule show 2>/dev/null); then
  sc_hit=$(printf '%s\n' "$sc_rules" | awk -v mark="$sc_mark" -v table="$TABLE" '
   function norm(s){s=tolower(s); sub(/^0x0*/,"0x",s); return s}
   {
    m=t=0
    for(i=1;i<NF;i++){
     if($i=="fwmark" && split($(i+1),a,"/")==2 && norm(a[1])==mark && norm(a[2])==mark) m=1
     if(($i=="lookup" || $i=="table") && $(i+1)==table) t=1
    }
    if(m && t) found=1
   }
   END{if(found) print "yes"}') || { sc_hit=; echo STOP_CLEANUP_UNVERIFIED policy-rule; sc_unknown=1; }
  if [ "$sc_hit" = yes ]; then echo STOP_CLEANUP_INCOMPLETE policy-rule; sc_bad=1; fi
 else
  echo STOP_CLEANUP_UNVERIFIED policy-rule
  sc_unknown=1
 fi
 if sc_routes=$(ip -4 route show table all 2>/dev/null); then
  sc_hit=$(printf '%s\n' "$sc_routes" | awk -v table="$TABLE" '
   $1=="local" && ($2=="default" || $2=="0.0.0.0/0") {
    lo=t=0
    for(i=3;i<NF;i++){
     if($i=="dev" && $(i+1)=="lo") lo=1
     if($i=="table" && $(i+1)==table) t=1
    }
    if(lo && t) found=1
   }
   END{if(found) print "yes"}') || { sc_hit=; echo STOP_CLEANUP_UNVERIFIED local-route; sc_unknown=1; }
  if [ "$sc_hit" = yes ]; then echo STOP_CLEANUP_INCOMPLETE local-route; sc_bad=1; fi
 else
  echo STOP_CLEANUP_UNVERIFIED local-route
  sc_unknown=1
 fi
 [ "$sc_bad" = 0 ] && [ "$sc_unknown" = 0 ] || return 1
}
explicit_stop(){
 sc_stop_failed=0
 stop || sc_stop_failed=1
 # Preserve the transition guard when the original cleanup failed.
 if [ "$sc_stop_failed" = 0 ] && [ -f "$BASE/transition" ]; then
  transition_stop || sc_stop_failed=1
 fi
 phone_cleanup_verify || return 1
 [ "$sc_stop_failed" = 0 ] || return 1
 echo STOP_CLEANUP_OK
 echo 'Stopped; phone routing cleanup verified.'
}

switch_profile(){
 was=0
 [ ! -f "$BASE/active" ] || was=1
 # Validate candidate without replacing the running configuration.
 IFS= read -r candidate || return 1
 TEST_ONLY=2 change <<EOF
$candidate
EOF
 [ "$?" = 0 ] || return 1
 d=$("$BASE/bin/busybox" mktemp -d "$BASE/switch.XXXXXX") || return 1
 for f in config.json server; do
  if [ -f "$BASE/$f" ]; then cp -p "$BASE/$f" "$d/$f" || return 1; fi
 done
 if [ "$was" = 1 ]; then transition_start || { err "Transition setup failed; use Stop"; return 1; }; stop || return 1; fi
 if mv "$CFG.new" "$CFG" && mv "$CFG.new.server" "$BASE/server"; then
  if PRECHECKED=1 start; then
   if [ "$was" = 1 ]; then transition_stop || return 1; fi
   rm -rf "$d"; return 0
  fi
 fi
 echo 'Switch failed; restoring previous configuration'
 stop || { echo "Cleanup failed; backup: $d"; return 1; }
 for f in config.json server; do
  if [ -f "$d/$f" ]; then cp -p "$d/$f" "$BASE/$f" || return 1; else rm -f "$BASE/$f"; fi
 done
 if [ "$was" = 1 ]; then PRECHECKED=1 start || { echo "Restore failed; backup: $d; use Stop to release transition guard"; return 1; }; transition_stop || return 1; fi
 rm -rf "$d"
 return 1
}
app_save(){
 [ ! -f "$BASE/active" ] || { err 'Disconnect before applying app routing'; return 1; }
 IFS= read -r mode || return 1
 case "$mode" in all|exclude|only);; *) return 1;; esac
 d=$("$BASE/bin/busybox" mktemp -d "$BASE/app-save.XXXXXX") || return 1
 (
 set -e
 cat > "$d/input"
 awk -F'|' 'NF!=2 || $1 !~ /^[0-9]+$/ || $2 !~ /^[a-zA-Z0-9_.]+$/ || length($2)>255 {bad=1} END{exit bad}' "$d/input"
 sort -u "$d/input" > "$d/list"
 sh "$BASE/app-inventory.sh" inventory > "$d/inventory"
 awk -F'|' 'FILENAME!=ARGV[2] {valid[$1 "|" $2]=1;next} !($0 in valid){bad=1} END{exit bad}' "$d/inventory" "$d/list"
 printf '%s\n' "$mode" > "$d/mode"
 if [ "$mode" != all ]; then mv -f "$d/list" "$BASE/apps-$mode"; fi
 mv -f "$d/mode" "$BASE/app-mode"
 )
 rc=$?
 rm -rf "$d"
 return "$rc"
}

# Apply saved preferences under the existing operation lock.
apply_policy(){
 action=$1
 [ ! -f "$BASE/transition" ] || { err 'Pending transition; use Stop first'; return 1; }
 if [ ! -f "$BASE/active" ]; then "$action"; return $?; fi
 savedir=$("$BASE/bin/busybox" mktemp -d "$BASE/policy-backup.XXXXXX") || return 1
 for pref in app-mode apps-exclude apps-only hotspot-mode; do
  if [ -f "$BASE/$pref" ]; then cp -p "$BASE/$pref" "$savedir/$pref" || return 1; fi
 done
 cat > "$savedir/request" || return 1
 transition_start || { err 'Transition setup failed; use Stop'; return 1; }
 stop || return 1
 if "$action" < "$savedir/request" && PRECHECKED=1 start; then
  transition_stop || return 1
  rm -rf "$savedir"
  return 0
 fi
 echo 'Apply failed; restoring previous preferences'
 stop || return 1
 for pref in app-mode apps-exclude apps-only hotspot-mode; do
  if [ -f "$savedir/$pref" ]; then cp -p "$savedir/$pref" "$BASE/$pref" || return 1; else rm -f "$BASE/$pref" || return 1; fi
 done
 PRECHECKED=1 start || { err "Restore failed; use Stop. Backup: $savedir"; return 1; }
 transition_stop || return 1
 rm -rf "$savedir"
 return 1
}

# Independent tether routing. Keep phone and tether lifecycle, marks and config files separate.
HS=$BASE/tether-run
HP=$BASE/tether-policy
hs_interfaces(){
 dumpsys tethering 2>/dev/null | awk '$2=="-" && $3=="TetheredState" && $1 ~ /^[a-zA-Z0-9_.-]+$/ {print $1}' | sort -u
}
hs_devices(){
 ip -4 neigh show dev "$1" 2>/dev/null | awk '
  $1 ~ /^[0-9.]+$/ && !/FAILED|INCOMPLETE|NOARP/ {
   for(i=2;i<NF;i++) if($i=="lladdr") {
    mac=toupper($(i+1))
    if(length(mac)==17 && mac ~ /^[0-9A-F][02468ACE]:/ && split(mac,m,":")==6 && mac !~ /[^0-9A-F:]/ && mac!="00:00:00:00:00:00")
     print mac,$1
   }
  }' | sort -u
}
hs_policy(){
 if [ -f "$HP" ]; then cat "$HP"; else echo '1 block'; fi
}
hs_validate(){
 awk '
 function target(x){return x=="vpn" || x=="direct" || x=="block" || (length(x)==24 && x~/^[a-f0-9]+$/)}
 NF!=2 || !target($2) {exit 1}
 NR==1 {if($1!="0" && $1!="1") exit 1; next}
 {
  if(seen[$1]++ || length($1)!=17 || split($1,m,":")!=6 || $1=="00:00:00:00:00:00" || m[1]!~/^[0-9A-F][02468ACE]$/) exit 1
  for(i=1;i<=6;i++) if(m[i]!~/^[0-9A-F][0-9A-F]$/) exit 1
 }
 END{if(NR<1 || NR>257) exit 1}
 ' "$1" || return 1
 while read -r who dest; do
  case "$dest" in direct|block|vpn) ;; *) [ -f "$BASE/profiles/$dest.profile" ] || { echo MISSING_PROFILE; return 1; };; esac
 done < "$1"
}
hs_close_lock(){
 for fdpath in /proc/self/fd/*; do
  fd=${fdpath##*/}
  case "$fd" in 0|1|2|*[!0-9]*) continue;; esac
  if [ "$(readlink "$fdpath" 2>/dev/null)" = "$BASE/operation.lock" ]; then eval "exec $fd>&-"; fi
 done
}
hs_alive(){
 [ -s "$HS/$1.pid" ] || return 1
 hp_pid=$(cat "$HS/$1.pid") || return 1
 case "$hp_pid" in ''|*[!0-9]*) return 1;; esac
 [ "$(readlink "/proc/$hp_pid/exe" 2>/dev/null)" = "$BIN" ] &&
  tr '\000' '\n' < "/proc/$hp_pid/cmdline" | grep -Fxq "$HS/$1.json"
}
# Only use the IPv4 VPN interface supplied by Android at apply time.
# Pin the link index so a replacement tunnel requires explicit reapplication.
hs_vpn_index()(
 case "$1" in ''|lo|"$HI"|[!a-zA-Z]*|*[!a-zA-Z0-9_.-]*) return 1;; esac
 ip -o link show dev "$1" 2>/dev/null | awk '
  $1~/^[0-9]+:$/ && /[<,]POINTOPOINT[,>]/ && /[<,]UP[,>]/ {sub(/:$/,"",$1);print $1; ok++}
  END {exit (ok!=1)}'
)
hs_vpn_ready()(
 read -r dev idx < "$HS/vpn-link" || return 1
 now=$(hs_vpn_index "$dev") && [ "$idx" = "$now" ] || return 1
 ip -4 route get 1.1.1.1 oif "$dev" 2>/dev/null | awk -v name="$dev" '
  {for(i=1;i<NF;i++) if($i=="dev" && $(i+1)==name) found=1}
  END {exit !found}'
)
hs_ready(){
 hs_alive "$1" || return 1
 [ "$1" != vpn ] || hs_vpn_ready
}
hs_render(){
 # Use the same DNS policy, transport validation and options as the handset.
 CFG="$HS/$1.json"
 PORT=$2
 if [ "$1" = direct ] || [ "$1" = vpn ]; then
  transport=both
  raw=127.0.0.1:1
 else
  file="$BASE/profiles/$1.profile"
  raw=$(sed -n '2p' "$file") || return 1
  transport=$(sed -n '3p' "$file") || return 1
  transport=${transport:-both}
 fi
 printf '%s\n' "$raw" | HS_RENDER=1 TEST_ONLY=2 change >/dev/null || return 1
 if [ "$1" = direct ] || [ "$1" = vpn ]; then
  vpn_bind=
  if [ "$1" = vpn ]; then
   idx=$(hs_vpn_index "$VPN_IF") || return 1
   echo "$VPN_IF $idx" > "$HS/vpn-link" && hs_vpn_ready || return 1
   vpn_bind=$VPN_IF
  fi
  # Preserve the DNS detour for the interface-bound outbound.
  awk -v vpn="$vpn_bind" '
   /^ "outbounds":/ {skip=1; next}
   skip && /^ "route":/ {
    print prev; prev=""
    bind=(vpn!="" ? ",\"bind_interface\":\"" vpn "\"" : "")
    print " \"outbounds\":[{\"type\":\"direct\",\"tag\":\"proxy\"" bind "}],"
    skip=0
   }
   !skip && vpn=="" && /"detour":"proxy"/ {sub(/,$/,"",prev); next}
   !skip {if(prev!="") {print prev} prev=$0}
   END {print prev}
  ' "$CFG.new" > "$CFG" || return 1
  rm -f "$CFG.new"
 else
  mv "$CFG.new" "$CFG" || return 1
 fi
 "$BIN" check -c "$CFG" >/dev/null 2>&1
}
hs_engine(){
 hx=$(printf '%04X' "$2")
 awk -v suffix=":$hx" '$2 ~ (suffix "$") && ($4=="0A" || $4=="07"){exit 1}' /proc/net/tcp /proc/net/udp || return 1
 (hs_render "$1" "$2") || return 1
 (hs_close_lock; exec "$BASE/bin/busybox" nohup "$BIN" run -c "$HS/$1.json") </dev/null >/dev/null 2>&1 &
 hp_pid=$!
 echo "$hp_pid" > "$HS/$1.pid" || return 1
 hx=$(printf '%04X' "$2")
 for wait_step in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do
  "$BASE/bin/busybox" sleep 0.1
  kill -0 "$hp_pid" 2>/dev/null || return 1
  if hs_alive "$1" &&
   awk -v a="0100007F:$hx" '$2==a && $4=="0A"{ok=1} END{exit !ok}' /proc/net/tcp &&
   awk -v a="0100007F:$hx" '$2==a && $4=="07"{ok=1} END{exit !ok}' /proc/net/udp; then return 0; fi
 done
 return 1
}
hs_unhook(){
 if "$1" -t "$2" -C "$3" -i "$HI" -j "$4" 2>/dev/null; then
  "$1" -t "$2" -D "$3" -i "$HI" -j "$4" || return 1
 fi
}
hs_remove(){
 if "$1" -t "$2" -S "$3" >/dev/null 2>&1; then
  "$1" -t "$2" -F "$3" && "$1" -t "$2" -X "$3" || return 1
 fi
}
hs_stale(){
 [ -s "$HS/boot" ] && [ -r /proc/sys/kernel/random/boot_id ] &&
  [ "$(cat "$HS/boot")" != "$(cat /proc/sys/kernel/random/boot_id)" ]
}
hs_hooks(){
 iptables -t mangle -C PREROUTING -i "$HI" -j ASH_ROUTE 2>/dev/null &&
 iptables -C FORWARD -i "$HI" -j ASH_GUARD 2>/dev/null &&
 ip6tables -C FORWARD -i "$HI" -j ASH_GUARD 2>/dev/null &&
 ip6tables -C INPUT -i "$HI" -j ASH_DNS6 2>/dev/null &&
 ip -4 rule show | grep -Eq "^$HT:.*fwmark $HM/$HM .*lookup $HT( |$)"
}
hs_release(){
 [ -d "$HS" ] || return 0
 # After reboot the old runtime owns no kernel state, even if IDs are reused.
 if hs_stale; then rm -rf "$HS"; return $?; fi
 iptables -t mangle -S >/dev/null && iptables -S >/dev/null && ip6tables -S >/dev/null || return 1
 read -r HI HM HT < "$HS/context" || return 1
 rm -f "$HS/token"
 if iptables -t mangle -S ASH_HOLD >/dev/null 2>&1; then hs_hold || return 1; fi
 hs_unhook iptables mangle PREROUTING ASH_ROUTE || return 1
 hs_remove iptables mangle ASH_ROUTE || return 1
 if iptables -t mangle -C POSTROUTING -o "$HI" -j ASH_DOWN 2>/dev/null; then
  iptables -t mangle -D POSTROUTING -o "$HI" -j ASH_DOWN || return 1
 fi
 for chain in ASH_UP ASH_DOWN; do hs_remove iptables mangle "$chain" || return 1; done
 for f in "$HS"/*.pid; do
  [ -f "$f" ] || continue
  id=${f##*/}
  if hs_alive "${id%.pid}"; then kill "$hp_pid" || return 1; fi
 done
 if [ -e "$HS/rule" ] && ip -4 rule show | grep -Eq "^$HT:.*fwmark $HM/$HM .*lookup $HT( |$)"; then
  ip -4 rule del pref "$HT" fwmark "$HM/$HM" lookup "$HT" || return 1
  rm -f "$HS/rule"
 fi
 if [ -e "$HS/route" ] && [ -n "$(ip -4 route show table "$HT" 2>/dev/null)" ]; then
  ip -4 route del local default dev lo table "$HT" || return 1
  rm -f "$HS/route"
 fi
 if [ "$1" = keep ]; then
  rm -f "$HS"/*.pid "$HS"/*.json "$HS"/*.new "$HS/ports" "$HS/clients" "$HS/vpn-link"
  return 0
 fi
 hs_unhook ip6tables filter INPUT ASH_DNS6 || return 1
 hs_remove ip6tables filter ASH_DNS6 || return 1
 for family in iptables ip6tables; do
  hs_unhook "$family" filter FORWARD ASH_GUARD || return 1
  hs_remove "$family" filter ASH_GUARD || return 1
 done
 hs_unhook iptables mangle PREROUTING ASH_HOLD || return 1
 hs_remove iptables mangle ASH_HOLD || return 1
 rm -rf "$HS"
}
hs_hold(){
 iptables -t mangle -C PREROUTING -i "$HI" -j ASH_HOLD 2>/dev/null ||
  iptables -t mangle -I PREROUTING 1 -i "$HI" -j ASH_HOLD
}
hs_guard(){
 iptables -t mangle -N ASH_HOLD &&
 iptables -t mangle -A ASH_HOLD -p udp --sport 68 --dport 67 -j RETURN &&
 iptables -t mangle -A ASH_HOLD -j DROP && hs_hold || return 1
 for family in iptables ip6tables; do
  "$family" -N ASH_GUARD && "$family" -A ASH_GUARD -j DROP &&
   "$family" -I FORWARD 1 -i "$HI" -j ASH_GUARD || return 1
 done
 ip6tables -N ASH_DNS6 &&
 ip6tables -A ASH_DNS6 -p udp --dport 53 -j DROP &&
 ip6tables -A ASH_DNS6 -p tcp --dport 53 -j DROP &&
 ip6tables -I INPUT 1 -i "$HI" -j ASH_DNS6
}
hs_target(){
 who=$1; dest=$2
 set --
 if [ "$who" != default ]; then set -- -m mac --mac-source "$who"; fi
 dest_port=$(awk -v d="$dest" '$1==d {print $2}' "$HS/ports")
 if [ "$dest" != block ] && [ -n "$dest_port" ]; then
  for protocol in tcp udp; do
   iptables -t mangle -A ASH_ROUTE "$@" -p "$protocol" -j TPROXY --on-ip 127.0.0.1 --on-port "$dest_port" --tproxy-mark "$HM/$HM" || return 1
  done
 fi
 # No fall-through to the default when a profile is unavailable.
 iptables -t mangle -A ASH_ROUTE "$@" -j DROP
}
hs_rules(){
 iptables -t mangle -F ASH_ROUTE &&
 iptables -t mangle -A ASH_ROUTE -p udp --sport 68 --dport 67 -j RETURN &&
 iptables -t mangle -A ASH_ROUTE -j ASH_UP || return 1
 read -r protection fallback < "$HP" || return 1
 while read -r client target; do
  case "$client" in 1|0) continue;; esac
  hs_target "$client" "$target" || return 1
 done < "$HP"
 hs_target default "$fallback"
}
hs_meter(){
 # One rule per (MAC, address) for the return path. No ACCEPT targets.
 hs_devices "$HI" | awk '!seen[$1]++' > "$HS/discovered" || return 1
 while read -r mac addr; do
  grep -Fxq "$mac $addr" "$HS/clients" && continue
  iptables -t mangle -A ASH_UP -m mac --mac-source "$mac" || return 1
  iptables -t mangle -A ASH_DOWN -d "$addr/32" || return 1
  printf '%s %s\n' "$mac" "$addr" >> "$HS/clients" || return 1
 done < "$HS/discovered"
}
hs_totals(){
 iptables -t mangle -nvxL "$1" --line-numbers 2>/dev/null |
  awk '$1~/^[0-9]+$/ && $3~/^[0-9]+$/ {print $1,$3}'
}
hs_read(){
 echo HS_V1
 echo HS_VPN_SUPPORTED
 hs_policy | sed 's/^/RULE /'
 if [ ! -d "$HS" ]; then
  echo HS_OFF
  for iface in $(hs_interfaces); do hs_devices "$iface" | awk '{print "CLIENT",$1,"- -"}'; done
  return 0
 fi
 read -r HI HM HT < "$HS/context" || return 1
 if hs_stale || [ ! -s "$HS/token" ] || ! hs_hooks; then echo HS_REPAIR; return 0; fi
 if [ "$(hs_interfaces)" != "$HI" ] || [ "$(settings get global tether_offload_disabled)" != 1 ]; then echo HS_CHANGED; else echo HS_ON; fi
 while read -r key p; do
  if ! hs_ready "$key"; then echo "DOWN $key"; fi
 done < "$HS/engines"
 [ ! -f "$HS/failed" ] || sed 's/^/DOWN /' "$HS/failed"
 {
  hs_totals ASH_UP | sed 's/^/U /'
  hs_totals ASH_DOWN | sed 's/^/D /'
  sed 's/^/M /' "$HS/clients"
  hs_devices "$HI" | sed 's/^/C /'
 } | awk '
  $1=="U"{u[$2]=$3}
  $1=="D"{d[$2]=$3}
  $1=="M"{n++;idx[$2 " " $3]=n}
  $1=="C" && !seen[$2]++ {
   k=idx[$2 " " $3]; if(k in u && k in d) print "CLIENT",$2,u[k],d[k]
   else print "CLIENT",$2,"- -"
  }'
}
hs_update_ports(){
 read -r protection fallback < "$HP" || return 1
 : > "$HS/candidate" || return 1
 direct_port=
 if [ "$protection" = 0 ] && hs_alive direct; then
  direct_port=$(awk '$1=="direct"{print $2}' "$HS/engines")
 fi
 while read -r key p; do
  if hs_ready "$key"; then echo "$key $p"
  elif [ "$key" != vpn ] && [ -n "$direct_port" ]; then echo "$key $direct_port"; fi
 done < "$HS/engines" > "$HS/candidate" || return 1
 if [ -n "$direct_port" ]; then
  while read -r key; do if [ "$key" != vpn ]; then echo "$key $direct_port"; fi; done < "$HS/failed" >> "$HS/candidate"
 fi
 if [ ! -f "$HS/ports" ] || [ "$(cat "$HS/candidate")" != "$(cat "$HS/ports")" ]; then
  hs_hold && mv "$HS/candidate" "$HS/ports" && hs_rules &&
   hs_unhook iptables mangle PREROUTING ASH_HOLD || { rm -f "$HS/token"; return 1; }
 fi
}
hs_tick(){
 [ -s "$HS/token" ] && [ "$1" = "$(cat "$HS/token")" ] || return 1
 read -r HI HM HT < "$HS/context" || return 1
 if ! hs_hooks; then
  hs_hold || :
  rm -f "$HS/token"
  return 1
 fi
 hs_update_ports || return 1
 hs_meter
}
hs_run(){
 [ ! -e "$BASE/transition" ] || return 1
 iface=$(hs_interfaces)
 case "$iface" in ''|*[!a-zA-Z0-9_.-]*|lo) echo HS_INTERFACE; return 1;; esac
 [ "$(settings get global tether_offload_disabled)" = 1 ] || { echo HS_OFFLOAD; return 1; }
 if [ -f "$BASE/active" ] && [ "$(cat "$BASE/hotspot-mode" 2>/dev/null)" = proxy ]; then echo HS_LEGACY; return 1; fi
 [ -x "$BIN" ] || return 1
 if [ -d "$HS" ]; then
  read -r HI HM HT < "$HS/context" || return 1
  [ "$HI" = "$iface" ] && [ -s "$HS/token" ] && ! hs_stale && hs_hooks || { echo HS_RESTART; return 1; }
  hs_hold && hs_release keep || return 1
 else
  HI=$iface
  HT=9696
  [ "$TABLE" != "$HT" ] || HT=9697
  HM=0x40000000
  [ "$MARK" != "$HM" ] || HM=0x20000000
  (TABLE=$HT; MARK=$HM; PORT=26100; routing_conflicts) || return 1
  for name in ASH_ROUTE ASH_UP ASH_DOWN ASH_HOLD; do
   if iptables -t mangle -S "$name" >/dev/null 2>&1; then return 1; fi
  done
  for family in iptables ip6tables; do
   if "$family" -S ASH_GUARD >/dev/null 2>&1; then return 1; fi
  done
  if ip6tables -S ASH_DNS6 >/dev/null 2>&1; then return 1; fi
  mkdir "$HS" && echo "$HI $HM $HT" > "$HS/context" || return 1
  cat /proc/sys/kernel/random/boot_id > "$HS/boot" 2>/dev/null || rm -f "$HS/boot"
  hs_guard || return 1
 fi
 mv "$HP.new" "$HP" && echo direct > "$BASE/hotspot-mode" || return 1
 ip -4 route add local default dev lo table "$HT" && touch "$HS/route" &&
 ip -4 rule add pref "$HT" fwmark "$HM/$HM" lookup "$HT" && touch "$HS/rule" || return 1
 for name in ASH_ROUTE ASH_UP ASH_DOWN; do
  iptables -t mangle -N "$name" || return 1
 done
 : > "$HS/clients"
 : > "$HS/engines"
 : > "$HS/failed"
 hs_meter || return 1
 iptables -t mangle -I POSTROUTING 1 -o "$HI" -j ASH_DOWN || return 1
 # Each distinct target has its own DNS context and listener. Never reuse
 # the phone configuration, credentials, PID, policy mark or routing table.
 awk 'NR==1 && $1==0 {print "direct"} $2!="block" {print $2}' "$HP" | sort -u > "$HS/targets"
 hp=26100
 while read -r key; do
  [ "$hp" != "$PORT" ] || hp=$((hp+1))
  if hs_engine "$key" "$hp"; then
   echo "$key $hp" >> "$HS/engines"
  else
   echo "$key" >> "$HS/failed"
  fi
  hp=$((hp+1))
 done < "$HS/targets"
 iptables -t mangle -I PREROUTING 2 -i "$HI" -j ASH_ROUTE || return 1
 hs_update_ports || return 1
 token=$(od -An -tx1 -N12 /dev/urandom | tr -d ' \n')
 [ -n "$token" ] && echo "$token" > "$HS/token" || return 1
 (hs_close_lock; exec "$BASE/bin/busybox" nohup /system/bin/sh "$BASE/tool.sh" hs-watch "$token") </dev/null >/dev/null 2>&1 &
 echo HS_STARTED
}
hs_apply(){
 cat > "$HP.new" && hs_validate "$HP.new" || { rm -f "$HP.new"; return 1; }
 case "$1" in
  start) hs_run;;
  save) [ ! -d "$HS" ] && mv "$HP.new" "$HP";;
  *) return 1;;
 esac
}

# Only read-only status and the token-bound timer bypass the operation lock.
case "$1" in
 hs-read) hs_read; exit $?;;
 hs-watch)
  while [ -s "$HS/token" ] && [ "$2" = "$(cat "$HS/token")" ]; do
   sleep 5
   ASPT_LOCKED=0 /system/bin/sh "$BASE/tool.sh" hs-tick "$2" || :
  done
  exit 0;;
esac
lock "$@" || exit 1
if [ -d "$HS" ]; then
 case "$1" in
  hotspot-save|dns-save|dns-policy-save|dns-configure|options-save|routing-save)
   echo HS_STOP_FIRST; exit 1;;
 esac
fi
routing_load "$BASE" || exit 1

case "${1:-menu}" in
 hs-start) VPN_IF="$2"; hs_apply start;;
 hs-save) hs_apply save;;
 hs-stop) hs_release stop;;
 hs-tick) hs_tick "$2";;
 hotspot-save) apply_policy hotspot_save;;
 app-save) apply_policy app_save;;
 install-engine) requirements && install_engine && migrate_default_dns;;
 start) start;;
 stop) explicit_stop;;
 change) change;;
 test-profile) TEST_ONLY=1 change;;
 dns-save) dns_save "$2";;
 dns-read) dns_provider && echo "DNS_PROVIDER=$provider";;
 routing-read) echo "ROUTING=$PORT $TABLE $MARK";;
 routing-save) routing_save;;
 options-read) options_read && echo "OPTIONS=$options";;
 options-save) options_save "$2";;
 lan-read) lan_read && echo "LAN=$LAN_MODE";;
 lan-save) lan_save "$2";;
 dns-policy-read)
  echo DNS_POLICY
  if [ -f "$BASE/dns-policy" ]; then cat "$BASE/dns-policy"; else echo '1|0'; fi
  echo END_POLICY;;
 dns-policy-save) dns_policy_save;;
 dns-options) dns_provider && echo "DNS_OPTIONS=$spec";;
 dns-configure) IFS= read -r request && dns_save "$request";;
 switch-profile) switch_profile;;
 switch-transport)
  case "${2:-}" in tcp|udp|uot) transport=$2;; *) exit 1;; esac
  switch_profile;;
 check) check;;
 menu)
 while :; do
 printf '\nALSAYED PROXY TOOL v3.4\n'
 printf '1. Start Proxy\n'
 printf '2. Stop Proxy\n'
 printf '3. Change Proxy\n'
 printf '4. Check Proxy\n'
 printf '0. Exit\n'
 printf 'Select: '

 read -r choice || exit 0

 case "$choice" in
 1) start;;
 2) explicit_stop;;
 3) change;;
 4) check;;
 0) exit 0;;
 *) echo 'Invalid option';;
 esac
 done;;
 *) err 'Use start, stop, change, check'; exit 1;;
esac
ASPT_PAYLOAD_0
cat > "$B/web/cgi-bin/control" <<'ASPT_PAYLOAD_1'
#!/system/bin/sh

B=/data/adb/alsayed-proxy
M=0x01000000/0x01000000
if [ -f "$B/routing-options" ]; then
 read -r rp rt bits < "$B/routing-options" || exit 1
 M="$bits/$bits"
fi

export PATH="$B/bin:/data/adb/ksu/bin:/system/bin:/system/xbin"
umask 077

deny(){
 printf 'Status: 403 Forbidden\r\n'
 printf 'Content-Type: text/plain\r\n\r\n'
 echo 'Access denied'
 exit 0
}

[ "$REQUEST_METHOD" = POST ] || deny
[ "$HTTP_HOST" = "127.0.0.1:8787" ] || deny
[ "$HTTP_ORIGIN" = "http://127.0.0.1:8787" ] || deny

TOKEN=$(cat "$B/web.token") || deny
[ -n "$TOKEN" ] || deny
[ "$HTTP_X_ALSAYED_TOKEN" = "$TOKEN" ] || deny

CONTENT_LENGTH=${CONTENT_LENGTH:-0}
case "$CONTENT_LENGTH" in
 ''|*[!0-9]*) deny;;
esac

case "$QUERY_STRING" in app-save) limit=65536;; *) limit=1024;; esac
[ "$CONTENT_LENGTH" -le "$limit" ] || deny

printf 'Content-Type: text/plain; charset=UTF-8\r\n'
printf 'Cache-Control: no-store\r\n'
printf 'X-Content-Type-Options: nosniff\r\n\r\n'

case "$QUERY_STRING" in
 hotspot-settings) cat "$B/hotspot-mode" 2>/dev/null || echo direct;;
 hotspot-save)
  "$B/bin/busybox" dd bs=1 count="$CONTENT_LENGTH" 2>/dev/null | sh "$B/tool.sh" hotspot-save 2>&1
  echo "EXIT_CODE=$?";;
 app-settings)
  printf 'MODE='; cat "$B/app-mode" 2>/dev/null || echo all
  for mode in exclude only; do
   if [ -f "$B/apps-$mode" ]; then sed "s/^/$mode|/" "$B/apps-$mode"; fi
  done
  echo EXIT_CODE=0;;
 app-save)
  "$B/bin/busybox" dd bs=1 count="$CONTENT_LENGTH" 2>/dev/null | sh "$B/tool.sh" app-save 2>&1
  echo "EXIT_CODE=$?";;
 app-icon)
  body=$("$B/bin/busybox" dd bs=1 count="$CONTENT_LENGTH" 2>/dev/null)
  u=$(printf '%s' "$body" | cut -d "|" -f1); pkg=$(printf '%s' "$body" | cut -d "|" -f2); sh "$B/app-icon.sh" "$u" "$pkg" 2>&1 || echo UNAVAILABLE;;
 app-online)
  body=$("$B/bin/busybox" dd bs=1 count="$CONTENT_LENGTH" 2>/dev/null)
  sh "$B/app-online.sh" "$body" 2>/dev/null || echo UNAVAILABLE;;
 app-metadata)
  sh "$B/app-inventory.sh" metadata 2>&1 && echo EXIT_CODE=0 || echo EXIT_CODE=1;;
 app-inventory)
  sh "$B/app-inventory.sh" inventory 2>&1 && echo EXIT_CODE=0 || echo EXIT_CODE=1
  ;;
 profiles)
 mkdir -p "$B/profiles" || exit 1
 for f in "$B/profiles/"*.profile; do
  [ -f "$f" ] || continue
  id=${f##*/}; id=${id%.profile}
  { IFS= read -r name; IFS= read -r raw; } < "$f"
  host=${raw%%:*}; rest=${raw#*:}; port=${rest%%:*}
  printf '%s|%s|%s:%s\n' "$id" "$name" "$host" "$port"
 done
 ;;
 profile-save|profile-delete|profile-connect|profile-test|profile-quick-test|profile-duplicate)
 RAW=$("$B/bin/busybox" dd bs=1 count="$CONTENT_LENGTH" 2>/dev/null)
 id=$(printf "%s" "$RAW" | "$B/bin/busybox" cut -d "|" -f 1)
 if [ "$QUERY_STRING" = profile-save ] && [ "$id" = new ]; then
  id=$("$B/bin/busybox" od -An -N12 -tx1 /dev/urandom | "$B/bin/busybox" tr -d ' \n')
 fi
 case "$id" in ''|*[!a-f0-9]*) echo 'Invalid ID'; exit 0;; esac
 [ "${#id}" = 24 ] || { echo "Invalid ID length"; exit 0; }
 mkdir -p "$B/profiles" || exit 1
 f=$B/profiles/$id.profile
 case "$QUERY_STRING" in
 profile-save)
  name=$(printf "%s" "$RAW" | "$B/bin/busybox" cut -d "|" -f 2); raw=$(printf "%s" "$RAW" | "$B/bin/busybox" cut -d "|" -f 3-)
  case "$name" in ''|*[!a-zA-Z0-9._\ -]*) echo 'Invalid name'; exit 0;; esac
  case "$raw" in ''|*[!a-zA-Z0-9._@%+=:/-]*) echo 'Invalid proxy'; exit 0;; esac
  [ "${#name}" -le 64 ] || exit 0
  mode=both
  if [ -f "$f" ]; then mode=$(sed -n '3p' "$f"); fi
  printf '%s\n%s\n%s\n' "$name" "$raw" "${mode:-both}" > "$f.$$" && mv -f "$f.$$" "$f" && echo EXIT_CODE=0
  ;;
 profile-delete) rm -f "$f" && echo EXIT_CODE=0;;
 profile-duplicate)
  [ -f "$f" ] || exit 0
  new=$("$B/bin/busybox" od -An -N12 -tx1 /dev/urandom | "$B/bin/busybox" tr -d ' \n')
  cp "$f" "$B/profiles/$new.profile" && echo EXIT_CODE=0;;
 profile-quick-test)
  [ -f "$f" ] || { echo EXIT_CODE=1; exit 0; }
  { IFS= read -r name; IFS= read -r raw; } < "$f"
  case "$raw" in ''|*[!a-zA-Z0-9._@%+=:/-]*) echo EXIT_CODE=1; exit 0;; esac
  bb="$B/bin/busybox"
  host=$(printf '%s' "$raw" | "$bb" cut -d : -f 1)
  port=$(printf '%s' "$raw" | "$bb" cut -d : -f 2)
  user=$(printf '%s' "$raw" | "$bb" cut -s -d : -f 3)
  pass=$(printf '%s' "$raw" | "$bb" cut -s -d : -f 4-)
  case "$host" in ''|*[!0-9.]*) echo EXIT_CODE=1; exit 0;; esac
  case "$port" in ''|*[!0-9]*) echo EXIT_CODE=1; exit 0;; esac
  [ "$port" -ge 1 ] && [ "$port" -le 65535 ] || { echo EXIT_CODE=1; exit 0; }
  elapsed=$({ printf 'proxy = "socks5h://%s:%s"\n' "$host" "$port"; if [ -n "$user" ]; then printf 'proxy-user = "%s:%s"\n' "$user" "$pass"; fi; } | "$B/bin/curl.real" -q --config - --noproxy "" --connect-timeout 15 --max-time 30 -fsS -o /dev/null -w '%{time_connect}' https://1.1.1.1/cdn-cgi/trace 2>/dev/null) || { echo EXIT_CODE=1; exit 0; }
  printf '%s\n' "$elapsed" | "$bb" awk '/^[0-9]+[.][0-9]+$/ {printf "LATENCY_MS=%.0f\nEXIT_CODE=0\n", $1*1000; ok=1} END{if(!ok)print "EXIT_CODE=1"}'
  ;;
 profile-connect|profile-test)
  [ -f "$f" ] || { echo 'Profile missing'; exit 0; }
  { IFS= read -r name; IFS= read -r raw; } < "$f"
  mode=$(sed -n '3p' "$f")
  if [ "$QUERY_STRING" = profile-test ]; then set -- test-profile
  elif [ "${mode:-both}" = both ]; then set -- switch-profile
  else set -- switch-transport "$mode"; fi
  printf '%s\n' "$raw" | sh "$B/tool.sh" "$@" 2>&1
  echo "EXIT_CODE=$?";;
 esac
 ;;
 lookup)
 RAW=$(dd bs=1 count="$CONTENT_LENGTH" 2>/dev/null)
 case "$RAW" in ''|*[!0-9.]*) echo '{"error":true}'; exit 0;; esac
 case "$RAW" in ''|*[!0-9.]*) echo '{"error":true}'; exit 0;; esac
 if ! printf '%s\n' "$RAW" | awk -F. '
 NF!=4 {exit 1}
 {
  for(i=1;i<=4;i++)
   if($i !~ /^[0-9]+$/ || $i>255 || length($i)>3)
    exit 1
 }'; then
  echo '{"error":true}'
  exit 0
 fi

 curl --noproxy "*" -fsS \
 --connect-timeout 8 --max-time 15 \
 "https://ipapi.co/$RAW/json/" ||
 echo '{"error":true}'
 ;;

 status)
 ENGINE=STOPPED
 GUARD=INACTIVE
 IPV6=INACTIVE
 ROUTING=INACTIVE

 if [ -f "$B/pid" ]; then
 P=$(cat "$B/pid")
 case "$P" in
 ''|*[!0-9]*) ;;
 *)
 [ "$(readlink "/proc/$P/exe")" = "$B/sing-box" ] &&
 ENGINE=RUNNING
 ;;
 esac
 fi

 if iptables -C OUTPUT -j ASPT_KILL 2>/dev/null &&
 { { iptables -C ASPT_KILL -j REJECT 2>/dev/null || iptables -C ASPT_KILL_SEL -j REJECT 2>/dev/null; } || iptables -C ASPT_KILL_SEL -j REJECT 2>/dev/null; } &&
 { { iptables -C ASPT_KILL -m mark --mark "$M" -j RETURN 2>/dev/null || iptables -C ASPT_KILL_SEL -m mark --mark "$M" -j RETURN 2>/dev/null; } || iptables -C ASPT_KILL_SEL -m mark --mark "$M" -j RETURN 2>/dev/null; } &&
 iptables -t mangle -C POSTROUTING -m mark --mark "$M" ! -o lo -j DROP 2>/dev/null; then
 GUARD=RULES_PRESENT
 fi

 if ip6tables -C OUTPUT -j ASPT_V6 2>/dev/null &&
 { { ip6tables -C ASPT_V6 -j REJECT 2>/dev/null || ip6tables -C ASPT_V6_SEL -j REJECT 2>/dev/null; } || ip6tables -C ASPT_V6_SEL -j REJECT 2>/dev/null; }; then
 IPV6=BLOCK_RULES_PRESENT
 fi

 if iptables -t mangle -C OUTPUT -j ASPT_OUT 2>/dev/null &&
 iptables -t mangle -C PREROUTING -j ASPT_IN 2>/dev/null; then
 ROUTING=RULES_PRESENT
 fi

 echo "ENGINE=$ENGINE"
 echo "GUARD=$GUARD"
 echo "IPV6=$IPV6"
 echo "ROUTING=$ROUTING"
 printf 'SERVER='
 cat "$B/server" 2>/dev/null || echo 'Not configured'
 ;;

 start)
 [ -f "$B/config.json" ] || {
 echo 'Configure proxy first'
 exit 0
 }
 sh "$B/tool.sh" start </dev/null 2>&1
 echo "EXIT_CODE=$?"
 ;;

 stop)
 sh "$B/tool.sh" stop </dev/null 2>&1
 echo "EXIT_CODE=$?"
 ;;

 check)
 sh "$B/tool.sh" check </dev/null 2>&1
 echo "EXIT_CODE=$?"
 ;;

 change)
 RAW=$(dd bs=1 count="$CONTENT_LENGTH" 2>/dev/null)
 case "$RAW" in
 ''|*[!a-zA-Z0-9._@%+=:/-]*)
 echo 'Invalid proxy format'
 exit 0;;
 esac

 printf '%s\n' "$RAW" |
 sh "$B/tool.sh" change 2>&1
 echo "EXIT_CODE=$?"
 ;;

 *)
 echo 'Unknown operation'
 ;;
esac
ASPT_PAYLOAD_1
cat > "$B/web/index.html" <<'ASPT_PAYLOAD_2'
<!DOCTYPE html>
<html lang="en" translate="no" class="notranslate">
<head>
<meta charset="UTF-8"><meta name="google" content="notranslate">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="no-referrer">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self' https://dnsleak.dev https://*.dnsleak.dev https://1.1.1.1 https://cloudflare.com https://*.cloudflare.com https://ipv6.icanhazip.com https://1.1.1.1 https://ipapi.co https://ipwho.is; base-uri 'none'; form-action 'none'">
<title>Alsayed Proxy 4.2.3-rc7</title>
<style>
:root{
 color-scheme:dark;
 --bg:#0e0e0e;
 --card:#1c1c1c;
 --border:#303030;
 --text:#f1f5f9;
 --muted:#a1a1a1;
 --accent:#30d158;
 --danger:#ff6961;
}
*{box-sizing:border-box}
[hidden]{display:none!important}
body{
 margin:0;
 background:var(--bg);
 color:var(--text);
 font-family:Roboto,system-ui,sans-serif;
 font-size:14px;
}
main{
 max-width:480px;
 margin:auto;
 padding:16px 16px 90px;
}
header{
 display:flex;
 align-items:center;
 justify-content:space-between;
 margin-bottom:18px;
}
h1{font-size:23px;margin:0;letter-spacing:1px}
h2{font-size:20px;margin:10px 0}
small,.muted{color:var(--muted)}
.card{
 background:var(--card);
 border:1px solid var(--border);
 border-radius:18px;
 padding:15px;
 margin-bottom:12px;
}
.label{
 color:var(--muted);
 font-size:11px;
 letter-spacing:1px;
 text-transform:uppercase;
}
.ip{
 font-size:26px;
 font-weight:700;
 margin:10px 0;
 overflow-wrap:anywhere;
 font-variant-numeric:tabular-nums;
}
.row{
 display:flex;
 justify-content:space-between;
 align-items:center;
 gap:12px;
}
.grid{
 display:grid;
 grid-template-columns:1fr 1fr;
 gap:10px;
}
.grid .card{margin:0}
.hero{
 min-height:250px;
 display:flex;
 flex-direction:column;
 align-items:center;
 justify-content:center;
 padding:24px 0;
}
.power{
 display:grid;
 place-items:center;
 width:142px;
 height:142px;
 border-radius:50%;
 padding:0;
 margin:0 auto;
 color:var(--muted);
 background:#212121;
 border:2px solid currentColor;
 box-shadow:0 0 0 10px #ffffff05;
 transition:all .25s ease;
}
.power.on{
 color:var(--accent);
 background:#2f2f2f;
 box-shadow:0 0 0 10px #30d15810,
 0 0 35px #30d15815;
}
.power.off{
 color:var(--danger);
 background:#242424;
}
.power svg{width:60px;height:60px}
button{
 border:1px solid var(--border);
 border-radius:12px;
 background:#2f2f2f;
 color:var(--text);
 font:inherit;
 font-weight:600;
 padding:13px;
 cursor:pointer;
}
button:disabled{opacity:.45}
button.primary{
 background:#3a3a3a;
 color:var(--accent);
}
button.wide{width:100%}
.value{
 font-weight:600;
 margin-top:8px;
 overflow-wrap:anywhere;
}
.good{color:var(--accent)}
.bad{color:var(--danger)}
.warn{color:#ffbf47}
.section{
 font-size:11px;
 letter-spacing:1.3px;
 color:var(--muted);
 margin:22px 2px 10px;
 text-transform:uppercase;
}
.line{
 display:flex;
 align-items:center;
 justify-content:space-between;
 gap:14px;
 padding:11px 0;
 border-bottom:1px solid var(--border);
}
.line:last-child{border:0}
.line span{color:var(--muted)}
.line strong{
 text-align:right;
 font-size:13px;
 overflow-wrap:anywhere;
}
nav{
 position:fixed;
 bottom:0;
 left:50%;
 transform:translateX(-50%);
 width:100%;
 max-width:480px;
 display:flex;
 background:#181818;
 border-top:1px solid var(--border);
 padding:8px 12px;
 padding-bottom:calc(8px + env(safe-area-inset-bottom));
}
nav button{
 flex:1;
 background:transparent;
 border:0;
 color:var(--muted);
 font-size:12px;
}
nav button.selected{color:var(--accent)}
nav svg{
 display:block;
 width:22px;
 height:22px;
 margin:0 auto 5px;
}
input{
 width:100%;
 padding:14px;
 border-radius:12px;
 border:1px solid var(--border);
 background:var(--bg);
 color:var(--text);
 margin:10px 0;
 font-size:15px;
}
pre{
 white-space:pre-wrap;
 overflow-wrap:anywhere;
 font-size:11px;
 max-height:320px;
 overflow:auto;
}
a{color:#bebebe;text-decoration:none}
.links a{
 display:block;
 padding:13px 0;
 border-bottom:1px solid var(--border);
}
details summary{cursor:pointer;color:var(--muted)}
#notice{font-size:12px;min-height:18px;color:var(--muted)}
footer{
 text-align:center;
 color:var(--muted);
 font-size:11px;
 margin:16px 0;
}
</style>
</head>
<body>
<main>
<header>
 <div>
  <h1>ALSAYED</h1>
  <small>PROXY MANAGER 4.2.3-rc7</small>
 </div>
 <small class="local-tag" id="liveStatus">CHECKING</small>
</header>

<section id="home">
 <div class="card ip-card">
  <div class="row">
   <span class="label">Current Public IP</span>
   <button id="copy">Copy</button>
  </div>
  <div class="ip" id="ip">--</div>
  <div class="row">
   <strong id="country">--</strong>
   <small id="mode">Checking</small>
  </div>
  <small id="updated">Waiting for update</small>
 </div>

 <div class="hero card">
  <button class="power" id="power" aria-label="Toggle proxy">
   <svg viewBox="0 0 48 48" fill="none"
   stroke="currentColor" stroke-width="3"
   stroke-linecap="round">
    <path d="M24 5v19"/>
    <path d="M14 11a17 17 0 1 0 20 0"/>
   </svg>
  </button>
  <div class="hero-info"><h2 id="state">Checking</h2>
  <small id="hint">Please wait</small><small id="activeLabel" class="active-label"></small></div>
 </div>

 <div class="profiles-heading"><div><small class="label">CONNECTIONS</small><h2>Profiles</h2></div><button class="primary" onclick="editForm()">+ Add</button></div>
 <div id="editorShade" hidden></div><form class="card" id="profileForm" hidden aria-labelledby="formTitle" onsubmit="event.preventDefault();storeProfile()">
 <span class="eyebrow">PROFILE EDITOR · SOCKS5</span><h3 id="formTitle">Add Proxy</h3>
 <label for="profileName">Profile name</label><input id="profileName" maxlength="64" placeholder="My proxy" required autocomplete="off">
 <div class="endpoint-fields"><div><label for="proxyHost">Server IP</label><input id="proxyHost" placeholder="192.0.2.10" inputmode="decimal" required autocomplete="off" spellcheck="false"></div><div><label for="proxyPort">Port</label><input id="proxyPort" placeholder="1080" inputmode="numeric" required autocomplete="off"></div></div>
 <div class="auth-heading">Authentication <small>Optional</small></div>
 <label for="proxyUser">Username</label><input id="proxyUser" autocomplete="off" autocapitalize="none" spellcheck="false" placeholder="Username">
 <label for="proxyPass">Password</label><div class="password-field"><input id="proxyPass" type="password" autocomplete="new-password" placeholder="Password"><button type="button" id="togglePass" aria-label="Show password" aria-pressed="false" onclick="togglePassword()"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.7"><path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12Z"/><circle cx="12" cy="12" r="3"/><path id="eyeSlash" d="M3 3l18 18" hidden/></svg></button></div>
 <p id="formError" role="alert"></p><div class="editor-actions"><button type="button" onclick="closeProfile()">Cancel</button><button class="primary" type="submit">Save profile</button></div>
 <small>Save first, then test or connect from the list.</small></form>
 <div id="profileList"></div>
 <details class="card system-details"><summary>Connection details</summary><div class="grid">
 <div><span class="label">Engine</span><div class="value" id="engine">--</div></div>
 <div><span class="label">Kill Switch</span><div class="value" id="guard">--</div></div>
 <div><span class="label">TPROXY</span><div class="value" id="routing">--</div></div>
 <div><span class="label">IPv6 Rules</span><div class="value" id="ipv6">--</div></div>
 </div><div class="line"><span>Server</span><strong id="server">--</strong></div></details>
 <pre id="profileResult" style="white-space:pre-wrap;overflow-wrap:anywhere"></pre>
</section>

<section id="diagnostics" hidden>
 <h2>Network Diagnostics</h2>

 <div class="section">IP Information</div>
 <div class="card">
  <div class="ip" id="diagIP">--</div>
  <div id="geoRows"></div>
  <button class="wide" id="lookup" onclick="lookupIP()">
   Get IP Details
  </button>
 </div>

 <div class="section">DNS Configuration</div>
 <div class="card" id="dnsRows"></div>

 <div class="section">Connectivity</div>
 <div class="card" id="testRows"></div>

 <button class="primary wide" onclick="diagnose()">
  Run Diagnostics
 </button>

 <div class="section">Independent Tests</div>
 <div class="card links">
  <a href="https://www.dnsleaktest.com/"
  target="_blank" rel="noopener noreferrer">
   DNS Leak Test
  </a>
  <a href="https://test-ipv6.com/"
  target="_blank" rel="noopener noreferrer">
   IPv6 Test
  </a>
  <a href="https://browserleaks.com/ip"
  target="_blank" rel="noopener noreferrer">
   Browser Network Information
  </a>
 </div>
 <small>
 Independent tests open in a separate browser tab.
 </small>
</section>

<section id="settings" hidden>
<div class="pagehead"><span class="eyebrow">PREFERENCES</span><h2>Settings</h2><p>Make the manager your own.</p></div>
<h3 class="group-title">Appearance</h3><div class="card settings-card"><label class="setting"><span><strong>Theme</strong><small>Choose your preferred appearance</small></span><select id="themeChoice"><option value="system">System</option><option value="dark">Dark</option><option value="light">Light</option></select></label></div>
<div class="card settings-card"><label class="setting"><span>Language</span><select id="languageChoice"><option value="en">English</option><option value="ar">العربية</option></select></label></div><h3 class="group-title">Connection</h3><div class="card settings-card"><div class="line"><span>Engine</span><strong>sing-box</strong></div><div class="line"><span>Mode</span><strong>TPROXY</strong></div><div class="line"><span>Protocol</span><strong>SOCKS5</strong></div></div>
<div class="card" id="appInventoryCard"><div class="ar-head"><strong>App Routing</strong><button type="button" id="inventoryLoad" aria-label="Refresh installed applications" title="Refresh installed applications">↻</button><details class="ar-menu"><summary aria-label="Options">⋮</summary><div><label><input type="checkbox" id="showSystem"> System apps</label><button type="button" id="appRetry">Retry missing app info</button><small>Shared UIDs share one route. Saving briefly reconnects.</small></div></details></div><div class="ar-controls"><label class="ar-mode">Routing mode<select id="appMode"><option value="all">All Apps</option><option value="exclude">Exclude Selected</option><option value="only">Selected Only</option></select></label><input id="inventorySearch" placeholder="Search apps, package or UID" autocomplete="off"><select id="inventoryUser" aria-label="Filter users"><option value="">All users</option></select><div class="row ar-bulk"><button id="appSelect" disabled>Select visible</button><button id="appClear" disabled>Clear visible</button></div><div class="ar-meta"><span id="inventoryStatus" role="status"></span><span id="appProgress" role="status"></span></div></div><div id="inventoryRows"></div><button id="appSave" class="primary wide" disabled>Save routing</button></div><h3 class="group-title">Hotspot Sharing</h3><div class="card"><select id="hotMode" disabled><option value="direct">Direct Mode</option><option value="proxy">Proxy Mode</option></select><p class="muted">Enable hotspot before connecting. Reconnect after changing hotspot interfaces. Changes save automatically. Changing while connected briefly reconnects. Offload and IPv6 require device testing.</p><p id="hotStatus" role="status"></p></div><h3 class="group-title">Network protection</h3><div class="card settings-card"><div class="line"><span>Default DNS</span><strong>Google · DoH</strong></div><div class="line"><span>IPv6 policy</span><strong>Block rules</strong></div><div class="line"><span>Kill Switch</span><strong id="settingsGuard">Unknown</strong></div></div>
<details class="card"><summary>Advanced information</summary><div class="line"><span>Status refresh</span><strong>5 sec</strong></div><div class="line"><span>IP refresh</span><strong>60 sec</strong></div><p class="muted">Root traffic excluded. Hotspot policy configurable.</p></details>
<h3 class="group-title">About</h3><div class="card settings-card"><div class="line"><span>Alsayed Proxy Manager</span><strong>4.2.3-rc7</strong></div><div class="line"><span>Interface</span><strong>Local web app</strong></div></div></section>

<p id="notice" role="status" aria-live="polite">Initializing...</p>

<details class="card" id="technicalLog">
 <summary>Technical log</summary>
 <div class="log-actions"><button id="copyLog">Copy log</button><button id="clearLog">Clear</button></div><pre id="log"></pre>
</details>

<footer>ALSAYED PROXY 4.2.3 FINAL ARM64 v4<br>
Root traffic excluded. Hotspot policy configurable.</footer>
</main>

<nav>
 <button id="nav-home" class="selected" onclick="page('home')">
  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
   <path d="m3 10 9-7 9 7v11H3z"/>
  </svg>
  Home
 </button>
 <button id="nav-diagnostics" onclick="page('diagnostics')">
  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
   <path d="M2 12h5l3-8 4 16 3-8h5"/>
  </svg>
  Diagnostics
 </button>
 <button id="nav-settings" onclick="page('settings')">
  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
   <path d="M4 6h16M4 12h16M4 18h16"/>
   <circle cx="8" cy="6" r="2" fill="#181818"/>
   <circle cx="16" cy="12" r="2" fill="#181818"/>
   <circle cx="10" cy="18" r="2" fill="#181818"/>
  </svg>
  Settings
 </button>
</nav>

<script>
const $=id=>document.getElementById(id);
const token=location.hash.slice(1);
let busy=false,statusBusy=false,ipBusy=false;
let state='unknown',generation=0;
let publicIP='',countryCode='';
let info={},tcp='Not tested',udp='Not tested';
let reportMode='';

let editingProfile='';
function togglePassword(show=$('proxyPass').type==='password'){
 $('proxyPass').type=show?'text':'password'; $('togglePass').setAttribute('aria-pressed',String(show)); $('togglePass').setAttribute('aria-label',show?'Hide password':'Show password'); $('eyeSlash').toggleAttribute('hidden',!show);
}
function closeProfile(){ $('profileForm').reset();togglePassword(false);$('formError').textContent='';$('profileForm').hidden=true;editingProfile=''; }
function editForm(id='',name='',endpoint=''){
 closeProfile(); editingProfile=id; $('profileName').value=name;
 const [host='',port='']=endpoint.split(':'); $('proxyHost').value=host;$('proxyPort').value=port;
 $('formTitle').textContent=id?'Edit profile':'Add Proxy'; $('profileForm').hidden=false;
 if(id)$('formError').textContent='Re-enter credentials if this proxy requires authentication.';
 $('profileName').focus();
}
function proxyInput(){
 const host=$('proxyHost').value.trim(),port=$('proxyPort').value.trim(),user=$('proxyUser').value,pass=$('proxyPass').value;
 if(!/^(?:0|[1-9][0-9]{0,2})(?:\.(?:0|[1-9][0-9]{0,2})){3}$/.test(host)||host.split('.').some(n=>Number(n)>255))throw Error('Enter a valid IPv4 address.');
 if(!/^[1-9][0-9]{0,4}$/.test(port)||Number(port)>65535)throw Error('Enter a port from 1 to 65535.');
 if(!/^[a-zA-Z0-9._@%+=/-]*$/.test(user)||! /^[a-zA-Z0-9._@%+=:/-]*$/.test(pass))throw Error('Unsupported credential character.');
 if(Boolean(user)!==Boolean(pass))throw Error('Enter both username and password, or leave both empty.');
 return host+':'+port+(user?':'+user+':'+pass:'');
}
const quickResults=new Map();
function paintTests(){for(const c of document.querySelectorAll('.profile-card')){const r=quickResults.get(c.dataset.id);const el=c.querySelector('.test-result');if(!el)continue;el.textContent=r?.text||'';el.style.color=r?.color||'';const b=c.querySelector('[data-test]');if(b)b.disabled=busy||!!r?.pending;}}
async function quickTest(id){if(busy||quickResults.get(id)?.pending)return;quickResults.set(id,{text:'Testing…',pending:true});paintTests();try{const r=await api('profile-quick-test',id);const m=r.match(/^LATENCY_MS=(\d+)$/m);quickResults.set(id,m&&/^EXIT_CODE=0$/m.test(r)?{text:'Working · '+m[1]+' ms',color:'var(--accent)'}:{text:'Failed',color:'var(--danger)'});}catch(e){quickResults.set(id,{text:'Failed',color:'var(--danger)'});}finally{paintTests();}}
async function profileAction(action,body){
 const r=await run(action,body); $('profileResult').textContent=/^EXIT_CODE=0\s*$/m.test(r)?'Completed successfully':r; return r;
}
async function loadProfiles(){
 try{
 const raw=await api('profiles'); const list=$('profileList'); list.textContent='';
 raw.trim().split('\n').filter(Boolean).forEach(line=>{
 const [id,name,endpoint]=line.split('|'); if(!/^[a-f0-9]{24}$/.test(id))return;
 const card=document.createElement('div'); card.dataset.id=id; card.className='card profile-card'; card.dataset.endpoint=endpoint; card.style.marginTop='0';
 const label=document.createElement('strong'); label.textContent=name; card.appendChild(label);
 const sub=document.createElement('p'); sub.className='muted'; sub.textContent='SOCKS5 · '+endpoint; card.appendChild(sub);
 const actions=document.createElement('div'); actions.className='profile-buttons'; const more=document.createElement('details'); more.className='profile-more'; const summary=document.createElement('summary'); summary.textContent='⋯'; summary.setAttribute('aria-label','Profile options'); more.appendChild(summary);
 for(const [title,fn] of [['Test',()=>quickTest(id)],['Connect',()=>profileAction(card.classList.contains('endpoint-match')?'stop':'profile-connect',id)],['Edit',()=>editForm(id,name,endpoint)],['Duplicate',async()=>{await profileAction('profile-duplicate',id);loadProfiles();}],['Delete',async()=>{if(confirm('Delete saved profile?')){await profileAction('profile-delete',id);loadProfiles();}}]]){
 const b=document.createElement('button'); b.textContent=title;b.className=title==='Connect'?'primary':title==='Delete'?'danger-action':'profile-action';b.onclick=fn; if(title==='Connect')b.dataset.connect='1'; if(title==='Test')b.dataset.test='1'; (title==='Test'||title==='Connect'?actions:more).appendChild(b);}
 actions.appendChild(more);card.appendChild(actions); const result=document.createElement("div");result.className="test-result";result.setAttribute("aria-live","polite");card.appendChild(result);
 list.appendChild(card);
 });
 paintStatus(); paintTests(); if(!list.children.length){const empty=document.createElement('p');empty.className='empty';empty.textContent='No profiles yet. Add a proxy to get started.';list.appendChild(empty);}
 }catch(e){$('profileResult').textContent=e.message;}
}
async function storeProfile(){
 if(busy)return;
 const name=$('profileName').value.trim();let raw;
 try{if(!/^[a-zA-Z0-9._ -]{1,64}$/.test(name))throw Error('Use 1–64 letters, numbers, spaces, dots, underscores or hyphens.');raw=proxyInput();if((editingProfile||'new').length+name.length+raw.length+2>1024)throw Error('Profile is too long.');}catch(e){$('formError').textContent=e.message;return;}
 if(editingProfile&&!$('proxyUser').value&&!confirm('Save this profile without authentication?'))return;
 $('formError').textContent='';const r=await profileAction('profile-save',(editingProfile||'new')+'|'+name+'|'+raw);
 if(/^EXIT_CODE=0\s*$/m.test(r)){closeProfile();loadProfiles();}else $('formError').textContent=r||'Save failed. Try again.';
}
function page(name){
 if(name==='home')loadProfiles();
 if(name==='settings'){if(window.loadHotspotMode)window.loadHotspotMode();if(!$('inventoryLoad').dataset.loaded&&!$('inventoryLoad').disabled)$('inventoryLoad').click();}
 ['home','diagnostics','settings'].forEach(x=>{
  $(x).hidden=x!==name;
  $('nav-'+x).classList.toggle('selected',x===name);
 });
 window.scrollTo(0,0);
 renderDiagnostics();
}

async function api(action,body=''){
 if(!/^[a-f0-9]{64}$/.test(token))
  throw Error('Open private access link');
 const r=await fetch('/cgi-bin/control?'+action,{
  method:'POST',
  headers:{
   'X-Alsayed-Token':token,
   'Content-Type':'text/plain'
  },
  body,
  cache:'no-store',
  credentials:'omit',
  redirect:'error'
 });
 if(!r.ok)throw Error('HTTP '+r.status);
 return r.text();
}

function setValue(id,value,good){
 $(id).textContent=value;
 $(id).className='value '+(good?'good':'muted');
}

async function refresh(){
 if(statusBusy||busy)return;
 statusBusy=true;
 try{
  const raw=await api('status');
  const s={};
  raw.split('\n').forEach(l=>{
   const i=l.indexOf('=');
   if(i>0)s[l.slice(0,i)]=l.slice(i+1);
  });

  const engine=s.ENGINE==='RUNNING';
  const guard=s.GUARD==='RULES_PRESENT';
  const routing=s.ROUTING==='RULES_PRESENT';
  const ipv6=s.IPV6==='BLOCK_RULES_PRESENT';

  const next=engine&&guard&&routing&&ipv6?'on':
   !engine&&s.GUARD==='INACTIVE'&&
   s.ROUTING==='INACTIVE'&&s.IPV6==='INACTIVE'?
   'off':'warning';

  setValue('engine',engine?'Running':'Stopped',engine);
  setValue('guard',guard?'Rules active':'Inactive',guard);
  setValue('routing',routing?'Rules active':'Inactive',routing);
  setValue('ipv6',ipv6?'Block rules active':'Inactive',ipv6);

  $('server').textContent=s.SERVER||'Not configured';
  $('power').className='power '+next;
  $('state').textContent=next==='on'?'Connected':
   next==='off'?'Disconnected':'Check required';
  $('hint').textContent=next==='on'?'Tap to disconnect':
   next==='off'?'Tap to connect':'Inspect technical log';
  $('mode').textContent=next==='on'?'Proxy':
   next==='off'?'Direct':'Unknown';

  if(state!==next){
   state=next;
   generation++;
   publicIP='';
   info={};
   tcp=udp='Not tested';
   $('ip').textContent='Updating...';
   $('country').textContent='--';
   updateIP();
  }

  renderDiagnostics();
 }catch(e){
  state='unknown';
  generation++;
  publicIP='';
  $('state').textContent='Unavailable';
  $('power').className='power';
  $('ip').textContent='Unavailable';
  $('country').textContent='--';
  $('notice').textContent=e.message;
 }finally{
  statusBusy=false;
 }
}

async function external(url){
 const c=new AbortController();
 const timer=setTimeout(()=>c.abort(),12000);
 try{
  const r=await fetch(url,{
   cache:'no-store',
   credentials:'omit',
   referrerPolicy:'no-referrer',
   signal:c.signal
  });
  if(!r.ok)throw Error('HTTP '+r.status);
  return await r.text();
 }finally{
  clearTimeout(timer);
 }
}

function countryName(code){
 try{
  const flag=String.fromCodePoint(
   ...[...code].map(x=>127397+x.charCodeAt(0))
  );
  return flag+' '+new Intl.DisplayNames(
   ['en'],{type:'region'}).of(code);
 }catch(e){return code||'Unknown'}
}

async function updateIP(){
 if(ipBusy||busy)return;
 if(state!=='on'&&state!=='off'){
  $('ip').textContent='Unavailable';
  return;
 }
 ipBusy=true;
 const g=generation;
 try{
  const raw=await external(
   'https://1.1.1.1/cdn-cgi/trace?t='+Date.now()
  );
  if(g!==generation||busy)return;
  const ip=raw.match(/^ip=(.+)$/m)?.[1]||'';
  const code=raw.match(/^loc=(.+)$/m)?.[1]||'';
  if(publicIP!==ip)info={};
  publicIP=ip;
  countryCode=code;
  $('ip').textContent=ip||'Unknown';
  $('country').textContent=countryName(code);
  $('updated').textContent='Updated '+new Date().toLocaleTimeString();
  renderDiagnostics();
 }catch(e){
  if(g===generation){
   $('ip').textContent='Unavailable';
   $('updated').textContent='IP request failed';
  }
 }finally{
  ipBusy=false;
  if(g!==generation&&!busy)updateIP();
 }
}

async function run(action,body=''){
 if(busy)return '';
 busy=true;
 generation++;
 document.querySelectorAll('button').forEach(b=>b.disabled=true);
 $('notice').textContent='Working: '+action;
 if(action==='start'||action==='profile-connect'){ $('state').textContent='Connecting…'; $('hint').textContent='Verifying proxy and starting engine'; } else if(action==='stop'){ $('state').textContent='Disconnecting…'; }
 try{
  const result=await api(action,body);
  $('log').textContent=result;
  $('notice').textContent=result.includes('EXIT_CODE=0')?
   'Command completed':'Review technical log';
  return result;
 }catch(e){
  $('notice').textContent=e.message;
  return '';
 }finally{
  busy=false;
  document.querySelectorAll('button').forEach(b=>b.disabled=false);
  await refresh();
  updateIP();
 }
}

$('power').onclick=()=>{
 if(state==='on')run('stop');
 else if(state==='off')run('start');
 else if(state==='warning'&&confirm('Stop and clean project rules?'))
  run('stop');
};

$('copy').onclick=async()=>{
 if(!publicIP)return;
 try{
  await navigator.clipboard.writeText(publicIP);
  $('notice').textContent='IP copied';
 }catch(e){prompt('Copy IP',publicIP)}
};

async function saveProxy(){
 if(state!=='off'){
  $('notice').textContent='Stop proxy first';
  return;
 }
 let raw;try{raw=proxyInput()}catch(e){$('notice').textContent=e.message;return;} $('proxyPass').value='';
 const saved=await run('change',raw);
 if(!/^EXIT_CODE=0\s*$/m.test(saved))return;
 const started=await run('start');
 if(!/^EXIT_CODE=0\s*$/m.test(started)){
  await run('stop');
  $('notice').textContent='Startup failed; inspect status and technical log';
  return;
 }
 await refresh();
 page('home');
 $('notice').textContent=state==='on'?'Connected':'Check system status';
}

function rows(id,data){
 const box=$(id);
 box.replaceChildren();
 data.forEach(([name,value])=>{
  const line=document.createElement('div');
  line.className='line';
  const a=document.createElement('span');
  const b=document.createElement('strong');
  a.textContent=name;
  b.textContent=value||'Unknown';
  line.append(a,b);
  box.append(line);
 });
}

function renderDiagnostics(){
 $('diagIP').textContent=publicIP||'Unavailable';
 rows('geoRows',[
  ['Country',countryName(countryCode)],
  ['Region',info.region],
  ['City',info.city],
  ['ISP / Organization',info.org],
  ['ASN',info.asn],
  ['Timezone',info.timezone]
 ]);
 rows('dnsRows',[
  ['DNS provider','See app settings'],
  
  ['Protocol','DNS over HTTPS'],
  ['Configured route','SOCKS5'],
  ['DNS leak result','Independent test required']
 ]);
 rows('testRows',[
  ['TCP engine test',tcp],
  ['UDP engine test',udp],
  ['Test mode',reportMode||'Not tested'],
  ['Engine',$('engine').textContent],
  ['Kill Switch',$('guard').textContent],
  ['IPv6 rules',$('ipv6').textContent],
  ['IPv6 leak','Independent test required']
 ]);
}

async function lookupIP(){
 if(!publicIP)return;
 if(!confirm('Send current public IP to an external IP information service?'))return;
 const ip=publicIP;
 const g=generation;
 $('lookup').disabled=true;
 $('notice').textContent='Looking up IP details...';

 try{
  let result;
  try{
   result=JSON.parse(await external(
    'https://ipapi.co/'+encodeURIComponent(ip)+'/json/'
   ));
   if(result.error)throw Error('Lookup rejected');
  }catch(e){
   result=JSON.parse(await external(
    'https://ipwho.is/'+encodeURIComponent(ip)
   ));
   if(result.success===false)throw Error('Lookup rejected');
  }
  if(g!==generation||publicIP!==ip)
   throw Error('Connection changed');
  info={
   region:result.region,
   city:result.city,
   org:result.org||result.connection?.isp,
   asn:result.asn||String(result.connection?.asn||''),
   timezone:typeof result.timezone==='string'?
    result.timezone:result.timezone?.id
  };
  $('notice').textContent='IP details updated';
  renderDiagnostics();
 }catch(e){
  $('notice').textContent='IP details unavailable: '+e.message;
 }finally{
  $('lookup').disabled=false;
 }
}

async function diagnose(){
 if(busy)return;
 if(state!=='on'){
  $('notice').textContent='Start proxy for engine connectivity tests';
  return;
 }
 const result=await run('check');
 tcp=/TCP:\s*PASS/.test(result)?'PASS':
 /TCP:\s*FAIL/.test(result)?'FAIL':'Not verified';
 udp=/UDP:\s*PASS/.test(result)?'PASS':
 /UDP:\s*FAIL/.test(result)?'FAIL':'Not verified';
 reportMode='Configured proxy outbound';
 renderDiagnostics();
}

refresh();
setInterval(refresh,5000);
setInterval(updateIP,60000);
document.addEventListener('visibilitychange',async()=>{
 if(!document.hidden){
  await refresh();
  updateIP();
 }
});
(()=>{const m=$('hotMode'),t=$('hotStatus');let saved=null,busy=false;window.loadHotspotMode=async()=>{if(busy||saved!==null)return;busy=true;m.disabled=true;try{const v=(await api('hotspot-settings')).trim();if(!['direct','proxy'].includes(v))throw Error('Invalid mode');saved=v;m.value=v;t.textContent='Changes save automatically'}catch(e){t.textContent=e.message}finally{busy=false;m.disabled=saved===null}};m.onchange=async()=>{if(busy||saved===null)return;const next=m.value;busy=true;m.disabled=true;t.textContent='Saving…';try{const r=await api('hotspot-save',next+'\n');if(!r.includes('EXIT_CODE=0'))throw Error(r.trim());saved=next;t.textContent='Saved. Applied if connected.'}catch(e){m.value=saved;t.textContent='Save failed: '+e.message;try{const v=(await api('hotspot-settings')).trim();if(['direct','proxy'].includes(v)){saved=v;m.value=v}}catch(_){saved=null}}finally{busy=false;m.disabled=saved===null}}})();
</script>
<style>
/* DIAGNOSTICS_V21 */
.test-pass{color:#30d158}
.test-fail{color:#ff6961}
.test-warn{color:#ffbf47}
#checkProgress{
 padding:12px;
 margin:10px 0;
 border:1px solid #303030;
 border-radius:12px;
 color:#a1a1a1;
 background:#181818;
 font-size:12px;
}
#checkProgress.working{
 color:#30d158;
 border-color:#4d4d4d;
}
</style>

<script>
let stunIP='--';
let stunPort='--';
let stunLatency='--';
let natMapping='--';
let natFiltering='--';
let checkedAt='--';
let diagRunning=false;
let lookupConsent=false;
let engineIP='--';

const progress=document.createElement('div');
progress.id='checkProgress';
progress.textContent='Ready for network diagnostics';
$('diagnostics').insertBefore(
 progress,
 $('diagnostics').children[1]
);

function progressText(message,working=false){
 progress.textContent=message;
 progress.className=working?'working':'';
}

function extractResult(raw,regex){
 return raw.match(regex)?.[1]?.trim()||'--';
}

function clearResults(){
 stunIP=stunPort=stunLatency='--';
 natMapping=natFiltering='--';
 engineIP=checkedAt='--';
 tcp=udp='Not tested';
 reportMode='';
}

const oldRender=renderDiagnostics;

renderDiagnostics=function(){
 oldRender();

 rows('dnsRows',[
  ['DNS provider','See app settings'],
  
  ['Port','443'],
  ['Protocol','DNS over HTTPS'],
  ['Configured route','SOCKS5'],
  ['DNS leak','Not verified'],
  ['IPv6 leak','Not verified']
 ]);

 rows('testRows',[
  ['TCP connectivity',tcp],
  ['UDP connectivity',udp],
  ['STUN latency',stunLatency],
  ['Engine public IP',engineIP],
  ['STUN public IP',stunIP],
  ['STUN external port',stunPort],
  ['NAT mapping',natMapping],
  ['NAT filtering',natFiltering],
  ['Engine',$('engine').textContent],
  ['Kill Switch',$('guard').textContent],
  ['TPROXY',$('routing').textContent],
  ['IPv6 rules',$('ipv6').textContent],
  ['Last check',checkedAt]
 ]);

 document.querySelectorAll(
 '#testRows strong,#dnsRows strong'
 ).forEach(el=>{
  const v=el.textContent;
  if(v==='PASS')el.className='test-pass';
  else if(v==='FAIL')el.className='test-fail';
  else if(v==='Not verified'||v==='Not tested')
   el.className='test-warn';
 });
};

lookupIP=async function(){
 const ip=publicIP;
 if(!ip){
  progressText('Public IP unavailable');
  return;
 }

 if(!lookupConsent){
  lookupConsent=confirm(
   'Allow IP information lookup? '+
   'The local root service sends the selected IP '+
   'to ipapi.co using the direct connection.'
  );
  if(!lookupConsent)return;
 }

 const g=generation;
 $('lookup').disabled=true;
 progressText('Retrieving IP information...',true);

 try{
  const raw=await api('lookup',ip);
  const result=JSON.parse(raw);

  if(result.error||!result.ip)
   throw Error('IP information unavailable');

  if(result.ip!==ip)
   throw Error('Unexpected lookup response');

  if(g!==generation||publicIP!==ip)
   throw Error('Connection changed');

  info={
   region:result.region,
   city:result.city,
   org:result.org,
   asn:result.asn,
   timezone:result.timezone
  };

  renderDiagnostics();
  progressText('IP information updated');

 }catch(e){
  progressText('IP lookup failed: '+e.message);
 }finally{
  $('lookup').disabled=false;
 }
};

diagnose=async function(){
 if(busy||diagRunning)return;

 if(state!=='on'){
  progressText('Start proxy before running diagnostics');
  return;
 }

 diagRunning=true;
 clearResults();
 renderDiagnostics();

 progressText('Testing TCP and UDP...',true);

 try{
  const raw=await run('check');

  if(!raw||!/EXIT_CODE=0/.test(raw))
   throw Error('Check failed. Review technical log');

  tcp=/TCP:\s*PASS/.test(raw)?'PASS':
      /TCP:\s*FAIL/.test(raw)?'FAIL':'Not verified';

  udp=/UDP:\s*PASS/.test(raw)?'PASS':
      /UDP:\s*FAIL/.test(raw)?'FAIL':'Not verified';

  engineIP=extractResult(raw,/^ip=(.+)$/m);

  stunIP=extractResult(
   raw,/External Address:\s*([\d.]+):\d+/
  );

  stunPort=extractResult(
   raw,/External Address:\s*[\d.]+:(\d+)/
  );

  stunLatency=extractResult(
   raw,/Latency:\s*(\d+(?:\.\d+)?\s*ms)/i
  );

  if(stunLatency==='--'){
   stunLatency=extractResult(
    raw,/External Address:.*\((\d+\s*ms)\)/
   );
  }

  natMapping=extractResult(
   raw,/NAT Mapping:\s*([^\r\n]+)/
  );

  natFiltering=extractResult(
   raw,/NAT Filtering:\s*([^\r\n]+)/
  );

  checkedAt=new Date().toLocaleTimeString();
  reportMode='Proxy outbound test';

  renderDiagnostics();
  progressText('Connectivity diagnostics completed');

  if(publicIP)await lookupIP();

 }catch(e){
  progressText(e.message);
 }finally{
  diagRunning=false;
 }
};

const oldRefresh=refresh;

refresh=async function(){
 const previous=state;
 await oldRefresh();
 if(previous!==state){
  clearResults();
  renderDiagnostics();
 }
};

renderDiagnostics();
</script>
<style>
/* PRIVACY_V22 */
#privacyPanel{
 margin:14px 0;
 padding:16px;
 background:#1c1c1c;
 border:1px solid #303030;
 border-radius:18px;
}
#privacyPanel h3{
 margin:0 0 14px;
 color:#30d158;
 font-size:16px;
}
.privacyItem{
 padding:12px 0;
 border-bottom:1px solid #303030;
}
.privacyItem:last-child{
 border-bottom:0;
}
.privacyHead{
 display:flex;
 justify-content:space-between;
 align-items:center;
 gap:8px;
 font-weight:600;
}
.privacyDetail{
 margin-top:7px;
 color:#a1a1a1;
 font-size:12px;
 line-height:1.7;
 white-space:pre-wrap;
 overflow-wrap:anywhere;
}
.privacyStatus{
 font-size:11px;
 color:#a1a1a1;
}
</style>

<script>
const privacyPanel=document.createElement('section');
privacyPanel.id='privacyPanel';

privacyPanel.innerHTML=`
<h3>Privacy Diagnostics</h3>
${['DNS','IPv6','WebRTC'].map(n=>`
<div class="privacyItem">
 <div class="privacyHead">
  <span>${n} Leak Test</span>
  <span class="privacyStatus" id="pv-${n}">Not tested</span>
 </div>
 <div class="privacyDetail" id="pd-${n}">--</div>
</div>`).join('')}
`;

$('diagnostics').appendChild(privacyPanel);

function privacyResult(name,status,detail){
 const el=$('pv-'+name);
 el.textContent=status;
 el.style.color=
  status==='PASS'?'#30d158':
  status==='WARNING'?'#ff6961':
  status==='TESTING'?'#9c9c9c':'#ffbf47';
 $('pd-'+name).textContent=detail;
}

function wait(ms){
 return new Promise(r=>setTimeout(r,ms));
}

async function privacyFetch(url,mode='cors'){
 const controller=new AbortController();
 const timer=setTimeout(()=>controller.abort(),12000);
 try{
  return await fetch(url,{
   mode,
   signal:controller.signal,
   cache:'no-store',
   credentials:'omit',
   referrerPolicy:'no-referrer'
  });
 }finally{
  clearTimeout(timer);
 }
}

async function dnsPrivacy(){
 privacyResult('DNS','TESTING','Detecting DNS resolvers...');
 try{
  const r=await privacyFetch(
   'https://dnsleak.dev/api/new'
  );
  if(!r.ok)throw Error('HTTP '+r.status);

  const test=await r.json();

  if(!/^[a-zA-Z0-9_-]{1,100}$/.test(test.testId))
   throw Error('Invalid test ID');

  if(!Array.isArray(test.hostnames))
   throw Error('Missing hostnames');

  const hosts=test.hostnames.filter(h=>
   typeof h==='string' &&
   /^[a-z0-9.-]+\.dnsleak\.dev$/i.test(h)
  ).slice(0,30);

  if(!hosts.length)throw Error('No DNS probes');

  await Promise.allSettled(hosts.map(h=>
   privacyFetch('https://'+h+'/', 'no-cors')
  ));

  await wait(1500);

  let report;

  for(let i=0;i<3;i++){
   const result=await privacyFetch(
    'https://dnsleak.dev/api/result/'+test.testId
   );
   if(result.ok){
    report=await result.json();
    if(report.lookups>=hosts.length)break;
   }
   await wait(1500);
  }

  if(!report)throw Error('No DNS report');

  const groups=Array.isArray(report.groups)?
   report.groups:[];

  const names=groups.map(g=>String(g.label||'Unknown'));

  const verdict=report.verdict?.status||'unknown';

  const detail=[
   'Observed lookups: '+(report.lookups||0)+'/'+hosts.length,
   'Resolvers: '+(names.join(', ')||'Unknown'),
   'Service verdict: '+verdict,
   report.verdict?.detail||''
  ].join('\n');

  if(!groups.length||!report.lookups){
   privacyResult('DNS','INCONCLUSIVE',detail);
  }else if(verdict==='split'||
   names.some(n=>!/\bgoogle\b/i.test(n))){
   privacyResult('DNS','WARNING',detail);
  }else if(verdict==='no_leak'&&
   report.lookups>=hosts.length){
   privacyResult('DNS','PASS',detail);
  }else{
   privacyResult('DNS','INCONCLUSIVE',detail);
  }

 }catch(e){
  privacyResult('DNS','UNAVAILABLE','Resolver test service unavailable. Use the independent DNS test below.');
 }
}

async function ipv6Privacy(){
 privacyResult('IPv6','TESTING','Checking IPv6 connectivity...');
 try{
  const r=await privacyFetch(
   'https://ipv6.icanhazip.com/?t='+Date.now(),
   'no-cors'
  );

  privacyResult(
   'IPv6','WARNING',
   'IPv6-only endpoint reachable. Verify external address.'
  );

 }catch(e){
  privacyResult(
   'IPv6','NOT DETECTED',
   'IPv6 endpoint unreachable. Blocking is consistent with this result, but service failure is also possible.'
  );
 }
}

async function rtcPrivacy(){
 privacyResult('WebRTC','TESTING','Gathering ICE candidates...');

 let pc;
 const candidates=new Map();
 let complete=false;

 try{
  if(!window.RTCPeerConnection)
   throw Error('WebRTC unavailable');

  pc=new RTCPeerConnection({
   iceServers:[{urls:'stun:stun.l.google.com:19302'},{urls:'stun:stun.cloudflare.com:3478'}]
  });

  const finished=new Promise(resolve=>{
   pc.onicecandidate=e=>{
    if(!e.candidate){
     complete=true;
     resolve();
     return;
    }

    const c=e.candidate;
    const p=c.candidate.split(/\s+/);
    const address=c.address||p[4]||'Unknown';
    const type=c.type||p[7]||'unknown';

    candidates.set(type+' '+address,{
     type,address
    });
   };
  });

  pc.onicegatheringstatechange=()=>{if(pc.iceGatheringState==='complete'){complete=true;}};
  pc.createDataChannel('privacy-check');

  await pc.setLocalDescription(
   await pc.createOffer()
  );

  pc.onicegatheringstatechange=()=>{if(pc.iceGatheringState==='complete'){complete=true;}};
  await Promise.race([finished,(async()=>{for(let i=0;i<60&&!complete;i++)await wait(500);})()]);
  complete=complete||pc.iceGatheringState==='complete';

  const all=[...candidates.values()];
  const privateAddress=a=>/^(10\.|127\.|169\.254\.|192\.168\.|172\.(1[6-9]|2[0-9]|3[01])\.|100\.(6[4-9]|[7-9][0-9]|1[01][0-9]|12[0-7])\.|fc|fd|fe80:|::1$)/i.test(a)||/\.local$/i.test(a);
  const external=all.filter(c=>c.type==='srflx'||(c.type==='host'&&!privateAddress(c.address)&&(/^[0-9.]+$/.test(c.address)||c.address.includes(':'))));
  const exposed=external.filter(c=>
   c.address!==publicIP
  );

  const detail=[
   'Browser IP: '+(publicIP||'Unknown'),
   'ICE gathering: '+(complete?'Complete':'Timed out'),
   ...all.map(c=>c.type+': '+c.address)
  ].join('\n');

  if(publicIP&&exposed.length){
   privacyResult('WebRTC','WARNING',detail+'\nDifferent public candidate observed; verify independently.');
  }else if(!publicIP||!external.length||!complete){
   privacyResult('WebRTC','INCONCLUSIVE',detail+(external.length&&!exposed.length?'\nObserved public candidate matches; gathering incomplete.':''));
  }else if(exposed.length){
   privacyResult('WebRTC','WARNING',detail);
  }else{
   privacyResult('WebRTC','PASS',detail);
  }

 }catch(e){
  privacyResult('WebRTC','UNAVAILABLE',e.message);
 }finally{
  if(pc)pc.close();
 }
}

const originalDiagnoseV22=diagnose;
let fullCheckRunning=false;

diagnose=async function(){
 if(fullCheckRunning||busy)return;

 if(state!=='on'){
  progressText('Start proxy first');
  return;
 }

 fullCheckRunning=true;

 try{
  for(const n of ['DNS','IPv6','WebRTC']){
   privacyResult(n,'TESTING','Waiting...');
  }

  await originalDiagnoseV22();

  if(state!=='on')
   throw Error('Connection changed');

  const g=generation;

  progressText('Running browser privacy tests...',true);

  await Promise.allSettled([
   dnsPrivacy(),
   ipv6Privacy(),
   rtcPrivacy()
  ]);

  if(g!==generation||state!=='on'){
   for(const n of ['DNS','IPv6','WebRTC']){
    privacyResult(n,'INCONCLUSIVE','Connection changed');
   }
  }

  progressText('Full network check completed');

 }catch(e){
  progressText(e.message);
 }finally{
  fullCheckRunning=false;
 }
};

const privacyRefresh=refresh;

refresh=async function(){
 const previous=state;
 await privacyRefresh();

 if(previous!==state){
  for(const n of ['DNS','IPv6','WebRTC']){
   privacyResult(n,'Not tested','--');
  }
 }
};
</script>
<style>
#diagnostics .section{margin-top:16px} #diagnostics .card{padding:16px} #fullScan{background:#30d158;color:#262626;width:100%;margin-bottom:8px} .metrics{display:grid;grid-template-columns:repeat(3,1fr);gap:8px;margin:12px 0}.metrics div{background:#1c1c1c;border:1px solid #303030;border-radius:14px;padding:14px 4px;text-align:center}.metrics strong{display:block;margin-top:8px;overflow-wrap:anywhere} #privacyPanel{margin:0 0 12px} .privacyDetail{background:#141414;padding:8px;border-radius:8px}
</style><script>
(()=>{const d=$('diagnostics'), p=$('privacyPanel'), q=$('checkProgress');d.innerHTML=`<div class="pagehead"><span class="eyebrow">NETWORK HEALTH</span><h2>Diagnostics</h2><p>Check connectivity and privacy in one place.</p></div><button id="fullScan">Run Full Network Check</button><div id="progressSlot"></div><div class="card"><span class="label">Public IP</span><div class="ip" id="diagIP">--</div><div id="geoRows"></div><button id="lookup" class="wide" onclick="lookupIP()">Get IP details</button></div><div class="metrics"><div>TCP<strong id="mt">--</strong></div><div>UDP<strong id="mu">--</strong></div><div>STUN latency<strong id="ml">--</strong></div></div><div id="privacySlot"></div><div class="card"><strong>DNS Configuration</strong><div id="dnsRows"></div></div><div class="card"><strong>System Status</strong><div id="sysRows"></div></div><details class="card"><summary>NAT &amp; STUN Details</summary><div id="testRows"></div></details><small id="lastScan"></small>`;$('privacySlot').append(p);$('progressSlot').append(q);
renderDiagnostics=function(){ $('diagIP').textContent=publicIP||'Unavailable';rows('geoRows',[['Country',countryName(countryCode)],['Location',[info.city,info.region].filter(Boolean).join(', ')],['ISP',info.org],['ASN',info.asn],['Timezone',info.timezone]]);for(const [id,v] of [['mt',tcp],['mu',udp],['ml',stunLatency]]){$(id).textContent=v;$(id).style.color=v==='PASS'?'#30d158':v==='FAIL'?'#ff6961':'';}rows('dnsRows',[['DNS provider','See app settings'],['Protocol','DoH'],['Route','SOCKS5']]);rows('sysRows',[['Engine',$('engine').textContent],['Kill Switch',$('guard').textContent],['TPROXY',$('routing').textContent],['IPv6',$('ipv6').textContent]]);rows('testRows',[['Engine IP',engineIP],['STUN IP',stunIP],['Port',stunPort],['NAT mapping',natMapping],['NAT filtering',natFiltering]]);$('lastScan').textContent='Last check: '+checkedAt;};
const scan=diagnose;let running=false;diagnose=async function(){if(running||busy)return;running=true;$('fullScan').disabled=true;$('fullScan').textContent='Running diagnostics…';try{await scan();}finally{running=false;$('fullScan').disabled=false;$('fullScan').textContent='Run Full Network Check';renderDiagnostics();}};$('fullScan').onclick=()=>diagnose();renderDiagnostics();})();
</script><style>
:root{--bg:#101010;--card:#1b1b1b;--border:#323232;--text:#f3f6fc;--muted:#adadad;--accent:#30d158;--danger:#ff6961}body{background:var(--bg);color:var(--text)}main{max-width:520px;padding:22px 18px 100px}header{padding:0 0 18px;border-bottom:1px solid var(--border);margin-bottom:20px}h1{font-size:25px;letter-spacing:2px}header small{font-size:10px;letter-spacing:1.5px}.local-tag{color:var(--accent);border:1px solid #4e4e4e;padding:6px 9px;border-radius:20px}.card{background:var(--card);border:1px solid var(--border);border-radius:20px;padding:18px;box-shadow:none}#home>.card:first-child{background:linear-gradient(120deg,#292929,#222222);border-color:#434343}.ip{color:#d2d2d2;font-size:29px}#copy{padding:7px 12px;font-size:12px}.hero{min-height:0;padding:25px 0 28px;gap:5px}.hero h2{margin:12px 0 0;font-size:23px}.power{width:112px;height:112px;background:#252525;border:2px solid #616161;color:#b6b6b6;box-shadow:0 0 0 8px #ffffff04}.power svg{width:44px;height:44px}.power.on{background:#323232;color:var(--accent);border-color:var(--accent);box-shadow:0 0 0 8px #30d15811}.power.off{background:#282828;color:#bdbdbd}.power.warning{color:#ffbf47}.profiles-heading{display:flex;align-items:center;justify-content:space-between;margin:6px 0 14px}.profiles-heading h2{margin:3px 0;font-size:23px}button{background:#2b2b2b;border:1px solid #414141;border-radius:12px;min-height:42px;padding:10px 14px}button.primary{background:#c0c0c0;color:#202020;border-color:transparent}button:focus-visible,summary:focus-visible{outline:2px solid #c0c0c0;outline-offset:3px}.profile-card{padding:16px;margin-bottom:10px}.profile-card>strong{font-size:17px}.profile-card>p{font-size:12px;margin:6px 0 14px;overflow-wrap:anywhere}.profile-buttons{display:flex;gap:8px;align-items:flex-start;flex-wrap:wrap}.profile-buttons>button{flex:1}.profile-more{flex:0 0 auto}.profile-more summary{padding:11px 9px;min-height:42px}.profile-more button{display:block;width:100%;margin:5px 0}.danger-action{color:var(--danger)}.empty{padding:22px 12px;text-align:center;color:var(--muted);border:1px dashed var(--border);border-radius:16px}.system-details{margin-top:16px;padding:14px}.system-details .grid{margin:16px 0;gap:16px}.system-details .value{font-size:12px}#profileForm button{margin-top:8px}#profileResult:empty{display:none}#profileResult{color:#c6c6c6}nav{max-width:520px;background:#161616;border-color:var(--border);z-index:10}nav button.selected{color:#c0c0c0;background:#272727}nav button{min-height:55px}footer{opacity:.8}#notice{overflow-wrap:anywhere}#diagnostics .card,#privacyPanel{background:var(--card);border-color:var(--border)}#fullScan{background:#c0c0c0;color:#202020}.good{color:var(--accent)}[hidden]{display:none!important}
</style><script>
function paintStatus(){
 const live=$('liveStatus'); live.textContent=busy?'WORKING':state==='on'?'CONNECTED':state==='off'?'OFFLINE':state==='warning'?'CHECK REQUIRED':'CHECKING'; live.dataset.state=busy?'busy':state;
 const endpoint=$('server').textContent.trim(); const matches=[...document.querySelectorAll('.profile-card')].filter(c=>c.dataset.endpoint===endpoint);
 document.querySelectorAll('.profile-card').forEach(c=>{const match=state==='on'&&matches.length===1&&matches[0]===c;c.classList.toggle('endpoint-match',match);const b=c.querySelector('[data-connect]');if(b){const label=busy?'Working…':match?'Disconnect':'Connect';const translated=document.documentElement.lang==='ar'?({'Working…':'جارٍ التنفيذ','Disconnect':'قطع الاتصال','Connect':'اتصال'}[label]):label;if(b.textContent!==translated)b.textContent=translated;b.disabled=busy;b.classList.toggle('primary',!match);b.classList.toggle('disconnect-action',match);}});
 paintTests(); $('activeLabel').textContent=state==='on'&&endpoint!=='Not configured'?'Server · '+endpoint:'';
}
const previousRefresh=refresh; refresh=async function(){try{await previousRefresh();}finally{paintStatus();}};
const previousRun=run; run=async function(action,body=''){const task=previousRun(action,body);paintStatus();try{return await task;}finally{paintStatus();}};
loadProfiles();paintStatus();
</script><style>
:root{--bg:#121212;--card:#1e1e1e;--border:#373737;--text:#edf0f7;--muted:#b2b2b2;--accent:#30d158;--danger:#ff6961;--blue:#c5c5c5}body{background:var(--bg);font-family:system-ui,sans-serif}main{max-width:540px;padding:24px 16px 112px}header{border:0;margin-bottom:14px;padding:0}h1{font-size:24px;letter-spacing:1px}header small{letter-spacing:1px}.local-tag{border:0;background:#2e2e2e;color:var(--muted);font-size:10px;padding:8px 12px}.local-tag[data-state=on]{background:#353535;color:var(--accent)}.local-tag[data-state=busy],.local-tag[data-state=warning]{color:#ffbf47}.card{border:0;background:var(--card);border-radius:24px;padding:18px;box-shadow:none}.hero.card{padding:24px 16px;min-height:0;background:radial-gradient(ellipse at 50% 0,#333333,#1e1e1e 70%);margin-bottom:14px}.power{width:104px;height:104px;border-radius:50%;background:#393939;border:0;color:var(--blue);box-shadow:0 0 0 9px #ffffff06}.power.on{background:#424242;color:#30d158;box-shadow:0 0 0 9px #30d15815}.power.off{background:#393939;color:var(--blue)}.hero h2{font-size:22px;letter-spacing:-.5px}.active-label:empty{display:none}.active-label{margin-top:7px;overflow-wrap:anywhere}.ip-card,#home>.card:first-child{background:#2b2b2b;border:0}.ip{font-size:clamp(22px,6vw,32px);letter-spacing:-1px;color:#e2e2e2}.profiles-heading{margin:22px 0 12px}.profiles-heading h2{font-size:22px}.profiles-heading .label{display:none}button{min-height:44px;border:0;border-radius:15px;background:#383838;color:var(--text);font-weight:600}button.primary,#fullScan{background:var(--blue);color:#252525}.profile-card{padding:16px;border:1px solid transparent;border-radius:20px}.profile-card.endpoint-match{border-color:#30d158}.profile-card.endpoint-match>strong:after{content:' · Server match';font-size:11px;color:var(--accent);font-weight:500}.profile-buttons{display:grid;grid-template-columns:1fr 1fr auto;align-items:start}.profile-more summary{font-size:24px;line-height:22px;list-style:none;padding:10px 14px;background:#383838;border-radius:15px}.profile-more summary::-webkit-details-marker{display:none}.profile-more[open]{grid-column:1/-1}.profile-more[open] summary{width:max-content;margin-left:auto}.profile-more button{min-height:44px}.system-details{background:#1b1b1b}nav{max-width:540px;background:#202020;border:0;border-radius:26px 26px 0 0;padding:8px 12px calc(8px + env(safe-area-inset-bottom));box-shadow:0 -5px 30px #0003}nav button.selected{background:#3f3f3f;color:#e3e3e3;border-radius:20px}nav button{background:transparent;font-size:11px}#notice{font-size:12px;color:var(--muted)}input{min-height:46px;border-radius:14px}button:disabled{opacity:.55}#profileResult{font-size:12px}footer{font-size:10px} @media(prefers-reduced-motion:reduce){*{transition:none!important;animation:none!important}} 
</style><style>
:root{color-scheme:dark;--bg:#151515;--card:#222222;--border:#404040;--text:#f1f5fc;--muted:#b4b4b4;--blue:#c5c5c5;--accent:#30d158;--danger:#ff6961;--soft:#333333;--ink:#1f1f1f}html[data-theme=light]{color-scheme:light;--bg:#edf2f9;--card:#fff;--border:#d5d5d5;--text:#252525;--muted:#626262;--blue:#575757;--accent:#5e5e5e;--danger:#ff6961;--soft:#e8e8e8;--ink:#fff}body{background:var(--bg);color:var(--text);font-size:15px}main{max-width:580px;padding:22px 18px 110px}header{margin-bottom:26px}header h1{font-size:23px;letter-spacing:2px}header small{color:var(--muted)}.card,#diagnostics .card,#privacyPanel,.system-details{background:var(--card);color:var(--text);border:1px solid var(--border);border-radius:20px;padding:18px;margin-bottom:12px}.pagehead{margin:0 0 22px}.pagehead h2{font-size:32px;letter-spacing:-1px;margin:6px 0}.pagehead p{color:var(--muted);margin:0;line-height:1.5}.eyebrow,.group-title{font-size:11px;letter-spacing:1.5px;color:var(--muted);font-weight:700;text-transform:uppercase}.group-title{margin:24px 4px 9px}.settings-card{padding:4px 16px}.line,.setting{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:14px 0;border-bottom:1px solid var(--border);font-size:14px}.line:last-child,.setting:last-child{border-bottom:0}.line strong{text-align:right;overflow-wrap:anywhere;max-width:60%;font-size:13px}.setting small{display:block;margin-top:5px}.setting select{max-width:42%;padding:10px;border:1px solid var(--border);border-radius:12px;background:var(--soft);color:var(--text);font:inherit}.metrics{gap:8px;margin:14px 0}.metrics div{background:var(--card);border:1px solid var(--border);border-radius:16px;padding:16px 6px;color:var(--muted);font-size:12px}.metrics strong{font-size:16px;color:var(--text)}#fullScan,button.primary{background:var(--blue);color:var(--ink);min-height:48px}button,.profile-more summary{background:var(--soft);color:var(--text);min-height:46px}#privacyPanel h3{font-size:17px;margin:0 0 12px}.privacyItem{border-color:var(--border);padding:12px 0}.privacyDetail{background:var(--soft);color:var(--muted);padding:10px;border-radius:10px;overflow-wrap:anywhere}#checkProgress{background:var(--soft);color:var(--text);border:0;border-radius:12px;padding:12px}#profileForm label{display:block;margin:12px 0 6px;color:var(--muted);font-size:13px}input{background:var(--soft);color:var(--text);border:1px solid var(--border);width:100%;padding:12px}#profileForm h3{font-size:24px;margin:8px 0 16px}#profileForm input[type=checkbox]{width:auto;min-height:0}#profileForm .wide{margin-top:10px}.log-actions{display:flex;gap:8px;margin-top:12px}pre{background:var(--soft);color:var(--text);white-space:pre-wrap;overflow-wrap:anywhere}nav{max-width:580px;background:var(--card);border:1px solid var(--border)}nav button.selected{background:var(--soft);color:var(--blue)}nav button{color:var(--muted)}.hero.card{background:var(--card)}#home>.card:first-child{background:var(--soft)}.ip{color:var(--blue)}.power.off{background:var(--soft);color:var(--blue)}.local-tag{background:var(--soft);color:var(--muted)}.profile-card.endpoint-match{border-color:var(--accent)}.good{color:var(--accent)}.danger-action{color:var(--danger)}summary{cursor:pointer;min-height:44px;display:flex;align-items:center}summary:focus-visible,button:focus-visible,select:focus-visible,input:focus-visible{outline:2px solid var(--blue);outline-offset:2px}#notice{background:var(--card);border-radius:12px;padding:10px}#profileResult{color:var(--text)}@media(max-width:360px){main{padding-inline:12px}.metrics strong{font-size:13px}.profile-buttons{gap:5px}.profile-buttons button{padding-inline:8px}}@media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
</style><script>
(()=>{const choice=$('themeChoice'), mq=matchMedia('(prefers-color-scheme: dark)');let theme='dark';try{theme=localStorage.getItem('alsayed-theme')||'dark'}catch(e){}if(!['dark','light','system'].includes(theme))theme='dark';choice.value=theme;function apply(){document.documentElement.dataset.theme=choice.value==='system'?(mq.matches?'dark':'light'):choice.value}choice.onchange=()=>{apply();try{localStorage.setItem('alsayed-theme',choice.value)}catch(e){}};mq.addEventListener('change',apply);apply();$('copyLog').onclick=async()=>{try{await navigator.clipboard.writeText($('log').textContent);$('notice').textContent='Log copied'}catch(e){$('notice').textContent='Clipboard unavailable'}};$('clearLog').onclick=()=>{$('log').textContent=''};const sync=()=>{$('settingsGuard').textContent=$('guard').textContent};new MutationObserver(sync).observe($('guard'),{childList:true,subtree:true});sync();})();
</script><style>
:root{--bg:#111111;--card:#1d1d1d;--border:#3c3c3c;--text:#f0f3fa;--muted:#b2b2b2;--blue:#b9b9b9;--accent:#30d158;--danger:#ff6961;--soft:#2b2b2b;--ink:#191919;--gold:#b9b9b9;--primary-end:#d0d0d0;--hero:#2c2c2c;--success-bg:#323232;--warning:#ffbf47}
html[data-theme=light]{--bg:#f4f1eb;--card:#fffdfa;--border:#d2d2d2;--text:#292929;--muted:#646464;--blue:#585858;--accent:#5a5a5a;--danger:#ff6961;--soft:#eee9df;--ink:#fff;--gold:#585858;--primary-end:#ffbf47;--hero:#e6e6e6;--success-bg:#dcefe5;--warning:#606060}
body{background:var(--bg);color:var(--text)}header h1{color:var(--gold)}.card,#diagnostics .card,#privacyPanel,.system-details{background:var(--card);border-color:var(--border);box-shadow:0 5px 18px #0000000b}.hero.card,#home>.card:first-child{background:linear-gradient(145deg,var(--hero),var(--card));border-color:var(--border)}.ip{color:var(--gold)}button.primary,#fullScan{background:linear-gradient(120deg,var(--blue),var(--primary-end));color:var(--ink);font-weight:700}button,.profile-more summary,input,select{background:var(--soft);color:var(--text)}nav{background:var(--card);border-color:var(--border)}nav button.selected{color:var(--gold);background:var(--soft)}nav button{background:transparent}.power.off{color:var(--gold);background:var(--soft)}.power.on,.local-tag[data-state=on]{background:var(--success-bg);color:var(--accent)}.power.warning,.local-tag[data-state=warning],.local-tag[data-state=busy]{color:var(--warning)}.profile-card.endpoint-match{border-color:var(--accent)}.profile-card.endpoint-match>strong:after{color:var(--accent)}.good{color:var(--accent)}.bad,.danger-action{color:var(--danger)}.metrics div,.privacyDetail,pre,#checkProgress{background:var(--soft);border-color:var(--border)}.pagehead h2{color:var(--text)}.eyebrow,.group-title{color:var(--gold)}#profileForm{padding:20px}#profileForm h3{margin-bottom:18px}.endpoint-fields{display:grid;grid-template-columns:minmax(0,2fr) minmax(0,1fr);gap:12px}.auth-heading{border-top:1px solid var(--border);margin-top:20px;padding-top:15px;font-weight:600;display:flex;justify-content:space-between}.auth-heading small{font-weight:400}.password-field{position:relative}.password-field input{padding-right:54px}.password-field #togglePass{position:absolute;right:3px;top:2px;bottom:2px;min-height:0;width:46px;margin:0;padding:0;display:grid;place-items:center;background:transparent;color:var(--muted)}.editor-actions{display:grid;grid-template-columns:1fr 1.6fr;gap:10px;margin:12px 0}#formError{color:var(--danger);font-size:13px;line-height:1.5;margin:10px 0}#formError:empty{display:none}input::placeholder{color:var(--muted);opacity:.75}input:focus-visible,button:focus-visible,summary:focus-visible,select:focus-visible{outline-color:var(--gold)}
</style><style id="obsidian-theme">
:root{--bg:#090909;--card:#1c1c1e;--border:#38383a;--text:#fff;--muted:#a1a1a6;--blue:#f0f0f0;--accent:#30d158;--danger:#ff6961;--soft:#29292b;--ink:#111;--gold:#f0f0f0;--primary-end:#f0f0f0;--hero:#1c1c1e;--success-bg:#12351d;--warning:#ffbf47}
html[data-theme=light]{--bg:#f2f2f7;--card:#fff;--border:#d1d1d6;--text:#161618;--muted:#626268;--blue:#222224;--accent:#087b32;--danger:#b42324;--soft:#e8e8ed;--ink:#fff;--gold:#222224;--primary-end:#222224;--hero:#fff;--success-bg:#d8f3df;--warning:#805500}
.hero.card,#home>.card:first-child{background:var(--card);box-shadow:none}button.primary,#fullScan{background:var(--blue);color:var(--ink)}.power.on{background:var(--success-bg);color:var(--accent);box-shadow:0 0 0 8px color-mix(in srgb,var(--accent) 10%,transparent)}.power.off{box-shadow:none;color:var(--muted)}.power.warning{color:var(--warning)}.local-tag[data-state=on]{color:var(--accent)}.local-tag[data-state=busy],.local-tag[data-state=warning],.warn,.test-warn{color:var(--warning)}.test-pass,.good{color:var(--accent)}.test-fail,.bad{color:var(--danger)}a{color:var(--blue)}nav button.selected{background:var(--soft);color:var(--text)}.card,#diagnostics .card,#privacyPanel,.system-details{box-shadow:none}input,select{caret-color:var(--text)}.profile-card.endpoint-match{border-color:var(--accent)}
</style><style id="compact-pro">
:root{--bg:#0c0c0e;--card:#18181c;--border:#2b2b32;--soft:#25252b;--text:#f5f5f7;--muted:#a5a5af;--accent:#38d996;--blue:#eeeeef;--ink:#111113;--success-bg:#19392b}html[data-theme=light]{--bg:#f3f4f6;--card:#fff;--soft:#e9ebef;--border:#d8dbe1;--text:#17191e;--muted:#606570;--accent:#087a48;--blue:#20242b;--ink:#fff;--success-bg:#d8f3e4}main{max-width:480px;padding:12px 14px 80px}header{margin:0 0 12px;padding:4px 0;gap:8px}header h1{font-size:20px;letter-spacing:1px;color:var(--text)}header small{letter-spacing:0;font-size:10px}.card,#diagnostics .card,#privacyPanel,.system-details{padding:12px;border-radius:14px;margin-bottom:8px;border:1px solid var(--border)}.ip{font-size:26px;margin:5px 0;color:var(--text);direction:ltr;text-align:start}.hero.card{display:flex;flex-direction:row;justify-content:flex-start;text-align:start;gap:16px;padding:12px;min-height:0}.hero-info{min-width:0;flex:1}.hero-info small{display:block;margin:3px 0}.hero h2{font-size:19px;margin:0}.power{width:76px;height:76px;flex:0 0 76px;margin:0;box-shadow:none!important}.power svg{width:34px;height:34px}.profiles-heading{margin:12px 0 8px}.profiles-heading h2{font-size:19px;margin:0}.profile-card{padding:10px 12px;margin-bottom:7px}.profile-card>p{margin:3px 0 8px;font-size:11px;direction:ltr;text-align:start}.profile-card>strong{font-size:15px}.profile-buttons{gap:6px}.profile-buttons button,.profile-more summary,button.primary,#fullScan{min-height:44px;padding:7px 10px;border-radius:10px}.profile-card.endpoint-match{border-color:var(--accent);background:color-mix(in srgb,var(--card) 94%,var(--accent))}.profile-card.endpoint-match>strong:after{content:''}.profile-card.endpoint-match>strong{color:var(--accent)}.pagehead{margin:0 0 12px}.pagehead h2{font-size:24px;letter-spacing:0;margin:3px 0}.pagehead p{font-size:12px}.pagehead .eyebrow{display:none}.group-title{margin:14px 3px 6px;letter-spacing:0}.line,.setting{padding:9px 0;min-height:44px;font-size:13px}.setting small{font-size:11px}.metrics{margin:8px 0;gap:6px}.metrics div{padding:10px 4px;border-radius:12px}.privacyItem{padding:8px 0}nav{max-width:480px;border-radius:0;padding:3px 8px calc(3px + env(safe-area-inset-bottom));box-shadow:none}nav button{min-height:48px;padding:4px;font-size:11px;border-radius:10px}nav button svg{width:20px;height:20px}nav button.selected{color:var(--accent);background:transparent}#notice{padding:8px;margin:8px 0;font-size:12px}footer{display:none}summary{min-height:40px}#editorShade{position:fixed;inset:0;background:#0009;z-index:20}#profileForm{position:fixed;z-index:21;bottom:0;left:50%;transform:translateX(-50%);width:min(100%,480px);max-height:90dvh;overflow:auto;margin:0;padding:16px 16px calc(16px + env(safe-area-inset-bottom));border-radius:22px 22px 0 0}#profileForm h3{margin:4px 0 10px;font-size:21px}#profileForm label{margin:8px 0 4px}#profileForm input{min-height:44px;padding:9px 12px;font-size:16px}#profileForm .password-field input{padding-inline-end:54px}.password-field #togglePass{right:auto;inset-inline-end:3px}.auth-heading{margin-top:12px;padding-top:10px}.editor-actions{margin:8px 0}html[dir=rtl] .line strong{text-align:start}html[dir=rtl] .ip,html[dir=rtl] .profile-card>p{direction:ltr;text-align:right}html[dir=rtl] #proxyHost,html[dir=rtl] #proxyPort,html[dir=rtl] #proxyUser,html[dir=rtl] #proxyPass{direction:ltr}html[dir=rtl] header h1{direction:ltr;text-align:right}html[dir=rtl] nav{direction:rtl}
</style><script>(()=>{const dict={"Home": "الرئيسية", "Diagnostics": "التشخيص", "Settings": "الإعدادات", "Profiles": "البروفايلات", "+ Add": "+ إضافة", "Current Public IP": "عنوان IP العام", "Copy": "نسخ", "Connected": "متصل", "Disconnected": "غير متصل", "Tap to disconnect": "اضغط لقطع الاتصال", "Tap to connect": "اضغط للاتصال", "Checking": "جارٍ التحقق", "Please wait": "يرجى الانتظار", "Test": "اختبار", "Connect": "اتصال", "Edit": "تعديل", "Duplicate": "نسخ البروفايل", "Delete": "حذف", "Connection details": "تفاصيل الاتصال", "Technical log": "السجل الفني", "Copy log": "نسخ السجل", "Clear": "مسح", "Add Proxy": "إضافة بروكسي", "Edit profile": "تعديل البروفايل", "Profile name": "اسم البروفايل", "Server IP": "عنوان الخادم", "Port": "المنفذ", "Username": "اسم المستخدم", "Password": "كلمة المرور", "Authentication": "المصادقة", "Optional": "اختياري", "Cancel": "إلغاء", "Save profile": "حفظ", "Appearance": "المظهر", "Theme": "السمة", "Choose your preferred appearance": "اختر المظهر", "System": "النظام", "Dark": "داكن", "Light": "فاتح", "Language": "اللغة", "Connection": "الاتصال", "Engine": "المحرك", "Mode": "الوضع", "Protocol": "البروتوكول", "Network protection": "حماية الشبكة", "Default DNS": "DNS الافتراضي", "IPv6 policy": "سياسة IPv6", "Kill Switch": "قاطع الاتصال", "Block rules": "قواعد الحظر", "Advanced information": "معلومات متقدمة", "About": "حول التطبيق", "Interface": "الواجهة", "Local web app": "تطبيق ويب محلي", "Run Full Network Check": "فحص الشبكة", "Running diagnostics…": "جارٍ الفحص…", "Public IP": "عنوان IP العام", "Get IP details": "تفاصيل IP", "Country": "الدولة", "Location": "الموقع", "ISP": "مزود الإنترنت", "Timezone": "المنطقة الزمنية", "Unknown": "غير معروف", "DNS Configuration": "إعداد DNS", "System Status": "حالة النظام", "NAT & STUN Details": "تفاصيل NAT وSTUN", "Not tested": "لم يُختبر", "Running": "يعمل", "Stopped": "متوقف", "Inactive": "غير نشط", "Rules active": "القواعد نشطة", "Block rules active": "قواعد الحظر نشطة", "PASS": "ناجح", "FAIL": "فشل", "Unavailable": "غير متاح", "Proxy": "بروكسي", "Direct": "مباشر", "CHECKING": "جارٍ التحقق", "CONNECTED": "متصل", "OFFLINE": "غير متصل", "WORKING": "جارٍ التنفيذ", "CHECK REQUIRED": "يتطلب فحصًا", "Ready for network diagnostics": "جاهز للفحص", "Make the manager your own.": "تخصيص التطبيق", "Check connectivity and privacy in one place.": "فحص الاتصال والخصوصية", "Save first, then test or connect from the list.": "احفظ ثم اختبر أو اتصل.", "No profiles yet. Add a proxy to get started.": "لا توجد بروفايلات. أضف بروكسي للبدء."}, reverse=Object.fromEntries(Object.entries(dict).map(([k,v])=>[v,k]));let lang='en';try{lang=localStorage.getItem('alsayed-language')||'en'}catch(e){}if(!['en','ar'].includes(lang))lang='en';const choice=$('languageChoice');choice.value=lang;function translate(){const walker=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);let n;while(n=walker.nextNode()){if(n.parentElement.closest('script,style,pre,.profile-card>strong,.profile-card>p,#activeLabel,#engine,#guard,#routing,#ipv6,#server,#settingsGuard'))continue;const s=n.nodeValue.trim();const v=lang==='ar'?dict[s]:reverse[s];if(v&&v!==s)n.nodeValue=n.nodeValue.replace(s,v);}}function apply(){document.documentElement.lang=lang;document.documentElement.dir=lang==='ar'?'rtl':'ltr';translate()}choice.onchange=()=>{lang=choice.value;try{localStorage.setItem('alsayed-language',lang)}catch(e){}apply()};$('diagnostics').append($('technicalLog'));const form=$('profileForm'),shade=$('editorShade');new MutationObserver(()=>{shade.hidden=form.hidden}).observe(form,{attributes:true,attributeFilter:['hidden']});shade.onclick=()=>{if(!busy)closeProfile()};document.addEventListener('keydown',e=>{if(e.key==='Escape'&&!form.hidden&&!busy)closeProfile()});let queued=false;new MutationObserver(()=>{if(!queued){queued=true;queueMicrotask(()=>{queued=false;translate()})}}).observe(document.body,{childList:true,characterData:true,subtree:true});apply();})();</script><style id="final-polish">
:root{--bg:#0c0c0e;--card:#18181c;--soft:#242429;--border:#2d2d34;--text:#f4f4f5;--muted:#a1a1aa;--accent:#38d996}main{padding-bottom:calc(100px + env(safe-area-inset-bottom));} .card,#diagnostics .card,#privacyPanel{box-shadow:none;border-radius:16px;padding:14px} .ip-card .row:first-child{gap:8px} .ip-card .row:first-child .label{margin-inline-end:auto} #copy,#refreshIP{min-width:44px;padding:8px;min-height:44px} .line strong{min-width:0;overflow-wrap:anywhere} .profile-more summary{min-width:44px;justify-content:center} .profile-card .test-result{font-size:12px;color:var(--muted);margin-top:8px;white-space:pre-wrap} .profile-card.endpoint-match{background:var(--success-bg)} details>summary::after{content:'⌄';margin-inline-start:auto} details[open]>summary::after{content:'⌃'} .profile-more>summary::after{content:none} #privacyPanel a{display:inline-flex;min-height:44px;align-items:center;color:var(--accent)} .metrics strong{font-variant-numeric:tabular-nums} nav button{min-height:52px} #profileForm{overscroll-behavior:contain} button:focus-visible,a:focus-visible{outline:2px solid var(--accent);outline-offset:2px} @media(prefers-reduced-motion:no-preference){button{transition:background .15s,color .15s}} 
</style><script>
(()=>{const b=document.createElement('button');b.id='refreshIP';b.textContent='↻';b.setAttribute('aria-label','Refresh public IP');b.onclick=async()=>{b.disabled=true;try{await updateIP()}finally{b.disabled=false}};$('copy').after(b);const a=document.createElement('a');a.href='https://www.dnsleaktest.com/';a.target='_blank';a.rel='noopener noreferrer';a.textContent='Independent DNS test';$('pd-DNS').after(a);const w=document.createElement('a');w.href='https://browserleaks.com/webrtc';w.target='_blank';w.rel='noopener noreferrer';w.textContent='Independent WebRTC test';$('pd-WebRTC').after(w);const m=$('mt').closest('.metrics');$('fullScan').after(m);const p=$('privacySlot');m.after(p);for(const id of ['dnsRows','sysRows','geoRows']){const card=$(id).parentElement;const d=document.createElement('details');d.className=card.className;const s=document.createElement('summary');s.textContent=id==='dnsRows'?'DNS Configuration':id==='sysRows'?'System Status':'IP information';d.append(s);if(id==='geoRows'){while(card.firstChild)d.append(card.firstChild)}else{d.append($(id))}card.replaceWith(d)}const paste=document.createElement('button');paste.type='button';paste.textContent='Paste proxy';paste.onclick=()=>{const raw=prompt('IP:PORT:USER:PASS');if(raw===null)return;const [host,port,user='',...pass]=raw.trim().split(':');$('proxyHost').value=host||'';$('proxyPort').value=port||'';$('proxyUser').value=user;$('proxyPass').value=pass.join(':');try{proxyInput();$('formError').textContent=''}catch(e){$('formError').textContent=e.message}};$('profileForm').querySelector('.editor-actions').before(paste);})();
</script><style>.disconnect-action{color:var(--accent)!important;background:var(--success-bg)!important;border:1px solid var(--accent)!important}.test-result:empty{display:none}</style><script>
(()=>{let rows=[],ready=false,third=new Set(),classified=false;const lists={exclude:new Set(),only:new Set()},mode=$('appMode'),user=$('inventoryUser'),search=$('inventorySearch'),out=$('inventoryRows'),status=$('inventoryStatus'),load=$('inventoryLoad'),save=$('appSave');const icons=new Map(),pending=new Map(),online=new Map(),onlineJobs=new Map();let active=0,tasks=[],done=new Set(),failed=new Set(),localDone=new Set();const valid=t=>/^data:image\/(png|webp|jpeg);base64,[A-Za-z0-9+/=]+$/.test(t||'');function pump(){while(active<4&&tasks.length){const f=tasks.shift();active++;Promise.resolve().then(f).catch(()=>{}).finally(()=>{active--;pump()})}}function enqueue(f,priority=false){priority?tasks.unshift(f):tasks.push(f);pump()}function progress(){ $('appProgress').textContent=done.size+' ready · '+failed.size+' missing · '+(tasks.length+active)+' queued';}function paint(g){const k=g.dataset.icon,pkg=k.split('|')[1],info=online.get(pkg),src=icons.get(k)||info?.img;if(src){const im=document.createElement('img');im.src=src;im.alt='';g.replaceChildren(im)}if(info?.name){const n=g.parentElement.querySelector('span:not(.app-glyph)>strong');if(n)n.textContent=info.name;const d=g.parentElement.querySelector('small');if(d)d.textContent=pkg+' · '+userName(k.split('|')[0])}}function repaint(pkg){for(const g of out.querySelectorAll('.app-glyph'))if(g.dataset.icon.split('|')[1]===pkg)paint(g);progress()}function fetchOnline(pkg,priority=false){if(done.has(pkg)||onlineJobs.has(pkg)||failed.has(pkg))return;onlineJobs.set(pkg,true);enqueue(async()=>{try{for(let i=0;i<2;i++){const t=await api('app-online',pkg);const [raw,img]=t.trim().split(/\r?\n/);if(raw&&raw!=='UNAVAILABLE'&&raw.length<=300){const name=raw.replace(/&amp;/g,'&').replace(/&quot;/g,'"').replace(/&#39;|&apos;/g,"'").replace(/ - Apps on Google Play$/,'');online.set(pkg,{name,img:valid(img)?img:''});if(valid(img)){done.add(pkg);break}}}if(!done.has(pkg))failed.add(pkg)}catch(_){failed.add(pkg)}finally{onlineJobs.delete(pkg);repaint(pkg)}},priority)}function fetchLocal(k){if(localDone.has(k)||pending.has(k))return;pending.set(k,true);enqueue(async()=>{try{const t=(await api('app-icon',k)).trim();if(valid(t))icons.set(k,t)}catch(_){}finally{pending.delete(k);localDone.add(k);repaint(k.split('|')[1])}},true)}const observer=new IntersectionObserver(entries=>{for(const e of entries){if(!e.isIntersecting)continue;observer.unobserve(e.target);const g=e.target,k=g.dataset.icon;paint(g);fetchLocal(k);if(third.has(k))fetchOnline(k.split('|')[1],true)}},{root:out});function preload(){for(const k of third)fetchOnline(k.split('|')[1]);progress()}$('appRetry').onclick=()=>{const retry=[...failed];failed.clear();for(const pkg of retry)fetchOnline(pkg,true);progress()};const key=r=>r[0]+'|'+r[1],names={'0':'Main','10':'New User','11':'Island','999':'XSpace'},userName=u=>names[u]||'User '+u,appName=r=>online.get(r[1])?.name||({'com.openai.chatgpt':'ChatGPT','com.android.chrome':'Chrome','com.whatsapp':'WhatsApp','org.telegram.messenger':'Telegram','org.mozilla.firefox':'Firefox','org.zwanoo.android.speedtest':'Speedtest','com.facebook.katana':'Facebook','com.facebook.orca':'Messenger','com.instagram.android':'Instagram','com.google.android.youtube':'YouTube','org.videolan.vlc':'VLC','com.android.vending':'Google Play','com.google.android.gm':'Gmail','com.google.android.apps.maps':'Google Maps','com.android.settings':'Settings','com.android.camera':'Camera','com.oasisfeng.island':'Island','in.hridayan.ashell':'aShell You','moe.nb4a':'NekoBox','com.discord':'Discord','com.deepseek.chat':'DeepSeek','ai.x.grok':'Grok'}[r[1]]||r[1]),visible=()=>rows.filter(r=>(!classified||$('showSystem').checked||third.has(key(r)))&&(!user.value||r[0]===user.value)&&(appName(r)+' '+userName(r[0])+' '+r.join(' ')).toLowerCase().includes(search.value.toLowerCase()));function render(){const m=mode.value,set=lists[m],found=visible().sort((a,b)=>Number(!!set&&set.has(key(b)))-Number(!!set&&set.has(key(a)))||appName(a).localeCompare(appName(b),undefined,{sensitivity:'base'})||Number(a[0])-Number(b[0]));const scroll=out.scrollTop;$('appInventoryCard').classList.toggle('ar-all',m==='all');observer.disconnect();out.replaceChildren();for(const r of found){const line=document.createElement('label');line.className='line';const a=document.createElement('span'),b=document.createElement('strong'),c=document.createElement('input');const name=document.createElement('strong'),detail=document.createElement('small');name.textContent=appName(r);detail.textContent=(appName(r)===r[1]?'':r[1]+' · ')+userName(r[0]);detail.style.display='block';a.append(name,detail);a.style.overflowWrap='anywhere';a.style.minWidth='0';c.type='checkbox';c.style.width='auto';c.disabled=!ready||!set||r[2]==='0';c.checked=!!set&&set.has(key(r));b.textContent=r[2]==='0'?'DIRECT':(m==='all'||(m==='exclude'&&!c.checked)||(m==='only'&&c.checked)?'PROXY':'DIRECT');b.className=b.textContent==='PROXY'?'ar-proxy':'ar-direct';c.onchange=()=>{for(const other of rows.filter(x=>x[2]===r[2])){if(c.checked)set.add(key(other));else set.delete(key(other))}render()};const glyph=document.createElement('span');glyph.className='app-glyph';glyph.textContent=appName(r).replace(/^com\./,'').slice(0,1).toUpperCase();glyph.setAttribute('aria-hidden','true');line.append(c,glyph,a,b);out.append(line);glyph.dataset.icon=key(r);paint(glyph);observer.observe(glyph)}out.scrollTop=scroll;status.textContent=found.length+' / '+rows.length+' applications'+(set?' · '+set.size+' selected':'');save.disabled=!ready;$('appSelect').disabled=$('appClear').disabled=!set||!ready}search.oninput=user.onchange=mode.onchange=$('showSystem').onchange=render;function bulk(on){const set=lists[mode.value];if(!ready||!set)return;const uids=new Set(visible().filter(r=>r[2]!=='0').map(r=>r[2]));for(const r of rows.filter(r=>uids.has(r[2]))){if(on)set.add(key(r));else set.delete(key(r))}render()}$('appSelect').onclick=()=>bulk(true);$('appClear').onclick=()=>bulk(false);load.onclick=async()=>{load.disabled=true;ready=false;save.disabled=true;render();status.textContent='Loading…';try{const t=await api('app-inventory'),p=await api('app-settings');if(!t.includes('EXIT_CODE=0')||!p.includes('EXIT_CODE=0'))throw Error(t.split(/\r?\n/).find(x=>x.startsWith('ERROR:'))||'Inventory or settings load failed');rows=t.split(/\r?\n/).filter(x=>/^\d+\|[a-zA-Z0-9_.]+\|\d+$/.test(x)).map(x=>x.split('|'));try{const meta=await api('app-metadata');classified=meta.includes('EXIT_CODE=0');third=new Set(meta.split(/\r?\n/).filter(x=>x.startsWith('APP|')).map(x=>x.slice(4)))}catch(_){classified=false}if(!classified)$('showSystem').checked=true;for(const k of ['exclude','only'])lists[k]=new Set(p.split(/\r?\n/).filter(x=>x.startsWith(k+'|')).map(x=>x.slice(k.length+1)));mode.value=(p.match(/^MODE=(all|exclude|only)$/m)||[])[1]||'all';user.replaceChildren(new Option('All users',''));for(const u of [...new Set(rows.map(r=>r[0]))])user.add(new Option(userName(u),u));ready=true;load.dataset.loaded='1';render();preload()}catch(e){status.textContent=e.message}finally{load.disabled=false}};save.onclick=async()=>{save.disabled=true;try{const m=mode.value,keys=new Set(rows.map(key)),body=m+'\n'+[...(lists[m]||[])].filter(k=>keys.has(k)).join('\n')+'\n';const t=await api('app-save',m==='all'?m+'\n':body.trimEnd()+'\n');if(!t.includes('EXIT_CODE=0'))throw Error(t.trim());status.textContent='Saved. Applied if connected.'}catch(e){status.textContent=e.message}finally{save.disabled=!ready}};if(/^[a-f0-9]{64}$/.test(token))load.click()})();
</script><style>#appInventoryCard select,#hotMode{width:100%;padding:12px;margin:8px 0;border:1px solid var(--border);border-radius:12px;background:var(--card);color:var(--text);font:inherit}#inventoryRows .line{padding:7px 0!important;min-height:0!important;gap:8px;align-items:center}#inventoryRows .line small{font-size:11px;opacity:.7}#inventoryRows .line>span{flex:1}#inventoryRows .line>.app-glyph{flex:0 0 30px;width:30px;height:30px;display:grid;place-items:center;border:1px solid var(--border);border-radius:8px;font-size:13px;font-weight:700}#inventoryRows .line>input{flex:0 0 18px;width:18px!important;height:18px!important;margin:0!important}#inventoryRows .line>span>strong{font-size:13px}#inventoryRows .line>strong{flex:none}#inventoryRows .line>strong{font-size:12px}#inventoryRows .app-glyph img{width:26px;height:26px;object-fit:contain;border-radius:5px}#appInventoryCard select{padding:8px;margin:4px 0}#inventoryRows .line{padding:4px 0!important}#appInventoryCard{padding:12px!important}#appInventoryCard .ar-head{display:flex;align-items:center;gap:8px;margin-bottom:8px}#appInventoryCard .ar-head>strong{flex:1;font-size:17px}#appInventoryCard .ar-head button,#appInventoryCard summary{width:36px;height:36px;padding:4px!important;display:grid;place-items:center;font-size:22px;cursor:pointer}#appInventoryCard .ar-menu{position:relative}#appInventoryCard .ar-menu>div{position:absolute;right:0;top:38px;width:220px;z-index:20;background:var(--card);border:1px solid var(--border);border-radius:12px;padding:12px;box-shadow:0 8px 24px #0008}#appInventoryCard .ar-menu>div button{width:100%;height:auto;font-size:13px;margin:8px 0}#appInventoryCard .ar-menu input{width:auto}#appInventoryCard .ar-mode{font-size:11px;opacity:.9}#appInventoryCard .ar-controls{display:grid;gap:5px}#appInventoryCard .ar-controls input,#appInventoryCard .ar-controls select{margin:0!important;padding:9px!important;min-height:36px}#appInventoryCard .ar-meta{display:flex;flex-wrap:wrap;justify-content:space-between;gap:3px;font-size:10px;opacity:.75;padding:5px 0}#appInventoryCard .ar-bulk button{padding:6px!important;font-size:12px;min-height:30px}#appInventoryCard.ar-all .ar-bulk,#appInventoryCard.ar-all #inventoryRows .line>input{display:none!important}#inventoryRows{height:min(55dvh,520px);overflow-y:auto;overscroll-behavior:contain;touch-action:pan-y;border-top:1px solid var(--border)}#inventoryRows .line{padding:9px 2px!important;gap:9px!important}#inventoryRows .line>.app-glyph{width:38px;height:38px;flex-basis:38px;border:0}#inventoryRows .app-glyph img{width:36px;height:36px;border-radius:9px}#inventoryRows .line>span>strong{font-size:14px}#inventoryRows .line small{font-size:10px;overflow-wrap:anywhere}#inventoryRows .ar-proxy{color:#48d6a2;font-size:10px!important}#inventoryRows .ar-direct{color:var(--text);opacity:.6;font-size:10px!important}#appSave{margin-top:8px}</style></body>
</html>
ASPT_PAYLOAD_2
cat > "$B/launch.sh" <<'ASPT_PAYLOAD_3'
#!/system/bin/sh
set -eu
B=/data/adb/alsayed-proxy
BB=$B/bin/busybox
W=$B/web
[ "$(id -u)" = 0 ] || { echo 'Run as root'; exit 1; }
[ -x "$BB" ] && [ -f "$B/tool.sh" ] || { echo 'Existing installation required'; exit 1; }
web_find(){
 # Discover the actual listener; do not trust a stale PID file.
 p=$(ss -lntp 2>/dev/null | sed -n 's/.*127[.]0[.]0[.]1:8787.*pid=\([0-9][0-9]*\).*/\1/p' | head -n 1)
 [ -n "$p" ] || return 1
 case "$p" in ''|*[!0-9]*) return 1;; esac
 [ "$(readlink /proc/$p/exe 2>/dev/null)" = "$(readlink -f "$BB")" ] || return 1
 cmd=$(tr '\000' ' ' < /proc/$p/cmdline 2>/dev/null)
 case "$cmd" in
  *"httpd -f -p 127.0.0.1:8787 -h $W"*) echo "$p"; return 0;;
 esac
 return 1
}
web_status(){
 p=$(web_find) || return 1
 echo "$p" > "$B/web.pid"
 return 0
}
web_start(){
 [ -f "$W/index.html" ] && [ -f "$W/cgi-bin/control" ] && [ -s "$B/web.token" ] || { echo 'Web installation incomplete'; return 1; }
 # Reuse an already-running instance serving this exact project directory.
 web_status && return 0
 # If the port is occupied by a stale instance of this project's httpd,
 # stop only that matching BusyBox httpd, then create a fresh server.
 p=$(ss -lntp 2>/dev/null | sed -n 's/.*127[.]0[.]0[.]1:8787.*pid=\([0-9][0-9]*\).*/\1/p' | head -n 1)
 if [ -n "$p" ]; then
  case "$p" in ''|*[!0-9]*) echo 'Invalid listener PID'; return 1;; esac
  cmd=$(tr '\000' ' ' < /proc/$p/cmdline 2>/dev/null || true)
  # The listener is safe to replace only when its command line proves it is
  # BusyBox httpd bound to this panel and serving this exact project directory.
  case "$cmd" in
   *'httpd -f -p 127.0.0.1:8787 -h '"$W"' -c '"$W"'/httpd.conf'*)
    echo "Restarting existing project web server (PID $p), regardless of BusyBox binary path..."
    kill "$p" || return 1
    n=0
    while kill -0 "$p" 2>/dev/null && [ "$n" -lt 8 ]; do sleep 1; n=$((n+1)); done
    if kill -0 "$p" 2>/dev/null; then
     echo "Could not stop the old project web server (PID $p)."
     return 1
    fi
    ;;
   *) echo "Port 8787 is occupied by another process (PID $p); refusing to kill an unrelated process."; return 1;;
  esac
 fi
 : > "$B/web.log"
 "$BB" nohup "$BB" httpd -f -p 127.0.0.1:8787 -h "$W" -c "$W/httpd.conf" >> "$B/web.log" 2>&1 </dev/null &
 sleep 1
 if web_status; then
  echo "Web server running (PID $(cat "$B/web.pid"))"
  return 0
 fi
 echo 'Web startup failed; diagnostic log follows:'
 cat "$B/web.log" 2>/dev/null
 return 1
}
case "${1:-menu}" in
 web) web_start; echo 'Open your saved private URL in Chrome';;
 start) web_start; sh "$B/tool.sh" start;;
 stop) sh "$B/tool.sh" stop;;
 check) sh "$B/tool.sh" check;;
 url) web_start; printf 'http://127.0.0.1:8787/#'; cat "$B/web.token";;
 uninstall) sh "$B/tool.sh" hs-stop || exit 1; sh "$B/tool.sh" stop || exit 1; if web_status; then kill "$p" || exit 1; fi; rm -rf "$B";;
 change) sh "$B/tool.sh" change;;
 menu) web_start; echo '1 Start | 2 Stop | 3 Check | 4 Web only'; read -r choice; case "$choice" in 1) sh "$B/tool.sh" start;; 2) sh "$B/tool.sh" stop;; 3) sh "$B/tool.sh" check;; 4) echo 'Open your saved private URL';; *) exit 1;; esac;;
 *) echo 'Usage: launch.sh [web|start|stop|check|menu]'; exit 1;;
esac
ASPT_PAYLOAD_3
chmod 700 "$B/tool.sh" "$B/launch.sh" "$B/web/cgi-bin/control"
chmod 600 "$B/web/index.html"
printf '# Local panel\n' > "$B/web/httpd.conf"
if ! grep -Eq '^[0-9a-f]{64}$' "$B/web.token" 2>/dev/null; then
 od -An -N32 -tx1 /dev/urandom | tr -d ' \n' > "$B/web.token"
 printf '\n' >> "$B/web.token"
fi
[ "$(wc -c < "$B/web.token")" -eq 65 ]
sh "$B/tool.sh" install-engine
sh "$B/launch.sh" web
INSTALL_COMMITTED=1
cleanup_bootstrap
trap - EXIT
printf '\nInstallation completed. Web server created/verified.\n'
URL="http://127.0.0.1:8787/#$(cat "$B/web.token")"
if [ "${ALSAYED_NO_BROWSER:-0}" = 1 ]; then
 echo "Core installed; automatic browser launch skipped."
 exit 0
fi
printf 'Private URL: %s\n' "$URL"
# Launch Chrome for the current Android user, falling back to the default browser.
if /system/bin/am start --user current -a android.intent.action.VIEW -d "$URL" -p com.android.chrome >/dev/null 2>&1; then
 echo 'Browser launch requested (Chrome).'
elif /system/bin/am start --user current -a android.intent.action.VIEW -d "$URL" >/dev/null 2>&1; then
 echo 'Browser launch requested (default browser).'
else
 echo 'Automatic browser launch unavailable; open the private URL above manually.'
fi
