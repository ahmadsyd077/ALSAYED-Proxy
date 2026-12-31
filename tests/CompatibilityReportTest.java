package com.alsayed.proxy;

public final class CompatibilityReportTest {
    private static final String READY = "COMPAT|BEGIN|1\n"
        + "COMPAT|ROOT|OK\nCOMPAT|PLATFORM|OK\nCOMPAT|ABI|arm64-v8a\n"
        + "COMPAT|NF4|OK\nCOMPAT|NF6|OK\nCOMPAT|TPROXY|OK\nCOMPAT|TOOLS|OK\n"
        + "COMPAT|ROUTING|OK\nCOMPAT|IDLE|OK\nCOMPAT|BOOTSTRAP|READY\n"
        + "COMPAT|ENGINE|FOUND\nCOMPAT|END|1\n";
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Compatibility fixture failed");
    }
    private static CompatibilityReport parse(String value) {
        return CompatibilityReport.parse(true, value);
    }
    private static void invalid(String value) {
        CompatibilityReport result = parse(value);
        check(!result.complete && !result.canInstall());
        check(result.status("ROOT") == CompatibilityReport.Status.UNKNOWN);
    }
    public static void main(String[] args) {
        CompatibilityReport r = parse("unrelated warning\n" + READY + "private.example:1234\n");
        check(r.complete && r.canInstall() && !r.hasBlocker());
        check(r.abi.equals("arm64-v8a") && r.engine == CompatibilityReport.Engine.FOUND);
        check(!r.reportText().contains("private.example"));
        check(parse(READY.replace("BOOTSTRAP|READY", "BOOTSTRAP|DOWNLOAD").replace("ENGINE|FOUND", "ENGINE|MISSING")).canInstall());
        check(parse(READY.replace("ROUTING|OK", "ROUTING|UNKNOWN")).canInstall());
        for (String key : new String[]{"NF4", "NF6", "TPROXY", "TOOLS", "IDLE"}) {
            CompatibilityReport blocked = parse(READY.replace(key + "|OK", key + "|FAIL"));
            check(blocked.complete && blocked.hasBlocker() && !blocked.canInstall());
            CompatibilityReport unknown = parse(READY.replace(key + "|OK", key + "|UNKNOWN"));
            check(unknown.complete && !unknown.hasBlocker() && !unknown.canInstall());
        }
        CompatibilityReport unsupported = parse(READY.replace("PLATFORM|OK", "PLATFORM|FAIL")
            .replace("ABI|arm64-v8a", "ABI|UNKNOWN").replace("BOOTSTRAP|READY", "BOOTSTRAP|UNKNOWN"));
        check(unsupported.complete && unsupported.hasBlocker() && !unsupported.canInstall());
        String denied = "COMPAT|BEGIN|1\nCOMPAT|ROOT|FAIL\nCOMPAT|PLATFORM|UNKNOWN\nCOMPAT|ABI|UNKNOWN\n"
            + "COMPAT|NF4|UNKNOWN\nCOMPAT|NF6|UNKNOWN\nCOMPAT|TPROXY|UNKNOWN\nCOMPAT|TOOLS|UNKNOWN\n"
            + "COMPAT|ROUTING|UNKNOWN\nCOMPAT|IDLE|UNKNOWN\nCOMPAT|BOOTSTRAP|UNKNOWN\n"
            + "COMPAT|ENGINE|UNKNOWN\nCOMPAT|END|1\n";
        check(parse(denied).complete && parse(denied).hasBlocker() && !parse(denied).canInstall());
        check(!CompatibilityReport.parse(false, READY).complete);
        invalid(READY.replace("COMPAT|END|1\n", ""));
        invalid(READY.replace("COMPAT|NF6|OK\n", ""));
        invalid(READY.replace("COMPAT|ROOT|OK", "COMPAT|ROOT|OK\nCOMPAT|ROOT|FAIL"));
        invalid(READY.replace("ABI|arm64-v8a", "ABI|riscv64"));
        invalid(READY.replace("ROOT|OK", "ROOT|FAIL"));
        invalid(READY.replace("BOOTSTRAP|READY", "BOOTSTRAP|UNKNOWN"));
        invalid(READY + "COMPAT|ROOT|OK\n");
        invalid(READY.replace("ENGINE|FOUND", "ENGINE|private.example:1234"));
        invalid(READY.replace("TPROXY|OK", "TPROXY|OK|extra"));
        invalid("root denied without a report");
        System.out.println("Compatibility parser fixtures: PASS");
    }
}
