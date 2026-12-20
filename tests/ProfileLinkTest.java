package com.alsayed.proxy;

public class ProfileLinkTest {
    public static void main(String[] args) {
        String host = "192.0.2.5:1080";
        String end = "\nEND_PROFILE\n";
        String raw = "Test A\n" + host + ":a+@b:p:a%/+" + end;
        String link = ProfileLink.fromBridge(raw);
        assert link.equals("socks5://a%2B%40b:p%3Aa%25%2F%2B@" + host + "#Test%20A");
        ProfileLink p = ProfileLink.parse(link);
        assert p.name.equals("Test A") && p.username.equals("a+@b") && p.password.equals("p:a%/+");
        assert (p.host + ":" + p.port).equals(host);
        assert ProfileLink.parse(ProfileLink.fromBridge("A\n" + host + end)).username.isEmpty();
        assert ProfileLink.parse("socks5://" + host).name.equals("192.0.2.5");
        assert ProfileLink.parse("socks5://a:b:c@" + host).password.equals("b:c");
        assert ProfileLink.fromBridge(raw + "extra") == null;
        for (String bad : new String[]{"user@" + host, "a:@" + host, "a%3Ab:c@" + host,
                "a:b%0A@" + host, "a:%xx@" + host, "example.org:80", "1.2.3.256:80",
                "1.2.3.4:0", "1.2.3.4:080", "1.2.3.4:65536", "1.2.3.4", host + "/path",
                host + "#%0A", host + "?q", host + "\n"}) assert ProfileLink.parse("socks5://" + bad) == null;
        assert ProfileLink.parse("http://" + host) == null;
        System.out.println("PASS: SOCKS5 link round trips and malformed inputs");
    }
}
