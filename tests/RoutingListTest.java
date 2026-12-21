package com.alsayed.proxy;

public class RoutingListTest {
    public static void main(String[] args) {
        StringBuilder inventory = new StringBuilder("MODE|only\nSELECT|only|10|app1\nSELECT|exclude|0|app1\n");
        for (int i=0; i<310; i++) inventory.append("APP|0|app").append(i).append('\n');
        inventory.append("APP|10|app1\nAPP|0|app1\n");
        RoutingList state = new RoutingList(inventory + "END_APPS\n");
        assert state.apps.size()==311;
        assert state.mode.equals("only");
        assert state.request("all",state.only).equals("all\n");
        assert state.request("exclude",state.exclude).equals("exclude\n0|app1\n");
        assert state.request("only",state.only).equals("only\n10|app1\n");
        try { new RoutingList(inventory.toString()); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}
        System.out.println("PASS: large inventory, duplicates, multi-user selection, modes and partial reads");
    }
}
