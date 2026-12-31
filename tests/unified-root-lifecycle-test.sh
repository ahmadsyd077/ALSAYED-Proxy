#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
. ./scripts/unified-root-lifecycle.sh

T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
export UC_STATE="$T/state"
G=$(printf '%064d' 1)
H=$(printf '%064d' 2)
reset(){
 rm -f "$T"/state "$T"/engine "$T"/guard-* "$T"/route-* "$T"/trace
 : > "$T/trace"
 FAIL=; LOCK=1
}
trace(){ printf '%s\n' "$*" >> "$T/trace"; }
journal(){ [ "$(cut -d' ' -f1 "$UC_STATE")" = pending ]; }
uc_lock_held(){ [ "$LOCK" = 1 ]; }
uc_plan_check(){ [ "$FAIL" != plan ]; }
uc_engine_idle(){ [ ! -e "$T/engine" ]; }
uc_engine_ready(){ [ -f "$T/engine" ] && [ "$(cat "$T/engine")" = "$1 $2" ] && [ "$FAIL" != readiness ]; }
uc_engine_start(){
 journal && uc_engine_idle &&
  { [ -e "$T/guard-phone" ] || [ -e "$T/guard-hotspot" ]; } || return 1
 trace engine-start
 [ "$FAIL" != engine-start ] || return 1
 printf '%s %s\n' "$1" "$2" > "$T/engine"
}
uc_engine_stop(){
 journal || return 1
 [ -e "$T/engine" ] || return 0
 [ "$(cut -d' ' -f1 "$T/engine")" = "$1" ] || return 1
 trace engine-stop
 [ "$FAIL" != engine-stop ] || return 1
 rm -f "$T/engine"
}
uc_side_hold(){
 journal || return 1
 trace "hold $1"
 [ "$FAIL" != "hold-$1" ] || return 1
 touch "$T/guard-$1"
}
uc_side_install(){
 journal && [ -e "$T/guard-$1" ] && [ -e "$T/engine" ] || return 1
 trace "install $1"
 touch "$T/route-$1"
 [ "$FAIL" != "install-$1" ]
}
uc_side_verify(){ [ -e "$T/route-$1" ] && [ "$FAIL" != "verify-$1" ]; }
uc_side_remove(){
 journal && [ -e "$T/guard-$1" ] || return 1
 trace "remove $1"
 rm -f "$T/route-$1"
 [ "$FAIL" != "remove-$1" ]
}
uc_side_absent(){ [ ! -e "$T/route-$1" ]; }
uc_side_release(){
 journal || return 1
 trace "release $1"
 [ "$FAIL" != "release-$1" ] || return 1
 rm -f "$T/guard-$1"
}
count(){ awk -v word="$1" '$0==word{n++} END{print n+0}' "$T/trace"; }
state(){ [ "$(cat "$UC_STATE")" = "$1" ]; }
run(){
 expected=$1; shift
 actual=0
 msg=$("$@") || actual=$?
 if [ "$actual" != "$expected" ]; then
  echo "unexpected status $actual (expected $expected): $msg" >&2
  exit 1
 fi
}

# Warm listeners: both start orders, toggling either side leaves the other
# untouched. Last explicit stop is the only engine termination.
for first in phone hotspot; do
 reset
 if [ "$first" = phone ]; then second=hotspot; fmask=1; smask=2
 else second=phone; fmask=2; smask=1; fi
 run 0 uc_start "$first" "$G" 3
 state "ready $fmask 3 $G - -"
 run 0 uc_start "$second" "$G" 3
 state "ready 3 3 $G - -"
 run 0 uc_start "$second" "$G" 3
 [ "$(count engine-start)" -eq 1 ]
 run 0 uc_stop "$first"
 state "ready $smask 3 $G - -"
 [ -e "$T/route-$second" ] && [ ! -e "$T/route-$first" ] &&
  [ ! -e "$T/guard-$second" ] && [ "$(count engine-stop)" -eq 0 ] || exit 1
 run 0 uc_start "$first" "$G" 3
 [ "$(count engine-start)" -eq 1 ]
 run 0 uc_stop "$second"
 run 0 uc_stop "$first"
 state 'idle 0 0 - - -'
 [ "$(count engine-stop)" -eq 1 ] && [ ! -e "$T/engine" ] || exit 1
done
echo 'PASS: independent warm-side lifecycle in both orders (one start, one final stop)'

# No implicit reload, even if a caller proposes a different config or an
# unloaded port set. Lock and positive absence checks are mandatory.
reset
LOCK=0; run 5 uc_start phone "$G" 3; LOCK=1
[ ! -e "$UC_STATE" ] && [ ! -s "$T/trace" ] || exit 1
FAIL=plan; run 1 uc_start phone "$G" 3; FAIL=
[ ! -e "$UC_STATE" ] && [ ! -s "$T/trace" ] || exit 1
printf 'foreign\n' > "$T/engine"
run 1 uc_start phone "$G" 3
run 1 uc_stop phone
[ ! -s "$T/trace" ]
rm "$T/engine"
touch "$T/route-hotspot"
run 1 uc_start phone "$G" 3
run 1 uc_stop hotspot
[ ! -s "$T/trace" ]
rm "$T/route-hotspot"
run 0 uc_start phone "$G" 1
before=$(cat "$T/trace")
run 3 uc_start hotspot "$H" 3
run 3 uc_start hotspot "$G" 3
[ "$(cat "$T/trace")" = "$before" ]
state "ready 1 1 $G - -"
echo 'PASS: lock, foreign owner, preflight and immutable generation rejection'

# Failed second-side install leaves the working side running and holds
# the affected side. Journal refuses all new operations until rollback.
reset
run 0 uc_start phone "$G" 3
FAIL=install-hotspot; run 1 uc_start hotspot "$G" 3
state "pending 1 3 $G start hotspot"
[ -e "$T/guard-hotspot" ] && [ -e "$T/route-phone" ] &&
 [ ! -e "$T/guard-phone" ] && [ "$(count engine-stop)" -eq 0 ] || exit 1
run 4 uc_start hotspot "$G" 3
run 4 uc_stop phone
FAIL=; run 0 uc_rollback
state "ready 1 3 $G - -"
[ ! -e "$T/guard-hotspot" ] && [ ! -e "$T/route-hotspot" ] &&
 [ -e "$T/route-phone" ] && [ "$(count engine-start)" -eq 1 ] || exit 1
echo 'PASS: failed second-side start rolls back without interrupting healthy side'

# Partial stop failure can restore the previous side from its journal.
run 0 uc_start hotspot "$G" 3
FAIL=remove-hotspot; run 1 uc_stop hotspot
state "pending 3 3 $G stop hotspot"
[ -e "$T/guard-hotspot" ] && [ ! -e "$T/route-hotspot" ] || exit 1
FAIL=; run 0 uc_rollback
state "ready 3 3 $G - -"
[ -e "$T/route-phone" ] && [ -e "$T/route-hotspot" ] &&
 [ ! -e "$T/guard-phone" ] && [ ! -e "$T/guard-hotspot" ] &&
 [ "$(count engine-start)" -eq 1 ] && [ "$(count engine-stop)" -eq 0 ] || exit 1
echo 'PASS: partial stop failure restores previous active mask'

# Failed initial launch never releases the transition guard by accident.
reset
FAIL=engine-start; run 1 uc_start hotspot "$G" 3
state "pending 0 3 $G start hotspot"
[ -e "$T/guard-hotspot" ] && [ ! -e "$T/route-hotspot" ] || exit 1
FAIL=; run 0 uc_rollback
state 'idle 0 0 - - -'
[ ! -e "$T/guard-hotspot" ] && [ ! -e "$T/engine" ] || exit 1
echo 'PASS: failed initial start is guarded until explicit rollback'

# Guard installation itself is not guaranteed by a journal. If the hook
# cannot establish the guard, do not start an engine or install capture.
reset
FAIL=hold-phone
run 1 uc_start phone "$G" 3
state "pending 0 3 $G start phone"
[ ! -e "$T/engine" ] && [ ! -e "$T/route-phone" ] && [ "$(count engine-start)" -eq 0 ] || exit 1
FAIL=; run 0 uc_rollback
state 'idle 0 0 - - -'
echo 'PASS: guard failure prevents all engine/capture mutations'

# Owned process disappeared: preserve active mask, refuse a second launch
# until explicit recovery, then restart only after confirmed absence.
reset
run 0 uc_start phone "$G" 3
rm "$T/engine"
run 1 uc_start hotspot "$G" 3
state "pending 1 3 $G fault phone"
[ -e "$T/guard-phone" ] && [ "$(count engine-start)" -eq 1 ] || exit 1
printf 'foreign\n' > "$T/engine"
run 1 uc_rollback
[ "$(cat "$T/engine")" = foreign ] && [ "$(count engine-start)" -eq 1 ] &&
 [ "$(count engine-stop)" -eq 0 ] && [ -e "$T/guard-phone" ] || exit 1
rm "$T/engine"
run 0 uc_rollback
state "ready 1 3 $G - -"
[ "$(count engine-start)" -eq 2 ] && [ ! -e "$T/guard-phone" ] &&
 [ ! -e "$T/route-hotspot" ] || exit 1
echo 'PASS: dead process recovery cannot replace a foreign/uncertain process'

# Last stop may fail after capture removal. Preserve journal and protection.
FAIL=engine-stop; run 1 uc_stop phone
state "pending 1 3 $G stop phone"
[ -e "$T/guard-phone" ] && [ -e "$T/engine" ] || exit 1
FAIL=; run 0 uc_rollback
state "ready 1 3 $G - -"
[ -e "$T/route-phone" ] && [ ! -e "$T/guard-phone" ] || exit 1
echo 'PASS: last-stop failure rolls back, no unguarded partial teardown'

# Malformed journal: no calls that mutate the engine or capture.
printf 'ready 9 3 %s - -\n' "$G" > "$UC_STATE"
before=$(cat "$T/trace")
run 5 uc_stop phone
run 5 uc_rollback
[ "$(cat "$T/trace")" = "$before" ]
echo 'PASS: corrupt journal fails closed'
