package com.alsayed.proxy;

public class RootStatusTest {
    private static final String ACTIVE = "ACTIVE\nENGINE_RUNNING\nCORE_SESSION=10:20\nROUTING_PRESENT\n";
    private static final String INACTIVE = "INACTIVE\nENGINE_STOPPED\nROUTING_UNVERIFIED\n";

    private static RootStatus check(RootStatus previous, boolean ok, String output,
                                    boolean known, boolean installed, boolean connected) {
        RootStatus result = RootStatus.observe(previous, ok, output);
        assert result.known == known : "Unexpected certainty";
        assert result.installed == installed : "Unexpected installation state";
        assert result.connected == connected : "Unexpected connection state";
        return result;
    }

    public static void main(String[] args) {
        RootStatus initial = RootStatus.initial();
        assert !initial.known && !initial.installed && !initial.connected;
        check(initial, false, "Root command failed", false, false, false);
        check(initial, true, "", false, false, false);
        RootStatus missing = check(initial, false, "CORE_MISSING\n", true, false, false);
        RootStatus idle = check(missing, true, INACTIVE, true, true, false);
        RootStatus live = check(idle, true, ACTIVE, true, true, true);
        RootStatus unknown = check(live, false, "Command timed out.\n", false, true, true);
        unknown = check(unknown, false, INACTIVE, false, true, true);
        unknown = check(unknown, false, "CORE_MISSING\n", false, true, true);
        unknown = check(unknown, true, "INACTIVE\n", false, true, true);
        check(unknown, true, INACTIVE + "ACTIVE\n", false, true, true);
        check(unknown, true, ACTIVE + "ENGINE_STOPPED\n", false, true, true);
        check(unknown, true, ACTIVE + "ROUTING_UNVERIFIED\n", false, true, true);
        live = check(unknown, true, ACTIVE, true, true, true);
        check(live, true, "ACTIVE\nENGINE_STOPPED\nROUTING_UNVERIFIED\n", true, true, true);
        check(idle, true, "INACTIVE\nTRANSITION\nPID_INVALID\nROUTING_UNVERIFIED\n", true, true, true);
        idle = check(live, true, INACTIVE, true, true, false);
        RootStatus idleUnknown = check(idle, false, "Root unavailable", false, true, false);
        check(idleUnknown, true, ACTIVE, true, true, true);
        check(idleUnknown, true, INACTIVE, true, true, false);
        check(idle, false, "CORE_MISSING\n", true, false, false);
        System.out.println("PASS: root status certainty, failed reads, transition, recovery and confirmed disconnect");
    }
}
