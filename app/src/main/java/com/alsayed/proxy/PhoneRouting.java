package com.alsayed.proxy;

import java.util.*;

/** Policy conversion only. Injection keys include the Android user, VPN keys are package names. */
final class PhoneRouting {
    final String mode;
    final SortedSet<String> packages = new TreeSet<>();

    PhoneRouting(String mode, Collection<String> names, String self) {
        if (!Arrays.asList("all", "only", "exclude").contains(mode)) throw new IllegalArgumentException();
        this.mode = mode;
        if (!mode.equals("all")) for (String name : names) {
            if (!name.matches("[a-zA-Z0-9_.]{1,255}")) throw new IllegalArgumentException();
            if (!name.equals(self)) packages.add(name);
        }
    }

    static PhoneRouting fromKeys(String mode, Collection<String> keys, int user, String self) {
        Set<String> names = new HashSet<>();
        for (String key : keys) if (key.startsWith(user + "|")) names.add(key.substring(key.indexOf('|') + 1));
        return new PhoneRouting(mode, names, self);
    }

    // Never combine addAllowedApplication with addDisallowedApplication.
    // An empty allowlist would otherwise turn into a full-device VPN.
    Set<String> vpnPackages(Set<String> installed, String self) {
        Set<String> result = new TreeSet<>(packages);
        result.retainAll(installed);
        result.remove(self);
        if (mode.equals("only")) {
            if (result.isEmpty()) throw new IllegalStateException("Empty VPN allowlist");
        } else result.add(self);
        return result;
    }

    String injectionRequest(RoutingList root, int user, String self) {
        StringBuilder out = new StringBuilder(mode).append('\n');
        if (mode.equals("all")) return out.toString();
        Set<String> keys = new TreeSet<>();
        for (String key : root.selection(mode)) {
            if (!key.startsWith(user + "|") || key.equals(user + "|" + self)) keys.add(key);
        }
        if (mode.equals("only") && packages.isEmpty()) throw new IllegalStateException("Empty selection");
        for (String pkg : packages) keys.add(user + "|" + pkg);
        for (String key : keys) out.append(key).append('\n');
        return out.toString();
    }

    static String wifiPrefix(String addr, int length) {
        if (length < 8 || length > 30 || !addr.matches("[0-9]+(\\.[0-9]+){3}")) return null;
        String[] parts = addr.split("\\.");
        int a = Integer.parseInt(parts[0]), b = Integer.parseInt(parts[1]);
        if (a==10 || (a==172 && b>=16 && b<=31 && length>=12)
                || (a==192 && b==168 && length>=16)) return addr + "/" + length;
        return null;
    }
}
