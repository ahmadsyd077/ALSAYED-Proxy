package com.alsayed.proxy;

/** Only the validated SOCKS5 link subset may be encoded into tunnel configuration. */
final class TunnelConfig {
    static final String ADDRESS = "198.18.0.1";
    static final String DNS = "8.8.8.8";
    static final int MTU = 1400;

    static String render(ProfileLink p) {
        if (p == null || p.username.length() > 255 || p.password.length() > 255)
            throw new IllegalArgumentException("Invalid SOCKS5 profile");
        String auth = p.username.isEmpty() ? "" :
                "  username: '" + p.username + "'\n  password: '" + p.password + "'\n";
        return "tunnel:\n  mtu: " + MTU + "\n  ipv4: " + ADDRESS +
                "\nsocks5:\n  address: '" + p.host + "'\n  port: " + p.port +
                "\n  udp: 'udp'\n" + auth + "misc:\n  log-level: error\n  connect-timeout: 10000\n";
    }
}
