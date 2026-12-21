package com.alsayed.proxy;

import java.util.*;

public final class PhoneRoutingTest {
    public static void main(String[] args) {
        String self="com.alsayed.proxy";
        Set<String> installed=Set.of("app.one","app.two",self);
        PhoneRouting all=new PhoneRouting("all",installed,self);
        assert all.vpnPackages(installed,self).equals(Set.of(self));
        PhoneRouting bypass=new PhoneRouting("exclude",Set.of("app.one","missing"),self);
        assert bypass.vpnPackages(installed,self).equals(Set.of(self,"app.one"));
        PhoneRouting only=PhoneRouting.fromKeys("only",Set.of("0|app.two","10|app.one","0|"+self),0,self);
        assert only.vpnPackages(installed,self).equals(Set.of("app.two"));
        for (Set<String> invalid : List.of(Collections.<String>emptySet(), Set.of("missing"), Set.of(self))) {
            try {
                new PhoneRouting("only",invalid,self).vpnPackages(installed,self);
                throw new AssertionError("invalid allowlist");
            } catch (IllegalStateException expected) {}
        }
        RoutingList root=new RoutingList("MODE|exclude\nSELECT|only|0|app.one\nSELECT|only|10|app.work\nSELECT|exclude|999|cloned.app\nEND_APPS\n");
        assert only.injectionRequest(root,0,self).equals("only\n0|app.two\n10|app.work\n");
        assert all.injectionRequest(root,0,self).equals("all\n");
        assert bypass.injectionRequest(root,0,self).contains("999|cloned.app\n");
        assert PhoneRouting.wifiPrefix("192.168.1.0",24)!=null;
        assert PhoneRouting.wifiPrefix("172.16.0.0",12)!=null;
        assert PhoneRouting.wifiPrefix("172.16.0.0",8)==null;
        assert PhoneRouting.wifiPrefix("8.8.8.0",24)==null;
        assert PhoneRouting.wifiPrefix("0.0.0.0",0)==null;
        assert PhoneRouting.wifiPrefix("10.0.0.0",8)!=null;
        System.out.println("PASS: VPN modes, self exclusion, missing apps, Android user isolation and private LANs");
    }
}