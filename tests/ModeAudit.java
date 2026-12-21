package com.alsayed.proxy;

import java.nio.file.*;
import java.util.*;

public final class ModeAudit {
    static final String SELF="com.alsayed.proxy";
    static final String A="aaaaaaaaaaaaaaaaaaaaaaaa";
    static final String B="bbbbbbbbbbbbbbbbbbbbbbbb";
    static final String X="Alpha|192.0.2.1:1080", Y="Beta|192.0.2.2:1080", Z="Gamma|192.0.2.3:1080";
    static void result(boolean ok,String label) {
        System.out.println((ok?"AUDIT OK: ":"AUDIT CONFLICT: ")+label);
    }
    static ProfileMerge snapshot(String row) {
        return new ProfileMerge("SHARED_V1\nROW|"+A+"|tcp|"+row+"\nEND_SHARED\n");
    }
    public static void main(String[] args) throws Exception {
        for(String fixture:args) {
            boolean ok=false;
            try {
                ProfileMerge rows=new ProfileMerge(Files.readString(Path.of(fixture)));
                ok=rows.records.size()==2 && rows.list().lines().count()==2;
            } catch(IllegalArgumentException expected) {}
            result(ok,"bridge to VPN, two profiles, "+Path.of(fixture).getFileName());
        }
        ProfileMerge conflict=snapshot(Z);
        conflict.merge(Map.of(A,Y),Set.of(A),Map.of(A,X));
        String alternate=conflict.aliases.get(A);
        assert alternate!=null && conflict.records.size()==2;
        // Replay an interrupted sync after root applied the writes but the local
        // encrypted catalogue did not record the acknowledgement.
        ProfileMerge retry=new ProfileMerge("SHARED_V1\nROW|"+A+"|tcp|"+Z+"\nROW|"+alternate+"|both|"+Y+"\nEND_SHARED\n");
        retry.merge(Map.of(A,Y),Set.of(A),Map.of(A,X));
        result(retry.records.size()==2 && retry.writes.length()==0,"concurrent web + VPN edit followed by interrupted sync retry");
        int cases=0;
        for(int user:new int[]{0,10,11,999}) for(String mode:List.of("only","exclude","all"))
            for(int mask=0;mask<8;mask++) {
                StringBuilder data=new StringBuilder("MODE|"+mode+"\n");
                Set<String> installed=new HashSet<>(Set.of(SELF,"app.a","app.b","app.c"));
                Set<String> selected=new TreeSet<>();
                for(int i=0;i<3;i++) if((mask & (1<<i))!=0) selected.add("app."+(char)('a'+i));
                if(!mode.equals("all")) {
                    for(String name:selected) data.append("SELECT|"+mode+"|"+user+"|"+name+"\n");
                    data.append("SELECT|"+mode+"|42|work.hidden\n");
                }
                RoutingList root=new RoutingList(data+"END_APPS\n");
                PhoneRouting phone=PhoneRouting.fromKeys(mode,root.selection(mode),user,SELF);
                if(mode.equals("only") && mask==0) {
                    try {phone.vpnPackages(installed,SELF); throw new AssertionError("empty allow list");}
                    catch(IllegalStateException expected) {}
                } else {
                    Set<String> expected=new TreeSet<>();
                    if(!mode.equals("all")) expected.addAll(selected);
                    if(!mode.equals("only")) expected.add(SELF);
                    assert phone.vpnPackages(installed,SELF).equals(expected);
                    String out=phone.injectionRequest(root,user,SELF);
                    assert out.startsWith(mode+"\n");
                    if(!mode.equals("all")) {
                        assert out.contains("42|work.hidden\n");
                        for(String name:selected) assert out.contains(user+"|"+name+"\n");
                    } else assert out.equals("all\n");
                }
                cases++;
            }
        System.out.println("AUDIT OK: "+cases+" routing and Android user combinations");
        int options=0;
        for(int mtu:new int[]{1279,1280,1400,1500,1501}) for(int timeout:new int[]{2999,3000,10000,30000,30001}) {
            boolean ok=false;
            try {
                String config=TunnelConfig.render(ProfileLink.parse("socks5://192.0.2.1:1080"),mtu,timeout);
                ok=config.contains("mtu: "+mtu+"\n") && config.contains("connect-timeout: "+timeout+"\n");
            } catch(IllegalArgumentException e) {}
            assert ok==(mtu>=1280 && mtu<=1500 && timeout>=3000 && timeout<=30000);
            options++;
        }
        System.out.println("AUDIT OK: "+options+" MTU and timeout boundary pairs");
    }
}
