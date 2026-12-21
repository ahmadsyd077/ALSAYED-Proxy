package com.alsayed.proxy;
public final class TunnelConfigTest {
    public static void main(String[] args) {
        String conf = TunnelConfig.render(ProfileLink.parse("socks5://a:b%3Ac@192.0.2.1:1080#Work"));
        assert conf.contains("  username: 'a'\n  password: 'b:c'\n");
        assert conf.contains("  port: 1080\n  udp: 'udp'\n");
        assert conf.contains("  address: '192.0.2.1'");
        String noAuth = TunnelConfig.render(ProfileLink.parse("socks5://192.0.2.2:8080"));
        assert !noAuth.contains("username") && !noAuth.contains("password");
        for (String bad : new String[]{"socks5://a:%27x@192.0.2.1:80","socks5://a:b%0A@192.0.2.1:80",
                "socks5://a:"+"b".repeat(256)+"@192.0.2.1:80","socks5://invalid:80"}) {
            try { TunnelConfig.render(ProfileLink.parse(bad)); throw new AssertionError(); }
            catch (IllegalArgumentException expected) { }
        }
        System.out.println("PASS: VPN tunnel config, optional credentials and validation");
    }
}
