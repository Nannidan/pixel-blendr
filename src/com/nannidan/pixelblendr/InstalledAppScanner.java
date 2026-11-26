package com.nannidan.pixelblendr;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Scans installed launcher apps via PackageManager (QUERY_ALL_PACKAGES) on a background
 * thread and rasterizes app icons safely into bounded 256x256 ARGB_8888 bitmaps.
 */
public final class InstalledAppScanner {
    private static final String TAG = "PixelBlendrAppScan";

    /** Represents an installed launchable application. */
    public static final class AppEntry {
        public final String label;
        public final String packageName;
        public final String activityName;

        public AppEntry(String label, String packageName, String activityName) {
            this.label = label;
            this.packageName = packageName;
            this.activityName = activityName;
        }
    }

    public interface ScanCallback {
        void onAppsLoaded(List<AppEntry> apps);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PixelBlendr-AppScan");
        t.setDaemon(true);
        return t;
    });

    private InstalledAppScanner() {}

    public static void scanAppsAsync(Context context, ScanCallback callback) {
        if (context == null || callback == null) {
            return;
        }
        Context app = context.getApplicationContext();
        EXEC.execute(() -> {
            List<AppEntry> entries = scanBlocking(app);
            MAIN.post(() -> callback.onAppsLoaded(entries));
        });
    }

    public static List<AppEntry> scanBlocking(Context context) {
        Map<String, AppEntry> dedup = new LinkedHashMap<>();
        try {
            PackageManager pm = context.getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(
                    mainIntent, PackageManager.ResolveInfoFlags.of(0));
            for (ResolveInfo ri : resolved) {
                if (ri == null || ri.activityInfo == null) {
                    continue;
                }
                String pkg = ri.activityInfo.packageName;
                String cls = ri.activityInfo.name;
                if (pkg == null || cls == null) {
                    continue;
                }
                String key = pkg + "/" + cls;
                if (dedup.containsKey(key)) {
                    continue;
                }
                CharSequence cs = ri.loadLabel(pm);
                String label = (cs != null && cs.length() > 0) ? cs.toString() : pkg;
                dedup.put(key, new AppEntry(label, pkg, cls));
            }
        } catch (Throwable t) {
            Log.w(TAG, "Installed app scan error: " + t.getMessage());
        }
        List<AppEntry> list = new ArrayList<>(dedup.values());
        Collections.sort(list, Comparator.comparing(a -> a.label.toLowerCase(java.util.Locale.US)));
        return list;
    }

    public static Bitmap loadAppIconBitmap(Context context, AppEntry entry, int sizePx) {
        boolean extractFg = context == null || IconStudioConfig.getSnapshot(context).extractAdaptiveForeground;
        return loadAppIconBitmap(context, entry, sizePx, extractFg);
    }

    public static Bitmap loadAppIconBitmap(
            Context context, AppEntry entry, int sizePx, boolean extractAdaptiveForeground) {
        if (context == null || entry == null) {
            return null;
        }
        int dim = Math.max(64, Math.min(256, sizePx));
        try {
            PackageManager pm = context.getPackageManager();
            Drawable d = pm.getActivityIcon(new android.content.ComponentName(entry.packageName, entry.activityName));
            if (d == null) {
                d = pm.getApplicationIcon(entry.packageName);
            }
            if (d == null) {
                return null;
            }
            if (extractAdaptiveForeground && d instanceof AdaptiveIconDrawable) {
                Drawable fg = ((AdaptiveIconDrawable) d).getForeground();
                if (fg != null) {
                    Bitmap fgBmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888);
                    Canvas fgCanvas = new Canvas(fgBmp);
                    int inset = Math.round(dim * 0.18f);
                    fg.setBounds(-inset, -inset, dim + inset, dim + inset);
                    fg.draw(fgCanvas);
                    if (hasVisiblePixels(fgBmp)) {
                        return fgBmp;
                    }
                    fgBmp.recycle();
                }
            }
            Bitmap bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            d.setBounds(0, 0, dim, dim);
            d.draw(canvas);
            return bmp;
        } catch (Throwable t) {
            Log.w(TAG, "Unable to load icon for " + entry.packageName + ": " + t.getMessage());
            return null;
        }
    }

    private static boolean hasVisiblePixels(Bitmap bmp) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        int step = Math.max(4, Math.min(w, h) / 16);
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                if (((bmp.getPixel(x, y) >>> 24) & 0xFF) > 16) {
                    return true;
                }
            }
        }
        return false;
    }
}
