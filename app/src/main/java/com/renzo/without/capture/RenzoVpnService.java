package com.renzo.without.capture;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ProxyInfo;
import android.net.VpnService;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.system.OsConstants;

import com.renzo.without.MainActivity;
import com.renzo.without.parser.SdkParser;

import java.io.IOException;
import java.util.Collections;
import java.util.Set;

public final class RenzoVpnService extends VpnService implements CaptureEngine {
    public static final String ACTION_START = "com.renzo.without.capture.START";
    public static final String ACTION_STOP = "com.renzo.without.capture.STOP";
    public static final String ACTION_STATUS = "com.renzo.without.capture.STATUS";
    public static final String ACTION_DATA = "com.renzo.without.capture.DATA";
    public static final String ACTION_EVENT = "com.renzo.without.capture.EVENT";

    public static final String EXTRA_TARGET_PACKAGE = "target_package";
    public static final int NOTIFICATION_ID = 7302;

    private static final String CHANNEL_ID = "renzo_prime_capture";
    private volatile boolean running;
    private static volatile boolean serviceRunning;
    private static volatile String serviceRunningPackage;
    private String targetPackage;
    private ParcelFileDescriptor vpnInterface;
    private LocalProxyBridge proxy;
    private CaptureEngine.Listener listener;
    private CaptureStore captureStore;
    private SdkParser parser;
    private volatile String lastNotifiedKey;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stop();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        promoteToForeground();
        String selectedPackage = intent == null ? null :
                intent.getStringExtra(EXTRA_TARGET_PACKAGE);
        if (selectedPackage == null || selectedPackage.trim().isEmpty()) {
            sendStatus(false, null, "Select an active target first");
            stopSelf();
            return START_NOT_STICKY;
        }

        start(Mode.PASSIVE, Collections.singleton(selectedPackage), new CaptureEngine.Listener() {
            @Override public void onConnection(String packageName, String host,
                                               String protocol, long time) {
                Intent event = new Intent(ACTION_EVENT).setPackage(getPackageName());
                event.putExtra("package", packageName);
                event.putExtra("host", host);
                event.putExtra("protocol", protocol);
                event.putExtra("time", time);
                sendBroadcast(event);
            }

            @Override public void onIdentifiers(String packageName, SdkParser.Result result,
                                                long time) {
                if (captureStore != null) captureStore.save(packageName, result, time);
                boolean complete = captureStore != null
                        && captureStore.isComplete(packageName, result.sdk);
                if (complete) notifyCapturedOnce(packageName, result.sdk.name());
                Intent data = new Intent(ACTION_DATA).setPackage(getPackageName());
                data.putExtra("package", packageName);
                data.putExtra("sdk", result.sdk.name());
                data.putExtra("complete", complete);
                sendBroadcast(data);
            }

            @Override public void onError(String message) {
                Intent event = new Intent(ACTION_EVENT).setPackage(getPackageName());
                event.putExtra("protocol", "ERROR");
                event.putExtra("host", message);
                sendBroadcast(event);
            }
        });
        return START_NOT_STICKY;
    }

    private synchronized void notifyCapturedOnce(String packageName, String sdkName) {
        String key = packageName + ":" + sdkName;
        if (key.equals(lastNotifiedKey)) return;
        lastNotifiedKey = key;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    "renzo_prime_capture_results",
                    "RENZO PRIME Capture Results",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Alerts when an allowlisted attribution identifier is captured.");
            channel.enableVibration(true);
            manager.createNotificationChannel(channel);
        }

        String appLabel = packageName;
        try {
            appLabel = getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(packageName, 0)).toString();
        } catch (Exception ignored) { }

        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("target_package", packageName);
        PendingIntent contentIntent = PendingIntent.getActivity(this,
                packageName.hashCode(), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, "renzo_prime_capture_results")
                : new Notification.Builder(this);
        Notification notification = builder
                .setSmallIcon(android.R.drawable.presence_online)
                .setContentTitle("✓ CAPTURED — " + appLabel)
                .setContentText(sdkName + " identifiers are ready in RENZO PRIME.")
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .build();
        manager.notify(7400 + Math.abs(packageName.hashCode() % 1000), notification);
    }

    private void promoteToForeground() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "RENZO PRIME Capture", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Visible status for the selected-app local proxy inspection session.");
            manager.createNotificationChannel(channel);
        }

        Intent stopIntent = new Intent(this, RenzoVpnService.class).setAction(ACTION_STOP);
        PendingIntent stopPending = PendingIntent.getService(this, 7303, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Notification notification = builder
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle("RENZO PRIME · Capture active")
                .setContentText("Local proxy inspection is enabled for the active app.")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(android.R.drawable.ic_media_pause, "STOP", stopPending)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    @Override public void start(Mode mode, Set<String> packages, Listener captureListener) {
        if (packages == null || packages.size() != 1) {
            if (captureListener != null) captureListener.onError("Exactly one active target is required.");
            stopSelf();
            return;
        }
        String packageName = packages.iterator().next();
        if (packageName == null || packageName.trim().isEmpty()) {
            if (captureListener != null) captureListener.onError("Invalid target package.");
            stopSelf();
            return;
        }
        if (mode != Mode.PASSIVE) {
            if (captureListener != null) {
                captureListener.onError("TLS decryption is unavailable. Only SNI metadata is inspected.");
            }
            stopSelf();
            return;
        }

        stopEngineResources();
        this.targetPackage = packageName;
        this.listener = captureListener;
        this.lastNotifiedKey = null;
        this.captureStore = new CaptureStore(this);
        this.parser = new SdkParser(SdkParser.defaultRules());

        try {
            proxy = new LocalProxyBridge(this, packageName, new LocalProxyBridge.Events() {
                @Override public void onConnection(String host, String protocol) {
                    if (listener != null && parser != null && host != null
                            && parser.match(host) != SdkParser.Sdk.UNKNOWN) {
                        listener.onConnection(targetPackage, host, protocol, System.currentTimeMillis());
                    }
                }

                @Override public void onHttpRequest(String host, String query,
                                                    String body, String userAgent) {
                    if (parser == null || listener == null) return;
                    SdkParser.Result result = parser.parse(host, query, body, userAgent);
                    if (!result.fields.isEmpty()) {
                        listener.onIdentifiers(targetPackage, result, System.currentTimeMillis());
                    }
                }

                @Override public void onError(String message) {
                    if (listener != null) listener.onError(message);
                }
            });
            proxy.start();

            Builder builder = new Builder()
                    .setSession("RENZO PRIME · " + packageName)
                    .setMtu(1500)
                    .addAddress("10.77.0.1", 32)
                    // Without an IPv6 address/route/DNS server Android blocks the entire
                    // IPv6 family inside this VPN. Let IPv6 fall through to the underlying
                    // network while the selected app's IPv4 HTTP proxy remains app-scoped.
                    .allowFamily(OsConstants.AF_INET6)
                    .setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", LocalProxyBridge.PORT))
                    .addAllowedApplication(packageName);

            // Deliberately no public default route: apps which ignore the optional
            // system HTTP proxy keep using the physical network instead of being black-holed.
            vpnInterface = builder.establish();
            if (vpnInterface == null) throw new IOException("Android did not establish the local VPN interface.");

            running = true;
            serviceRunning = true;
            serviceRunningPackage = packageName;
            sendStatus(true, packageName,
                    "Local proxy ready · HTTP payload + TLS SNI only");
        } catch (Exception e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            if (captureListener != null) captureListener.onError("Capture start failed: " + message);
            stopEngineResources();
            sendStatus(false, packageName, "Capture unavailable");
            stopSelf();
        }
    }

    @Override public void stop() {
        boolean wasRunning = running;
        running = false;
        serviceRunning = false;
        serviceRunningPackage = null;
        stopEngineResources();
        if (wasRunning) sendStatus(false, targetPackage, "Capture stopped");
    }

    @Override public void onRevoke() {
        stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        super.onRevoke();
    }

    @Override public void onDestroy() {
        stop();
        super.onDestroy();
    }

    private void stopEngineResources() {
        running = false;
        serviceRunning = false;
        serviceRunningPackage = null;
        if (proxy != null) {
            proxy.close();
            proxy = null;
        }
        if (vpnInterface != null) {
            try { vpnInterface.close(); } catch (IOException ignored) { }
            vpnInterface = null;
        }
    }

    private void sendStatus(boolean active, String packageName, String message) {
        Intent status = new Intent(ACTION_STATUS).setPackage(getPackageName());
        status.putExtra("running", active);
        status.putExtra("package", packageName);
        status.putExtra("message", message);
        sendBroadcast(status);
    }

    public static boolean isRunning() {
        return serviceRunning;
    }

    public static String runningPackage() {
        return serviceRunningPackage;
    }
}
