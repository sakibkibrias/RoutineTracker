package com.sami.routinetracker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/** Re-arms prayer alarms saved by the JS bridge after a reboot. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        SharedPreferences p = ctx.getSharedPreferences("prayer", Context.MODE_PRIVATE);
        String json = p.getString("schedule", null);
        if (json != null) PrayerScheduler.schedule(ctx, json);
    }
}
