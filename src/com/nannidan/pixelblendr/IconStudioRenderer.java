package com.nannidan.pixelblendr;

import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Renders customized icons with shape masks, AMOLED/Monet backgrounds, neon border strokes,
 * outer glow, drop shadows, and monochrome/duotone tints; pins rootless home shortcuts via
 * ShortcutManager and exports 512x512 PNG icon packs to /sdcard/Download/PixelBlendr_Icons/.
 */
public final class IconStudioRenderer {
    private static final String TAG = "PixelBlendrIconStudio";
    public static final String EXPORT_SUBDIR = "PixelBlendr_Icons";

    public interface ExportCallback {
        void onComplete(boolean success, String message);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXPORT_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PixelBlendr-IconExport");
        t.setDaemon(true);
        return t;
    });

    private IconStudioRenderer() {}

    /** Renders a complete customized icon bitmap at sizePx x sizePx (e.g. 256 for shortcuts, 512 for export). */
    public static Bitmap renderStyledIcon(
            Bitmap sourceGlyph,
            IconStudioConfig.Snapshot cfg,
            BlendrConfig.Snapshot monetSnap,
            int sizePx) {
        int s = Math.max(96, Math.min(512, sizePx));
        Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);

        TonalPaletteGenerator.Palette pal = TonalPaletteGenerator.generate(monetSnap);
        int strokeColor = cfg.monetSyncEffects
                ? pal.previewPrimary
                : BlendrConfig.parseOpaqueColor(cfg.strokeHex, 0xFF00F0FF);
        int tintPri = cfg.monetSyncEffects
                ? pal.previewPrimary
                : BlendrConfig.parseOpaqueColor(cfg.tintPrimaryHex, 0xFF00F0FF);
        int tintSec = cfg.monetSyncEffects
                ? pal.previewSecondary
                : BlendrConfig.parseOpaqueColor(cfg.tintSecondaryHex, 0xFFFF00AA);

        float margin = s * 0.085f;
        RectF bounds = new RectF(margin, margin, s - margin, s - margin);
        Path maskPath = buildShapePath(cfg.shapeMask, bounds);

        // 1. Outer Neon Glow (multi-pass hardware-safe stroke halo)
        if (cfg.outerGlowPct > 0 && cfg.shapeMask != IconStudioConfig.SHAPE_ADAPTIVE_NONE) {
            Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            glowPaint.setStyle(Paint.Style.STROKE);
            float factor = cfg.outerGlowPct / 100f;
            float baseW = s * 0.015f;
            for (int pass = 3; pass >= 1; pass--) {
                glowPaint.setStrokeWidth(baseW * pass * 1.45f);
                int alpha = Math.round((32f / pass) * factor);
                glowPaint.setColor((alpha << 24) | (strokeColor & 0x00FFFFFF));
                canvas.drawPath(maskPath, glowPaint);
            }
        }

        // 2. Background Fill
        int bgColor;
        switch (cfg.bgMode) {
            case IconStudioConfig.BG_MONET_SYNC:
                bgColor = pal.surface[1];
                break;
            case IconStudioConfig.BG_CUSTOM_HEX:
                bgColor = BlendrConfig.parseOpaqueColor(cfg.customBgHex, 0xFF09151E);
                break;
            case IconStudioConfig.BG_TRANSPARENT:
                bgColor = Color.TRANSPARENT;
                break;
            case IconStudioConfig.BG_AMOLED_BLACK:
            default:
                bgColor = 0xFF000000;
                break;
        }
        if (bgColor != Color.TRANSPARENT) {
            if (cfg.shapeMask == IconStudioConfig.SHAPE_ADAPTIVE_NONE) {
                canvas.drawColor(bgColor);
            } else {
                Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                bgPaint.setStyle(Paint.Style.FILL);
                bgPaint.setColor(bgColor);
                canvas.drawPath(maskPath, bgPaint);
            }
        }

        // 3. Foreground Glyph (scaled, tinted, drop-shadowed, and clipped to shape mask)
        if (sourceGlyph != null && !sourceGlyph.isRecycled()) {
            Bitmap processedGlyph = prepareForegroundGlyph(sourceGlyph, cfg, tintPri, tintSec, s);
            if (processedGlyph != null) {
                int save = canvas.save();
                if (cfg.shapeMask != IconStudioConfig.SHAPE_ADAPTIVE_NONE) {
                    canvas.clipPath(maskPath);
                }

                float scaleFrac = cfg.iconScalePct / 100f;
                float drawW = bounds.width() * scaleFrac;
                float drawH = bounds.height() * scaleFrac;
                float left = bounds.centerX() - drawW * 0.5f;
                float top = bounds.centerY() - drawH * 0.5f;
                RectF dst = new RectF(left, top, left + drawW, top + drawH);

                if (cfg.shapeMask == IconStudioConfig.SHAPE_ADAPTIVE_NONE && cfg.outerGlowPct > 0) {
                    int glowAlpha = Math.max(18, Math.round((cfg.outerGlowPct / 100f) * 90f));
                    int glowCol = (glowAlpha << 24) | (strokeColor & 0x00FFFFFF);
                    Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    haloPaint.setColorFilter(new PorterDuffColorFilter(glowCol, PorterDuff.Mode.SRC_IN));
                    float spread = s * 0.016f * (0.4f + 0.6f * (cfg.outerGlowPct / 100f));
                    float[][] dirs = {{-spread, 0f}, {spread, 0f}, {0f, -spread}, {0f, spread}};
                    for (float[] dxy : dirs) {
                        RectF haloDst = new RectF(dst);
                        haloDst.offset(dxy[0], dxy[1]);
                        canvas.drawBitmap(processedGlyph, null, haloDst, haloPaint);
                    }
                }

                if (cfg.dropShadow) {
                    Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    shadowPaint.setColorFilter(new PorterDuffColorFilter(0x88000000, PorterDuff.Mode.SRC_IN));
                    RectF shadowDst = new RectF(dst);
                    shadowDst.offset(s * 0.018f, s * 0.024f);
                    canvas.drawBitmap(processedGlyph, null, shadowDst, shadowPaint);
                }

                Paint fgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                canvas.drawBitmap(processedGlyph, null, dst, fgPaint);
                canvas.restoreToCount(save);
                if (processedGlyph != sourceGlyph && !processedGlyph.isRecycled()) {
                    processedGlyph.recycle();
                }
            }
        }

        // 4. Crisp 1px-6px Neon Border Stroke
        if (cfg.strokeWidthPx > 0 && cfg.shapeMask != IconStudioConfig.SHAPE_ADAPTIVE_NONE) {
            Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1.5f, cfg.strokeWidthPx * (s / 256f) * 2.2f));
            strokePaint.setColor(strokeColor);
            canvas.drawPath(maskPath, strokePaint);
        }

        return out;
    }

    private static Bitmap prepareForegroundGlyph(
            Bitmap src, IconStudioConfig.Snapshot cfg, int tintPri, int tintSec, int targetSize) {
        if (cfg.tintMode == IconStudioConfig.TINT_NONE) {
            return src;
        }
        int dim = Math.min(256, targetSize);
        Bitmap work = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(work);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, null, new RectF(0f, 0f, dim, dim), p);

        int[] pixels = new int[dim * dim];
        work.getPixels(pixels, 0, dim, 0, 0, dim, dim);

        int transparentCount = 0;
        for (int px : pixels) {
            if (((px >>> 24) & 0xFF) < 240) {
                transparentCount++;
            }
        }
        boolean hasTransparency = transparentCount > (pixels.length / 10);

        int priR = (tintPri >> 16) & 0xFF;
        int priG = (tintPri >> 8) & 0xFF;
        int priB = tintPri & 0xFF;

        int secR = (tintSec >> 16) & 0xFF;
        int secG = (tintSec >> 8) & 0xFF;
        int secB = tintSec & 0xFF;

        if (cfg.tintMode == IconStudioConfig.TINT_MONOCHROME) {
            if (hasTransparency) {
                int priRgb = tintPri & 0x00FFFFFF;
                for (int i = 0; i < pixels.length; i++) {
                    int a = (pixels[i] >>> 24) & 0xFF;
                    if (a > 0) {
                        pixels[i] = (a << 24) | priRgb;
                    }
                }
            } else {
                for (int i = 0; i < pixels.length; i++) {
                    int px = pixels[i];
                    int a = (px >>> 24) & 0xFF;
                    if (a == 0) {
                        continue;
                    }
                    int r = (px >> 16) & 0xFF;
                    int g = (px >> 8) & 0xFF;
                    int b = px & 0xFF;
                    int lum = (77 * r + 150 * g + 29 * b) >> 8;
                    float scale = 0.12f + 0.88f * (lum / 255f);
                    int nr = Math.min(255, Math.round(priR * scale));
                    int ng = Math.min(255, Math.round(priG * scale));
                    int nb = Math.min(255, Math.round(priB * scale));
                    pixels[i] = (a << 24) | (nr << 16) | (ng << 8) | nb;
                }
            }
        } else {
            // TINT_DUOTONE: shadow tintSec -> highlight tintPri mapped by S-curve luminance
            for (int i = 0; i < pixels.length; i++) {
                int px = pixels[i];
                int a = (px >>> 24) & 0xFF;
                if (a == 0) {
                    continue;
                }
                int r = (px >> 16) & 0xFF;
                int g = (px >> 8) & 0xFF;
                int b = px & 0xFF;
                float t = ((77 * r + 150 * g + 29 * b) >> 8) / 255f;
                t = t * t * (3f - 2f * t);
                int nr = Math.max(0, Math.min(255, Math.round(secR + (priR - secR) * t)));
                int ng = Math.max(0, Math.min(255, Math.round(secG + (priG - secG) * t)));
                int nb = Math.max(0, Math.min(255, Math.round(secB + (priB - secB) * t)));
                pixels[i] = (a << 24) | (nr << 16) | (ng << 8) | nb;
            }
        }

        work.setPixels(pixels, 0, dim, 0, 0, dim, dim);
        return work;
    }

    public static Path buildShapePath(int shapeMask, RectF bounds) {
        Path p = new Path();
        float l = bounds.left;
        float t = bounds.top;
        float r = bounds.right;
        float b = bounds.bottom;
        float w = bounds.width();
        float h = bounds.height();
        float cx = bounds.centerX();
        float cy = bounds.centerY();

        switch (shapeMask) {
            case IconStudioConfig.SHAPE_CIRCLE:
                p.addOval(bounds, Path.Direction.CW);
                break;
            case IconStudioConfig.SHAPE_ROUNDED_SQUARE:
                p.addRoundRect(bounds, w * 0.22f, h * 0.22f, Path.Direction.CW);
                break;
            case IconStudioConfig.SHAPE_HEXAGON: {
                float rad = Math.min(w, h) * 0.5f;
                for (int i = 0; i < 6; i++) {
                    double a = -Math.PI / 2.0 + i * Math.PI / 3.0;
                    float x = cx + (float) Math.cos(a) * rad;
                    float y = cy + (float) Math.sin(a) * rad;
                    if (i == 0) {
                        p.moveTo(x, y);
                    } else {
                        p.lineTo(x, y);
                    }
                }
                p.close();
                break;
            }
            case IconStudioConfig.SHAPE_TEARDROP: {
                float rad = Math.min(w, h) * 0.5f;
                float[] radii = {rad, rad, rad, rad, rad * 0.14f, rad * 0.14f, rad, rad};
                p.addRoundRect(bounds, radii, Path.Direction.CW);
                break;
            }
            case IconStudioConfig.SHAPE_ADAPTIVE_NONE:
                p.addRect(bounds, Path.Direction.CW);
                break;
            case IconStudioConfig.SHAPE_SQUIRCLE:
            default: {
                // Continuous superellipse-like cubic Bezier squircle
                float k = 0.08f;
                p.moveTo(cx, t);
                p.cubicTo(r - w * k, t, r, t + h * k, r, cy);
                p.cubicTo(r, b - h * k, r - w * k, b, cx, b);
                p.cubicTo(l + w * k, b, l, b - h * k, l, cy);
                p.cubicTo(l, t + h * k, l + w * k, t, cx, t);
                p.close();
                break;
            }
        }
        return p;
    }

    /** Pins a custom shortcut onto Pixel Launcher home screen cleanly (256x256 icon to stay under Binder limit). */
    public static String pinShortcutToHome(
            Context context,
            InstalledAppScanner.AppEntry targetApp,
            String customLabel,
            Bitmap sourceGlyph,
            IconStudioConfig.Snapshot cfg,
            BlendrConfig.Snapshot monetSnap) {
        if (context == null) {
            return "Invalid context";
        }
        ShortcutManager sm = context.getSystemService(ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            return "Launcher does not support pinned shortcuts";
        }

        String pkg = targetApp != null ? targetApp.packageName : context.getPackageName();
        String cls = targetApp != null ? targetApp.activityName : MainActivity.class.getName();
        String label = (customLabel != null && !customLabel.trim().isEmpty())
                ? customLabel.trim()
                : (targetApp != null ? targetApp.label : "PixelBlendr");

        Intent launchIntent = new Intent(Intent.ACTION_MAIN);
        launchIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        launchIntent.setComponent(new ComponentName(pkg, cls));
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);

        Bitmap shortcutBmp = renderStyledIcon(sourceGlyph, cfg, monetSnap, 256);
        String shortcutId = "pb_" + pkg.replace('.', '_') + "_" + System.currentTimeMillis();

        try {
            ShortcutInfo info = new ShortcutInfo.Builder(context, shortcutId)
                    .setShortLabel(label)
                    .setLongLabel(label)
                    .setIcon(Icon.createWithBitmap(shortcutBmp))
                    .setIntent(launchIntent)
                    .build();
            boolean accepted = sm.requestPinShortcut(info, null);
            return accepted
                    ? "Pin prompt opened for \"" + label + "\"!"
                    : "Launcher rejected pin request";
        } catch (Throwable t) {
            Log.e(TAG, "requestPinShortcut failed", t);
            return "Shortcut pin failed: " + t.getMessage();
        }
    }

    /** Exports a single 512x512 styled PNG icon to /sdcard/Download/PixelBlendr_Icons/. */
    public static void exportSinglePngAsync(
            Context context,
            String baseName,
            Bitmap sourceGlyph,
            IconStudioConfig.Snapshot cfg,
            BlendrConfig.Snapshot monetSnap,
            ExportCallback callback) {
        if (context == null || callback == null) {
            return;
        }
        Context app = context.getApplicationContext();
        String safeName = sanitizeFilename(baseName) + "_" + System.currentTimeMillis() + ".png";
        EXPORT_EXEC.execute(() -> {
            Bitmap rendered = renderStyledIcon(sourceGlyph, cfg, monetSnap, 512);
            boolean ok = savePngToDownloads(app, safeName, rendered);
            if (!rendered.isRecycled()) {
                rendered.recycle();
            }
            String msg = ok
                    ? "Saved to Download/" + EXPORT_SUBDIR + "/" + safeName
                    : "Export failed (check storage access)";
            MAIN.post(() -> callback.onComplete(ok, msg));
        });
    }

    /** Batch-styles installed launcher apps into 512x512 PNGs + appfilter.xml inside Download/PixelBlendr_Icons/. */
    public static void exportBatchPackAsync(
            Context context,
            List<InstalledAppScanner.AppEntry> apps,
            IconStudioConfig.Snapshot cfg,
            BlendrConfig.Snapshot monetSnap,
            int maxCount,
            ExportCallback callback) {
        if (context == null || callback == null) {
            return;
        }
        Context app = context.getApplicationContext();
        EXPORT_EXEC.execute(() -> {
            List<InstalledAppScanner.AppEntry> list = (apps == null || apps.isEmpty())
                    ? InstalledAppScanner.scanBlocking(app)
                    : apps;
            int limit = Math.min(maxCount, list.size());
            int exported = 0;
            StringBuilder appfilter = new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n");

            for (int i = 0; i < limit; i++) {
                InstalledAppScanner.AppEntry entry = list.get(i);
                Bitmap raw = InstalledAppScanner.loadAppIconBitmap(app, entry, 256);
                if (raw == null) {
                    continue;
                }
                Bitmap styled = renderStyledIcon(raw, cfg, monetSnap, 512);
                raw.recycle();

                String drawableName = sanitizeFilename(entry.packageName);
                boolean saved = savePngToDownloads(app, drawableName + ".png", styled);
                styled.recycle();
                if (saved) {
                    exported++;
                    appfilter.append("    <item component=\"ComponentInfo{")
                            .append(entry.packageName).append("/").append(entry.activityName)
                            .append("}\" drawable=\"").append(drawableName).append("\" />\n");
                }
            }
            appfilter.append("</resources>\n");
            saveTextToDownloads(app, "appfilter.xml", appfilter.toString(), "text/xml");

            final int count = exported;
            String msg = count > 0
                    ? String.format(Locale.US, "Exported %d icons + appfilter.xml to Download/%s/", count, EXPORT_SUBDIR)
                    : "No icons exported";
            MAIN.post(() -> callback.onComplete(count > 0, msg));
        });
    }

    private static boolean savePngToDownloads(Context context, String fileName, Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) {
            return false;
        }
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + File.separator + EXPORT_SUBDIR);
            cv.put(MediaStore.MediaColumns.IS_PENDING, 1);

            Uri uri = context.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri != null) {
                try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
                    if (os != null) {
                        bmp.compress(Bitmap.CompressFormat.PNG, 96, os);
                        os.flush();
                    }
                }
                cv.clear();
                cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                context.getContentResolver().update(uri, cv, null, null);
                return true;
            }
        } catch (Throwable t) {
            Log.w(TAG, "MediaStore PNG export fallback: " + t.getMessage());
        }

        // Direct File fallback
        try {
            File dir = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    EXPORT_SUBDIR);
            if (!dir.exists() && !dir.mkdirs()) {
                return false;
            }
            File out = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 96, fos);
                fos.flush();
            }
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Direct PNG export failed", t);
            return false;
        }
    }

    private static void saveTextToDownloads(Context context, String fileName, String content, String mime) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + File.separator + EXPORT_SUBDIR);
            cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = context.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri != null) {
                try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
                    if (os != null) {
                        os.write(bytes);
                        os.flush();
                    }
                }
                cv.clear();
                cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
                context.getContentResolver().update(uri, cv, null, null);
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            File dir = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    EXPORT_SUBDIR);
            if (dir.exists() || dir.mkdirs()) {
                try (FileOutputStream fos = new FileOutputStream(new File(dir, fileName))) {
                    fos.write(bytes);
                    fos.flush();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static String sanitizeFilename(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "pixelblendr_icon";
        }
        return raw.trim().toLowerCase(Locale.US).replaceAll("[^a-z0-9_]+", "_");
    }
}
