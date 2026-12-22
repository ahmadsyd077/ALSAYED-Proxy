package com.alsayed.proxy;

import android.content.Context;
import android.os.Process;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** One-shot, root-owned Soft AP client snapshot. Android's association callback is the
 * source of connected Wi-Fi clients; neighbour cache entries are never counted. */
public final class HotspotClients {
    private static volatile String stage = "context";
    private static String snapshot() throws Exception {
        if (Process.myUid() != 0) throw new SecurityException("Root required");
        // app_process does not prepare Android's main looper for a standalone entry.
        // ActivityThread and its handlers must be constructed on a prepared thread.
        if (android.os.Looper.getMainLooper() == null) android.os.Looper.prepareMainLooper();
        Class<?> threadType = Class.forName("android.app.ActivityThread");
        Object thread = threadType.getMethod("systemMain").invoke(null);
        Context context = (Context) threadType.getMethod("getSystemContext").invoke(thread);
        stage = "wifi";
        Object wifi = context.getSystemService(Context.WIFI_SERVICE);
        if (wifi == null) throw new IllegalStateException("No Wi-Fi manager");
        Class<?> callbackType = Class.forName("android.net.wifi.WifiManager$SoftApCallback");
        Method register = wifi.getClass().getMethod("registerSoftApCallback", Executor.class, callbackType);
        Method unregister = wifi.getClass().getMethod("unregisterSoftApCallback", callbackType);
        stage = "callback";
        CountDownLatch received = new CountDownLatch(1);
        AtomicReference<LinkedHashSet<String>> connected = new AtomicReference<>();
        Object callback = Proxy.newProxyInstance(callbackType.getClassLoader(),
                new Class<?>[]{callbackType}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "onConnectedClientsChanged":
                            LinkedHashSet<String> macs = new LinkedHashSet<>();
                            if (args != null && args.length > 0 && args[0] instanceof List<?>) {
                                for (Object client : (List<?>) args[0]) {
                                    Object address = client.getClass().getMethod("getMacAddress").invoke(client);
                                    String mac = address.toString().toUpperCase(java.util.Locale.ROOT);
                                    if (mac.matches("[0-9A-F]{2}(:[0-9A-F]{2}){5}") &&
                                            (Integer.parseInt(mac.substring(0, 2), 16) & 1) == 0 &&
                                            !mac.equals("00:00:00:00:00:00")) macs.add(mac);
                                }
                                connected.set(macs);
                                received.countDown();
                            }
                            break;
                        case "onStateChanged":
                            if (args != null && args.length > 0 && Integer.valueOf(11).equals(args[0])) {
                                connected.set(new LinkedHashSet<>());
                                received.countDown();
                            }
                            break;
                        case "hashCode": return System.identityHashCode(proxy);
                        case "equals": return proxy == args[0];
                        case "toString": return "HotspotClients";
                        default: break;
                    }
                    return null;
                });
        stage = "registration";
        register.invoke(wifi, (Executor) Runnable::run, callback);
        try {
            stage = "event";
            if (!received.await(4, TimeUnit.SECONDS)) throw new IllegalStateException("Soft AP callback timed out");
            // A disconnect may arrive immediately after the registration snapshot.
            Thread.sleep(80);
            LinkedHashSet<String> macs = connected.get();
            if (macs == null) throw new IllegalStateException("Missing Soft AP snapshot");
            StringBuilder out = new StringBuilder("SOFTAP_V1\n");
            for (String mac : macs) out.append("MAC ").append(mac).append('\n');
            return out.append("SOFTAP_END\n").toString();
        } finally {
            if (connected.get() != null) stage = "cleanup";
            unregister.invoke(wifi, callback);
        }
    }

    public static void main(String[] args) {
        try {
            if (args.length != 0) throw new IllegalArgumentException("No arguments expected");
            System.out.print(snapshot());
            System.out.flush();
            System.exit(0);
        } catch (Throwable unavailable) {
            unavailable.printStackTrace();
            // Do not expose exception messages, MACs, or hotspot configuration in diagnostics.
            System.out.println("SOFTAP_ERROR " + stage);
            System.out.flush();
            System.exit(1);
        }
    }
}
