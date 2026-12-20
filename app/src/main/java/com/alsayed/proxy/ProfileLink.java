package com.alsayed.proxy;

import java.net.URI;
import java.net.URLEncoder;
import java.io.UnsupportedEncodingException;

/** Strict IPv4 SOCKS5 subset supported by the installed core. Never log input. */
public final class ProfileLink {
    public final String name, host, port, username, password;

    private ProfileLink(String name, String host, String port, String user, String pass) {
        this.name = name;
        this.host = host;
        this.port = port;
        username = user;
        password = pass;
    }

    private static ProfileLink checked(String name, String host, String port, String user, String pass) {
        if (host == null || !name.matches("[a-zA-Z0-9._ -]{1,64}") || name.trim().isEmpty()
                || !port.matches("[1-9][0-9]{0,4}") || Integer.parseInt(port) > 65535) return null;
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return null;
        for (String part : parts) {
            if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part) > 255) return null;
        }
        if (user.isEmpty() != pass.isEmpty() || !user.matches("[a-zA-Z0-9._@%+=/-]*")
                || !pass.matches("[a-zA-Z0-9._@%+=:/-]*")) return null;
        return new ProfileLink(name, host, port, user, pass);
    }

    public static ProfileLink parse(String link) {
        if (link == null || link.length() > 8192) return null;
        try {
            URI uri = new URI(link);
            if (!"socks5".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawQuery() != null || !uri.getRawPath().matches("/?")) return null;
            String auth = uri.getRawUserInfo();
            String user = "", pass = "";
            if (auth != null) {
                int colon = auth.indexOf(':');
                if (colon <= 0 || auth.substring(0, colon).matches("(?i).*%3a.*")) return null;
                String decoded = uri.getUserInfo();
                user = decoded.substring(0, decoded.indexOf(':'));
                pass = decoded.substring(decoded.indexOf(':') + 1);
            }
            String name = uri.getFragment();
            String authority = uri.getRawAuthority();
            return checked(name == null ? uri.getHost() : name, uri.getHost(),
                    authority.substring(authority.lastIndexOf(':') + 1), user, pass);
        } catch (java.net.URISyntaxException | IllegalArgumentException e) {
            return null;
        }
    }

    private static String encode(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    public static String fromBridge(String output) {
        String[] lines = output.split("\n", -1);
        if (lines.length != 4 || !"END_PROFILE".equals(lines[2]) || !lines[3].isEmpty()) return null;
        String[] fields = lines[1].split(":", 4);
        if (fields.length != 2 && fields.length != 4) return null;
        ProfileLink p = checked(lines[0], fields[0], fields[1],
                fields.length == 4 ? fields[2] : "", fields.length == 4 ? fields[3] : "");
        if (p == null) return null;
        String auth = p.username.isEmpty() ? "" : encode(p.username) + ":" + encode(p.password) + "@";
        String link = "socks5://" + auth + p.host + ":" + p.port + "#" + encode(p.name);
        return link.length() <= 8192 ? link : null;
    }
}
