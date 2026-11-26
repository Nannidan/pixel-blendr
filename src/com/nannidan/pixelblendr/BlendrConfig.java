package com.nannidan.pixelblendr;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Persistent configuration store for PixelBlendr Monet settings, contrast levels,
 * auto-reapply behavior, and Quick Settings tile modes.
 */
public final class BlendrConfig {
    private static final String PREFS_NAME = "pixel_blendr_prefs";

    public static final String ACTION_CONFIG_CHANGED = "com.nannidan.pixelblendr.ACTION_CONFIG_CHANGED";

    public static final String SOURCE_PRESET = "preset";
    public static final String SOURCE_WALLPAPER = "home_wallpaper";

    public static final String STYLE_TONAL_SPOT = "TONAL_SPOT";
    public static final String STYLE_VIBRANT = "VIBRANT";
    public static final String STYLE_EXPRESSIVE = "EXPRESSIVE";
    public static final String STYLE_SPRITZ = "SPRITZ";
    public static final String STYLE_RAINBOW = "RAINBOW";
    public static final String STYLE_FRUIT_SALAD = "FRUIT_SALAD";
    public static final String STYLE_MONOCHROMATIC = "MONOCHROMATIC";
    public static final String STYLE_CLOCK = "CLOCK";
    public static final String STYLE_CLOCK_VIBRANT = "CLOCK_VIBRANT";

    public static final List<String> ALL_STYLES = Collections.unmodifiableList(Arrays.asList(
            STYLE_TONAL_SPOT,
            STYLE_VIBRANT,
            STYLE_EXPRESSIVE,
            STYLE_SPRITZ,
            STYLE_RAINBOW,
            STYLE_FRUIT_SALAD,
            STYLE_MONOCHROMATIC,
            STYLE_CLOCK,
            STYLE_CLOCK_VIBRANT
    ));

    public static final int NIGHT_AUTO = 0;
    public static final int NIGHT_LIGHT = 1;
    public static final int NIGHT_DARK = 2;
    public static final int NIGHT_AMOLED_BLACK = 3;

    public static final int TILE_MODE_CYCLE_PRESETS = 0;
    public static final int TILE_MODE_CYBER_MONO = 1;

    private static final String KEY_SEED_HEX = "seed_hex";
    private static final String KEY_ACCENT_HEX = "accent_hex";
    private static final String KEY_USE_SEPARATE_ACCENT = "use_separate_accent";
    private static final String KEY_COLOR_SOURCE = "color_source";
    private static final String KEY_PIN_SEED_WP = "pin_seed_in_wp_mode";
    private static final String KEY_THEME_STYLE = "theme_style";
    private static final String KEY_CONTRAST_LEVEL = "contrast_level";
    private static final String KEY_HIGH_TEXT_CONTRAST = "high_text_contrast";
    private static final String KEY_COLOR_BOTH = "color_both";
    private static final String KEY_COLOR_INDEX = "color_index";
    private static final String KEY_NIGHT_MODE = "night_mode";
    private static final String KEY_AMOLED_PURE = "amoled_pure_contrast";
    private static final String KEY_AUTO_REAPPLY = "auto_reapply_enabled";
    private static final String KEY_REAPPLY_WALLPAPER = "reapply_on_wallpaper";
    private static final String KEY_REAPPLY_SHIZUKU = "reapply_on_shizuku";
    private static final String KEY_QS_TILE_MODE = "qs_tile_mode";
    private static final String KEY_ACTIVE_PRESET_IDX = "active_preset_idx";
    private static final String KEY_CYBER_MONO_STATE = "cyber_mono_state";
    private static final String KEY_LAST_APPLY_SUMMARY = "last_apply_summary";

    private static final Pattern HEX6_PATTERN = Pattern.compile("^[0-9A-Fa-f]{6}$");
    private static final Pattern HEX8_PATTERN = Pattern.compile("^[0-9A-Fa-f]{8}$");
    private static final Pattern HEX3_PATTERN = Pattern.compile("^[0-9A-Fa-f]{3}$");

    /** Immutable snapshot of active Monet settings for thread-safe application. */
    public static final class Snapshot {
        public final String seedHex;
        public final String accentHex;
        public final boolean useSeparateAccent;
        public final String colorSource;
        public final boolean pinSeedInWallpaperMode;
        public final String themeStyle;
        public final float contrastLevel;
        public final boolean highTextContrast;
        public final int colorBoth;
        public final int colorIndex;
        public final int nightModeChoice;
        public final boolean amoledPureContrast;

        public Snapshot(
                String seedHex,
                String accentHex,
                boolean useSeparateAccent,
                String colorSource,
                boolean pinSeedInWallpaperMode,
                String themeStyle,
                float contrastLevel,
                boolean highTextContrast,
                int colorBoth,
                int colorIndex,
                int nightModeChoice,
                boolean amoledPureContrast) {
            this.seedHex = sanitizeHex6(seedHex, "00F0FF");
            this.accentHex = sanitizeHex6(accentHex, "FF00AA");
            this.useSeparateAccent = useSeparateAccent;
            this.colorSource = sanitizeColorSource(colorSource);
            this.pinSeedInWallpaperMode = pinSeedInWallpaperMode;
            this.themeStyle = sanitizeStyle(themeStyle);
            this.contrastLevel = clampContrast(contrastLevel);
            this.highTextContrast = highTextContrast;
            this.colorBoth = colorBoth == 0 ? 0 : 1;
            this.colorIndex = clampColorIndex(colorIndex);
            this.nightModeChoice = clampNightMode(nightModeChoice);
            this.amoledPureContrast = amoledPureContrast;
        }
    }

    private BlendrConfig() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Captures a thread-safe snapshot of the current persisted configuration. */
    public static Snapshot getSnapshot(Context context) {
        SharedPreferences p = prefs(context);
        return new Snapshot(
                p.getString(KEY_SEED_HEX, "00F0FF"),
                p.getString(KEY_ACCENT_HEX, "FF00AA"),
                p.getBoolean(KEY_USE_SEPARATE_ACCENT, false),
                p.getString(KEY_COLOR_SOURCE, SOURCE_PRESET),
                p.getBoolean(KEY_PIN_SEED_WP, false),
                p.getString(KEY_THEME_STYLE, STYLE_VIBRANT),
                p.getFloat(KEY_CONTRAST_LEVEL, 0.0f),
                p.getBoolean(KEY_HIGH_TEXT_CONTRAST, false),
                p.getInt(KEY_COLOR_BOTH, 1),
                p.getInt(KEY_COLOR_INDEX, 0),
                p.getInt(KEY_NIGHT_MODE, NIGHT_DARK),
                p.getBoolean(KEY_AMOLED_PURE, false)
        );
    }

    /** Applies a PresetManager.Preset into active SharedPreferences configuration. */
    public static void applyPresetToConfig(Context context, PresetManager.Preset preset) {
        if (preset == null) {
            return;
        }
        prefs(context).edit()
                .putString(KEY_SEED_HEX, sanitizeHex6(preset.seedHex, "00F0FF"))
                .putString(KEY_ACCENT_HEX, sanitizeHex6(preset.accentHex, "FF00AA"))
                .putBoolean(KEY_USE_SEPARATE_ACCENT, preset.useSeparateAccent)
                .putString(KEY_COLOR_SOURCE, sanitizeColorSource(preset.colorSource))
                .putString(KEY_THEME_STYLE, sanitizeStyle(preset.themeStyle))
                .putFloat(KEY_CONTRAST_LEVEL, clampContrast(preset.contrastLevel))
                .putInt(KEY_COLOR_BOTH, preset.colorBoth == 0 ? 0 : 1)
                .putInt(KEY_COLOR_INDEX, clampColorIndex(preset.colorIndex))
                .putBoolean(KEY_AMOLED_PURE, preset.amoledPureContrast)
                .apply();
        notifyConfigChanged(context);
    }

    /** Atomically switches configuration between Monochrome AMOLED and Cyberpunk Neon. */
    public static void applyCyberOrMono(Context context, boolean toMono) {
        SharedPreferences.Editor ed = prefs(context).edit();
        ed.putBoolean(KEY_CYBER_MONO_STATE, toMono);
        ed.putString(KEY_COLOR_SOURCE, SOURCE_PRESET);
        if (toMono) {
            ed.putString(KEY_THEME_STYLE, STYLE_MONOCHROMATIC);
            ed.putString(KEY_SEED_HEX, "FFFFFF");
            ed.putBoolean(KEY_USE_SEPARATE_ACCENT, false);
            ed.putFloat(KEY_CONTRAST_LEVEL, 1.0f);
            ed.putBoolean(KEY_AMOLED_PURE, true);
            ed.putInt(KEY_NIGHT_MODE, NIGHT_AMOLED_BLACK);
        } else {
            ed.putString(KEY_THEME_STYLE, STYLE_VIBRANT);
            ed.putString(KEY_SEED_HEX, "00F0FF");
            ed.putString(KEY_ACCENT_HEX, "FF00AA");
            ed.putBoolean(KEY_USE_SEPARATE_ACCENT, true);
            ed.putFloat(KEY_CONTRAST_LEVEL, 0.50f);
            ed.putBoolean(KEY_AMOLED_PURE, true);
            ed.putInt(KEY_NIGHT_MODE, NIGHT_DARK);
        }
        ed.apply();
        notifyConfigChanged(context);
    }

    public static void setSeedHex(Context context, String hex) {
        prefs(context).edit().putString(KEY_SEED_HEX, sanitizeHex6(hex, "00F0FF")).apply();
        notifyConfigChanged(context);
    }

    public static void setAccentHex(Context context, String hex) {
        prefs(context).edit().putString(KEY_ACCENT_HEX, sanitizeHex6(hex, "FF00AA")).apply();
        notifyConfigChanged(context);
    }

    public static void setUseSeparateAccent(Context context, boolean separate) {
        prefs(context).edit().putBoolean(KEY_USE_SEPARATE_ACCENT, separate).apply();
        notifyConfigChanged(context);
    }

    public static void setColorSource(Context context, String source) {
        prefs(context).edit().putString(KEY_COLOR_SOURCE, sanitizeColorSource(source)).apply();
        notifyConfigChanged(context);
    }

    public static void setPinSeedInWallpaperMode(Context context, boolean pin) {
        prefs(context).edit().putBoolean(KEY_PIN_SEED_WP, pin).apply();
        notifyConfigChanged(context);
    }

    public static void setThemeStyle(Context context, String style) {
        prefs(context).edit().putString(KEY_THEME_STYLE, sanitizeStyle(style)).apply();
        notifyConfigChanged(context);
    }

    public static void setContrastLevel(Context context, float contrast) {
        prefs(context).edit().putFloat(KEY_CONTRAST_LEVEL, clampContrast(contrast)).apply();
        notifyConfigChanged(context);
    }

    public static void setHighTextContrast(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_HIGH_TEXT_CONTRAST, enabled).apply();
        notifyConfigChanged(context);
    }

    public static void setColorBoth(Context context, int colorBoth) {
        prefs(context).edit().putInt(KEY_COLOR_BOTH, colorBoth == 0 ? 0 : 1).apply();
        notifyConfigChanged(context);
    }

    public static void setColorIndex(Context context, int index) {
        prefs(context).edit().putInt(KEY_COLOR_INDEX, clampColorIndex(index)).apply();
        notifyConfigChanged(context);
    }

    public static void setNightModeChoice(Context context, int mode) {
        prefs(context).edit().putInt(KEY_NIGHT_MODE, clampNightMode(mode)).apply();
        notifyConfigChanged(context);
    }

    public static void setAmoledPureContrast(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_AMOLED_PURE, enabled).apply();
        notifyConfigChanged(context);
    }

    public static boolean isAutoReapplyEnabled(Context context) {
        return prefs(context).getBoolean(KEY_AUTO_REAPPLY, false);
    }

    public static void setAutoReapplyEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_AUTO_REAPPLY, enabled).apply();
        notifyConfigChanged(context);
    }

    public static boolean isReapplyOnWallpaper(Context context) {
        return prefs(context).getBoolean(KEY_REAPPLY_WALLPAPER, true);
    }

    public static void setReapplyOnWallpaper(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_REAPPLY_WALLPAPER, enabled).apply();
        notifyConfigChanged(context);
    }

    public static boolean isReapplyOnShizuku(Context context) {
        return prefs(context).getBoolean(KEY_REAPPLY_SHIZUKU, true);
    }

    public static void setReapplyOnShizuku(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_REAPPLY_SHIZUKU, enabled).apply();
        notifyConfigChanged(context);
    }

    public static int getQsTileMode(Context context) {
        int mode = prefs(context).getInt(KEY_QS_TILE_MODE, TILE_MODE_CYCLE_PRESETS);
        return mode == TILE_MODE_CYBER_MONO ? TILE_MODE_CYBER_MONO : TILE_MODE_CYCLE_PRESETS;
    }

    public static void setQsTileMode(Context context, int mode) {
        int clean = mode == TILE_MODE_CYBER_MONO ? TILE_MODE_CYBER_MONO : TILE_MODE_CYCLE_PRESETS;
        prefs(context).edit().putInt(KEY_QS_TILE_MODE, clean).apply();
        notifyConfigChanged(context);
    }

    public static int getActivePresetIndex(Context context) {
        return Math.max(0, prefs(context).getInt(KEY_ACTIVE_PRESET_IDX, 0));
    }

    public static void setActivePresetIndex(Context context, int idx) {
        prefs(context).edit().putInt(KEY_ACTIVE_PRESET_IDX, Math.max(0, idx)).apply();
    }

    public static boolean getCyberMonoState(Context context) {
        return prefs(context).getBoolean(KEY_CYBER_MONO_STATE, false);
    }

    public static void setCyberMonoState(Context context, boolean monoActive) {
        prefs(context).edit().putBoolean(KEY_CYBER_MONO_STATE, monoActive).apply();
    }

    public static String getLastApplySummary(Context context) {
        return prefs(context).getString(KEY_LAST_APPLY_SUMMARY, "");
    }

    public static void setLastApplySummary(Context context, String summary) {
        prefs(context).edit().putString(KEY_LAST_APPLY_SUMMARY, summary == null ? "" : summary).apply();
    }

    /** Broadcasts internal config updates and asks Quick Settings Tile to refresh. */
    public static void notifyConfigChanged(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        Intent intent = new Intent(ACTION_CONFIG_CHANGED);
        intent.setPackage(app.getPackageName());
        app.sendBroadcast(intent);
        BlendrTileService.requestSync(app);
    }

    /** Returns true if raw text parses into a valid 3-, 6-, or 8-digit hex color. */
    public static boolean isValidHexInput(String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1);
        }
        return HEX6_PATTERN.matcher(trimmed).matches()
                || HEX8_PATTERN.matcher(trimmed).matches()
                || HEX3_PATTERN.matcher(trimmed).matches();
    }

    /** Normalizes a color hex string into uppercase 6-char RRGGBB without '#'. */
    public static String sanitizeHex6(String raw, String fallback) {
        String safeFallback = (fallback != null && HEX6_PATTERN.matcher(fallback).matches())
                ? fallback.toUpperCase(Locale.US)
                : "00F0FF";
        if (raw == null) {
            return safeFallback;
        }
        String s = raw.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (HEX6_PATTERN.matcher(s).matches()) {
            return s.toUpperCase(Locale.US);
        }
        if (HEX8_PATTERN.matcher(s).matches()) {
            return s.substring(2).toUpperCase(Locale.US);
        }
        if (HEX3_PATTERN.matcher(s).matches()) {
            char r = s.charAt(0);
            char g = s.charAt(1);
            char b = s.charAt(2);
            return ("" + r + r + g + g + b + b).toUpperCase(Locale.US);
        }
        return safeFallback;
    }

    /** Converts a 6-char hex string into an opaque ARGB color int. */
    public static int parseOpaqueColor(String hex6, int fallbackColor) {
        if (!isValidHexInput(hex6)) {
            return fallbackColor;
        }
        String clean = sanitizeHex6(hex6, toHex6(fallbackColor));
        try {
            return 0xFF000000 | Integer.parseInt(clean, 16);
        } catch (NumberFormatException e) {
            return fallbackColor;
        }
    }

    /** Formats an ARGB int into an uppercase 6-char RRGGBB hex string. */
    public static String toHex6(int argb) {
        return String.format(Locale.US, "%06X", argb & 0x00FFFFFF);
    }

    public static String sanitizeColorSource(String source) {
        return SOURCE_WALLPAPER.equals(source) ? SOURCE_WALLPAPER : SOURCE_PRESET;
    }

    public static String sanitizeStyle(String style) {
        if (style != null) {
            String upper = style.trim().toUpperCase(Locale.US);
            if (ALL_STYLES.contains(upper)) {
                return upper;
            }
        }
        return STYLE_VIBRANT;
    }

    public static float clampContrast(float val) {
        if (Float.isNaN(val)) {
            return 0.0f;
        }
        return Math.max(-1.0f, Math.min(1.0f, val));
    }

    public static int clampColorIndex(int index) {
        return Math.max(0, Math.min(3, index));
    }

    public static int clampNightMode(int mode) {
        if (mode < NIGHT_AUTO || mode > NIGHT_AMOLED_BLACK) {
            return NIGHT_DARK;
        }
        return mode;
    }
}
