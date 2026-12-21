package com.alsayed.proxy;

import java.util.*;

final class RoutingList {
    final Set<String> apps = new LinkedHashSet<>();
    final Set<String> only = new HashSet<>(), exclude = new HashSet<>();
    final Set<String> system = new HashSet<>();
    final String mode;

    boolean visible(String key, Set<String> selected, boolean showSystem, boolean marked) {
        return selected.contains(key) || (!marked && (showSystem || !system.contains(key)));
    }

    RoutingList(String output) {
        String[] lines = output.trim().split("\n");
        if (!lines[lines.length-1].equals("END_APPS")) throw new IllegalArgumentException();
        Set<String> installed = new HashSet<>();
        String current = null;
        for (String line : lines) {
            if (line.matches("[0-9]+\\|[a-zA-Z0-9_.]{1,255}\\|[0-9]+")) {
                int split = line.lastIndexOf('|');
                if (!line.substring(split + 1).equals("0")) installed.add(line.substring(0, split));
            } else if (line.startsWith("MODE|")) {
                if (current != null) throw new IllegalArgumentException();
                current = line.substring(5);
            } else if (line.startsWith("APP|") || line.startsWith("SELECT|")) {
                int offset = line.indexOf('|') + 1;
                Set<String> dest = apps;
                if (line.startsWith("SELECT|")) {
                    if (line.startsWith("SELECT|only|")) dest = only;
                    else if (line.startsWith("SELECT|exclude|")) dest = exclude;
                    else throw new IllegalArgumentException();
                    offset = line.indexOf('|', offset) + 1;
                }
                String key = line.substring(offset);
                if (!key.matches("[0-9]+\\|[a-zA-Z0-9_.]{1,255}")) throw new IllegalArgumentException();
                dest.add(key);
            }
        }
        if (!Arrays.asList("all", "only", "exclude").contains(current)) throw new IllegalArgumentException();
        system.addAll(installed);
        system.removeAll(apps);
        apps.addAll(system);
        mode = current;
    }

    Set<String> selection(String policy) {
        if ("all".equals(policy)) return Collections.emptySet();
        if ("only".equals(policy)) return only;
        if ("exclude".equals(policy)) return exclude;
        throw new IllegalArgumentException();
    }

    String request(String policy, Set<String> keys) {
        if ("all".equals(policy)) return "all\n";
        selection(policy);
        StringBuilder out = new StringBuilder(policy).append('\n');
        for (String key : new TreeSet<>(keys)) {
            if (!apps.contains(key) && !selection(policy).contains(key)) throw new IllegalArgumentException();
            out.append(key).append('\n');
        }
        return out.toString();
    }
}
