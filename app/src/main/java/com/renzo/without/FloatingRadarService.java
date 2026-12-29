package com.renzo.without;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.renzo.without.capture.RenzoVpnService;

public final class FloatingRadarService extends Service {
    public static final String ACTION_STOP = "com.renzo.without.overlay.STOP";
    public static final String EXTRA_TARGET_PACKAGE = "target_package";
    public static final String EXTRA_SDK = "sdk_name";

    private static final int NOTIFICATION_ID = 7304;
    private static final String CHANNEL_ID = "renzo_prime_floating_radar";

    private WindowManager windowManager;
    private WindowManager.LayoutParams layoutParams;
    private LinearLayout bubble;
    private TextView statusText;
    private String targetPackage;
    private String sdkName;
    private boolean receiverRegistered;
    private float downRawX;
    private float downRawY;
    private int downX;
    private int downY;
    private boolean dragged;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();

            if (RenzoVpnService.ACTION_DATA.equals(action)) {
                String pkg = intent.getStringExtra("package");
                String receivedSdk = intent.getStringExtra("sdk");
                boolean complete = intent.getBooleanExtra("complete", false);
                if (complete && targetPackage != null && targetPackage.equals(pkg)
                        && (sdkName == null || sdkName.equals(receivedSdk))) {
                    setStatus("SUCCESS ✓");
                    if (bubble != null) {
                        bubble.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                    }
                } else if (targetPackage != null && targetPackage.equals(pkg)) {
                    setStatus("SCANNING " + displaySdk());
                }
            } else if (RenzoVpnService.ACTION_STATUS.equals(action)) {
                boolean running = intent.getBooleanExtra("running", false);
                if (!running) setStatus("RADAR PAUSED");
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);

        IntentFilter filter = new IntentFilter();
        filter.addAction(RenzoVpnService.ACTION_DATA);
        filter.addAction(RenzoVpnService.ACTION_STATUS);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receiver, filter);
        }
        receiverRegistered = true;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }

        targetPackage = intent == null ? null : intent.getStringExtra(EXTRA_TARGET_PACKAGE);
        sdkName = intent == null ? null : intent.getStringExtra(EXTRA_SDK);
        if (targetPackage == null || targetPackage.trim().isEmpty()
                || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        startForeground(NOTIFICATION_ID, buildNotification());
        removeBubble();
        createBubble();
        return START_NOT_STICKY;
    }

    private Notification buildNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "RENZO PRIME Floating Radar", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Visible status for the user-started floating capture radar.");
            manager.createNotificationChannel(channel);
        }

        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPending = PendingIntent.getActivity(this, 7305, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return builder
                .setSmallIcon(android.R.drawable.presence_online)
                .setContentTitle("RENZO PRIME · " + displaySdk())
                .setContentText("Scanning the selected app for attribution identifiers.")
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void createBubble() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(10), dp(7), dp(13), dp(7));

        GradientDrawable surface = new GradientDrawable();
        surface.setColor(0xF0081120);
        surface.setCornerRadius(dp(28));
        surface.setStroke(dp(1), 0xFF00F0FF);
        root.setBackground(surface);

        CrownMarkView mark = new CrownMarkView(this);
        root.addView(mark, new LinearLayout.LayoutParams(dp(38), dp(38)));

        statusText = new TextView(this);
        statusText.setText("RENZO PRIME\nSCANNING " + displaySdk());
        statusText.setTextColor(0xFF7DF9FF);
        statusText.setTextSize(8.5f);
        statusText.setMaxLines(2);
        statusText.setTypeface(android.graphics.Typeface.create(
                "sans-serif-bold", android.graphics.Typeface.NORMAL));
        statusText.setLetterSpacing(0.04f);
        statusText.setPadding(dp(8), 0, 0, 0);
        root.addView(statusText, new LinearLayout.LayoutParams(-2, -2));

        layoutParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        layoutParams.gravity = Gravity.TOP | Gravity.START;
        layoutParams.x = dp(12);
        layoutParams.y = dp(170);

        root.setOnTouchListener(this::handleTouch);
        bubble = root;
        try {
            windowManager.addView(bubble, layoutParams);
        } catch (RuntimeException e) {
            bubble = null;
            stopSelf();
        }
    }

    private boolean handleTouch(View view, MotionEvent event) {
        if (layoutParams == null || bubble == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                downX = layoutParams.x;
                downY = layoutParams.y;
                dragged = false;
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                if (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4)) dragged = true;
                if (dragged) {
                    layoutParams.x = downX + Math.round(dx);
                    layoutParams.y = downY + Math.round(dy);
                    try {
                        windowManager.updateViewLayout(bubble, layoutParams);
                    } catch (RuntimeException ignored) { }
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (!dragged) {
                    Intent open = new Intent(this, MainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(open);
                }
                return true;
            default:
                return true;
        }
    }

    private String displaySdk() {
        if ("APPSFLYER".equalsIgnoreCase(sdkName)) return "APPSFLYER";
        if ("SINGULAR".equalsIgnoreCase(sdkName)) return "SINGULAR";
        if ("ADJUST".equalsIgnoreCase(sdkName)) return "ADJUST";
        return "SDK";
    }

    private void setStatus(String value) {
        if (statusText == null) return;
        statusText.post(() -> {
            if (statusText == null) return;
            boolean success = value.startsWith("SUCCESS");
            statusText.setText("RENZO PRIME\n" + value);
            statusText.setTextColor(success ? 0xFF00E676 : 0xFF7DF9FF);
            if (bubble != null) {
                GradientDrawable background = new GradientDrawable();
                background.setColor(0xF0081120);
                background.setCornerRadius(dp(28));
                background.setStroke(dp(1), success ? 0xFF00E676 : 0xFF00F0FF);
                bubble.setBackground(background);
            }
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void removeBubble() {
        if (bubble != null && windowManager != null) {
            try { windowManager.removeView(bubble); } catch (RuntimeException ignored) { }
        }
        bubble = null;
        statusText = null;
        layoutParams = null;
    }

    @Override public void onDestroy() {
        removeBubble();
        if (receiverRegistered) {
            try { unregisterReceiver(receiver); } catch (IllegalArgumentException ignored) { }
            receiverRegistered = false;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
