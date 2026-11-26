package com.nannidan.pixelblendr;

import android.app.UiModeManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Core ColorBlendr-style Monet engine for Android 14-17:
 * non-destructively merges Settings.Secure.theme_customization_overlay_packages,
 * manages contrast_level / high_text_contrast_enabled / night mode, and pulses
 * _applied_timestamp for instant rebootless SystemUI reload.
 */
public final class MonetEngine {
    private static final String TAG = "PixelBlendrMonet";

    public static final String SECURE_OVERLAY_PACKAGES = "theme_customization_overlay_packages";
    public static final String SECURE_CONTRAST_LEVEL = "contrast_level";
    public static final String SECURE_HIGH_TEXT_CONTRAST = "high_text_contrast_enabled";
    public static final String SECURE_UI_NIGHT_MODE = "ui_night_mode";

    public static final String KEY_THEME_STYLE = "android.theme.customization.theme_style";
    public static final String KEY_COLOR_SOURCE = "android.theme.customization.color_source";
    public static final String KEY_SYSTEM_PALETTE = "android.theme.customization.system_palette";
    public static final String KEY_ACCENT_COLOR = "android.theme.customization.accent_color";
    public static final String KEY_COLOR_BOTH = "android.theme.customization.color_both";
    public static final String KEY_COLOR_INDEX = "android.theme.customization.color_index";
    public static final String KEY_APPLIED_TIMESTAMP = "_applied_timestamp";

    /** Structured outcome of a theme application or inspection call. */
    public static final class ApplyReport {
        public final boolean success;
        public final String message;
        public final String payloadJson;
        public final long appliedTimestamp;

        public ApplyReport(boolean success, String message, String payloadJson, long appliedTimestamp) {
            this.success = success;
            this.message = message;
            this.payloadJson = payloadJson;
            this.appliedTimestamp = appliedTimestamp;
        }
    }

    /** Snapshot of live Monet settings currently stored on the device. */
    public static final class LiveSystemState {
        public final String overlayJsonPretty;
        public final String contrastLevel;
        public final String highTextContrast;
        public final String uiNightMode;

        public LiveSystemState(
                String overlayJsonPretty,
                String contrastLevel,
                String highTextContrast,
                String uiNightMode) {
            this.overlayJsonPretty = overlayJsonPretty;
            this.contrastLevel = contrastLevel;
            this.highTextContrast = highTextContrast;
            this.uiNightMode = uiNightMode;
        }
    }

    public interface ApplyCallback {
        void onComplete(ApplyReport report);
    }

    public interface InspectCallback {
        void onResult(LiveSystemState state);
    }

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService APPLY_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PixelBlendr-Monet");
        t.setDaemon(true);
        return t;
    });

    private static volatile long lastSelfApplyElapsedMs = 0L;

    private MonetEngine() {}

    /** Returns true if PixelBlendr itself applied a theme within windowMs (prevents wallpaper loops). */
    public static boolean wasRecentlyAppliedByUs(long windowMs) {
        long last = lastSelfApplyElapsedMs;
        if (last <= 0L) {
            return false;
        }
        return (SystemClock.elapsedRealtime() - last) <= windowMs;
    }

    /**
     * Non-destructively merges PixelBlendr Monet keys into existing
     * theme_customization_overlay_packages JSON while preserving all unrelated system keys.
     * Safely recovers from null, empty, "null", or malformed JSON.
     */
    public static String mergeOverlayPackagesJson(
            String existingRaw,
            BlendrConfig.Snapshot snap,
            boolean forceTimestampBump) {
        JSONObject obj = parseObjectSafely(existingRaw);
        try {
            obj.put(KEY_THEME_STYLE, BlendrConfig.sanitizeStyle(snap.themeStyle));
            obj.put(KEY_COLOR_SOURCE, BlendrConfig.sanitizeColorSource(snap.colorSource));
            obj.put(KEY_COLOR_BOTH, snap.colorBoth == 1 ? "1" : "0");
            obj.put(KEY_COLOR_INDEX, String.valueOf(BlendrConfig.clampColorIndex(snap.colorIndex)));

            boolean includeSeedHex = BlendrConfig.SOURCE_PRESET.equals(snap.colorSource)
                    || snap.pinSeedInWallpaperMode;
            if (includeSeedHex) {
                String seed = BlendrConfig.sanitizeHex6(snap.seedHex, "00F0FF");
                String accent = snap.useSeparateAccent
                        ? BlendrConfig.sanitizeHex6(snap.accentHex, seed)
                        : seed;
                obj.put(KEY_SYSTEM_PALETTE, seed);
                obj.put(KEY_ACCENT_COLOR, accent);
            } else {
                obj.remove(KEY_SYSTEM_PALETTE);
                obj.remove(KEY_ACCENT_COLOR);
            }

            long prevTs = obj.optLong(KEY_APPLIED_TIMESTAMP, 0L);
            long nowTs = System.currentTimeMillis();
            long nextTs = Math.max(nowTs, prevTs + (forceTimestampBump ? 2L : 1L));
            obj.put(KEY_APPLIED_TIMESTAMP, nextTs);
        } catch (Exception e) {
            Log.e(TAG, "Unexpected JSON merge error", e);
        }
        return obj.toString();
    }

    /** Builds a stock-reset JSON preserving unrelated keys (fonts, icon packs, clocks). */
    public static String buildStockResetJson(String existingRaw) {
        JSONObject obj = parseObjectSafely(existingRaw);
        try {
            obj.remove(KEY_SYSTEM_PALETTE);
            obj.remove(KEY_ACCENT_COLOR);
            obj.put(KEY_COLOR_SOURCE, BlendrConfig.SOURCE_WALLPAPER);
            obj.put(KEY_THEME_STYLE, BlendrConfig.STYLE_TONAL_SPOT);
            obj.put(KEY_COLOR_BOTH, "1");
            obj.put(KEY_COLOR_INDEX, "0");
            long prevTs = obj.optLong(KEY_APPLIED_TIMESTAMP, 0L);
            long nextTs = Math.max(System.currentTimeMillis(), prevTs + 1L);
            obj.put(KEY_APPLIED_TIMESTAMP, nextTs);
        } catch (Exception e) {
            Log.e(TAG, "Unexpected JSON reset error", e);
        }
        return obj.toString();
    }

    private static JSONObject parseObjectSafely(String raw) {
        if (raw == null) {
            return new JSONObject();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
            return new JSONObject();
        }
        try {
            return new JSONObject(trimmed);
        } catch (Exception e) {
            Log.w(TAG, "Recovering from malformed existing overlay JSON: " + trimmed);
            return new JSONObject();
        }
    }

    /** Asynchronously applies the provided configuration snapshot via Shizuku / WRITE_SECURE_SETTINGS. */
    public static void applyThemeAsync(
            Context context,
            BlendrConfig.Snapshot snap,
            boolean forceReapply,
            ApplyCallback callback) {
        if (context == null || snap == null) {
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(
                        new ApplyReport(false, "Invalid context or snapshot", "{}", 0L)));
            }
            return;
        }
        Context app = context.getApplicationContext();
        APPLY_EXEC.execute(() -> {
            ApplyReport report = applyThemeBlocking(app, snap, forceReapply);
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(report));
            }
        });
    }

    /** Synchronously applies theme settings; must be invoked from a background thread. */
    public static ApplyReport applyThemeBlocking(
            Context context,
            BlendrConfig.Snapshot snap,
            boolean forceReapply) {
        Context app = context.getApplicationContext();
        String existingRaw = ShizukuBridge.readSecureSetting(app, SECURE_OVERLAY_PACKAGES);
        String mergedJson = mergeOverlayPackagesJson(existingRaw, snap, forceReapply);
        long ts = parseObjectSafely(mergedJson).optLong(KEY_APPLIED_TIMESTAMP, System.currentTimeMillis());

        if (!ShizukuBridge.canModifySecureSettings(app)) {
            return new ApplyReport(
                    false,
                    "Shizuku disconnected & WRITE_SECURE_SETTINGS not granted",
                    mergedJson,
                    ts);
        }

        lastSelfApplyElapsedMs = SystemClock.elapsedRealtime();

        float effectiveContrast = snap.amoledPureContrast ? 1.0f : snap.contrastLevel;
        String contrastStr = String.format(Locale.US, "%.2f", BlendrConfig.clampContrast(effectiveContrast));
        boolean contrastOk = ShizukuBridge.writeSecureSetting(app, SECURE_CONTRAST_LEVEL, contrastStr);
        boolean highTextOk = ShizukuBridge.writeSecureSetting(
                app, SECURE_HIGH_TEXT_CONTRAST, snap.highTextContrast ? "1" : "0");

        applyNightModeChoice(app, snap.nightModeChoice);

        boolean overlayOk = ShizukuBridge.writeSecureSetting(app, SECURE_OVERLAY_PACKAGES, mergedJson);
        if (overlayOk && forceReapply) {
            try {
                Thread.sleep(60L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            String pulsedJson = bumpTimestampOnly(mergedJson);
            if (ShizukuBridge.writeSecureSetting(app, SECURE_OVERLAY_PACKAGES, pulsedJson)) {
                mergedJson = pulsedJson;
                ts = parseObjectSafely(mergedJson).optLong(KEY_APPLIED_TIMESTAMP, ts + 1L);
            }
        }

        lastSelfApplyElapsedMs = SystemClock.elapsedRealtime();

        if (!overlayOk) {
            return new ApplyReport(
                    false,
                    "Failed writing theme_customization_overlay_packages (check Shizuku)",
                    mergedJson,
                    ts);
        }

        String summary = String.format(
                Locale.US,
                "Applied %s (%s #%s) • contrast=%s%s%s",
                snap.themeStyle,
                snap.colorSource,
                snap.seedHex,
                contrastStr,
                contrastOk ? "" : " [contrast skipped]",
                highTextOk ? "" : "");
        BlendrConfig.setLastApplySummary(app, summary);
        return new ApplyReport(true, summary, mergedJson, ts);
    }

    /** Restores clean stock wallpaper Monet parameters while preserving unrelated overlay keys. */
    public static void resetToStockAsync(Context context, ApplyCallback callback) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        APPLY_EXEC.execute(() -> {
            if (!ShizukuBridge.canModifySecureSettings(app)) {
                ApplyReport err = new ApplyReport(
                        false,
                        "Shizuku disconnected & WRITE_SECURE_SETTINGS not granted",
                        "{}",
                        0L);
                if (callback != null) {
                    MAIN_HANDLER.post(() -> callback.onComplete(err));
                }
                return;
            }
            lastSelfApplyElapsedMs = SystemClock.elapsedRealtime();
            String existingRaw = ShizukuBridge.readSecureSetting(app, SECURE_OVERLAY_PACKAGES);
            String resetJson = buildStockResetJson(existingRaw);
            boolean ok = ShizukuBridge.writeSecureSetting(app, SECURE_OVERLAY_PACKAGES, resetJson);
            ShizukuBridge.writeSecureSetting(app, SECURE_CONTRAST_LEVEL, "0.00");
            ShizukuBridge.writeSecureSetting(app, SECURE_HIGH_TEXT_CONTRAST, "0");
            lastSelfApplyElapsedMs = SystemClock.elapsedRealtime();

            long ts = parseObjectSafely(resetJson).optLong(KEY_APPLIED_TIMESTAMP, 0L);
            String msg = ok ? "Restored stock wallpaper Monet defaults" : "Reset failed";
            BlendrConfig.setLastApplySummary(app, msg);
            ApplyReport report = new ApplyReport(ok, msg, resetJson, ts);
            if (callback != null) {
                MAIN_HANDLER.post(() -> callback.onComplete(report));
            }
        });
    }

    /** Reads live system Monet JSON, contrast_level, high_text_contrast, and ui_night_mode. */
    public static void inspectSystemStateAsync(Context context, InspectCallback callback) {
        if (context == null || callback == null) {
            return;
        }
        Context app = context.getApplicationContext();
        APPLY_EXEC.execute(() -> {
            String rawJson = ShizukuBridge.readSecureSetting(app, SECURE_OVERLAY_PACKAGES);
            String pretty;
            if (rawJson == null || rawJson.trim().isEmpty()) {
                pretty = "(empty / unset on system)";
            } else {
                try {
                    pretty = new JSONObject(rawJson).toString(2);
                } catch (Exception e) {
                    pretty = rawJson;
                }
            }
            String contrast = nonNullOr(ShizukuBridge.readSecureSetting(app, SECURE_CONTRAST_LEVEL), "unset");
            String highText = nonNullOr(ShizukuBridge.readSecureSetting(app, SECURE_HIGH_TEXT_CONTRAST), "unset");
            String night = nonNullOr(ShizukuBridge.readSecureSetting(app, SECURE_UI_NIGHT_MODE), "unset");
            LiveSystemState state = new LiveSystemState(pretty, contrast, highText, night);
            MAIN_HANDLER.post(() -> callback.onResult(state));
        });
    }

    private static String bumpTimestampOnly(String jsonStr) {
        JSONObject obj = parseObjectSafely(jsonStr);
        try {
            long prev = obj.optLong(KEY_APPLIED_TIMESTAMP, 0L);
            obj.put(KEY_APPLIED_TIMESTAMP, Math.max(System.currentTimeMillis(), prev + 1L));
        } catch (Exception ignored) {
        }
        return obj.toString();
    }

    private static void applyNightModeChoice(Context context, int choice) {
        int uiMode;
        switch (choice) {
            case BlendrConfig.NIGHT_LIGHT:
                uiMode = UiModeManager.MODE_NIGHT_NO;
                break;
            case BlendrConfig.NIGHT_DARK:
            case BlendrConfig.NIGHT_AMOLED_BLACK:
                uiMode = UiModeManager.MODE_NIGHT_YES;
                break;
            case BlendrConfig.NIGHT_AUTO:
            default:
                uiMode = UiModeManager.MODE_NIGHT_AUTO;
                break;
        }
        ShizukuBridge.writeSecureSetting(context, SECURE_UI_NIGHT_MODE, String.valueOf(uiMode));
        ShizukuBridge.setSystemNightMode(uiMode);
    }

    private static String nonNullOr(String v, String fallback) {
        return v == null ? fallback : v;
    }
}
