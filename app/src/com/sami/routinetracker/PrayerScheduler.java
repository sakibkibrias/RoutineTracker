package com.sami.routinetracker;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

/** Schedules exact alarms for prayer notifications from a JSON array
 *  of {at: epochMillis, name: "Fajr", remind: 0|1}. */
public class PrayerScheduler {
    private static final int BASE = 8800;
    private static final int MAX = 60;

    public static void schedule(Context ctx, String json) {
        cancel(ctx);
        try {
            JSONArray arr = new JSONArray(json);
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
            int n = Math.min(arr.length(), MAX);
            for (int i = 0; i < n; i++) {
                JSONObject o = arr.getJSONObject(i);
                long at = o.optLong("at");
                if (at <= System.currentTimeMillis()) continue;
                PendingIntent pi = pending(ctx, i, o.optString("name", "Prayer"),
                    o.optInt("remind", 0) == 1);
                if (exact) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                } else {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                }
            }
            ctx.getSharedPreferences("prayer", Context.MODE_PRIVATE)
                .edit().putString("schedule", json).apply();
        } catch (Exception ignored) {}
    }

    public static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        for (int i = 0; i < MAX; i++) {
            am.cancel(pending(ctx, i, "Prayer", false));
        }
        ctx.getSharedPreferences("prayer", Context.MODE_PRIVATE)
            .edit().remove("schedule").apply();
    }

    private static PendingIntent pending(Context ctx, int i, String name, boolean remind) {
        Intent in = new Intent(ctx, PrayerReceiver.class);
        in.putExtra("name", name);
        in.putExtra("remind", remind);
        return PendingIntent.getBroadcast(ctx, BASE + i, in,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
