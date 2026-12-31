package com.alsayed.proxy;

import java.util.HashSet;
import java.util.Set;

/** A failed or incomplete root read must not look like a confirmed disconnect. */
public final class RootStatus {
    public final boolean known;
    public final boolean installed;
    public final boolean connected;

    private RootStatus(boolean known, boolean installed, boolean connected) {
        this.known = known;
        this.installed = installed;
        this.connected = connected;
    }

    public static RootStatus initial() {
        return new RootStatus(false, false, false);
    }

    public static RootStatus observe(RootStatus previous, boolean ok, String output) {
        Set<String> lines = new HashSet<>();
        for (String line : output.split("\\r?\\n")) lines.add(line.trim());

        // CoreClient deliberately exits nonzero with this marker. If a route
        // was previously active, a missing tool is not proof it was removed.
        if (!ok && output.trim().equals("CORE_MISSING") && !previous.connected) {
            return new RootStatus(true, false, false);
        }
        if (ok && !lines.contains("CORE_MISSING")) {
            boolean active = lines.contains("ACTIVE");
            boolean inactive = lines.contains("INACTIVE");
            int engineStates = (lines.contains("ENGINE_RUNNING") ? 1 : 0)
                    + (lines.contains("ENGINE_STOPPED") ? 1 : 0)
                    + (lines.contains("PID_INVALID") ? 1 : 0);
            boolean routingPresent = lines.contains("ROUTING_PRESENT");
            boolean routingUnverified = lines.contains("ROUTING_UNVERIFIED");
            if (active != inactive && engineStates == 1 && routingPresent != routingUnverified) {
                return new RootStatus(true, true, active || lines.contains("TRANSITION"));
            }
        }
        return new RootStatus(false, previous.installed, previous.connected);
    }
}
