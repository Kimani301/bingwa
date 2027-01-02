package com.bn.dialer;

import android.database.Cursor;
import android.net.Uri;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SmsManager;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** The "NativeBridge" the Bn web page talks to, plus helpers to push events into the page. */
public class Bridge {
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    static volatile WebView web;
    static volatile boolean ready = false;

    private final Context ctx;

    Bridge(Context c) {
        ctx = c.getApplicationContext();
    }

    static String q(String s) {
        return JSONObject.quote(s == null ? "" : s);
    }

    /** Run JavaScript in the page now. Dropped if the page is not loaded yet. */
    static void js(final String script) {
        MAIN.post(() -> {
            WebView w = web;
            if (ready && w != null) w.evaluateJavascript(script, null);
        });
    }

    /** Payment texts must never be lost: run now, or keep them until the page is loaded. */
    static void sms(final Context c, final String script) {
        final Context app = c.getApplicationContext();
        MAIN.post(() -> {
            WebView w = web;
            if (ready && w != null) w.evaluateJavascript(script, null);
            else store(app, script);
        });
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("bn_queue", Context.MODE_PRIVATE);
    }

    private static synchronized void store(Context c, String script) {
        try {
            SharedPreferences p = prefs(c);
            JSONArray a = new JSONArray(p.getString("q", "[]"));
            a.put("if(Date.now()-" + System.currentTimeMillis() + "<300000){" + script
                    + "}else{try{addLog('A text waited over 5 minutes and was NOT dialled. Check your M-Pesa messages')}catch(e){}}");
            p.edit().putString("q", a.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** Called when the page has loaded: replay anything that arrived while the app was closed. */
    static synchronized void flush(Context c) {
        try {
            SharedPreferences p = prefs(c);
            JSONArray a = new JSONArray(p.getString("q", "[]"));
            p.edit().remove("q").apply();
            for (int i = 0; i < a.length(); i++) {
                final String s = a.getString(i);
                MAIN.postDelayed(() -> {
                    WebView w = web;
                    if (w != null) w.evaluateJavascript(s, null);
                }, 400L + i * 150L);
            }
        } catch (Exception ignored) {
        }
    }

    /** M-Pesa texts in the phone inbox newer than "since" (ms), so the page can catch up on any it missed. */
    /** Opens the SIM Toolkit for a refund. */
    /** Opens the phone's dialer with the number filled in; the owner presses call. */
    @JavascriptInterface
    public void openDialer(String phone) {
        try {
            ctx.startActivity(new android.content.Intent(android.content.Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone)))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            toast("Could not open the dialer");
        }
    }

    @JavascriptInterface
    public String startRefund(String phone, String amount, int sim) {
        try {
            return Refund.start(ctx, phone, amount, sim);
        } catch (Exception e) {
            return "notoolkit";
        }
    }

    @JavascriptInterface
    public String inboxSince(long since) {
        JSONArray out = new JSONArray();
        try {
            if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return "[]";
            Cursor c = ctx.getContentResolver().query(Uri.parse("content://sms/inbox"),
                    new String[]{"address", "body", "date"}, "date > ?", new String[]{String.valueOf(since)}, "date DESC LIMIT 80");
            if (c != null) {
                try {
                    while (c.moveToNext()) {
                        String a = c.getString(0);
                        if (a == null || !a.toLowerCase().replaceAll("[^a-z]", "").contains("mpesa")) continue;
                        JSONObject o = new JSONObject();
                        o.put("a", a);
                        o.put("b", c.getString(1));
                        o.put("t", c.getLong(2));
                        out.put(o);
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Exception ignored) {
        }
        return out.toString();
    }

    /** What the phone has delivered to Bn, plus the newest inbox texts, for the "Check SMS reading" button. */
    @JavascriptInterface
    public String smsDiag() {
        JSONObject o = new JSONObject();
        try {
            o.put("recv", ctx.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED);
            o.put("read", ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED);
            SharedPreferences p = ctx.getSharedPreferences("bn_smslog", Context.MODE_PRIVATE);
            o.put("count", p.getInt("n", 0));
            o.put("live", new JSONArray(p.getString("l", "[]")));
            JSONArray inbox = new JSONArray();
            if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
                Cursor c = ctx.getContentResolver().query(Uri.parse("content://sms/inbox"),
                        new String[]{"address", "body", "date"}, null, null, "date DESC LIMIT 6");
                if (c != null) {
                    try {
                        while (c.moveToNext()) {
                            JSONObject r = new JSONObject();
                            String body = c.getString(1) == null ? "" : c.getString(1).replaceAll("\\s+", " ");
                            r.put("a", c.getString(0));
                            r.put("b", body.substring(0, Math.min(90, body.length())));
                            r.put("t", c.getLong(2));
                            inbox.put(r);
                        }
                    } finally {
                        c.close();
                    }
                }
            }
            o.put("inbox", inbox);
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    /** Copies text (a client number) to the phone clipboard. */
    @JavascriptInterface
    public String copyText(final String t) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Bn", t));
            return "ok";
        } catch (Exception e) {
            return "error";
        }
    }

    /** Returns the text on the phone clipboard (used by the Paste button on the Sell screen). */
    @JavascriptInterface
    public String pasteText() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return "";
            android.content.ClipData d = cm.getPrimaryClip();
            if (d == null || d.getItemCount() == 0) return "";
            CharSequence c = d.getItemAt(0).coerceToText(ctx);
            return c == null ? "" : c.toString();
        } catch (Exception e) {
            return "";
        }
    }

    static void toast(String msg) {
        js("if(window.toast)toast(" + q(msg) + ");if(window.addLog)addLog(" + q(msg) + ")");
    }

    /* ---------------- methods the web page calls ---------------- */

    @JavascriptInterface
    public void setBars(String top, String bottom, boolean dark) {
        MainActivity.applyBars(top, bottom, dark);
    }

    @JavascriptInterface
    public void dialUssd(final String code, final int simSlot) {
        silent = false;
        MAIN.post(() -> {
            try {
                Wake.cancelLock();
                UssdService.returnTo = MainActivity.fg;   // if Bn is on screen now, bring it back when the code finishes
                UssdService s = UssdService.inst;
                if (s == null) {
                    toast("Turn on Bn in Accessibility settings, or replies cannot be sent");
                } else {
                    s.resetText();
                }
                Uri uri = Uri.parse("tel:" + Uri.encode(code));
                TelecomManager tm = (TelecomManager) ctx.getSystemService(Context.TELECOM_SERVICE);
                Bundle extras = new Bundle();
                if (simSlot >= 0) {
                    PhoneAccountHandle h = handleFor(simSlot, tm);
                    if (h != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, h);
                }
                final long at = android.os.SystemClock.uptimeMillis();
                final boolean onScreen = MainActivity.fg;
                tm.placeCall(uri, extras);
                if (s != null) {
                    MAIN.postDelayed(() -> {
                        if (s.seenAt < at) {
                            toast("No Safaricom pop-up seen after dialing (Bn " + (onScreen ? "on screen" : "in background")
                                    + "). Windows: " + s.windowNames());
                        }
                    }, 15000);
                }
            } catch (Exception e) {
                toast("Could not dial: " + e.getMessage());
            }
        });
    }

    /** True while the latest code was sent without a pop-up, so there is no window to close. */
    private volatile boolean silent = false;

    /**
     * Sends a single USSD code without opening the phone's pop-up, so the person's current app is not
     * interrupted. No replies can be typed, so it is only for one-step codes. A failed send is never
     * re-dialed here, to avoid selling the same bundle twice.
     */
    @JavascriptInterface
    public void dialUssdSilent(final String code, final int simSlot) {
        silent = true;
        MAIN.post(() -> {
            try {
                TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
                if (simSlot >= 0) {
                    SubscriptionManager sm = (SubscriptionManager) ctx.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                    SubscriptionInfo si = sm.getActiveSubscriptionInfoForSimSlotIndex(simSlot);
                    if (si == null) {
                        toast("Could not dial: no SIM in the chosen slot");
                        return;
                    }
                    tm = tm.createForSubscriptionId(si.getSubscriptionId());
                }
                tm.sendUssdRequest(code, new TelephonyManager.UssdResponseCallback() {
                    @Override
                    public void onReceiveUssdResponse(TelephonyManager t, String request, CharSequence response) {
                        js("window.onUssdResponse(" + q(String.valueOf(response)) + ")");
                    }

                    @Override
                    public void onReceiveUssdResponseFailed(TelephonyManager t, String request, int failureCode) {
                        js("try{addLog('Background code FAILED, error " + failureCode + "')}catch(e){}");
                        js("window.onSilentFail&&window.onSilentFail()");
                        toast("Background dial got no reply (code " + failureCode + "). Check the sale before resending.");
                    }
                }, MAIN);
            } catch (Exception e) {
                toast("Could not dial: " + e.getMessage());
            }
        });
    }

    /** Second copy of the app's data. AtomicFile syncs to disk and keeps the old copy if power is cut mid-write. */
    private static final Object DATA_LOCK = new Object();

    @JavascriptInterface
    public void saveData(String json) {
        synchronized (DATA_LOCK) {
            android.util.AtomicFile file = new android.util.AtomicFile(new java.io.File(ctx.getFilesDir(), "bn-data.json"));
            java.io.FileOutputStream out = null;
            try {
                out = file.startWrite();
                out.write(json.getBytes("UTF-8"));
                file.finishWrite(out);
            } catch (Exception e) {
                if (out != null) file.failWrite(out);
            }
        }
    }

    @JavascriptInterface
    public String loadData() {
        synchronized (DATA_LOCK) {
            try {
                return new String(new android.util.AtomicFile(new java.io.File(ctx.getFilesDir(), "bn-data.json")).readFully(), "UTF-8");
            } catch (Exception e) {
                return "";
            }
        }
    }

    @JavascriptInterface
    public void replyUssd(final String text) {
        MAIN.post(() -> {
            UssdService s = UssdService.inst;
            if (s == null) toast("Turn on Bn in Accessibility settings to send USSD replies");
            else s.reply(text);
        });
    }

    @JavascriptInterface
    public void endUssd() {
        if (silent) return;
        MAIN.post(() -> {
            UssdService s = UssdService.inst;
            if (s != null) s.dismiss();
        });
    }

    /** Closes a USSD window that is stuck (timed-out dial), even a "USSD code running" box with no button. */
    @JavascriptInterface
    public void closeUssd() {
        if (silent) return;
        MAIN.post(() -> {
            UssdService s = UssdService.inst;
            if (s != null) s.forceClose();
        });
    }

    @JavascriptInterface
    public String a11yState() {
        return "{\"perm\":" + A11y.canWrite(ctx) + ",\"on\":" + (UssdService.inst != null)
                + ",\"listed\":" + A11y.listed(ctx) + "}";
    }

    @JavascriptInterface
    public void a11yRestartNow() {
        MAIN.post(() -> {
            if (!A11y.canWrite(ctx)) {
                toast("Auto-restart needs the one-time setup (see Settings > USSD helper)");
            } else {
                toast("Restarting USSD helper...");
                A11y.restart(ctx, () -> toast("USSD helper restarted"));
            }
        });
    }

    /** Like dialUssd, but first wakes and unlocks the phone if the screen is off (used for advanced offers). */
    /** The update icon in the page: check now and offer the new version. */
    @JavascriptInterface
    public void checkUpdate() {
        MAIN.post(() -> {
            MainActivity a = MainActivity.inst;
            if (a != null) a.checkForUpdate(true);
        });
    }

    @JavascriptInterface
    public void dialUssdWake(final String code, final int simSlot, final boolean wake) {
        // v1.52: normal offers and balance checks wake and unlock the phone too (when it is asleep or locked),
        // exactly like advanced offers, so every sale runs with the screen off. Needs the PIN saved in Settings > Screen off.
        silent = false;   // a pop-up dial is on its way, so closing it must work again
        MAIN.post(() -> Wake.begin(ctx, () -> dialUssd(code, simSlot)));
    }

    @JavascriptInterface
    public void setUnlockPin(String pin) {
        if (pin == null || pin.trim().isEmpty() || !Vault.put(ctx, pin.trim())) toast("Could not save the PIN");
    }

    @JavascriptInterface
    public String hasUnlockPin() {
        return Vault.has(ctx) ? "true" : "false";
    }

    @JavascriptInterface
    public void clearUnlockPin() {
        Vault.clear(ctx);
    }

    /** Locks the phone, then 8 seconds later wakes it, unlocks it and locks it again. */
    @JavascriptInterface
    public void testWake() {
        MAIN.post(() -> {
            UssdService s = UssdService.inst;
            if (s == null) {
                toast("Turn on the Bn USSD helper first");
                return;
            }
            s.lockNow();
            MAIN.postDelayed(() -> Wake.begin(ctx, () -> {
                toast("Test: unlocked OK, locking again");
                Wake.scheduleLock();
            }), 8000);
        });
    }

    /** Texts a customer. simSlot: 0 = SIM 1, 1 = SIM 2, -1 = phone default. Returns "ok" or a short error code. */
    @JavascriptInterface
    public String sendSms(final String to, final String text, final int simSlot) {
        try {
            if (to == null || to.trim().isEmpty() || text == null || text.trim().isEmpty()) return "empty";
            if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
                return "no_permission";
            }
            SmsManager sm = smsManagerFor(simSlot);
            ArrayList<String> parts = sm.divideMessage(text);
            if (parts.size() > 1) sm.sendMultipartTextMessage(to.trim(), null, parts, null, null);
            else sm.sendTextMessage(to.trim(), null, text, null, null);
            return "ok";
        } catch (Exception e) {
            return "error: " + e.getMessage();
        }
    }

    private SmsManager smsManagerFor(int slot) {
        try {
            if (slot >= 0) {
                SubscriptionManager sub = (SubscriptionManager) ctx.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                SubscriptionInfo si = sub.getActiveSubscriptionInfoForSimSlotIndex(slot);
                if (si != null) return SmsManager.getSmsManagerForSubscriptionId(si.getSubscriptionId());
            }
        } catch (Exception ignored) {
        }
        if (Build.VERSION.SDK_INT >= 31) {
            SmsManager d = ctx.getSystemService(SmsManager.class);
            if (d != null) return d;
        }
        return SmsManager.getDefault();
    }

    /* ---------------- health check, settings shortcuts and sharing ---------------- */

    /** Permissions and phone settings Bn needs, as JSON for the Health screen. */
    @JavascriptInterface
    public String health() {
        try {
            JSONObject o = new JSONObject();
            o.put("readSms", ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED);
            o.put("recvSms", ctx.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED);
            o.put("sendSms", ctx.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED);
            o.put("call", ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED);
            android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            o.put("battery", pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName()));
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            o.put("notif", nm != null && nm.areNotificationsEnabled());
            o.put("overlay", android.provider.Settings.canDrawOverlays(ctx));
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    /** Opens the phone setting that fixes a Health problem: a11y, battery, notif or app. */
    @JavascriptInterface
    public void openSetting(final String what) {
        MAIN.post(() -> {
            try {
                android.content.Intent i;
                if ("a11y".equals(what)) {
                    i = new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
                } else if ("battery".equals(what)) {
                    i = new android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + ctx.getPackageName()));
                } else if ("overlay".equals(what)) {
                    i = new android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + ctx.getPackageName()));
                } else if ("notif".equals(what)) {
                    i = new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                    i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.getPackageName());
                } else {
                    i = new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + ctx.getPackageName()));
                }
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
            } catch (Exception ignored) {
            }
        });
    }

    /** Opens the phone's share menu with some text (reports, CSV, backups). */
    @JavascriptInterface
    public void shareText(final String title, final String text) {
        MAIN.post(() -> {
            try {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(android.content.Intent.EXTRA_SUBJECT, title);
                i.putExtra(android.content.Intent.EXTRA_TEXT, text);
                android.content.Intent c = android.content.Intent.createChooser(i, title);
                c.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(c);
            } catch (Exception ignored) {
            }
        });
    }

    /* ---------------- SIM selection ---------------- */

    private PhoneAccountHandle handleFor(int slot, TelecomManager tm) {
        try {
            SubscriptionManager sm = (SubscriptionManager) ctx.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            TelephonyManager tel = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
            SubscriptionInfo si = sm.getActiveSubscriptionInfoForSimSlotIndex(slot);
            List<PhoneAccountHandle> hs = tm.getCallCapablePhoneAccounts();
            if (si != null) {
                for (PhoneAccountHandle h : hs) {
                    if (Build.VERSION.SDK_INT >= 29 && tel.getSubscriptionId(h) == si.getSubscriptionId()) return h;
                    String id = h.getId();
                    if (id != null && (id.equals(String.valueOf(si.getSubscriptionId()))
                            || id.equals(si.getIccId()))) return h;
                }
            }
            if (slot < hs.size()) return hs.get(slot);
        } catch (Exception ignored) {
        }
        return null;
    }
}
