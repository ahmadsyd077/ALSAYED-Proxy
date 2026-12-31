package com.alsayed.proxy;

import java.util.LinkedHashMap;
import java.util.Map;

/** Accept only complete, allowlisted compatibility reports, not raw su output. */
public final class CompatibilityReport {
    enum Status { OK, FAIL, UNKNOWN }
    enum Bootstrap { READY, DOWNLOAD, UNKNOWN }
    enum Engine { FOUND, MISSING, UNKNOWN }

    static final String[] CHECKS = {"ROOT", "PLATFORM", "NF4", "NF6", "TPROXY", "TOOLS", "ROUTING", "IDLE"};
    private static final String[] REQUIRED = {"ROOT", "PLATFORM", "NF4", "NF6", "TPROXY", "TOOLS", "IDLE"};
    private final Map<String, Status> checks;
    final boolean complete;
    final String abi;
    final Bootstrap bootstrap;
    final Engine engine;

    private CompatibilityReport(boolean complete, Map<String, Status> checks, String abi, Bootstrap bootstrap, Engine engine) {
        this.complete = complete;
        this.checks = checks;
        this.abi = abi;
        this.bootstrap = bootstrap;
        this.engine = engine;
    }

    static CompatibilityReport unknown() {
        Map<String, Status> checks = new LinkedHashMap<>();
        for (String key : CHECKS) checks.put(key, Status.UNKNOWN);
        return new CompatibilityReport(false, checks, "UNKNOWN", Bootstrap.UNKNOWN, Engine.UNKNOWN);
    }

    Status status(String key) {
        Status value = checks.get(key);
        return value == null ? Status.UNKNOWN : value;
    }

    boolean canInstall() {
        if (!complete || bootstrap == Bootstrap.UNKNOWN || abi.equals("UNKNOWN")) return false;
        for (String key : REQUIRED) if (status(key) != Status.OK) return false;
        return true;
    }

    boolean hasBlocker() {
        for (String key : REQUIRED) if (status(key) == Status.FAIL) return true;
        return false;
    }

    private static boolean validAbi(String abi) {
        return "arm64-v8a".equals(abi) || "armeabi-v7a".equals(abi)
                || "x86_64".equals(abi) || "x86".equals(abi) || "UNKNOWN".equals(abi);
    }

    static CompatibilityReport parse(boolean ok, String output) {
        if (!ok || output == null) return unknown();
        Map<String, Status> checks = new LinkedHashMap<>();
        boolean begun = false, ended = false;
        String abi = null;
        Bootstrap bootstrap = null;
        Engine engine = null;
        try {
            for (String line : output.split("\\r?\\n")) {
                if (!line.startsWith("COMPAT|")) continue;
                String[] fields = line.split("\\|", -1);
                if (fields.length != 3 || ended) return unknown();
                String key = fields[1], value = fields[2];
                if (!begun) {
                    if (!key.equals("BEGIN") || !value.equals("1")) return unknown();
                    begun = true;
                    continue;
                }
                switch (key) {
                    case "END":
                        if (!value.equals("1")) return unknown();
                        ended = true;
                        break;
                    case "ABI":
                        if (abi != null || !validAbi(value)) return unknown();
                        abi = value; break;
                    case "BOOTSTRAP":
                        if (bootstrap != null) return unknown();
                        bootstrap = Bootstrap.valueOf(value); break;
                    case "ENGINE":
                        if (engine != null) return unknown();
                        engine = Engine.valueOf(value); break;
                    case "ROOT": case "PLATFORM": case "NF4": case "NF6":
                    case "TPROXY": case "TOOLS": case "ROUTING": case "IDLE":
                        if (checks.containsKey(key)) return unknown();
                        checks.put(key, Status.valueOf(value)); break;
                    default: return unknown();
                }
            }
        } catch (IllegalArgumentException invalid) { return unknown(); }
        if (!ended || checks.size() != CHECKS.length || abi == null || bootstrap == null || engine == null)
            return unknown();
        if (checks.get("ROOT") != Status.OK) {
            for (String key : CHECKS) if (!key.equals("ROOT") && checks.get(key) != Status.UNKNOWN) return unknown();
            if (engine != Engine.UNKNOWN) return unknown();
        }
        if (checks.get("PLATFORM") == Status.OK) {
            if (abi.equals("UNKNOWN") || bootstrap == Bootstrap.UNKNOWN) return unknown();
        } else if (!abi.equals("UNKNOWN") || bootstrap != Bootstrap.UNKNOWN) return unknown();
        return new CompatibilityReport(true, checks, abi, bootstrap, engine);
    }

    // No arbitrary command output, device identifiers, addresses, or credentials.
    String reportText() {
        StringBuilder out = new StringBuilder("COMPAT-003\n");
        out.append("complete=").append(complete).append('\n');
        for (String key : CHECKS) out.append(key).append('=').append(status(key)).append('\n');
        out.append("ABI=").append(abi).append('\n');
        out.append("BOOTSTRAP=").append(bootstrap).append('\n');
        out.append("ENGINE=").append(engine).append('\n');
        return out.toString();
    }
}
