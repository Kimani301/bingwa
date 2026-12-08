package com.bn.dialer;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads the phone's USSD pop-up, passes its text to the Bn page, and types/sends the next reply.
 * It only looks at windows from the phone/telephony system apps.
 */
public class UssdService extends AccessibilityService {
    static volatile UssdService inst;
    /** True when Bn was on screen as the code was dialed: Bn is brought back once the USSD window closes. */
    static volatile boolean returnTo = false;

    /** True from the moment a code is dialed until its session is closed (or 90 s of silence). The helper is never restarted while this is true. */
    static volatile boolean open = false;
    static volatile long openAt = 0;

    static boolean sessionOpen() {
        return open && SystemClock.uptimeMillis() - openAt < 90000L;
    }

    static void sessionStart() {
        open = true;
        openAt = SystemClock.uptimeMillis();
    }

    static void sessionEnd() {
        open = false;
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    private String lastText = "";
    private long lastAt = 0;
    /** After a dial or a reply we are waiting for a NEW screen; a gap (no pop-up / "running") also counts as new. */
    private boolean awaiting = false;
    private boolean sawGap = true;
    private boolean polling = false;

    private static final Pattern SEND_BTN = Pattern.compile("(?i)^(send|reply|ok|okay|submit|yes|continue|accept)$");
    private static final Pattern CLOSE_BTN = Pattern.compile("(?i)^(cancel|dismiss|close|ok|okay|exit|no)$");
    private static final Pattern RUNNING = Pattern.compile("(?i)(ussd code running|please wait|loading)");

    private static class Scan {
        final StringBuilder text = new StringBuilder();
        boolean input = false;
        final List<AccessibilityNodeInfo> buttons = new ArrayList<>();
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        inst = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        inst = null;
        sessionEnd();
        return super.onUnbind(intent);
    }

    @Override
    public void onInterrupt() {
    }

    void resetText() {
        // Remember whatever pop-up is still on screen (e.g. the last sale's confirmation, which also shows an
        // airtime balance) so it is NEVER mistaken for the reply to the code we are about to dial.
        String stale = "";
        try {
            AccessibilityNodeInfo r = phoneRoot();
            if (r != null) {
                Scan sc = new Scan();
                scan(r, sc);
                if (!sc.buttons.isEmpty()) stale = sc.text.toString().trim();
            }
        } catch (Exception ignored) {
        }
        lastText = stale;
        lastAt = 0;
        sawGap = stale.isEmpty();   // with a stale pop-up showing, wait for it to go away first
        sessionStart();
        startPoll();
    }

    private static boolean phonePkg(CharSequence p) {
        if (p == null) return false;
        String s = p.toString().toLowerCase();
        return s.contains("android.phone") || s.contains("telephony") || s.contains("telecom")
                || s.contains("dialer") || s.contains("incallui");
    }

    /** The USSD pop-up window root. Looks at every window, because on many phones the pop-up is not the "active" one. */
    private AccessibilityNodeInfo phoneRoot() {
        try {
            AccessibilityNodeInfo a = getRootInActiveWindow();
            if (a != null && phonePkg(a.getPackageName())) return a;
            List<android.view.accessibility.AccessibilityWindowInfo> ws = getWindows();
            if (ws != null) {
                for (android.view.accessibility.AccessibilityWindowInfo w : ws) {
                    AccessibilityNodeInfo r = w.getRoot();
                    if (r != null && phonePkg(r.getPackageName())) return r;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        try {
            int t = e.getEventType();
            if (t != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    && t != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return;
            if (!phonePkg(e.getPackageName())) return;
            check();
        } catch (Exception ignored) {
        }
    }

    /** Reads the pop-up now and tells the page if it is a new screen. Called from events and from the poller. */
    private void check() {
        AccessibilityNodeInfo root = phoneRoot();
        if (root == null) {
            sawGap = true;
            return;
        }
        Scan sc = new Scan();
        scan(root, sc);
        String text = sc.text.toString().trim();
        if (sc.buttons.isEmpty() || text.isEmpty() || RUNNING.matcher(text).find()) {
            sawGap = true;          // old pop-up is gone / "USSD code running": the next real screen is new
            return;
        }
        if (text.equals(lastText) && !(awaiting && sawGap)) return;   // same pop-up, repeated event
        lastText = text;
        lastAt = SystemClock.uptimeMillis();
        awaiting = false;
        sawGap = false;
        openAt = lastAt;

        Bridge.js("window.onUssdResponse(" + Bridge.q(text) + ")");
        if (!sc.input) {
            // Final message (no reply box): the page has been told, now close it.
            sessionEnd();
            h.postDelayed(this::dismiss, 30);
        }
    }

    /** Safety net: while a reply is awaited, look at the pop-up every 120 ms so a missed event can never leave the sale stuck. */
    private final Runnable poller = new Runnable() {
        @Override
        public void run() {
            try {
                if (awaiting && sessionOpen()) {
                    check();
                    h.postDelayed(this, 120);
                    return;
                }
            } catch (Exception ignored) {
            }
            polling = false;
        }
    };

    private void startPoll() {
        awaiting = true;
        if (!polling) {
            polling = true;
            h.postDelayed(poller, 120);
        }
    }

    /** A clickable text view labelled Send/OK/Cancel etc. (some phones do not use a real Button). */
    private static boolean isLabelButton(AccessibilityNodeInfo n, CharSequence tx) {
        if (tx == null || !n.isClickable()) return false;
        String t = tx.toString().trim();
        return SEND_BTN.matcher(t).matches() || CLOSE_BTN.matcher(t).matches();
    }

    private void scan(AccessibilityNodeInfo n, Scan sc) {
        if (n == null) return;
        CharSequence cn = n.getClassName();
        String c = cn == null ? "" : cn.toString();
        CharSequence tx = n.getText();
        if (c.contains("EditText")) {
            sc.input = true;
        } else if (c.contains("Button") || isLabelButton(n, tx)) {
            sc.buttons.add(n);
        } else if (tx != null && tx.length() > 0) {
            if (sc.text.length() > 0) sc.text.append('\n');
            sc.text.append(tx);
        }
        for (int i = 0; i < n.getChildCount(); i++) scan(n.getChild(i), sc);
    }

    /** Type a reply into the USSD box, check it landed, then press Send. Retries for up to ~1.2 s. */
    void reply(final String text) {
        sessionStart();
        replyTry(text, 0);
    }

    private void replyTry(final String text, final int n) {
        AccessibilityNodeInfo root = phoneRoot();
        if (root == null) {
            if (n < 15) h.postDelayed(() -> replyTry(text, n + 1), 80);
            else Bridge.toast("No USSD window found to reply to");
            return;
        }
        AccessibilityNodeInfo in = findInput(root);
        if (in == null) {
            if (n < 15) h.postDelayed(() -> replyTry(text, n + 1), 80);
            else Bridge.toast("No USSD reply box found");
            return;
        }
        CharSequence cur = in.getText();
        if (cur == null || !text.contentEquals(cur)) {
            Bundle b = new Bundle();
            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            in.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
            in.refresh();
            cur = in.getText();
        }
        boolean ok = cur != null && text.contentEquals(cur);
        if (!ok && n < 12) {
            h.postDelayed(() -> replyTry(text, n + 1), 25);
            return;
        }
        // text is in (or we ran out of retries): press Send now and wait for the NEXT screen
        sawGap = false;
        lastAt = SystemClock.uptimeMillis();
        startPoll();
        // same short pause as before between typing and Send, so the phone has time to accept the text
        h.postDelayed(() -> {
            AccessibilityNodeInfo r2 = phoneRoot();
            press(r2 != null ? r2 : root, SEND_BTN, true);
        }, 40);
    }

    /** Close the USSD pop-up (Cancel / OK). */
    void dismiss() {
        sessionEnd();
        awaiting = false;
        Wake.scheduleLock();
        AccessibilityNodeInfo r = phoneRoot();
        if (r == null) {
            backToBn();   // the phone window is already gone
            return;
        }
        lastAt = SystemClock.uptimeMillis();
        press(r, CLOSE_BTN, false);
        backToBn();
    }

    /**
     * For a dial that timed out: keep trying for about a second to get rid of the USSD window.
     * Presses Cancel/OK when there is a button, otherwise goes Back. Only acts while a phone window is on screen.
     */
    void forceClose() {
        sessionEnd();
        awaiting = false;
        Wake.scheduleLock();
        lastAt = SystemClock.uptimeMillis();
        for (int i = 0; i < 3; i++) {
            h.postDelayed(() -> {
                try {
                    AccessibilityNodeInfo r = phoneRoot();
                    if (r == null) return;
                    lastAt = SystemClock.uptimeMillis();
                    Scan sc = new Scan();
                    scan(r, sc);
                    if (!sc.buttons.isEmpty()) press(r, CLOSE_BTN, false);
                    else performGlobalAction(GLOBAL_ACTION_BACK);
                } catch (Exception ignored) {
                }
            }, i * 500L);
        }
        h.postDelayed(this::backToBn, 1100);
    }

    /**
     * Some phones show the USSD window in a full-screen phone screen that pushes Bn out of sight. When the
     * session is over, bring Bn back to the front (only if Bn was on screen when the code was dialed and the
     * phone is awake). Tries twice in case the phone screen is still closing.
     */
    void backToBn() {
        if (!returnTo) return;
        for (long d : new long[]{350, 1100}) {
            h.postDelayed(() -> {
                try {
                    if (MainActivity.fg) {
                        returnTo = false;
                        return;
                    }
                    PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                    if (pm == null || !pm.isInteractive()) return;
                    Intent i = new Intent(this, MainActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(i);
                } catch (Exception ignored) {
                }
            }, d);
        }
    }

    private AccessibilityNodeInfo findInput(AccessibilityNodeInfo n) {
        if (n == null) return null;
        CharSequence cn = n.getClassName();
        if (cn != null && cn.toString().contains("EditText")) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findInput(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }

    /** Click the button whose label matches; if none match (other languages), use the last (send) or first (cancel) button. */
    private void press(AccessibilityNodeInfo root, Pattern label, boolean lastIfNone) {
        Scan sc = new Scan();
        scan(root, sc);
        if (sc.buttons.isEmpty()) return;
        AccessibilityNodeInfo pick = null;
        for (AccessibilityNodeInfo b : sc.buttons) {
            CharSequence t = b.getText();
            if (t != null && label.matcher(t.toString().trim()).matches()) {
                pick = b;
                break;
            }
        }
        if (pick == null) pick = lastIfNone ? sc.buttons.get(sc.buttons.size() - 1) : sc.buttons.get(0);
        click(pick);
    }

    private void click(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo x = n;
        while (x != null && !x.isClickable()) x = x.getParent();
        if (x == null) x = n;
        x.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    /* ---------------- screen off: unlock and lock ---------------- */

    interface UnlockResult {
        void done(boolean ok);
    }

    private boolean pinTyped = false;
    private long typedAt = 0;
    private int typeAttempts = 0;

    /** Reveals the PIN pad and types the saved PIN. Gives up after two tries so the phone never gets locked out. */
    void unlock(final String pin, final UnlockResult r) {
        pinTyped = false;
        typedAt = 0;
        typeAttempts = 0;
        h.postDelayed(() -> unlockStep(pin, r, 0), 700);
    }

    private void unlockStep(final String pin, final UnlockResult r, final int n) {
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (!km.isKeyguardLocked() && pm.isInteractive()) {
            h.postDelayed(() -> r.done(true), 500);
            return;
        }
        if (n >= 36) {
            r.done(false);
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (!pinTyped || now - typedAt > 4000) {
            if (pinTyped && typeAttempts >= 2) {
                r.done(false);
                return;
            }
            AccessibilityNodeInfo root = getRootInActiveWindow();
            boolean typed = false;
            try {
                typed = root != null && typePin(root, pin);
            } catch (Exception ignored) {
            }
            if (typed) {
                pinTyped = true;
                typedAt = now;
                typeAttempts++;
            } else if (n % 3 == 1) {
                swipeUp();
            }
        }
        h.postDelayed(() -> unlockStep(pin, r, n + 1), 500);
    }

    private void swipeUp() {
        try {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            Path p = new Path();
            p.moveTo(dm.widthPixels / 2f, dm.heightPixels * 0.85f);
            p.lineTo(dm.widthPixels / 2f, dm.heightPixels * 0.2f);
            GestureDescription.Builder b = new GestureDescription.Builder();
            b.addStroke(new GestureDescription.StrokeDescription(p, 0, 300));
            dispatchGesture(b.build(), null, null);
        } catch (Exception ignored) {
        }
    }

    /** Leaves Bn and the dialer: back to the home screen. */
    void goHome() {
        performGlobalAction(GLOBAL_ACTION_HOME);
    }

    void lockNow() {
        if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    private boolean typePin(AccessibilityNodeInfo root, String pin) {
        if (pin.matches("\\d+")) {
            AccessibilityNodeInfo[] keys = new AccessibilityNodeInfo[10];
            AccessibilityNodeInfo[] enter = new AccessibilityNodeInfo[1];
            findKeys(root, keys, enter);
            List<AccessibilityNodeInfo> seq = new ArrayList<>();
            for (char ch : pin.toCharArray()) {
                AccessibilityNodeInfo k = keys[ch - '0'];
                if (k == null) return false;
                seq.add(k);
            }
            clickSeq(seq, 0, enter[0]);
            return true;
        }
        AccessibilityNodeInfo f = findPasswordField(root);
        if (f == null) return false;
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, pin);
        f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        if (Build.VERSION.SDK_INT >= 30) {
            f.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
        }
        return true;
    }

    private void clickSeq(final List<AccessibilityNodeInfo> l, final int i, final AccessibilityNodeInfo enter) {
        if (i >= l.size()) {
            if (enter != null) h.postDelayed(() -> click(enter), 80);
            return;
        }
        click(l.get(i));
        h.postDelayed(() -> clickSeq(l, i + 1, enter), 60);
    }

    /** Finds the number keys of the lock-screen PIN pad (by id first, then by the digit shown on the key). */
    private void findKeys(AccessibilityNodeInfo n, AccessibilityNodeInfo[] keys, AccessibilityNodeInfo[] enter) {
        if (n == null) return;
        String id = n.getViewIdResourceName();
        if (id != null) {
            if (id.matches(".*[:/]key[0-9]")) {
                int d = id.charAt(id.length() - 1) - '0';
                if (keys[d] == null) keys[d] = n;
            } else if (id.endsWith("key_enter")) {
                enter[0] = n;
            }
        }
        CharSequence pk = n.getPackageName();
        if (pk != null && pk.toString().contains("systemui")) {
            CharSequence t = n.getText();
            CharSequence cd = n.getContentDescription();
            String one = t != null ? t.toString().trim() : (cd != null ? cd.toString().trim() : "");
            if (one.length() == 1 && Character.isDigit(one.charAt(0))) {
                int d = one.charAt(0) - '0';
                if (keys[d] == null) keys[d] = n;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) findKeys(n.getChild(i), keys, enter);
    }

    private AccessibilityNodeInfo findPasswordField(AccessibilityNodeInfo n) {
        if (n == null) return null;
        CharSequence cn = n.getClassName();
        if (cn != null && cn.toString().contains("EditText")) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = findPasswordField(n.getChild(i));
            if (r != null) return r;
        }
        return null;
    }
}
