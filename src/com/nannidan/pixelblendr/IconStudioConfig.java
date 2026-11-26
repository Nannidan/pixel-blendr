package com.nannidan.pixelblendr;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persistent configuration store for Module 4 (APK Icon Studio + Icons8 Integration).
 */
public final class IconStudioConfig {
    private static final String PREFS_NAME = "pixel_blendr_icons";

    public static final String[] ICONS8_STYLES = {
            "neon", "fluency", "color", "ios-glyphs", "dusk", "3d-fluency"
    };

    public static final int SHAPE_CIRCLE = 0;
    public static final int SHAPE_SQUIRCLE = 1;
    public static final int SHAPE_ROUNDED_SQUARE = 2;
    public static final int SHAPE_HEXAGON = 3;
    public static final int SHAPE_TEARDROP = 4;
    public static final int SHAPE_ADAPTIVE_NONE = 5;

    public static final int BG_AMOLED_BLACK = 0;
    public static final int BG_MONET_SYNC = 1;
    public static final int BG_CUSTOM_HEX = 2;
    public static final int BG_TRANSPARENT = 3;

    public static final int TINT_NONE = 0;
    public static final int TINT_MONOCHROME = 1;
    public static final int TINT_DUOTONE = 2;

    /** Immutable snapshot of Icon Studio customization settings. */
    public static final class Snapshot {
        public final String icons8ApiKey;
        public final String icons8Style;
        public final int shapeMask;
        public final int bgMode;
        public final String customBgHex;
        public final int strokeWidthPx;
        public final String strokeHex;
        public final int iconScalePct;
        public final int outerGlowPct;
        public final int tintMode;
        public final String tintPrimaryHex;
        public final String tintSecondaryHex;
        public final boolean monetSyncEffects;
        public final boolean dropShadow;
        public final boolean extractAdaptiveForeground;
        public final String targetPackage;
        public final String targetActivity;
        public final String targetLabel;

        public Snapshot(
                String icons8ApiKey,
                String icons8Style,
                int shapeMask,
                int bgMode,
                String customBgHex,
                int strokeWidthPx,
                String strokeHex,
                int iconScalePct,
                int outerGlowPct,
                int tintMode,
                String tintPrimaryHex,
                String tintSecondaryHex,
                boolean monetSyncEffects,
                boolean dropShadow,
                boolean extractAdaptiveForeground,
                String targetPackage,
                String targetActivity,
                String targetLabel) {
            this.icons8ApiKey = icons8ApiKey == null ? "" : icons8ApiKey.trim();
            this.icons8Style = sanitizeStyle(icons8Style);
            this.shapeMask = Math.max(0, Math.min(5, shapeMask));
            this.bgMode = Math.max(0, Math.min(3, bgMode));
            this.customBgHex = BlendrConfig.sanitizeHex6(customBgHex, "09151E");
            this.strokeWidthPx = Math.max(0, Math.min(6, strokeWidthPx));
            this.strokeHex = BlendrConfig.sanitizeHex6(strokeHex, "00F0FF");
            this.iconScalePct = Math.max(40, Math.min(115, iconScalePct));
            this.outerGlowPct = Math.max(0, Math.min(100, outerGlowPct));
            this.tintMode = Math.max(0, Math.min(2, tintMode));
            this.tintPrimaryHex = BlendrConfig.sanitizeHex6(tintPrimaryHex, "00F0FF");
            this.tintSecondaryHex = BlendrConfig.sanitizeHex6(tintSecondaryHex, "FF00AA");
            this.monetSyncEffects = monetSyncEffects;
            this.dropShadow = dropShadow;
            this.extractAdaptiveForeground = extractAdaptiveForeground;
            this.targetPackage = targetPackage == null ? "" : targetPackage.trim();
            this.targetActivity = targetActivity == null ? "" : targetActivity.trim();
            this.targetLabel = targetLabel == null ? "" : targetLabel.trim();
        }
    }

    private IconStudioConfig() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static Snapshot getSnapshot(Context context) {
        SharedPreferences p = prefs(context);
        return new Snapshot(
                p.getString("icons8_api_key", ""),
                p.getString("icons8_style", "neon"),
                p.getInt("shape_mask", SHAPE_SQUIRCLE),
                p.getInt("bg_mode", BG_AMOLED_BLACK),
                p.getString("custom_bg_hex", "09151E"),
                p.getInt("stroke_width", 3),
                p.getString("stroke_hex", "00F0FF"),
                p.getInt("icon_scale", 70),
                p.getInt("outer_glow", 55),
                p.getInt("tint_mode", TINT_NONE),
                p.getString("tint_primary_hex", "00F0FF"),
                p.getString("tint_secondary_hex", "FF00AA"),
                p.getBoolean("monet_sync_effects", true),
                p.getBoolean("drop_shadow", true),
                p.getBoolean("extract_adaptive_fg", true),
                p.getString("target_pkg", ""),
                p.getString("target_cls", ""),
                p.getString("target_label", "")
        );
    }

    public static void setIcons8ApiKey(Context context, String key) {
        prefs(context).edit().putString("icons8_api_key", key == null ? "" : key.trim()).apply();
    }

    public static void setIcons8Style(Context context, String style) {
        prefs(context).edit().putString("icons8_style", sanitizeStyle(style)).apply();
    }

    public static void setShapeMask(Context context, int shape) {
        prefs(context).edit().putInt("shape_mask", Math.max(0, Math.min(5, shape))).apply();
    }

    public static void setBgMode(Context context, int bgMode) {
        prefs(context).edit().putInt("bg_mode", Math.max(0, Math.min(3, bgMode))).apply();
    }

    public static void setCustomBgHex(Context context, String hex) {
        prefs(context).edit().putString("custom_bg_hex", BlendrConfig.sanitizeHex6(hex, "09151E")).apply();
    }

    public static void setStrokeWidthPx(Context context, int widthPx) {
        prefs(context).edit().putInt("stroke_width", Math.max(0, Math.min(6, widthPx))).apply();
    }

    public static void setStrokeHex(Context context, String hex) {
        prefs(context).edit().putString("stroke_hex", BlendrConfig.sanitizeHex6(hex, "00F0FF")).apply();
    }

    public static void setIconScalePct(Context context, int pct) {
        prefs(context).edit().putInt("icon_scale", Math.max(40, Math.min(115, pct))).apply();
    }

    public static void setOuterGlowPct(Context context, int pct) {
        prefs(context).edit().putInt("outer_glow", Math.max(0, Math.min(100, pct))).apply();
    }

    public static void setTintMode(Context context, int mode) {
        prefs(context).edit().putInt("tint_mode", Math.max(0, Math.min(2, mode))).apply();
    }

    public static void setTintPrimaryHex(Context context, String hex) {
        prefs(context).edit().putString("tint_primary_hex", BlendrConfig.sanitizeHex6(hex, "00F0FF")).apply();
    }

    public static void setTintSecondaryHex(Context context, String hex) {
        prefs(context).edit().putString("tint_secondary_hex", BlendrConfig.sanitizeHex6(hex, "FF00AA")).apply();
    }

    public static void setMonetSyncEffects(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("monet_sync_effects", enabled).apply();
    }

    public static void setDropShadow(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("drop_shadow", enabled).apply();
    }

    public static void setExtractAdaptiveForeground(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("extract_adaptive_fg", enabled).apply();
    }

    public static void setTargetApp(Context context, String pkg, String cls, String label) {
        prefs(context).edit()
                .putString("target_pkg", pkg == null ? "" : pkg.trim())
                .putString("target_cls", cls == null ? "" : cls.trim())
                .putString("target_label", label == null ? "" : label.trim())
                .apply();
    }

    private static String sanitizeStyle(String style) {
        if (style != null) {
            String lower = style.trim().toLowerCase(java.util.Locale.US);
            for (String s : ICONS8_STYLES) {
                if (s.equals(lower)) {
                    return s;
                }
            }
        }
        return "neon";
    }
}
