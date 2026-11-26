package com.nannidan.pixelblendr;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

/**
 * Foreground service (specialUse) that watches wallpaper changes and Shizuku binder
 * reconnection events, automatically reapplying the user's Monet palette with debouncing.
 */
public class AutoReapplyService extends Service implements ShizukuBridge.StateListener {
    private static final String TAG = "PixelBlendrService";
    private static final String CHANNEL_ID = "pixel_blendr_daemon";
    private static final int NOTIF_ID = 1001;
    private static final long WALLPAPER_DEBOUNCE_MS = 900L;
    private static final long SELF_APPLY_GUARD_MS = 2500L;

    public static final String ACTION_START = "com.nannidan.pixelblendr.action.START";
    public static final String ACTION_STOP = "com.nannidan.pixelblendr.action.STOP";
    public static final String ACTION_FORCE_REAPPLY = "com.nannidan.pixelblendr.action.FORCE_REAPPLY";

    private Handler mainHandler;
    private WallpaperManager wallpaperManager;
    private boolean wallpaperColorListenerRegistered;
    private boolean wallpaperBroadcastRegistered;
    private boolean internalBroadcastRegistered;

    private final Runnable debouncedReapplyRunnable = () -> {
        if (!BlendrConfig.isAutoReapplyEnabled(this)) {
            return;
        }
        BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(this);
        MonetEngine.applyThemeAsync(this, snap, true, report -> {
            Log.i(TAG, "Auto-reapply complete: ok=" + report.success + " msg=" + report.message);
            updateNotification(report.success ? report.message : "Waiting for Shizuku");
        });
    };

    private final WallpaperManager.OnColorsChangedListener colorsChangedListener =
            (WallpaperColors colors, int which) -> {
                if (!BlendrConfig.isAutoReapplyEnabled(this)
                        || !BlendrConfig.isReapplyOnWallpaper(this)) {
                    return;
                }
                if (MonetEngine.wasRecentlyAppliedByUs(SELF_APPLY_GUARD_MS)) {
                    Log.d(TAG, "Ignoring self-triggered wallpaper color callback");
                    return;
                }
                scheduleDebouncedReapply("OnColorsChanged(" + which + ")");
            };

    private final BroadcastReceiver wallpaperReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) {
                return;
            }
            if (Intent.ACTION_WALLPAPER_CHANGED.equals(intent.getAction())
                    && BlendrConfig.isAutoReapplyEnabled(context)
                    && BlendrConfig.isReapplyOnWallpaper(context)) {
                if (MonetEngine.wasRecentlyAppliedByUs(SELF_APPLY_GUARD_MS)) {
                    return;
                }
                scheduleDebouncedReapply("ACTION_WALLPAPER_CHANGED");
            }
        }
    };

    private final BroadcastReceiver internalReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) {
                return;
            }
            if (BlendrConfig.ACTION_CONFIG_CHANGED.equals(intent.getAction())) {
                BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(context);
                updateNotification(snap.themeStyle + " • #" + snap.seedHex);
            }
        }
    };

    public static void startDaemon(Context context) {
        if (context == null) {
            return;
        }
        Intent intent = new Intent(context.getApplicationContext(), AutoReapplyService.class);
        intent.setAction(ACTION_START);
        try {
            context.getApplicationContext().startForegroundService(intent);
        } catch (Throwable t) {
            Log.w(TAG, "Unable to start AutoReapplyService: " + t.getMessage());
        }
    }

    public static void stopDaemon(Context context) {
        if (context == null) {
            return;
        }
        Intent intent = new Intent(context.getApplicationContext(), AutoReapplyService.class);
        context.getApplicationContext().stopService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mainHandler = new Handler(Looper.getMainLooper());
        ensureNotificationChannel();
        if (!startForegroundSafe("Monitoring wallpaper & Shizuku")) {
            stopSelf();
            return;
        }

        ShizukuBridge.addListener(this);

        try {
            wallpaperManager = WallpaperManager.getInstance(this);
            if (wallpaperManager != null) {
                wallpaperManager.addOnColorsChangedListener(colorsChangedListener, mainHandler);
                wallpaperColorListenerRegistered = true;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed registering WallpaperColors listener: " + t.getMessage());
        }

        try {
            IntentFilter wpFilter = new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED);
            registerReceiver(wallpaperReceiver, wpFilter, Context.RECEIVER_EXPORTED);
            wallpaperBroadcastRegistered = true;
        } catch (Throwable t) {
            Log.w(TAG, "Failed registering wallpaper receiver: " + t.getMessage());
        }

        try {
            IntentFilter intFilter = new IntentFilter(BlendrConfig.ACTION_CONFIG_CHANGED);
            registerReceiver(internalReceiver, intFilter, Context.RECEIVER_NOT_EXPORTED);
            internalBroadcastRegistered = true;
        } catch (Throwable t) {
            Log.w(TAG, "Failed registering internal receiver: " + t.getMessage());
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            BlendrConfig.setAutoReapplyEnabled(this, false);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_FORCE_REAPPLY.equals(action)) {
            scheduleDebouncedReapply("notification_action");
            return START_STICKY;
        }
        if (!BlendrConfig.isAutoReapplyEnabled(this)) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(this);
        if (!startForegroundSafe(snap.themeStyle + " • #" + snap.seedHex)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (mainHandler != null) {
            mainHandler.removeCallbacksAndMessages(null);
        }
        ShizukuBridge.removeListener(this);
        if (wallpaperManager != null && wallpaperColorListenerRegistered) {
            try {
                wallpaperManager.removeOnColorsChangedListener(colorsChangedListener);
            } catch (Throwable ignored) {
            }
            wallpaperColorListenerRegistered = false;
        }
        if (wallpaperBroadcastRegistered) {
            try {
                unregisterReceiver(wallpaperReceiver);
            } catch (Throwable ignored) {
            }
            wallpaperBroadcastRegistered = false;
        }
        if (internalBroadcastRegistered) {
            try {
                unregisterReceiver(internalReceiver);
            } catch (Throwable ignored) {
            }
            internalBroadcastRegistered = false;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onBinderReady(boolean permissionGranted) {
        if (permissionGranted && BlendrConfig.isAutoReapplyEnabled(this)
                && BlendrConfig.isReapplyOnShizuku(this)) {
            ShizukuBridge.grantSelfPermissionsAsync(this, null);
            scheduleDebouncedReapply("ShizukuBinderReady");
        }
    }

    @Override
    public void onBinderDead() {
        updateNotification("Shizuku disconnected — waiting");
    }

    @Override
    public void onPermissionResult(boolean granted) {
        if (granted && BlendrConfig.isAutoReapplyEnabled(this)
                && BlendrConfig.isReapplyOnShizuku(this)) {
            ShizukuBridge.grantSelfPermissionsAsync(this, null);
            scheduleDebouncedReapply("ShizukuPermissionGranted");
        }
    }

    private void scheduleDebouncedReapply(String reason) {
        if (mainHandler == null) {
            return;
        }
        Log.d(TAG, "Scheduling debounced reapply (" + reason + ")");
        mainHandler.removeCallbacks(debouncedReapplyRunnable);
        mainHandler.postDelayed(debouncedReapplyRunnable, WALLPAPER_DEBOUNCE_MS);
    }

    private void ensureNotificationChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW);
        ch.setDescription(getString(R.string.notif_channel_desc));
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private boolean startForegroundSafe(String detail) {
        try {
            startForeground(
                    NOTIF_ID,
                    buildNotification(detail),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "startForeground failed: " + t.getMessage());
            return false;
        }
    }

    private void updateNotification(String detail) {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.notify(NOTIF_ID, buildNotification(detail));
            }
        } catch (Throwable ignored) {
        }
    }

    private Notification buildNotification(String detail) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent reapplyIntent = new Intent(this, AutoReapplyService.class);
        reapplyIntent.setAction(ACTION_FORCE_REAPPLY);
        PendingIntent reapplyPi = PendingIntent.getService(
                this, 1, reapplyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, AutoReapplyService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
                this, 2, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notif_palette)
                .setContentTitle("PixelBlendr Auto-Reapply")
                .setContentText(detail == null ? "Active" : detail)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setColor(0xFF00F0FF)
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(
                        null, "Reapply Now", reapplyPi).build())
                .addAction(new Notification.Action.Builder(
                        null, "Stop", stopPi).build())
                .build();
    }
}
