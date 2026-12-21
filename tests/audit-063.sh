#!/bin/sh
# No network or device changes. Use isolated mock files and documentation addresses.
set -eu
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
mkdir "$T/bin" "$T/profiles"
touch "$T/tool.sh"
printf '#!/bin/sh\necho 0\n' > "$T/bin/id"
chmod +x "$T/bin/id"
export PATH="$T/bin:$PATH"
sed "s|^B=/data/adb/alsayed-proxy$|B=$T|" app/src/main/assets/profile-bridge.sh > "$T/bridge"
mkprofile(){
 printf '%s\n%s\n\nboth\n' "$1" "$2" | sh "$T/bridge" save > /dev/null
}
for fixture in normal padded-port; do
 rm -f "$T/profiles/"*.profile
 mkprofile Alpha 192.0.2.1:1080
 port=1080
 if [ "$fixture" = padded-port ]; then port=01080; fi
 if mkprofile Beta "192.0.2.2:$port"; then
  sh "$T/bridge" shared-read > "$T/$fixture"
  set -- "$@" "$T/$fixture"
 else
  echo "AUDIT INPUT REJECTED: $fixture"
 fi
done
J=app/src/main/java/com/alsayed/proxy
javac -d "$T" "$J/RoutingList.java" "$J/PhoneRouting.java" "$J/ProfileLink.java" "$J/ProfileMerge.java" "$J/TunnelConfig.java" tests/ModeAudit.java
java -ea -cp "$T" com.alsayed.proxy.ModeAudit "$@"
python3 - <<'PY'
from pathlib import Path
import xml.etree.ElementTree as ET
import re
root=Path("app/src/main")
def read(lang):
 rows=ET.parse(root/f"res/values{lang}/strings.xml").findall('string')
 values={e.attrib['name']:''.join(e.itertext()) for e in rows}
 assert len(values)==len(rows)
 return values
en,ar=read(''),read('-ar')
def params(s):
 return sorted(re.findall(r'%(?:[0-9]+\$)?[dsf]',s))
bad=[k for k in en.keys() & ar.keys() if params(en[k])!=params(ar[k])]
print('AUDIT STRINGS: en=%d ar=%d missing-ar=%d format-mismatches=%d'%(len(en),len(ar),len(en.keys()-ar.keys()),len(bad)))
if bad: print("AUDIT CONFLICT: "+','.join(sorted(bad)))
ns='{http://schemas.android.com/apk/res/android}'
services={e.get(ns+'name'):e for e in ET.parse(root/'AndroidManifest.xml').findall('./application/service')}
assert services['.PhoneVpnService'].get(ns+'permission')=='android.permission.BIND_VPN_SERVICE'
names=['PhoneVpnService','HotspotNoticeService','ReconnectService']
for name in names[1:]: assert services['.'+name].get(ns+'exported')=='false'
print("AUDIT OK: manifest service permissions and visibility")
PY
