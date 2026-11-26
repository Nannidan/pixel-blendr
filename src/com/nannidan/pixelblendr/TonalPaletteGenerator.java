package com.nannidan.pixelblendr;

import android.graphics.Color;

/**
 * Generates live Material You tonal ramps (Primary, Secondary, Tertiary, Surface/Neutral)
 * across tones [10..95] tailored to the selected Android 14-17 Monet style, contrast_level,
 * and AMOLED pure black mode.
 */
public final class TonalPaletteGenerator {
    public static final int[] TONES = {10, 20, 30, 40, 50, 60, 70, 80, 90, 95};

    /** Computed 4-channel tonal palette ready for live preview rendering. */
    public static final class Palette {
        public final int[] primary = new int[TONES.length];
        public final int[] secondary = new int[TONES.length];
        public final int[] tertiary = new int[TONES.length];
        public final int[] surface = new int[TONES.length];
        public final int previewBackground;
        public final int previewPrimary;
        public final int previewOnPrimary;
        public final int previewSecondary;
        public final int previewTertiary;
        public final int previewText;

        public Palette(int bg, int pri, int onPri, int sec, int ter, int txt) {
            this.previewBackground = bg;
            this.previewPrimary = pri;
            this.previewOnPrimary = onPri;
            this.previewSecondary = sec;
            this.previewTertiary = ter;
            this.previewText = txt;
        }
    }

    private TonalPaletteGenerator() {}

    /** Computes a tonal palette matching the provided configuration snapshot. */
    public static Palette generate(BlendrConfig.Snapshot snap) {
        int seedColor = BlendrConfig.parseOpaqueColor(snap.seedHex, 0xFF00F0FF);
        int accentColor = snap.useSeparateAccent
                ? BlendrConfig.parseOpaqueColor(snap.accentHex, seedColor)
                : seedColor;

        float[] seedHsl = rgbToHsl(seedColor);
        float[] accentHsl = rgbToHsl(accentColor);

        float baseHue = accentHsl[0];
        float baseSat = Math.max(0.18f, accentHsl[1]);
        float seedHue = seedHsl[0];

        float priHue = baseHue;
        float secHue = baseHue;
        float terHue = wrapHue(baseHue + 60f);
        float surHue = seedHue;

        float priSat = baseSat;
        float secSat = baseSat * 0.42f;
        float terSat = Math.min(1.0f, baseSat * 0.72f);
        float surSat = Math.min(0.14f, seedHsl[1] * 0.16f);

        String style = BlendrConfig.sanitizeStyle(snap.themeStyle);
        switch (style) {
            case BlendrConfig.STYLE_VIBRANT:
                priSat = Math.min(1.0f, Math.max(0.65f, baseSat * 1.15f));
                secHue = wrapHue(baseHue + 22f);
                secSat = Math.min(0.75f, baseSat * 0.65f);
                terHue = wrapHue(baseHue + 52f);
                terSat = Math.min(0.95f, baseSat * 0.90f);
                surSat = Math.min(0.18f, seedHsl[1] * 0.22f);
                break;
            case BlendrConfig.STYLE_EXPRESSIVE:
                priHue = wrapHue(baseHue + 240f);
                priSat = Math.min(0.95f, Math.max(0.55f, baseSat));
                secHue = wrapHue(baseHue + 15f);
                secSat = Math.min(0.70f, baseSat * 0.60f);
                terHue = wrapHue(baseHue + 75f);
                terSat = Math.min(0.95f, baseSat * 0.85f);
                surSat = Math.min(0.20f, seedHsl[1] * 0.25f);
                break;
            case BlendrConfig.STYLE_SPRITZ:
                priSat = Math.min(0.42f, baseSat * 0.45f);
                secSat = Math.min(0.28f, baseSat * 0.30f);
                terHue = wrapHue(baseHue + 30f);
                terSat = Math.min(0.45f, baseSat * 0.45f);
                surSat = 0.08f;
                break;
            case BlendrConfig.STYLE_RAINBOW:
                priSat = Math.min(1.0f, Math.max(0.70f, baseSat));
                secHue = wrapHue(baseHue + 120f);
                secSat = Math.min(0.85f, Math.max(0.55f, baseSat * 0.85f));
                terHue = wrapHue(baseHue + 240f);
                terSat = Math.min(0.90f, Math.max(0.60f, baseSat * 0.90f));
                surSat = 0.0f;
                break;
            case BlendrConfig.STYLE_FRUIT_SALAD:
                priHue = wrapHue(baseHue - 50f);
                priSat = Math.min(0.98f, Math.max(0.65f, baseSat));
                secHue = wrapHue(baseHue - 25f);
                secSat = Math.min(0.75f, baseSat * 0.70f);
                terHue = baseHue;
                terSat = Math.min(0.95f, Math.max(0.65f, baseSat));
                surSat = Math.min(0.16f, seedHsl[1] * 0.20f);
                break;
            case BlendrConfig.STYLE_MONOCHROMATIC:
                priSat = 0.0f;
                secSat = 0.0f;
                terSat = 0.0f;
                surSat = 0.0f;
                break;
            case BlendrConfig.STYLE_CLOCK:
                priSat = Math.min(0.92f, Math.max(0.55f, baseSat));
                secHue = wrapHue(baseHue + 18f);
                secSat = Math.min(0.60f, baseSat * 0.55f);
                terHue = wrapHue(baseHue + 90f);
                terSat = Math.min(0.85f, baseSat * 0.80f);
                surSat = Math.min(0.12f, seedHsl[1] * 0.14f);
                break;
            case BlendrConfig.STYLE_CLOCK_VIBRANT:
                priSat = 1.0f;
                secHue = wrapHue(baseHue + 35f);
                secSat = 0.82f;
                terHue = wrapHue(baseHue + 180f);
                terSat = 0.92f;
                surSat = Math.min(0.15f, seedHsl[1] * 0.18f);
                break;
            case BlendrConfig.STYLE_TONAL_SPOT:
            default:
                break;
        }

        float contrast = snap.amoledPureContrast ? 1.0f : BlendrConfig.clampContrast(snap.contrastLevel);
        boolean darkPreview = snap.nightModeChoice != BlendrConfig.NIGHT_LIGHT;

        int previewBg = darkPreview
                ? (snap.amoledPureContrast ? 0xFF000000 : hslToRgb(surHue, surSat, 0.06f))
                : hslToRgb(surHue, surSat, 0.96f);

        float priTone = darkPreview ? (0.76f + 0.12f * contrast) : (0.42f - 0.14f * contrast);
        float secTone = darkPreview ? (0.68f + 0.10f * contrast) : (0.46f - 0.12f * contrast);
        float terTone = darkPreview ? (0.74f + 0.10f * contrast) : (0.45f - 0.12f * contrast);

        int previewPri = hslToRgb(priHue, priSat, clamp01(priTone));
        int previewOnPri = Color.luminance(previewPri) > 0.45f ? 0xFF050505 : 0xFFFFFFFF;
        int previewSec = hslToRgb(secHue, secSat, clamp01(secTone));
        int previewTer = hslToRgb(terHue, terSat, clamp01(terTone));
        int previewTxt = darkPreview ? 0xFFFFFFFF : 0xFF0A0A0A;

        Palette palette = new Palette(previewBg, previewPri, previewOnPri, previewSec, previewTer, previewTxt);
        for (int i = 0; i < TONES.length; i++) {
            float t = TONES[i] / 100.0f;
            float adjusted = adjustToneForContrast(t, contrast);
            palette.primary[i] = hslToRgb(priHue, priSat, adjusted);
            palette.secondary[i] = hslToRgb(secHue, secSat, adjusted);
            palette.tertiary[i] = hslToRgb(terHue, terSat, adjusted);
            if (snap.amoledPureContrast && i == 0) {
                palette.surface[i] = 0xFF000000;
            } else {
                palette.surface[i] = hslToRgb(surHue, surSat, adjusted);
            }
        }
        return palette;
    }

    private static float adjustToneForContrast(float tone, float contrast) {
        if (Math.abs(contrast) < 0.01f) {
            return tone;
        }
        float delta = (tone - 0.5f) * contrast * 0.22f;
        return clamp01(tone + delta);
    }

    private static float wrapHue(float hue) {
        float h = hue % 360.0f;
        return h < 0f ? h + 360.0f : h;
    }

    private static float clamp01(float v) {
        return Math.max(0.02f, Math.min(0.98f, v));
    }

    private static float[] rgbToHsl(int color) {
        float r = Color.red(color) / 255.0f;
        float g = Color.green(color) / 255.0f;
        float b = Color.blue(color) / 255.0f;

        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float l = (max + min) / 2.0f;
        float s;
        float h;

        if (max == min) {
            h = 0f;
            s = 0f;
        } else {
            float d = max - min;
            s = l > 0.5f ? d / (2.0f - max - min) : d / (max + min);
            if (max == r) {
                h = (g - b) / d + (g < b ? 6.0f : 0.0f);
            } else if (max == g) {
                h = (b - r) / d + 2.0f;
            } else {
                h = (r - g) / d + 4.0f;
            }
            h *= 60.0f;
        }
        return new float[]{h, s, l};
    }

    private static int hslToRgb(float h, float s, float l) {
        float c = (1.0f - Math.abs(2.0f * l - 1.0f)) * s;
        float x = c * (1.0f - Math.abs((h / 60.0f) % 2.0f - 1.0f));
        float m = l - c / 2.0f;
        float r;
        float g;
        float b;
        if (h < 60f) {
            r = c; g = x; b = 0f;
        } else if (h < 120f) {
            r = x; g = c; b = 0f;
        } else if (h < 180f) {
            r = 0f; g = c; b = x;
        } else if (h < 240f) {
            r = 0f; g = x; b = c;
        } else if (h < 300f) {
            r = x; g = 0f; b = c;
        } else {
            r = c; g = 0f; b = x;
        }
        int ri = Math.max(0, Math.min(255, Math.round((r + m) * 255f)));
        int gi = Math.max(0, Math.min(255, Math.round((g + m) * 255f)));
        int bi = Math.max(0, Math.min(255, Math.round((b + m) * 255f)));
        return Color.rgb(ri, gi, bi);
    }
}
