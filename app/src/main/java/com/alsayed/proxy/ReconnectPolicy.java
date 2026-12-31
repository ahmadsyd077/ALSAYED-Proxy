package com.alsayed.proxy;

/** Main-thread state for a single opt-in monitoring session. */
final class ReconnectPolicy {
    enum State { OFF, CONNECTING, CHECKING, ONLINE, WAITING, RETRYING, FAILED, UNAVAILABLE }
    /** Remember only the validation bit of the current default Network.
     * The initial callback and repeated, unchanged capabilities are not events. */
    static final class ValidationWatch {
        private Boolean last;
        void clear() { last = null; }
        boolean changed(boolean validated) {
            boolean edge = last != null && last.booleanValue() != validated;
            last = validated;
            return edge;
        }
    }

    private static final int[] BACKOFF = {2, 5, 10, 20, 40, 60};
    private int failures;
    private boolean dead;
    private String failedSession;
    private int consecutive;

    void recordFailure(String key) {
        consecutive = key == null ? 0 : key.equals(failedSession) ? consecutive + 1 : 1;
        failedSession = key;
    }

    String fallbackArgument() {
        return consecutive >= 2 ? failedSession : "observe";
    }
    private State state = State.OFF;

    State state() { return state; }

    void reset(boolean network) {
        recordFailure(null);
        failures = 0;
        dead = false;
        state = network ? State.CHECKING : State.WAITING;
    }

    String mode() {
        if (state == State.OFF) return null;
        if (state == State.WAITING) return "offline";
        return dead ? "recover" : "check";
    }

    // A notification-only session must never request an engine restart or
    // run the reconnect retry loop, even when toggled during a pending retry.
    String mode(boolean reconnect) {
        String next = mode();
        if (reconnect || next == null || next.equals("offline")) return next;
        return "observe";
    }

    long accept(String result, double random, boolean reconnect) {
        if (!reconnect && state != State.OFF && !result.equals("OK") && !result.equals("WAIT")
                && !result.equals("CANCELLED") && !result.equals("OFF")) {
            dead = false;
            failures = 0;
            state = State.FAILED;
            return 180_000;
        }
        return accept(result, random);
    }

    // Only a previously observed missing PID permits a recovery attempt.
    long accept(String result, double random) {
        if (state == State.OFF) return -1;
        dead = false;
        switch (result) {
            case "CANCELLED":
            case "OFF":
                state = State.OFF;
                return -1;
            case "WAIT":
                reset(false);
                return 120_000;
            case "OK":
                failures = 0;
                state = State.ONLINE;
                return 180_000;
            case "DEAD":
                dead = true;
                break;
            case "UNSAFE":
                state = State.FAILED;
                return 60_000;
            default:
                break;
        }
        int seconds = BACKOFF[failures];
        if (failures < BACKOFF.length - 1) failures++;
        state = seconds == 60 ? State.FAILED : State.RETRYING;
        return Math.min(60_000, Math.round(seconds * (900 + 200 * random)));
    }
}
