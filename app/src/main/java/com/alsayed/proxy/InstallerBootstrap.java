package com.alsayed.proxy;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.net.ssl.HttpsURLConnection;

/** On-demand, pinned bootstrap downloads. No native tools or permissive TLS needed. */
final class InstallerBootstrap {
    static final String READY = "READY";
    static final long MAGISK_SIZE = 10679283;
    static final String MAGISK_SHA = "89cefac0a318afa39fb3880c45c87b036c05bc1ebf02a7a715b7f8d7c26ac6e7";
    private static final String MAGISK_URL = "https://github.com/topjohnwu/Magisk/releases/download/v31.1/Magisk-v31.1.apk";
    private static final long MAX_BUSYBOX = 8L * 1024 * 1024;
    private static final long DOWNLOAD_NANOS = TimeUnit.SECONDS.toNanos(150);

    static final class Asset {
        final String arch, archiveSha, busyboxSha;
        final long size;
        Asset(String arch, long size, String archiveSha, String busyboxSha) {
            this.arch = arch; this.size = size; this.archiveSha = archiveSha; this.busyboxSha = busyboxSha;
        }
    }
    static Asset asset(String abi) throws IOException {
        switch (abi) {
            case "arm64-v8a": return new Asset("aarch64", 4364088, "1ff775b469c890c308c60aa00ce4f1cd418540087ec505ddf3b918515b9c1fe0", "4d60ab3f5a59ebb2ca863f2f514e6924401b581e9b64f602665c008177626651");
            case "armeabi-v7a": return new Asset("armv7", 3397444, "2b52e0ebd995ae2d16f7a6536163b5cec3fe3e9f436bd4a44922a15b8b9e6bb5", "7edf6024ed2305dc7bc5d91bad6a8f0ebffbecdd41b8a861d0ced297a5ea1b6d");
            case "x86_64": return new Asset("x86_64", 4263948, "baedef270fcafd7aa5cbf45a53848ac50d8ad26478a205bc1eb5c0c79155b7a6", "060844b0769f7a50262854af027c4d6076a212d160a51309b53057cfb7122900");
            case "x86": return new Asset("i686", 4278864, "a10aef2fa5d32737bc4629fb8cb3b2230ae392dc2a3814335466d978d2dbc292", "52def0088cd6e55a6fec699e92c5952b4539f7fb68d7be847d8a82003ed21b7b");
            default: throw new IOException("Unsupported bootstrap ABI");
        }
    }

    static String plan(String output) throws IOException {
        String plan = null;
        for (String line : output.split("\\r?\\n")) {
            if (!line.startsWith("BOOTSTRAP_")) continue;
            if (plan != null) throw new IOException("Ambiguous installer preflight");
            if (line.equals("BOOTSTRAP_READY")) plan = READY;
            else if (line.startsWith("BOOTSTRAP_REQUIRED=")) {
                plan = line.substring("BOOTSTRAP_REQUIRED=".length());
                asset(plan);
            } else throw new IOException("Invalid installer preflight");
        }
        if (plan == null) throw new IOException("Missing installer preflight");
        return plan;
    }

    // Package-private for deterministic fixture tests and the real upstream CI check.
    static boolean allowed(URL url) {
        String host = url.getHost().toLowerCase(Locale.ROOT);
        return "https".equals(url.getProtocol()) && url.getUserInfo() == null
                && (url.getPort() == -1 || url.getPort() == 443)
                && (host.equals("github.com") || host.equals("release-assets.githubusercontent.com")
                || host.equals("objects.githubusercontent.com") || host.equals("github-releases.githubusercontent.com"));
    }

    static void copyVerified(InputStream in, File target, long size, String expected, long deadline) throws IOException {
        if (size <= 0) throw new IOException("Invalid dependency size");
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable");
        }
        boolean ok = false;
        try {
            long total = 0;
            try (FileOutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[32768];
                while (true) {
                    if (System.nanoTime() - deadline >= 0) throw new IOException("Bootstrap download timed out");
                    int n = in.read(buffer);
                    if (n < 0) break;
                    if (n == 0) continue;
                    total += n;
                    if (total > size) throw new IOException("Dependency exceeds expected size");
                    digest.update(buffer, 0, n);
                    out.write(buffer, 0, n);
                }
            }
            StringBuilder actual = new StringBuilder(64);
            for (byte b : digest.digest()) actual.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            if (total != size || !expected.equals(actual.toString())) throw new IOException("Dependency size or SHA-256 mismatch");
            ok = true;
        } finally {
            if (!ok) target.delete();
        }
    }

    private static void download(String source, File target, long size, String sha) throws IOException {
        URL next = new URL(source);
        long deadline = System.nanoTime() + DOWNLOAD_NANOS;
        for (int redirects = 0; redirects <= 5; redirects++) {
            if (!allowed(next)) throw new IOException("Unexpected bootstrap download host");
            if (System.nanoTime() - deadline >= 0) throw new IOException("Bootstrap download timed out");
            HttpsURLConnection connection = (HttpsURLConnection) next.openConnection();
            try {
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("Accept-Encoding", "identity");
                int code = connection.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing download redirect");
                    next = new URL(next, location);
                    continue;
                }
                if (code != 200) throw new IOException("Bootstrap HTTP error " + code);
                long length = connection.getContentLengthLong();
                if (length != -1 && length != size) throw new IOException("Unexpected dependency length");
                try (InputStream in = connection.getInputStream()) {
                    copyVerified(in, target, size, sha, deadline);
                }
                return;
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many bootstrap redirects");
    }

    static void extractBusyBox(File apk, String abi, File target, String sha) throws IOException {
        asset(abi);
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry entry = zip.getEntry("lib/" + abi + "/libbusybox.so");
            if (entry == null || entry.isDirectory() || entry.getSize() <= 0 || entry.getSize() > MAX_BUSYBOX)
                throw new IOException("Missing or invalid BusyBox APK entry");
            try (InputStream in = zip.getInputStream(entry)) {
                copyVerified(in, target, entry.getSize(), sha, System.nanoTime() + DOWNLOAD_NANOS);
            }
        }
    }

    static void prepare(File dir, String abi) throws IOException {
        Asset a = asset(abi);
        File apk = new File(dir, "dependency.apk");
        File bb = new File(dir, "busybox");
        File curl = new File(dir, "curl.tar.xz");
        boolean ok = false;
        try {
            download(MAGISK_URL, apk, MAGISK_SIZE, MAGISK_SHA);
            extractBusyBox(apk, abi, bb, a.busyboxSha);
            download("https://github.com/stunnel/static-curl/releases/download/8.24.0/curl-linux-" + a.arch + "-musl-8.24.0.tar.xz", curl, a.size, a.archiveSha);
            ok = true;
        } finally {
            apk.delete();
            if (!ok) { bb.delete(); curl.delete(); }
        }
    }
}
