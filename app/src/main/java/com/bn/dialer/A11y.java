package com.bn.dialer;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

/**
 * Switches Bn's accessibility service off and on.
 * Android only allows this for apps that hold WRITE_SECURE_SETTINGS, which is granted once with:
 *   adb shell pm grant com.bn.dialer android.permission.WRITE_SECURE_SETTINGS
 */
final class A11y {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private A11y() {
    }

    static boolean canWrite(Context c) {
        return c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }

    private static String raw(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s == null ? "" : s;
    }

    /** True when Bn's service is switched on in Accessibility settings. */
    static boolean listed(Context c) {
        for (String e : raw(c).split(":")) {
            if (e.startsWith(c.getPackageName() + "/")) return true;
        }
        return false;
    }

    /** The enabled-services list with Bn's entry removed (other apps' entries are kept). */
    private static String others(Context c) {
        StringBuilder b = new StringBuilder();
        for (String e : raw(c).split(":")) {
            if (e.isEmpty() || e.startsWith(c.getPackageName() + "/")) continue;
            if (b.length() > 0) b.append(':');
            b.append(e);
        }
        return b.toString();
    }

    static boolean enable(Context c) {
        try {
            ContentResolver cr = c.getContentResolver();
            String me = new ComponentName(c, UssdService.class).flattenToString();
            String base = others(c);
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    base.isEmpty() ? me : base + ":" + me);
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean disable(Context c) {
        try {
            Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, others(c));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** True while a restart is in progress (the page and the dialer wait for it). */
    static volatile boolean restarting = false;

    /** Switches the service on and checks it really connected; retries up to 3 times (re-writing the setting each time). */
    static void ensureOn(final Context c, final int attempt, final java.util.function.Consumer<Boolean> done) {
        final Context app = c.getApplicationContext();
        enable(app);
        waitFor(true, 6000, ok -> {
            if (ok) {
                if (done != null) done.accept(true);
            } else if (attempt < 2) {
                // kick it: clear the list, switch accessibility off and on, then write Bn again
                disable(app);
                MAIN.postDelayed(() -> ensureOn(app, attempt + 1, done), 1200);
            } else if (done != null) {
                done.accept(false);
            }
        });
    }

    /** Polls until the service is connected (want = true) or gone (want = false), or the time runs out. */
    private static void waitFor(final boolean want, final long ms, final java.util.function.Consumer<Boolean> r) {
        final long end = android.os.SystemClock.uptimeMillis() + ms;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if ((UssdService.inst != null) == want) {
                    r.accept(true);
                } else if (android.os.SystemClock.uptimeMillis() > end) {
                    r.accept(false);
                } else {
                    MAIN.postDelayed(this, 150);
                }
            }
        });
    }

    /**
     * Off, wait until it has really stopped, on, wait until it has really connected.
     * Never runs while a USSD session is open or another restart is running. {@code done} gets true on success.
     */
    static boolean restart(final Context c, final Runnable done) {
        if (!canWrite(c)) return false;
        if (restarting) return true;
        if (UssdService.sessionOpen()) {
            // a customer is being served: try again in 5 s
            MAIN.postDelayed(() -> restart(c, done), 5000);
            return true;
        }
        restarting = true;
        final Context app = c.getApplicationContext();
        disable(app);
        waitFor(false, 3000, gone -> MAIN.postDelayed(() -> ensureOn(app, 0, ok -> {
            restarting = false;
            if (done != null) done.run();
        }), 400));
        return true;
    }

    /** Turn the helper on (no restart). Returns false if the one-time permission is missing. */
    static boolean turnOn(final Context c, final Runnable done) {
        if (!canWrite(c)) return false;
        ensureOn(c, 0, ok -> {
            if (done != null) done.run();
        });
        return true;
    }

    /** Turn the helper off. Returns false if the one-time permission is missing. */
    static boolean turnOff(Context c) {
        return canWrite(c) && disable(c.getApplicationContext());
    }
}
