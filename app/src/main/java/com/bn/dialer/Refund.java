package com.bn.dialer;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Walks the SIM Toolkit to M-PESA Send Money, types the customer's number and the amount,
 * and stops at the PIN box. Bn never types, reads or saves the M-PESA PIN.
 */
final class Refund {
    private static String phone, amount, lastScreen = "";
    private static int slot;
    private static long until = 0;
    private static boolean sentPhone, sentAmount;
    private static final Handler H = new Handler(Looper.getMainLooper());

    private Refund() {
    }

    static String start(Context c, String to, String amt, int sim) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Refund number", to));
        Intent i = sim == 1 ? c.getPackageManager().getLaunchIntentForPackage("com.android.stk2") : null;
        if (i == null) i = c.getPackageManager().getLaunchIntentForPackage("com.android.stk");
        if (i == null) return "notoolkit";
        phone = to;
        amount = amt;
        slot = sim;
        sentPhone = false;
        sentAmount = false;
        lastScreen = "";
        until = UssdService.inst == null ? 0 : SystemClock.uptimeMillis() + 60000;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        c.startActivity(i);
        return UssdService.inst == null ? "manual" : "ok";
    }

    static void onToolkit(UssdService s) {
        if (SystemClock.uptimeMillis() > until) return;
        H.removeCallbacksAndMessages(null);
        H.postDelayed(() -> {
            try {
                step(s);
            } catch (Exception ignored) {
            }
        }, 450);
    }

    private static void step(UssdService s) {
        if (SystemClock.uptimeMillis() > until) return;
        AccessibilityNodeInfo root = s.getRootInActiveWindow();
        if (root == null || root.getPackageName() == null || !root.getPackageName().toString().contains("stk")) return;
        List<AccessibilityNodeInfo> all = new ArrayList<>();
        walk(root, all);
        StringBuilder b = new StringBuilder();
        AccessibilityNodeInfo input = null;
        for (AccessibilityNodeInfo n : all) {
            if (n.getClassName() != null && n.getClassName().toString().contains("EditText")) input = n;
            else if (n.getText() != null) b.append(n.getText()).append('\n');
        }
        String screen = b.toString();
        if (screen.equals(lastScreen)) return;

        if (input != null) {
            String low = screen.toLowerCase();
            if (Pattern.compile("\\bpin\\b").matcher(low).find()) {   // the owner takes over here
                until = 0;
                Bridge.toast("Enter your M-PESA PIN to send KSh " + amount + " to " + phone);
                return;
            }
            String value = null;
            if (!sentAmount && sentPhone && low.contains("amount")) {
                value = amount;
                sentAmount = true;
            } else if (!sentPhone && (low.contains("phone") || low.contains("mobile"))) {
                value = phone;
                sentPhone = true;
            }
            if (value == null) return;
            lastScreen = screen;
            Bundle a = new Bundle();
            a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
            if (!input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a)) {
                until = 0;
                return;
            }
            H.postDelayed(() -> {
                AccessibilityNodeInfo r = s.getRootInActiveWindow();
                if (r == null) return;
                List<AccessibilityNodeInfo> now = new ArrayList<>();
                walk(r, now);
                tap(now, "(?i)^(ok|send|submit|reply)$");
            }, 300);
            return;
        }
        if (sentPhone) return;
        String[] path = {"(?i)^enter (phone|mobile) ?(no\\.?|number)?$", "(?i)^send money$", "(?i)^m-?pesa$",
                "(?i)^safaricom\\+?$", "(?i)^.*sim ?(card )?" + (slot + 1) + ".*$"};
        for (String p : path) {
            if (tap(all, p)) {
                lastScreen = screen;
                return;
            }
        }
    }

    private static boolean tap(List<AccessibilityNodeInfo> all, String label) {
        Pattern p = Pattern.compile(label);
        for (AccessibilityNodeInfo n : all) {
            if (n.getText() == null || !p.matcher(n.getText().toString().trim()).matches()) continue;
            AccessibilityNodeInfo x = n;
            while (x != null && !x.isClickable()) x = x.getParent();
            if (x != null && x.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        }
        return false;
    }

    private static void walk(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
        if (n == null) return;
        out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out);
    }
}
