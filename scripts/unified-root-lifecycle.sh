#!/bin/sh
# Candidate POSIX-shell lifecycle coordinator. Source-only; NOT installed.
# The future root adapter must hold the same operation lock as tool.sh and
# implement the hooks below. Each hook runs in a subshell; persistent effects
# must be observable via files/processes, not shell variables.
#
# uc_lock_held
# uc_plan_check GENERATION LOADED_MASK    (read-only preflight)
# uc_engine_idle                         (positively verified absence)
# uc_engine_start GENERATION LOADED_MASK (one owned process; never replace)
# uc_engine_ready GENERATION LOADED_MASK (identity, all TCP/UDP listeners)
# uc_engine_stop GENERATION              (owned process only; idempotent)
# uc_side_hold SIDE                      (temporary transition guard)
# uc_side_install SIDE                   (capture behind the guard; idempotent)
# uc_side_verify SIDE                    (capture/ownership verified)
# uc_side_remove SIDE                    (capture removed, guard retained)
# uc_side_absent SIDE                    (only that side's capture is absent)
# uc_side_release SIDE                   (transition guard ONLY, not Kill Switch)
#
# Mask: 1=phone, 2=hotspot, 3=both. Generation: SHA256 of a prepared,
# immutable config/port plan. A disabled side may keep its listeners warm.
# UC_STATE must be inside an adapter-owned private runtime directory.
# An atomic journal precedes each side effect. Unfinished operations require
# explicit rollback; never assume a missing/uncertain PID is safe to replace.

uc_call(){ ( "$@" ); }
uc_mask(){ case "$1" in 0|1|2|3) return 0;; *) return 1;; esac; }
uc_bit(){ case "$1" in phone) echo 1;; hotspot) echo 2;; *) return 1;; esac; }
uc_generation(){
 case "$1" in ''|*[!0-9a-f]*) return 1;; esac
 [ "${#1}" -eq 64 ]
}
uc_state_save()(
 [ -n "${UC_STATE:-}" ] || exit 1
 umask 077
 tmp=$(mktemp "$UC_STATE.tmp.XXXXXX") || exit 1
 trap 'rm -f "$tmp"' EXIT HUP INT TERM
 printf '%s %s %s %s %s %s\n' "$1" "$2" "$3" "$4" "$5" "$6" > "$tmp" &&
  mv -f "$tmp" "$UC_STATE"
)
uc_state_load(){
 [ -n "${UC_STATE:-}" ] || return 1
 uc_phase=idle; uc_active=0; uc_loaded=0; uc_gen=-; uc_action=-; uc_side=-
 [ -e "$UC_STATE" ] || return 0
 [ -f "$UC_STATE" ] && [ "$(wc -l < "$UC_STATE")" -eq 1 ] || return 1
 IFS=' ' read -r uc_phase uc_active uc_loaded uc_gen uc_action uc_side uc_extra < "$UC_STATE" || return 1
 [ -z "$uc_extra" ] && uc_mask "$uc_active" && uc_mask "$uc_loaded" &&
  [ "$((uc_active & uc_loaded))" -eq "$uc_active" ] || return 1
 case "$uc_phase" in
  idle) [ "$uc_active $uc_loaded $uc_gen $uc_action $uc_side" = '0 0 - - -' ];;
  ready) [ "$uc_active" -ne 0 ] && uc_generation "$uc_gen" &&
         [ "$uc_action $uc_side" = '- -' ];;
  pending)
   uc_generation "$uc_gen" && [ "$uc_loaded" -ne 0 ] || return 1
   _bit=$(uc_bit "$uc_side") || return 1
   case "$uc_action" in
    start) [ "$((uc_active & _bit))" -eq 0 ] && [ "$((uc_loaded & _bit))" -ne 0 ];;
    stop|fault) [ "$((uc_active & _bit))" -ne 0 ];;
    *) return 1;;
   esac;;
  *) return 1;;
 esac
}
uc_each()(
 mask=$1; hook=$2; bad=0
 [ "$((mask & 1))" -eq 0 ] || uc_call "$hook" phone || bad=1
 [ "$((mask & 2))" -eq 0 ] || uc_call "$hook" hotspot || bad=1
 exit "$bad"
)
uc_ready(){
 uc_call uc_engine_ready "$uc_gen" "$uc_loaded" &&
  uc_each "$uc_active" uc_side_verify
}
uc_pending(){
 uc_state_save pending "$uc_active" "$uc_loaded" "$uc_gen" "$1" "$2"
}
uc_finish(){
 if [ "$1" -eq 0 ]; then uc_state_save idle 0 0 - - -
 else uc_state_save ready "$1" "$uc_loaded" "$uc_gen" - -
 fi
}
uc_fail(){
 # A pending target stays guarded. If the old session cannot be verified,
 # guard all of its sides too; NEVER restart or kill an uncertain process.
 bad=0
 uc_call uc_side_hold "$uc_target" || bad=1
 if [ "$uc_active" -ne 0 ] && ! uc_ready; then
  uc_each "$uc_active" uc_side_hold || bad=1
 fi
 if [ "$bad" -eq 0 ]; then echo UC_PENDING; else echo UC_GUARD_UNKNOWN; fi
 return 1
}
uc_enter(){
 uc_call uc_lock_held && uc_state_load || { echo UC_STATE_OR_LOCK_UNKNOWN; return 5; }
 [ "$uc_phase" != pending ] || { echo UC_PENDING; return 4; }
 if [ "$uc_phase" = idle ]; then
  uc_call uc_engine_idle && uc_each 3 uc_side_absent ||
   { echo UC_ORPHANED_RUNTIME; return 1; }
 fi
}

uc_start()(
 [ "$#" -eq 3 ] || { echo UC_INVALID; exit 2; }
 uc_target=$1; requested_gen=$2; requested_mask=$3
 bit=$(uc_bit "$uc_target") && uc_generation "$requested_gen" &&
  uc_mask "$requested_mask" && [ "$((requested_mask & bit))" -ne 0 ] ||
  { echo UC_INVALID; exit 2; }
 uc_enter || exit $?
 if [ "$uc_active" -ne 0 ]; then
  if ! uc_ready; then
   fault_side=phone
   [ "$((uc_active & 1))" -ne 0 ] || fault_side=hotspot
   uc_pending fault "$fault_side" || {
    uc_each "$uc_active" uc_side_hold || { echo UC_GUARD_UNKNOWN; exit 1; }
    echo UC_STATE_OR_LOCK_UNKNOWN; exit 5;
   }
   uc_each "$uc_active" uc_side_hold || { echo UC_GUARD_UNKNOWN; exit 1; }
   echo UC_PENDING; exit 1
  fi
  # No SIGHUP: that would close every active sing-box connection.
  [ "$uc_gen" = "$requested_gen" ] && [ "$uc_loaded" = "$requested_mask" ] ||
   { echo UC_RECONFIG_REQUIRED; exit 3; }
  [ "$((uc_active & bit))" -eq 0 ] || { echo UC_ALREADY_ACTIVE; exit 0; }
 else
  uc_call uc_plan_check "$requested_gen" "$requested_mask" ||
   { echo UC_PREFLIGHT_FAILED; exit 1; }
  uc_gen=$requested_gen; uc_loaded=$requested_mask
 fi
 uc_call uc_side_absent "$uc_target" || { echo UC_STATE_OR_LOCK_UNKNOWN; exit 5; }
 uc_pending start "$uc_target" || { echo UC_STATE_OR_LOCK_UNKNOWN; exit 5; }
 uc_call uc_side_hold "$uc_target" || { uc_fail; exit 1; }
 if [ "$uc_active" -eq 0 ]; then
  uc_call uc_engine_start "$uc_gen" "$uc_loaded" || { uc_fail; exit 1; }
 fi
 uc_call uc_engine_ready "$uc_gen" "$uc_loaded" &&
  uc_call uc_side_install "$uc_target" &&
  uc_call uc_side_verify "$uc_target" &&
  uc_each "$uc_active" uc_side_verify &&
  uc_call uc_engine_ready "$uc_gen" "$uc_loaded" &&
  uc_call uc_side_release "$uc_target" &&
  uc_finish "$((uc_active | bit))" || { uc_fail; exit 1; }
 echo UC_STARTED
)

uc_stop()(
 [ "$#" -eq 1 ] || { echo UC_INVALID; exit 2; }
 uc_target=$1; bit=$(uc_bit "$uc_target") || { echo UC_INVALID; exit 2; }
 uc_enter || exit $?
 if [ "$((uc_active & bit))" -eq 0 ]; then
  uc_call uc_side_absent "$uc_target" || { echo UC_STATE_OR_LOCK_UNKNOWN; exit 5; }
  echo UC_ALREADY_STOPPED; exit 0
 fi
 remaining=$((uc_active & (3 ^ bit)))
 uc_pending stop "$uc_target" || { echo UC_STATE_OR_LOCK_UNKNOWN; exit 5; }
 uc_call uc_side_hold "$uc_target" &&
  uc_call uc_side_remove "$uc_target" &&
  uc_call uc_side_absent "$uc_target" || { uc_fail; exit 1; }
 if [ "$remaining" -ne 0 ]; then
  uc_call uc_engine_ready "$uc_gen" "$uc_loaded" &&
   uc_each "$remaining" uc_side_verify || { uc_fail; exit 1; }
 else
  uc_call uc_engine_stop "$uc_gen" &&
   uc_call uc_engine_idle || { uc_fail; exit 1; }
 fi
 # Explicit manual stop restores the stopped side's own pre-existing policy.
 # Never release the other side's guard or remove its capture.
 uc_call uc_side_release "$uc_target" &&
  uc_finish "$remaining" || { uc_fail; exit 1; }
 echo UC_STOPPED
)

# Explicit rollback of a journal, not a background recovery loop.
# Restore the previously active mask with the same generation. If the core
# disappeared, only start after positive absence and immutable-plan validation.
uc_rollback()(
 uc_call uc_lock_held && uc_state_load || { echo UC_STATE_OR_LOCK_UNKNOWN; exit 5; }
 [ "$uc_phase" = pending ] || { echo UC_NO_PENDING; exit 0; }
 uc_target=$uc_side
 if [ "$uc_action" = start ]; then
  uc_call uc_side_hold "$uc_target" &&
   uc_call uc_side_remove "$uc_target" &&
   uc_call uc_side_absent "$uc_target" || { uc_fail; exit 1; }
 fi
 if [ "$uc_active" -eq 0 ]; then
  uc_call uc_engine_stop "$uc_gen" && uc_call uc_engine_idle &&
   uc_call uc_side_release "$uc_target" && uc_finish 0 || { uc_fail; exit 1; }
  echo UC_ROLLED_BACK; exit 0
 fi
 # If the prior side is known good, do not disturb it when rolling back
 # a failed attempt to add a second side.
 if [ "$uc_action" = start ] && uc_ready; then
  uc_call uc_side_release "$uc_target" &&
   uc_finish "$uc_active" || { uc_fail; exit 1; }
  echo UC_ROLLED_BACK; exit 0
 fi
 uc_each "$uc_active" uc_side_hold || { echo UC_GUARD_UNKNOWN; exit 1; }
 if ! uc_call uc_engine_ready "$uc_gen" "$uc_loaded"; then
  uc_call uc_engine_idle && uc_call uc_plan_check "$uc_gen" "$uc_loaded" &&
   uc_call uc_engine_start "$uc_gen" "$uc_loaded" &&
   uc_call uc_engine_ready "$uc_gen" "$uc_loaded" || { uc_fail; exit 1; }
 fi
 # All old sides remain guarded until their captures and core are verified.
 uc_each "$uc_active" uc_side_install &&
  uc_ready || { uc_fail; exit 1; }
 if [ "$uc_action" = start ]; then
  uc_call uc_side_release "$uc_target" || { uc_fail; exit 1; }
 fi
 uc_each "$uc_active" uc_side_release &&
  uc_finish "$uc_active" || {
   uc_each "$uc_active" uc_side_hold || :
   uc_fail; exit 1;
  }
 echo UC_ROLLED_BACK
)
