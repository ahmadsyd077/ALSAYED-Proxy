package com.alsayed.proxy;

import java.util.*;

/** Compare the last encrypted phone copy with a complete root snapshot.
 * Values contain credentials. Never log this object, snapshots or write plans. */
final class ProfileMerge {
    final Map<String,String> records = new TreeMap<>();
    final Map<String,String> modes = new HashMap<>();
    final Set<String> bound = new HashSet<>();
    final Map<String,String> aliases = new HashMap<>();
    final StringBuilder writes = new StringBuilder();
    boolean restoredDelete;
    boolean fresh;

    private static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Incomplete profile sync");
    }
    private static boolean valid(String id) { return id.matches("[0-9a-f]{24}"); }

    static String link(String row) {
        int pos = row.indexOf('|');
        require(pos > 0 && row.indexOf('|',pos+1)<0);
        String link = ProfileLink.fromBridge(row.substring(0,pos)+"\n"+row.substring(pos+1)+"\nEND_PROFILE\n");
        require(link != null);
        return link;
    }

    ProfileMerge(String snapshot) {
        String[] lines = snapshot.split("\n",-1);
        require(lines.length >= 3 && lines[0].equals("SHARED_V1") &&
                lines[lines.length-2].equals("END_SHARED") && lines[lines.length-1].isEmpty());
        for (int i=1;i<lines.length-2;i++) {
            if (lines[i].equals("FRESH")) { fresh=true; continue; }
            String[] fields = lines[i].split("\\|",-1);
            require(fields.length >= 2 && valid(fields[1]));
            String id = fields[1];
            if (fields[0].equals("BOUND") && fields.length==2) { bound.add(id); continue; }
            require(fields.length==5 && fields[0].equals("ROW") && !records.containsKey(id)
                    && fields[2].matches("both|tcp|udp|uot"));
            String row = fields[3]+"|"+fields[4];
            link(row);
            records.put(id,row);
            modes.put(id,fields[2]);
        }
    }

    private final Set<String> reserved = new HashSet<>();

    private void add(String id, String row) {
        link(row);
        if (records.containsKey(id)) {
            if (row.equals(records.get(id))) return;
            // A retry after a successful root write must find the same copy.
            // The seed contains only the original opaque ID and an ordinal.
            String alternate;
            for (int n=0;;n++) {
                String seed="alsayed-conflict:"+id+":"+n;
                alternate=UUID.nameUUIDFromBytes(seed.getBytes(java.nio.charset.StandardCharsets.US_ASCII))
                        .toString().replace("-","").substring(0,24);
                if (reserved.contains(alternate)) continue;
                if (!records.containsKey(alternate)) break;
                if (row.equals(records.get(alternate)) && "both".equals(modes.get(alternate))) {
                    aliases.put(id,alternate);
                    return;
                }
            }
            aliases.put(id,alternate);
            id=alternate;
        }
        writes.append("NEW|").append(id).append('|').append(row).append('\n');
        records.put(id,row);
        modes.put(id,"both");
    }

    void merge(Map<String,String> local, Set<String> linked, Map<String,String> before) {
        reserved.addAll(local.keySet());
        reserved.addAll(linked);
        // Root edits and web-panel edits win for untouched entries. Only explicit
        // VPN tombstones can remove a root file. Never infer deletion from absence.
        for (Map.Entry<String,String> e : before.entrySet()) {
            String id=e.getKey(), old=e.getValue(), current=records.get(id), next=local.get(id);
            require(valid(id) && linked.contains(id));
            link(old);
            if (Objects.equals(next,current)) continue; // retry after a completed write
            if (next == null) {
                if (bound.contains(id) || !old.equals(current)) { restoredDelete=true; continue; }
                writes.append("DEL|").append(id).append('|').append(old).append('\n');
                records.remove(id);
                modes.remove(id);
            } else if (old.equals(current)) {
                link(next);
                writes.append("EDIT|").append(id).append('|').append(old).append('|').append(next).append('\n');
                records.put(id,next);
            } else {
                // Both sides edited independently. Keep the root ID for tether rules.
                add(id,next);
            }
        }
        // Pair equivalent legacy records one to one. Never collapse duplicates
        // which already coexist within one list or compare by IP alone.
        Set<String> available = new TreeSet<>(records.keySet());
        available.removeAll(linked);
        available.removeAll(aliases.values());
        available.removeAll(local.keySet());
        for (Map.Entry<String,String> e : local.entrySet()) {
            String id=e.getKey(), row=e.getValue();
            require(valid(id));
            if (linked.contains(id)) {
                if (fresh && !records.containsKey(id) && !before.containsKey(id)) add(id,row);
                continue;
            }
            if (row.equals(records.get(id))) continue;
            String same=null;
            for (String key: available) if (row.equals(records.get(key))) { same=key; break; }
            if (same!=null) {
                available.remove(same);
                aliases.put(id,same);
            } else add(id,row);
        }
    }

    String list() {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String,String> e: records.entrySet()) {
            String id=e.getKey();
            ProfileLink p=ProfileLink.parse(link(e.getValue()));
            require(p != null);
            out.append(id).append('|').append(p.name).append('|').append(p.host).append(':')
                    .append(p.port).append('|').append(modes.get(id)).append('\n');
        }
        return out.toString();
    }
}
