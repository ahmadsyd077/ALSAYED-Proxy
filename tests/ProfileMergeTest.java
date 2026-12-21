package com.alsayed.proxy;

import java.util.*;

public final class ProfileMergeTest {
    static final String a="aaaaaaaaaaaaaaaaaaaaaaaa", b="bbbbbbbbbbbbbbbbbbbbbbbb";
    static final String c="cccccccccccccccccccccccc", d="dddddddddddddddddddddddd";
    static final String x="NJ|192.0.2.1:1080:user:pass:one", y=x+"2", z="LA|192.0.2.2:1081";
    static final String start="SHARED_V1\n", end="END_SHARED\n";
    static String row(String id,String value){return "ROW|"+id+"|uot|"+value+"\n";}
    static ProfileMerge read(String data) {return new ProfileMerge(start+data+end);}
    public static void main(String[] args){
        ProfileMerge m=read("FRESH\n"+row(a,x)+"BOUND|"+a+"\n");
        m.merge(Map.of(b,x,c,y,d,z),Set.of(),Map.of());
        assert m.aliases.get(b).equals(a);
        assert m.bound.contains(a);
        assert m.records.size()==3 && m.records.get(c).equals(y);
        assert !m.list().contains("pass") && m.list().contains("1080|uot");
        assert !m.writes.toString().contains("NEW|"+b);
        ProfileMerge edit=read(row(a,x));
        edit.merge(Map.of(a,y),Set.of(a),Map.of(a,x));
        assert edit.writes.toString().equals("EDIT|"+a+"|"+x+"|"+y+"\n");
        assert edit.records.get(a).equals(y) && edit.modes.get(a).equals("uot");
        ProfileMerge retry=read(row(a,y));
        retry.merge(Map.of(a,y),Set.of(a),Map.of(a,x));
        assert retry.writes.length()==0;
        ProfileMerge del=read(row(a,x));
        del.merge(Map.of(),Set.of(a),Map.of(a,x));
        assert del.records.isEmpty() && del.writes.toString().equals("DEL|"+a+"|"+x+"\n");
        ProfileMerge assigned=read(row(a,x)+"BOUND|"+a+"\n");
        assigned.merge(Map.of(),Set.of(a),Map.of(a,x));
        assert assigned.restoredDelete && assigned.writes.length()==0;
        ProfileMerge web=read(row(a,z));
        web.merge(Map.of(a,y),Set.of(a),Map.of(a,x));
        assert web.records.get(a).equals(z) && web.records.get(web.aliases.get(a)).equals(y);
        String alias=web.aliases.get(a);
        ProfileMerge replay=read(row(a,z)+"ROW|"+alias+"|both|"+y+"\n");
        replay.merge(Map.of(a,y),Set.of(a),Map.of(a,x));
        assert replay.writes.length()==0 && replay.records.size()==2 && alias.equals(replay.aliases.get(a));
        ProfileMerge occupied=read(row(a,z)+"ROW|"+alias+"|both|"+x+"\n");
        occupied.merge(Map.of(a,y),Set.of(a),Map.of(a,x));
        assert occupied.records.size()==3 && occupied.records.get(alias).equals(x);
        assert occupied.records.get(occupied.aliases.get(a)).equals(y);
        System.out.println("PASS: interrupted conflict sync reuses alias and preserves occupied IDs");
        ProfileMerge fromRoot=read(row(a,z));
        fromRoot.merge(Map.of(a,x,b,y),Set.of(a,b),Map.of());
        assert fromRoot.records.equals(Map.of(a,z)) && fromRoot.writes.length()==0;
        ProfileMerge reset=read("FRESH\n");
        reset.merge(Map.of(a,x),Set.of(a),Map.of());
        assert reset.records.get(a).equals(x);
        for(String invalid:new String[]{"",start+row(a,x),start+row(a,x)+row(a,x)+end,start+row(a,"bad")+end}){
            try{new ProfileMerge(invalid);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        System.out.println("PASS: shared selection aliases, distinct credentials, edit/delete, web conflicts, tether protection and retry");
    }
}
