package com.alsayed.proxy;

/** Only the validated SOCKS5 link subset may be encoded into tunnel configuration. */
final class TunnelConfig {
    static final String ADDRESS = "198.18.0.1";
    static final String DNS = "8.8.8.8";
    static final int MTU = 1400;

    static String render(ProfileLink p) { return render(p, MTU, 10000); }

    static String render(ProfileLink p, int mtu, int timeout) {
        if (mtu < 1280 || mtu > 1500 || timeout < 3000 || timeout > 30000)
            throw new IllegalArgumentException("Invalid VPN options");
        if (p == null || p.username.length() > 255 || p.password.length() > 255)
            throw new IllegalArgumentException("Invalid SOCKS5 profile");
        String auth = p.username.isEmpty() ? "" :
                "  username: '" + p.username + "'\n  password: '" + p.password + "'\n";
        return "tunnel:\n  mtu: " + mtu + "\n  ipv4: " + ADDRESS +
                "\nsocks5:\n  address: '" + p.host + "'\n  port: " + p.port +
                "\n  udp: 'udp'\n" + auth + "misc:\n  log-level: error\n  connect-timeout: " + timeout + "\n";
    }
}
