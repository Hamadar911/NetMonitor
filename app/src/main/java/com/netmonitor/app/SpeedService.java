package com.netmonitor.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.text.TextUtils;

import java.text.DecimalFormat;
import java.util.Locale;

public class SpeedService extends Service {
    public static final String ACTION_START = "com.netmonitor.app.START";
    private static final String CHANNEL = "net_monitor_live";
    private static final int NOTIFICATION_ID = 7101;
    private static final long SAMPLE_MS = 250L;
    private static final long NOTIFY_MS = 1000L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastRx = -1, lastTx = -1, lastSampleAt = -1, lastNotifyAt = 0;
    private double rxBytesPerSec, txBytesPerSec;
    private boolean active;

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
            if (now - lastNotifyAt >= NOTIFY_MS) {
                updateNotification();
                lastNotifyAt = now;
            }
            handler.postDelayed(this, SAMPLE_MS);
        }
    };

    @Override public void onCreate() {
        super.onCreate(); createChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            getSharedPreferences("netmon", MODE_PRIVATE).edit().putBoolean("running", false).apply();
            stopSelf();
            return START_NOT_STICKY;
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

    private String speed(double bytesPerSec) {
        double kb = bytesPerSec / 1024.0;
        DecimalFormat format = new DecimalFormat(kb >= 100 ? "0" : (kb >= 10 ? "0.0" : "0.00"));
        if (kb >= 1024) return format.format(kb / 1024.0) + " " + getString(R.string.unit_mbs);
        return format.format(kb) + " " + getString(R.string.unit_kbs);
    }

    private String line() {
        String down = speed(rxBytesPerSec), up = speed(txBytesPerSec);
        // Unicode arrows remain clear in both Arabic and English layouts.
        return "↓ " + down + "   ↑ " + up;
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent content = PendingIntent.getActivity(this, 1, open,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Intent stop = new Intent(this, SpeedService.class).setAction("STOP");
        PendingIntent stopPending = PendingIntent.getService(this, 2, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(getString(R.string.notification_title))
                .setContentText(line())
                .setStyle(new Notification.BigTextStyle().bigText(line()))
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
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
