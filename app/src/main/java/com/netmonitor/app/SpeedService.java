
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
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.net.ConnectivityManager;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import java.text.DecimalFormat;
import java.util.Calendar;

public class SpeedService extends Service {

    public static final String ACTION_START =
            "com.netmonitor.app.START";

    private static final String CHANNEL = "net_monitor_live";
    private static final int NOTIFICATION_ID = 7101;

    private static final long SAMPLE_MS = 1000L;
    private static final long NOTIFY_MS = 1000L;
    private static final long USAGE_REFRESH_MS = 30000L;

    private final Handler handler =
            new Handler(Looper.getMainLooper());

    private long lastRx = -1;
    private long lastTx = -1;
    private long lastSampleAt = -1;
    private long lastNotifyAt = 0;
    private long lastUsageAt = 0;

    private double rxBytesPerSec = 0;
    private double txBytesPerSec = 0;

    private long dayWifi, dayMobile;
    private long monthWifi, monthMobile;

    private boolean usagePermission = false;
    private boolean active = false;

    private final Runnable sampler = new Runnable() {
        @Override
        public void run() {

            if (!active) return;

            long elapsedNow = SystemClock.elapsedRealtime();
            long wallNow = System.currentTimeMillis();

            long rx = TrafficStats.getTotalRxBytes();
            long tx = TrafficStats.getTotalTxBytes();

            if (rx >= 0 && tx >= 0 &&
                    lastRx >= 0 && lastTx >= 0 &&
                    lastSampleAt > 0) {

                long elapsed = elapsedNow - lastSampleAt;

                if (elapsed > 0 && rx >= lastRx && tx >= lastTx) {

                    rxBytesPerSec =
                            (rx - lastRx) * 1000.0 / elapsed;

                    txBytesPerSec =
                            (tx - lastTx) * 1000.0 / elapsed;

                } else {
                    rxBytesPerSec = 0;
                    txBytesPerSec = 0;
                }

            } else {
                rxBytesPerSec = 0;
                txBytesPerSec = 0;
            }

            lastRx = rx;
            lastTx = tx;
            lastSampleAt = elapsedNow;

            if (elapsedNow - lastUsageAt >= USAGE_REFRESH_MS) {
                refreshUsage(wallNow);
                lastUsageAt = elapsedNow;
            }

            if (elapsedNow - lastNotifyAt >= NOTIFY_MS) {
                updateNotification();
                lastNotifyAt = elapsedNow;
            }

            handler.postDelayed(this, SAMPLE_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {

        if (intent != null && "STOP".equals(intent.getAction())) {

            getSharedPreferences("netmon", MODE_PRIVATE)
                    .edit()
                    .putBoolean("running", false)
                    .apply();

            stopSelf();
            return START_NOT_STICKY;
        }

        if (intent != null && ACTION_START.equals(intent.getAction())) {
            startMonitoring();
        }

        return START_STICKY;
    }

    private void startMonitoring() {

        if (active) return;

        getSharedPreferences("netmon", MODE_PRIVATE)
                .edit()
                .putBoolean("running", true)
                .apply();

        active = true;

        lastRx = TrafficStats.getTotalRxBytes();
        lastTx = TrafficStats.getTotalTxBytes();

        lastSampleAt = SystemClock.elapsedRealtime();
        lastUsageAt = lastSampleAt;

        rxBytesPerSec = 0;
        txBytesPerSec = 0;

        refreshUsage(System.currentTimeMillis());

        startForeground(
                NOTIFICATION_ID,
                buildNotification()
        );

        lastNotifyAt = SystemClock.elapsedRealtime();

        handler.removeCallbacks(sampler);
        handler.postDelayed(sampler, SAMPLE_MS);
    }

    private void createChannel() {

        if (Build.VERSION.SDK_INT >= 26) {

            NotificationChannel channel =
                    new NotificationChannel(
                            CHANNEL,
                            getString(R.string.notification_channel),
                            NotificationManager.IMPORTANCE_LOW
                    );

            channel.setDescription(
                    getString(R.string.notification_channel_desc)
            );

            channel.setShowBadge(false);
            channel.setLockscreenVisibility(
                    Notification.VISIBILITY_PUBLIC
            );

            NotificationManager manager =
                    (NotificationManager)
                            getSystemService(NOTIFICATION_SERVICE);

            manager.createNotificationChannel(channel);
        }
    }

    private boolean hasUsageAccess() {

        try {

            AppOpsManager appOps =
                    (AppOpsManager) getSystemService(APP_OPS_SERVICE);

            int mode = appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    getPackageName()
            );

            return mode == AppOpsManager.MODE_ALLOWED;

        } catch (Exception e) {
            return false;
        }
    }

    private long[] queryDevice(int type, long start, long end) {

        long rx = 0;
        long tx = 0;

        NetworkStatsManager nsm =
                (NetworkStatsManager)
                        getSystemService(Context.NETWORK_STATS_SERVICE);

        try {

            NetworkStats.Bucket bucket =
                    nsm.querySummaryForDevice(
                            type, null, start, end
                    );

            if (bucket != null) {
                rx = bucket.getRxBytes();
                tx = bucket.getTxBytes();
            }

        } catch (Exception ignored) {
        }

        return new long[]{rx, tx};
    }

    private void refreshUsage(long now) {

        usagePermission = hasUsageAccess();

        if (!usagePermission) return;

        Calendar day = Calendar.getInstance();

        day.set(Calendar.HOUR_OF_DAY, 0);
        day.set(Calendar.MINUTE, 0);
        day.set(Calendar.SECOND, 0);
        day.set(Calendar.MILLISECOND, 0);

        Calendar month = (Calendar) day.clone();
        month.set(Calendar.DAY_OF_MONTH, 1);

        long dayStart = day.getTimeInMillis();
        long monthStart = month.getTimeInMillis();

        long[] dw = queryDevice(
                ConnectivityManager.TYPE_WIFI,
                dayStart, now
        );

        long[] mw = queryDevice(
                ConnectivityManager.TYPE_WIFI,
                monthStart, now
        );

        long[] dm = queryDevice(
                ConnectivityManager.TYPE_MOBILE,
                dayStart, now
        );

        long[] mm = queryDevice(
                ConnectivityManager.TYPE_MOBILE,
                monthStart, now
        );

        dayWifi = dw[0] + dw[1];
        monthWifi = mw[0] + mw[1];

        dayMobile = dm[0] + dm[1];
        monthMobile = mm[0] + mm[1];
    }

    private String size(long bytes) {

        if (bytes < 1024L) {
            return bytes + " B";
        }

        double kb = bytes / 1024.0;

        if (kb < 1024) {
            return new DecimalFormat("0.0").format(kb) + " KB";
        }

        double mb = kb / 1024.0;

        if (mb < 1024) {
            return new DecimalFormat("0.00").format(mb) + " MB";
        }

        return new DecimalFormat("0.00")
                .format(mb / 1024.0) + " GB";
    }

    private String speed(double bytesPerSec) {

        double value = Math.max(0, bytesPerSec) / 1024.0;

        if (value >= 1024) {

            double mb = value / 1024.0;

            return new DecimalFormat(
                    mb >= 100 ? "0" : "0.0"
            ).format(mb) + " MB/s";
        }

        return new DecimalFormat(
                value >= 100 ? "0" :
                        value >= 10 ? "0.0" : "0.00"
        ).format(value) + " KB/s";
    }

    private String liveLine() {

        return "↓ " + speed(rxBytesPerSec)
                + "     ↑ " + speed(txBytesPerSec);
    }

    private String usageText() {

        if (!usagePermission) {
            return getString(R.string.usage_permission_missing);
        }

        return getString(R.string.usage_month) + "\n"
                + getString(R.string.usage_mobile)
                + ": " + size(monthMobile) + "\n"
                + getString(R.string.usage_wifi)
                + ": " + size(monthWifi) + "\n"
                + getString(R.string.usage_total)
                + ": " + size(monthMobile + monthWifi) + "\n\n"

                + getString(R.string.usage_today) + "\n"
                + getString(R.string.usage_mobile)
                + ": " + size(dayMobile) + "\n"
                + getString(R.string.usage_wifi)
                + ": " + size(dayWifi) + "\n"
                + getString(R.string.usage_total)
                + ": " + size(dayMobile + dayWifi);
    }

    private Icon statusSpeedIcon() {

        int w = 96;
        int h = 96;

        Bitmap bitmap = Bitmap.createBitmap(
                w, h, Bitmap.Config.ARGB_8888
        );

        Canvas canvas = new Canvas(bitmap);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        paint.setColor(Color.WHITE);

        paint.setTypeface(
                Typeface.create(
                        "sans-serif-condensed",
                        Typeface.BOLD
                )
        );

        paint.setTextAlign(Paint.Align.CENTER);

        double kb = Math.max(0, rxBytesPerSec) / 1024.0;

        String value;

        if (kb >= 1024) {
            value = new DecimalFormat("0.0")
                    .format(kb / 1024.0) + "M";
        } else {
            value = new DecimalFormat(
                    kb >= 100 ? "0" : "0.0"
            ).format(kb) + "K";
        }

        paint.setTextSize(value.length() > 4 ? 34 : 43);

        canvas.drawText(
                value,
                w / 2f,
                62,
                paint
        );

        return Icon.createWithBitmap(bitmap);
    }

    private Notification buildNotification() {

        Intent open = new Intent(this, MainActivity.class);

        PendingIntent content =
                PendingIntent.getActivity(
                        this,
                        1,
                        open,
                        PendingIntent.FLAG_UPDATE_CURRENT |
                                (Build.VERSION.SDK_INT >= 23
                                        ? PendingIntent.FLAG_IMMUTABLE : 0)
                );

        Intent stop = new Intent(this, SpeedService.class);
        stop.setAction("STOP");

        PendingIntent stopPending =
                PendingIntent.getService(
                        this,
                        2,
                        stop,
                        PendingIntent.FLAG_UPDATE_CURRENT |
                                (Build.VERSION.SDK_INT >= 23
                                        ? PendingIntent.FLAG_IMMUTABLE : 0)
                );

        Notification.Builder b;

        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
            b.setPriority(Notification.PRIORITY_LOW);
        }

        if (Build.VERSION.SDK_INT >= 23) {
            b.setSmallIcon(statusSpeedIcon());
        } else {
            b.setSmallIcon(android.R.drawable.stat_sys_download_done);
        }

        String expanded = liveLine() + "\n\n" + usageText();

        b.setContentTitle(getString(R.string.notification_title))
                .setContentText(liveLine())
                .setStyle(
                        new Notification.BigTextStyle()
                                .bigText(expanded)
                                .setBigContentTitle(
                                        getString(R.string.notification_title)
                                )
                )
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(
                        android.R.drawable.ic_media_pause,
                        getString(R.string.notification_stop),
                        stopPending
                );

        return b.build();
    }

    private void updateNotification() {

        NotificationManager manager =
                (NotificationManager)
                        getSystemService(NOTIFICATION_SERVICE);

        manager.notify(
                NOTIFICATION_ID,
                buildNotification()
        );
    }

    @Override
    public void onDestroy() {

        active = false;

        handler.removeCallbacksAndMessages(null);

        stopForeground(true);

        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
