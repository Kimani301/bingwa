package com.bn.dialer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;

/** Hands every incoming SMS (with the SIM slot it arrived on) to the Bn page. */
public class SmsReceiver extends BroadcastReceiver {
    /** Keeps the last few texts this receiver saw, so Bn can show whether the phone is delivering them. */
    static synchronized void record(Context c, String from, String body, String slot) {
        try {
            android.content.SharedPreferences p = c.getSharedPreferences("bn_smslog", Context.MODE_PRIVATE);
            org.json.JSONArray old = new org.json.JSONArray(p.getString("l", "[]"));
            org.json.JSONArray a = new org.json.JSONArray();
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("a", from == null ? "" : from);
            o.put("b", body.replaceAll("\\s+", " ").substring(0, Math.min(90, body.replaceAll("\\s+", " ").length())));
            o.put("s", "null".equals(slot) ? -1 : Integer.parseInt(slot));
            a.put(o);
            for (int k = 0; k < old.length() && a.length() < 6; k++) a.put(old.get(k));
            p.edit().putString("l", a.toString()).putInt("n", p.getInt("n", 0) + 1).apply();
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onReceive(Context c, Intent i) {
        try {
            SmsMessage[] ms = Telephony.Sms.Intents.getMessagesFromIntent(i);
            if (ms == null || ms.length == 0) return;
            String from = ms[0].getOriginatingAddress();
            StringBuilder body = new StringBuilder();
            for (SmsMessage m : ms) body.append(m.getMessageBody());

            String slot = "null";
            try {
                int sub = i.getIntExtra("subscription", -1);
                SubscriptionManager sm = (SubscriptionManager) c.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                SubscriptionInfo si = sm.getActiveSubscriptionInfo(sub);
                if (si != null) slot = String.valueOf(si.getSimSlotIndex());
            } catch (Exception ignored) {
            }

            record(c, from, body.toString(), slot);
            Bridge.sms(c, "window.onSmsReceived(" + Bridge.q(from) + "," + Bridge.q(body.toString()) + "," + slot + ")");
            Host.wake(c);   // if Bn was swiped away or killed, start it again so the payment is dialed now
        } catch (Exception ignored) {
        }
    }
}
