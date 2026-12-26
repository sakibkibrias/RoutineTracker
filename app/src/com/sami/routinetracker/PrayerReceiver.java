package com.sami.routinetracker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class PrayerReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String name = intent.getStringExtra("name");
        boolean remind = intent.getBooleanExtra("remind", false);
        Intent svc = new Intent(ctx, PrayerService.class);
        svc.putExtra("name", name == null ? "Prayer" : name);
        svc.putExtra("remind", remind);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(svc);
        else ctx.startService(svc);
    }
}
