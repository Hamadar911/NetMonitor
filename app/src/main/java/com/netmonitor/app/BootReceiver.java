package com.netmonitor.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Restarts monitoring after reboot only when the user had enabled it. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        boolean wasRunning = context.getSharedPreferences("netmon", Context.MODE_PRIVATE)
                .getBoolean("running", false);
        if (!wasRunning) return;
        Intent service = new Intent(context, SpeedService.class).setAction(SpeedService.ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service);
        else context.startService(service);
    }
}
