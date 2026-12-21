package com.alsayed.proxy;

import android.content.Context;
import android.content.ContextWrapper;
import android.os.Build;
import android.os.IBinder;
import android.os.Process;

import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** Short-lived app_process entry from the installed APK, only for a user-initiated
 * rooted hotspot start. The Android tethering service owns the saved AP config. */
public final class HotspotPower {
    private static final int WIFI = 0;

    private static boolean request(String operation) throws Exception {
        if (Process.myUid() != 0 || Build.VERSION.SDK_INT < 30) return false;
        Class<?> manager = Class.forName("android.net.TetheringManager");
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class).invoke(null, "tethering");
        if (binder == null) return false;
        // Android attributes this request to the actual calling UID (root).
        Context caller = new ContextWrapper(null) {
            @Override public String getOpPackageName() { return "root"; }
            @Override public String getAttributionTag() { return null; }
        };
        Object tether = manager.getConstructor(Context.class, Supplier.class)
                .newInstance(caller, (Supplier<IBinder>) () -> binder);
        if (operation.equals("rollback")) {
            manager.getMethod("stopTethering", int.class).invoke(tether, WIFI);
            return true;
        }
        if (!operation.equals("start")) return false;
        Class<?> callback = Class.forName("android.net.TetheringManager$StartTetheringCallback");
        CountDownLatch result = new CountDownLatch(1);
        AtomicBoolean accepted = new AtomicBoolean();
        Object listener = Proxy.newProxyInstance(callback.getClassLoader(), new Class<?>[]{callback},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "onTetheringStarted": accepted.set(true); result.countDown(); break;
                        case "onTetheringFailed": result.countDown(); break;
                        case "hashCode": return System.identityHashCode(proxy);
                        case "equals": return proxy == args[0];
                        case "toString": return "HotspotPower";
                    }
                    return null;
                });
        manager.getMethod("startTethering", int.class, Executor.class, callback)
                .invoke(tether, WIFI, (Executor) Runnable::run, listener);
        if (!result.await(10, TimeUnit.SECONDS)) return false;
        return accepted.get();
    }

    public static void main(String[] args) {
        boolean ok = false;
        try {
            ok = args.length == 1 && request(args[0]);
        } catch (Exception | LinkageError unsupported) {
            // Unsupported ROM or missing privileges. Do not alter the AP configuration.
        }
        System.exit(ok ? 0 : 1);
    }
}
