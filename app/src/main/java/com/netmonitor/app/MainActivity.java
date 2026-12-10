package com.netmonitor.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.provider.Settings;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView status;
    private Button toggle;
    private boolean running;
    private static final int REQ_NOTIFICATIONS = 41;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        running = getSharedPreferences("netmon", MODE_PRIVATE).getBoolean("running", false);
        buildUi();
        if (running) {
            Intent service = new Intent(this, SpeedService.class).setAction(SpeedService.ACTION_START);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);
            updateUi(true);
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(42, 54, 42, 42);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xfff1f6f8);

        TextView title = new TextView(this);
        title.setText(getString(R.string.title));
        title.setTextSize(28); title.setTextColor(0xff173b50); title.setGravity(Gravity.CENTER);
        title.setTypeface(null, 1);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView sub = new TextView(this);
        sub.setText(getString(R.string.subtitle)); sub.setTextSize(15); sub.setTextColor(0xff6d8190);
        sub.setGravity(Gravity.CENTER); sub.setPadding(0, 12, 0, 36);
        root.addView(sub, new LinearLayout.LayoutParams(-1, -2));

        status = new TextView(this);
        status.setTextSize(17); status.setTextColor(0xff203747); status.setGravity(Gravity.CENTER);
        status.setPadding(20, 24, 20, 24);
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        TextView interval = new TextView(this);
        interval.setText(getString(R.string.interval) + "\n" + getString(R.string.interval_value));
        interval.setTextSize(15); interval.setTextColor(0xff3979b9); interval.setGravity(Gravity.CENTER);
        interval.setPadding(0, 24, 0, 24);
        root.addView(interval, new LinearLayout.LayoutParams(-1, -2));

        toggle = new Button(this);
        toggle.setAllCaps(false);
        toggle.setOnClickListener(v -> {
            if (running) stopMonitor(); else requestAndStart();
        });
        root.addView(toggle, new LinearLayout.LayoutParams(-1, -2));

        Button usageAccess = new Button(this);
        usageAccess.setAllCaps(false);
        usageAccess.setText(getString(R.string.usage_access));
        usageAccess.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
            catch (Exception e) { status.setText(getString(R.string.usage_access_error)); }
        });
        root.addView(usageAccess, new LinearLayout.LayoutParams(-1, -2));

        TextView note = new TextView(this);
        note.setText(getString(R.string.note)); note.setTextSize(13); note.setTextColor(0xff6d8190);
        note.setGravity(Gravity.CENTER); note.setPadding(8, 32, 8, 0);
        root.addView(note, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        updateUi(running);
    }

    private void requestAndStart() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        } else startMonitor();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_NOTIFICATIONS) {
            // Start foreground monitoring even if notification permission is denied; visibility may be restricted by Android.
            startMonitor();
        }
    }

    private void startMonitor() {
        Intent i = new Intent(this, SpeedService.class).setAction(SpeedService.ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        running = true; getSharedPreferences("netmon", MODE_PRIVATE).edit().putBoolean("running", true).apply();
        updateUi(true);
    }

    private void stopMonitor() {
        stopService(new Intent(this, SpeedService.class));
        running = false; getSharedPreferences("netmon", MODE_PRIVATE).edit().putBoolean("running", false).apply();
        updateUi(false);
    }

    private void updateUi(boolean active) {
        if (status != null) status.setText(getString(active ? R.string.running : R.string.stopped));
        if (toggle != null) toggle.setText(getString(active ? R.string.stop : R.string.start));
    }
}
