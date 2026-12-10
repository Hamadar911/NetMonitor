package com.netmonitor.app;

import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.app.usage.UsageStatsManager;
import android.app.usage.NetworkStats.Bucket;
import android.app.Notification;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.app.AppOpsManager;
import android.provider.Settings;
import android.text.format.DateFormat;

import java.text.DecimalFormat;
import java.util.Calendar;
import java.util.Locale;

public class SpeedService extends Service {
    public static final String ACTION_START = "com.netmonitor.app.START";
    private static final String CHANNEL = "net_monitor_live";
    private static final int NOTIFICATION_ID = 7101;
    private static final long SAMPLE_MS = 250L;
    private static final long NOTIFY_MS = 1000L;
    private static final long USAGE_REFRESH_MS = 30000L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastRx = -1, lastTx = -1, lastSampleAt = -1, lastNotifyAt = 0, lastUsageAt = 0;
    private double rxBytesPerSec, txBytesPerSec;
    private long dayWifi, dayMobile, monthWifi, monthMobile;
    private boolean usagePermission, active;

    private final Runnable sampler = new Runnable() {
        @Override public void run() {
            if (!active) return;
            long now = System.currentTimeMillis();
            long rx = TrafficStats.getTotalRxBytes();
            long tx = TrafficStats.getTotalTxBytes();
            if (rx >= 0 && tx >= 0 && lastRx >= 0 && lastTx >= 0 && lastSampleAt > 0) {
                long elapsed = Math.max(1, now - lastSampleAt);
                rxBytesPerSec = Math.max(0, (rx - lastRx) * 1000.0 / elapsed);
                txBytesPerSec = Math.max(0, (tx - lastTx) * 1000.0 / elapsed);
            }
            lastRx = rx; lastTx = tx; lastSampleAt = now;

            if (now - lastUsageAt >= USAGE_REFRESH_MS) {
                refreshUsage(now);
                lastUsageAt = now;
            }
            if (now - lastNotifyAt >= NOTIFY_MS) {
                updateNotification();
                lastNotifyAt = now;
            }
            handler.postDelayed(this, SAMPLE_MS);
        }
    };

    @Override public void onCreate() { super.onCreate(); createChannel(); }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            getSharedPreferences("netmon", MODE_PRIVATE).edit().putBoolean("running", false).apply();
            stopSelf(); return START_NOT_STICKY;
        }
        if (intent != null && ACTION_START.equals(intent.getAction())) startMonitoring();
        return START_STICKY;
    }

    private void startMonitoring() {
        if (active) return;
        getSharedPreferences("netmon", MODE_PRIVATE).edit().putBoolean("running", true).apply();
        active = true;
        lastRx = TrafficStats.getTotalRxBytes();
        lastTx = TrafficStats.getTotalTxBytes();
        lastSampleAt = System.currentTimeMillis();
        refreshUsage(lastSampleAt);
        startForeground(NOTIFICATION_ID, buildNotification());
        handler.postDelayed(sampler, SAMPLE_MS);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(getString(R.string.notification_channel_desc));
            channel.setShowBadge(false);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    private boolean hasUsageAccess() {
        try {
            AppOpsManager appOps = (AppOpsManager) getSystemService(APP_OPS_SERVICE);
            int mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(), getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) { return false; }
    }

    private long[] queryDevice(int type, long start, long end) {
        long rx = 0, tx = 0;
        NetworkStatsManager nsm = (NetworkStatsManager) getSystemService(Context.NETWORK_STATS_SERVICE);
        try {
            // Wi-Fi uses a null subscriber ID. Mobile may be restricted by the carrier/Android build.
            Bucket bucket = nsm.querySummaryForDevice(type, null, start, end);
            if (bucket != null) {
                rx = bucket.getRxBytes();
                tx = bucket.getTxBytes();
            }
        } catch (RuntimeException ignored) {
            // Keep the last successfully obtained reading if access is restricted.
        }
        return new long[]{rx, tx};
    }

    private void refreshUsage(long now) {
        usagePermission = hasUsageAccess();
        if (!usagePermission) return;
        Calendar day = Calendar.getInstance();
        day.set(Calendar.HOUR_OF_DAY, 0); day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0); day.set(Calendar.MILLISECOND, 0);
        Calendar month = (Calendar) day.clone();
        month.set(Calendar.DAY_OF_MONTH, 1);
        long dayStart = day.getTimeInMillis(), monthStart = month.getTimeInMillis();
        long[] dw = queryDevice(ConnectivityManager.TYPE_WIFI, dayStart, now);
        long[] mw = queryDevice(ConnectivityManager.TYPE_WIFI, monthStart, now);
        long[] dm = queryDevice(ConnectivityManager.TYPE_MOBILE, dayStart, now);
        long[] mm = queryDevice(ConnectivityManager.TYPE_MOBILE, monthStart, now);
        dayWifi = dw[0] + dw[1]; monthWifi = mw[0] + mw[1];
        dayMobile = dm[0] + dm[1]; monthMobile = mm[0] + mm[1];
    }

    private String size(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return new DecimalFormat("0.0").format(kb) + " KB";
        double mb = kb / 1024.0;
        if (mb < 1024) return new DecimalFormat("0.00").format(mb) + " MB";
        return new DecimalFormat("0.00").format(mb / 1024.0) + " GB";
    }

    private String speed(double bytesPerSec) {
        double kb = bytesPerSec / 1024.0;
        DecimalFormat f = new DecimalFormat(kb >= 100 ? "0" : (kb >= 10 ? "0.0" : "0.00"));
        if (kb >= 1024) return f.format(kb / 1024.0) + " MB/s";
        return f.format(kb) + " KB/s";
    }

    private String liveLine() { return "↓ " + speed(rxBytesPerSec) + "   ↑ " + speed(txBytesPerSec); }

    private String usageText() {
        if (!usagePermission) return getString(R.string.usage_permission_missing);
        return getString(R.string.usage_month) + "\n"
                + getString(R.string.usage_mobile) + ": " + size(monthMobile) + "\n"
                + getString(R.string.usage_wifi) + ": " + size(monthWifi) + "\n"
                + getString(R.string.usage_total) + ": " + size(monthMobile + monthWifi) + "\n\n"
                + getString(R.string.usage_today) + "\n"
                + getString(R.string.usage_mobile) + ": " + size(dayMobile) + "\n"
                + getString(R.string.usage_wifi) + ": " + size(dayWifi) + "\n"
                + getString(R.string.usage_total) + ": " + size(dayMobile + dayWifi);
    }

    private Icon statusSpeedIcon() {
        // Notification small icons are the only supported app-controlled status-bar slot.
        // Draw a compact numeric rate into its monochrome alpha mask.
        int w = 64, h = 64;
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE); paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        double kb = rxBytesPerSec / 1024.0;
        String value = kb >= 1000 ? new DecimalFormat("0.0").format(kb / 1024.0) + "M"
                : new DecimalFormat("0").format(kb) + "K";
        paint.setTextSize(value.length() > 4 ? 25 : 30);
        canvas.drawText(value, w / 2f, 43, paint);
        return Icon.createWithBitmap(bitmap);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent content = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Intent stop = new Intent(this, SpeedService.class).setAction("STOP");
        PendingIntent stopPending = PendingIntent.getService(this, 2, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder b = new Notification.Builder(this, CHANNEL);
        if (Build.VERSION.SDK_INT >= 23) b.setSmallIcon(statusSpeedIcon());
        else b.setSmallIcon(android.R.drawable.stat_sys_download_done);
        String expanded = liveLine() + "\n\n" + usageText();
        b.setContentTitle(getString(R.string.notification_title))
                .setContentText(liveLine())
                .setStyle(new Notification.BigTextStyle().bigText(expanded).setBigContentTitle(getString(R.string.notification_title)))
                .setContentIntent(content).setOngoing(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(android.R.drawable.ic_media_pause, getString(R.string.notification_stop), stopPending);
        return b.build();
    }

    private void updateNotification() {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.notify(NOTIFICATION_ID, buildNotification());
    }

    @Override public void onDestroy() {
        active = false; handler.removeCallbacksAndMessages(null);
        stopForeground(true); super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
