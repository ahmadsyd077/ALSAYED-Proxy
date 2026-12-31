package com.alsayed.proxy;

public class ReconnectPolicyTest {
    public static void main(String[] args) {
        ReconnectPolicy.ValidationWatch validation = new ReconnectPolicy.ValidationWatch();
        assert !validation.changed(false);
        assert !validation.changed(false);
        assert validation.changed(true);
        assert !validation.changed(true);
        assert validation.changed(false);
        assert !validation.changed(false);
        validation.clear();
        assert !validation.changed(true); // First report on a different Network.
        assert !validation.changed(true);
        ReconnectPolicy p = new ReconnectPolicy();
        assert p.mode() == null;
        p.recordFailure("1:2");
        assert p.fallbackArgument().equals("observe");
        p.recordFailure("2:3");
        assert p.fallbackArgument().equals("observe");
        p.recordFailure("2:3");
        assert p.fallbackArgument().equals("2:3");
        p.recordFailure(null);
        assert p.fallbackArgument().equals("observe");
        p.recordFailure("3:0");
        p.recordFailure("3:0");
        p.reset(false);
        assert p.fallbackArgument().equals("observe");
        p.accept("OFF", 0.5);
        assert p.accept("DEAD", 0.5) == -1;
        p.reset(false);
        assert p.mode().equals("offline");
        assert p.accept("WAIT", .5) == 120000;
        p.reset(true);
        assert p.mode().equals("check");
        for (int n : new int[]{2, 5, 10, 20, 40, 60, 60}) {
            assert p.accept("RETRY", .5) == n * 1000;
            assert p.mode().equals("check");
        }
        assert p.state() == ReconnectPolicy.State.FAILED;
        assert p.accept("OK", .5) == 180000;
        assert p.state() == ReconnectPolicy.State.ONLINE;
        assert p.accept("DEAD", 0) == 1800;
        assert p.mode().equals("recover");
        // On a validation edge, reset checks the route again instead of
        // carrying a previous DEAD decision across the network change.
        p.reset(true);
        assert p.mode().equals("check");
        assert p.fallbackArgument().equals("observe");
        assert p.accept("UNSAFE", .5) == 60000;
        assert p.mode().equals("check");
        p.reset(true);
        assert p.accept("BUSY", 1) == 2200;
        assert p.accept("DEAD", .5) == 5000;
        p.reset(false);
        assert p.mode().equals("offline");
        assert p.accept("OFF", .5) == -1 && p.mode()==null;
        p.reset(true);
        assert p.accept("CANCELLED", .5) == -1;
        assert p.accept("OK", .5) == -1 && p.mode()==null;
        p.reset(true);
        p.accept("DEAD", .5, true);
        assert p.mode(false).equals("observe");
        assert p.accept("DEAD", .5, false) == 180000;
        assert p.state() == ReconnectPolicy.State.FAILED;
        assert p.mode(false).equals("observe");
        assert p.accept("OK", .5, false) == 180000;
        assert p.state() == ReconnectPolicy.State.ONLINE;
        assert p.accept("OFF", .5, false) == -1 && p.mode(false) == null;
        System.out.println("PASS: disabled, offline, recovery, jitter, limits, manual stop and cancellation");
    }
}
