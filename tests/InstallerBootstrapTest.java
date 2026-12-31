package com.alsayed.proxy;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class InstallerBootstrapTest {
    private static final byte[] ABC = "abc".getBytes(StandardCharsets.UTF_8);
    private static final String SHA = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private interface Throwing { void run() throws Exception; }
    private static void reject(Throwing action) throws Exception {
        try { action.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected rejection");
    }
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Fixture failed");
    }
    private static long deadline() { return System.nanoTime() + TimeUnit.SECONDS.toNanos(30); }
    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("--download")) {
            InstallerBootstrap.prepare(new File(args[1]), "x86_64");
            System.out.println("Real HTTPS bootstrap downloads verified");
            return;
        }
        check(InstallerBootstrap.plan("noise\nBOOTSTRAP_READY\n").equals(InstallerBootstrap.READY));
        for (String abi : new String[]{"arm64-v8a", "armeabi-v7a", "x86_64", "x86"})
            check(InstallerBootstrap.plan("BOOTSTRAP_REQUIRED=" + abi + "\r\n").equals(abi));
        reject(() -> InstallerBootstrap.plan("BOOTSTRAP_REQUIRED=riscv64"));
        reject(() -> InstallerBootstrap.plan("missing"));
        reject(() -> InstallerBootstrap.plan("BOOTSTRAP_READY\nBOOTSTRAP_READY"));
        reject(() -> InstallerBootstrap.plan("BOOTSTRAP_REQUIRED=x86\nBOOTSTRAP_READY"));
        reject(() -> InstallerBootstrap.plan("BOOTSTRAP_BOGUS"));
        for (String good : new String[]{"https://github.com/a", "https://release-assets.githubusercontent.com/a", "https://objects.githubusercontent.com/a"})
            check(InstallerBootstrap.allowed(new URL(good)));
        for (String bad : new String[]{"http://github.com/a", "https://github.com.evil.example/a", "https://evil.example/github.com", "https://x@github.com/a", "https://github.com:8443/a"})
            check(!InstallerBootstrap.allowed(new URL(bad)));

        File dir = Files.createTempDirectory("bootstrap-test-").toFile();
        try {
            File f = new File(dir, "verified");
            InstallerBootstrap.copyVerified(new ByteArrayInputStream(ABC), f, 3, SHA, deadline());
            check(Files.readAllBytes(f.toPath()).length == 3);
            reject(() -> InstallerBootstrap.copyVerified(new ByteArrayInputStream(ABC), f, 2, SHA, deadline()));
            check(!f.exists());
            reject(() -> InstallerBootstrap.copyVerified(new ByteArrayInputStream(ABC), f, 4, SHA, deadline()));
            check(!f.exists());
            reject(() -> InstallerBootstrap.copyVerified(new ByteArrayInputStream(new byte[]{1,2,3}), f, 3, SHA, deadline()));
            check(!f.exists());
            reject(() -> InstallerBootstrap.copyVerified(new ByteArrayInputStream(ABC), f, 3, SHA, System.nanoTime() - 1));
            check(!f.exists());
            File apk = new File(dir, "fake.apk");
            try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(apk))) {
                out.putNextEntry(new ZipEntry("lib/x86_64/libbusybox.so"));
                out.write(ABC);
                out.closeEntry();
                out.putNextEntry(new ZipEntry("unrelated"));
                out.write(ABC);
                out.closeEntry();
            }
            InstallerBootstrap.extractBusyBox(apk, "x86_64", f, SHA);
            check(f.length() == 3);
            check(f.delete());
            reject(() -> InstallerBootstrap.extractBusyBox(apk, "x86", f, SHA));
            check(!f.exists());
            reject(() -> InstallerBootstrap.extractBusyBox(apk, "x86_64", f, "0".repeat(64)));
            check(!f.exists());
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
        System.out.println("Bootstrap Java fixtures: PASS");
    }
}
