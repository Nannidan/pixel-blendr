package com.nannidan.pixelblendr;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Restores AutoReapplyService and re-applies the active Monet palette on
 * device boot, package replacement, or wallpaper changes.
 */
public class BootAndWallpaperReceiver extends BroadcastReceiver {
    private static final String TAG = "PixelBlendrReceiver";
    private static final long SELF_APPLY_GUARD_MS = 2500L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        String action = intent.getAction();
        if (action == null) {
            return;
        }
        Context app = context.getApplicationContext();
        if (!BlendrConfig.isAutoReapplyEnabled(app)) {
            return;
        }

        boolean isWallpaper = Intent.ACTION_WALLPAPER_CHANGED.equals(action);
        if (isWallpaper) {
            if (!BlendrConfig.isReapplyOnWallpaper(app)) {
                return;
            }
            if (MonetEngine.wasRecentlyAppliedByUs(SELF_APPLY_GUARD_MS)) {
                Log.d(TAG, "Skipping self-triggered WALLPAPER_CHANGED broadcast");
                return;
            }
        }

        Log.i(TAG, "Received " + action + "; applying theme" + (isWallpaper ? "" : " and ensuring AutoReapplyService"));
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            AutoReapplyService.startDaemon(app);
        }

        PendingResult pending = goAsync();
        BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(app);
        MonetEngine.applyThemeAsync(app, snap, true, report -> {
            try {
                Log.i(TAG, "Receiver apply (" + action + "): ok=" + report.success);
            } finally {
                pending.finish();
            }
        });
    }
}
