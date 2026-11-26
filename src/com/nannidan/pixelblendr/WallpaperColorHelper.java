package com.nannidan.pixelblendr;

import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Color;
import android.util.Log;

/**
 * Extracts live Material You seed palettes from Home and Lock wallpapers
 * using Android's WallpaperManager.getWallpaperColors() API without root.
 */
public final class WallpaperColorHelper {
    private static final String TAG = "PixelBlendrWallpaper";

    /** Holds extracted ARGB swatches and hints for a single wallpaper target. */
    public static final class WallpaperPalette {
        public final int primary;
        public final int secondary;
        public final int tertiary;
        public final boolean supportsDarkTheme;
        public final boolean fromSystem;

        public WallpaperPalette(
                int primary,
                int secondary,
                int tertiary,
                boolean supportsDarkTheme,
                boolean fromSystem) {
            this.primary = primary;
            this.secondary = secondary;
            this.tertiary = tertiary;
            this.supportsDarkTheme = supportsDarkTheme;
            this.fromSystem = fromSystem;
        }
    }

    private WallpaperColorHelper() {}

    /** Reads Home or Lock wallpaper palette safely, falling back to neon defaults if unavailable. */
    public static WallpaperPalette extract(Context context, int whichFlag) {
        int defPri = whichFlag == WallpaperManager.FLAG_LOCK ? 0xFF00FFC8 : 0xFF00F0FF;
        int defSec = whichFlag == WallpaperManager.FLAG_LOCK ? 0xFF9D00FF : 0xFFFF00AA;
        int defTer = 0xFF39FF14;

        if (context == null) {
            return new WallpaperPalette(defPri, defSec, defTer, true, false);
        }
        try {
            WallpaperManager wm = WallpaperManager.getInstance(context.getApplicationContext());
            if (wm == null) {
                return new WallpaperPalette(defPri, defSec, defTer, true, false);
            }
            WallpaperColors colors = wm.getWallpaperColors(whichFlag);
            if (colors == null && whichFlag == WallpaperManager.FLAG_LOCK) {
                colors = wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM);
            }
            if (colors == null) {
                return new WallpaperPalette(defPri, defSec, defTer, true, false);
            }
            Color p = colors.getPrimaryColor();
            Color s = colors.getSecondaryColor();
            Color t = colors.getTertiaryColor();

            int pi = p != null ? p.toArgb() : defPri;
            int si = s != null ? s.toArgb() : shiftHue(pi, 35f);
            int ti = t != null ? t.toArgb() : shiftHue(pi, 65f);
            boolean darkHint = (colors.getColorHints() & WallpaperColors.HINT_SUPPORTS_DARK_THEME) != 0;
            return new WallpaperPalette(pi, si, ti, darkHint, true);
        } catch (Throwable tr) {
            Log.w(TAG, "Unable to read WallpaperColors(" + whichFlag + "): " + tr.getMessage());
            return new WallpaperPalette(defPri, defSec, defTer, true, false);
        }
    }

    private static int shiftHue(int argb, float deltaDeg) {
        float[] hsv = new float[3];
        Color.colorToHSV(argb, hsv);
        hsv[0] = (hsv[0] + deltaDeg) % 360f;
        if (hsv[0] < 0f) {
            hsv[0] += 360f;
        }
        hsv[1] = Math.max(0.35f, hsv[1]);
        hsv[2] = Math.max(0.45f, hsv[2]);
        return Color.HSVToColor(hsv);
    }
}
