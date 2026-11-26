package com.nannidan.pixelblendr;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.net.Uri;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Random;

/**
 * Memory-safe bitmap loader and procedural layer generator for PixelBlendr.
 * Enforces two-pass BitmapFactory.Options bounds inspection and inSampleSize
 * downsampling to prevent OutOfMemoryError on Android 17 / Pixel 8 Pro.
 */
public final class BitmapLoader {
    private static final String TAG = "PixelBlendrBitmap";

    public static final int PIXEL8PRO_BG_MAX_W = 1344;
    public static final int PIXEL8PRO_BG_MAX_H = 2992;
    public static final int CUTOUT_MAX_W = 1080;
    public static final int CUTOUT_MAX_H = 1920;

    private BitmapLoader() {}

    /** Computes power-of-2 inSampleSize so output fits within maxW x maxH. */
    public static int calculateInSampleSize(int srcW, int srcH, int maxW, int maxH) {
        int inSampleSize = 1;
        if (srcH > maxH || srcW > maxW) {
            final int halfH = srcH / 2;
            final int halfW = srcW / 2;
            while ((halfH / inSampleSize) >= maxH && (halfW / inSampleSize) >= maxW) {
                inSampleSize *= 2;
            }
            // Extra guard for extreme aspect ratios
            while ((srcW / inSampleSize) > maxW * 2 || (srcH / inSampleSize) > maxH * 2) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }

    /** Decodes a SAF Uri downsampled to <= maxW x maxH with OOM retry protection. */
    public static Bitmap decodeDownsampledUri(Context context, Uri uri, int maxW, int maxH) {
        if (context == null || uri == null) {
            return null;
        }
        ContentResolver cr = context.getContentResolver();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = cr.openInputStream(uri)) {
            if (is == null) {
                return null;
            }
            BitmapFactory.decodeStream(is, null, bounds);
        } catch (Throwable t) {
            Log.w(TAG, "Bounds probe failed for URI: " + t.getMessage());
            return null;
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        int sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxW, maxH);
        Bitmap decoded = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            opts.inMutable = false;
            try (InputStream is = cr.openInputStream(uri)) {
                if (is == null) {
                    return null;
                }
                decoded = BitmapFactory.decodeStream(is, null, opts);
                break;
            } catch (OutOfMemoryError oom) {
                Log.w(TAG, "OOM decoding URI at sample=" + sample + ", doubling");
                sample *= 2;
            } catch (Throwable t) {
                Log.w(TAG, "Decode failed for URI: " + t.getMessage());
                return null;
            }
        }
        return scaleDownIfNeeded(decoded, maxW, maxH);
    }

    /** Decodes an internal PNG/JPEG file downsampled to <= maxW x maxH with OOM guard. */
    public static Bitmap decodeFileSafe(String path, int maxW, int maxH) {
        if (path == null || path.trim().isEmpty()) {
            return null;
        }
        File f = new File(path);
        if (!f.exists() || !f.isFile()) {
            return null;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxW, maxH);
        Bitmap decoded = null;
        for (int attempt = 0; attempt < 4; attempt++) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            opts.inMutable = false;
            try {
                decoded = BitmapFactory.decodeFile(path, opts);
                break;
            } catch (OutOfMemoryError oom) {
                Log.w(TAG, "OOM decoding file at sample=" + sample + ", doubling");
                sample *= 2;
            } catch (Throwable t) {
                Log.w(TAG, "File decode error: " + t.getMessage());
                return null;
            }
        }
        return scaleDownIfNeeded(decoded, maxW, maxH);
    }

    /** Decodes a byte[] safely downsampled to <= maxW x maxH. */
    public static Bitmap decodeBytesSafe(byte[] data, int maxW, int maxH) {
        if (data == null || data.length == 0) {
            return null;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxW, maxH);
        Bitmap decoded = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try {
                decoded = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                break;
            } catch (OutOfMemoryError oom) {
                sample *= 2;
            }
        }
        return scaleDownIfNeeded(decoded, maxW, maxH);
    }

    /**
     * Imports a user-selected image URI into app-internal parallax storage as a downsampled PNG.
     * Slot 0 uses Pixel 8 Pro screen max bounds; slots 1..4 use cutout sticker bounds.
     */
    public static String importParallaxLayer(Context context, Uri uri, int slot) {
        if (context == null || uri == null) {
            return null;
        }
        int maxW = (slot == 0) ? PIXEL8PRO_BG_MAX_W : CUTOUT_MAX_W;
        int maxH = (slot == 0) ? PIXEL8PRO_BG_MAX_H : CUTOUT_MAX_H;
        Bitmap bmp = decodeDownsampledUri(context, uri, maxW, maxH);
        if (bmp == null) {
            return null;
        }
        try {
            File dir = new File(context.getFilesDir(), "parallax");
            if (!dir.exists() && !dir.mkdirs()) {
                bmp.recycle();
                return null;
            }
            File outFile = new File(dir, "layer_" + slot + ".png");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 95, fos);
                fos.flush();
            }
            return outFile.getAbsolutePath();
        } catch (Throwable t) {
            Log.e(TAG, "Failed saving parallax layer " + slot, t);
            return null;
        } finally {
            if (!bmp.isRecycled()) {
                bmp.recycle();
            }
        }
    }

    private static Bitmap scaleDownIfNeeded(Bitmap src, int maxW, int maxH) {
        if (src == null) {
            return null;
        }
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxW && h <= maxH) {
            return src;
        }
        float ratio = Math.min((float) maxW / Math.max(1, w), (float) maxH / Math.max(1, h));
        int nw = Math.max(1, Math.round(w * ratio));
        int nh = Math.max(1, Math.round(h * ratio));
        try {
            Bitmap scaled = Bitmap.createScaledBitmap(src, nw, nh, true);
            if (scaled != src && !src.isRecycled()) {
                src.recycle();
            }
            return scaled;
        } catch (OutOfMemoryError oom) {
            return src;
        }
    }

    /**
     * Generates built-in Wonderland-style multi-layer AMOLED cyberpunk artwork
     * for slots 0..4 so 3D parallax is immediately playable before importing user PNGs.
     */
    public static Bitmap createBuiltinParallaxBitmap(
            int slot, int width, int height, int seedColor, int accentColor) {
        int w = Math.max(360, Math.min(width, 1080));
        int h = Math.max(360, Math.min(height, 2160));
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        int seedRgb = seedColor & 0x00FFFFFF;
        int accentRgb = accentColor & 0x00FFFFFF;

        if (slot == 0) {
            // Slot 0: Pure AMOLED pitch-black starfield & cyber horizon grid
            c.drawColor(0xFF000000);
            Random rng = new Random(1337L);
            for (int i = 0; i < 85; i++) {
                float sx = rng.nextFloat() * w;
                float sy = rng.nextFloat() * h * 0.68f;
                float r = 1.0f + rng.nextFloat() * 2.4f;
                int alpha = 80 + rng.nextInt(165);
                p.setStyle(Paint.Style.FILL);
                p.setColor((alpha << 24) | (i % 3 == 0 ? accentRgb : seedRgb));
                c.drawCircle(sx, sy, r, p);
            }
            float horizonY = h * 0.64f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, w * 0.0028f));
            for (int row = 0; row < 12; row++) {
                float frac = row / 11.0f;
                float y = horizonY + (frac * frac) * (h - horizonY);
                int a = 45 + Math.round(frac * 120);
                p.setColor((a << 24) | seedRgb);
                c.drawLine(0f, y, w, y, p);
            }
            for (int col = -6; col <= 6; col++) {
                float topX = w * 0.5f + col * (w * 0.055f);
                float botX = w * 0.5f + col * (w * 0.24f);
                p.setColor(0x66000000 | seedRgb);
                c.drawLine(topX, horizonY, botX, h, p);
            }
        } else if (slot == 1) {
            // Slot 1: Midground wireframe synthwave mountains
            c.drawColor(Color.TRANSPARENT);
            Path ridge = new Path();
            float baseY = h * 0.68f;
            ridge.moveTo(-w * 0.1f, h * 0.88f);
            ridge.lineTo(w * 0.08f, baseY - h * 0.11f);
            ridge.lineTo(w * 0.27f, baseY - h * 0.03f);
            ridge.lineTo(w * 0.48f, baseY - h * 0.17f);
            ridge.lineTo(w * 0.69f, baseY - h * 0.05f);
            ridge.lineTo(w * 0.88f, baseY - h * 0.14f);
            ridge.lineTo(w * 1.1f, h * 0.88f);
            ridge.close();

            p.setStyle(Paint.Style.FILL);
            p.setColor(0xCC02050A);
            c.drawPath(ridge, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(3f, w * 0.006f));
            p.setColor(0x44000000 | seedRgb);
            c.drawPath(ridge, p);
            p.setStrokeWidth(Math.max(1.5f, w * 0.0028f));
            p.setColor(0xFF000000 | seedRgb);
            c.drawPath(ridge, p);
        } else if (slot == 2) {
            // Slot 2: Holographic ringed cyber orb
            c.drawColor(Color.TRANSPARENT);
            float cx = w * 0.50f;
            float cy = h * 0.36f;
            float radius = Math.min(w, h) * 0.20f;

            p.setStyle(Paint.Style.FILL);
            p.setColor(0x28000000 | accentRgb);
            c.drawCircle(cx, cy, radius * 1.45f, p);
            p.setColor(0x45000000 | accentRgb);
            c.drawCircle(cx, cy, radius * 1.18f, p);

            p.setColor(0xE0050509);
            c.drawCircle(cx, cy, radius, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2.5f, w * 0.0045f));
            p.setColor(0xFF000000 | accentRgb);
            c.drawCircle(cx, cy, radius, p);

            // Equatorial rings
            c.save();
            c.rotate(-16f, cx, cy);
            RectF ring = new RectF(cx - radius * 1.7f, cy - radius * 0.34f,
                    cx + radius * 1.7f, cy + radius * 0.34f);
            p.setColor(0xBB000000 | seedRgb);
            p.setStrokeWidth(Math.max(2f, w * 0.0038f));
            c.drawOval(ring, p);
            c.restore();
        } else if (slot == 3) {
            // Slot 3: Foreground floating holographic shards
            c.drawColor(Color.TRANSPARENT);
            drawNeonShard(c, p, w * 0.18f, h * 0.26f, w * 0.075f, 18f, seedRgb);
            drawNeonShard(c, p, w * 0.82f, h * 0.22f, w * 0.065f, -24f, accentRgb);
            drawNeonShard(c, p, w * 0.22f, h * 0.78f, w * 0.080f, -15f, accentRgb);
            drawNeonShard(c, p, w * 0.80f, h * 0.72f, w * 0.070f, 32f, seedRgb);
        } else {
            // Slot 4: Top HUD reticle & corner telemetry ticks
            c.drawColor(Color.TRANSPARENT);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, w * 0.003f));
            p.setColor(0xAA000000 | seedRgb);
            float pad = w * 0.11f;
            float tick = w * 0.07f;
            // Top-left & bottom-right brackets
            c.drawLine(pad, pad, pad + tick, pad, p);
            c.drawLine(pad, pad, pad, pad + tick, p);
            c.drawLine(w - pad - tick, h - pad, w - pad, h - pad, p);
            c.drawLine(w - pad, h - pad - tick, w - pad, h - pad, p);

            p.setColor(0xAA000000 | accentRgb);
            c.drawCircle(w * 0.5f, h * 0.36f, Math.min(w, h) * 0.29f, p);
        }
        return bmp;
    }

    private static void drawNeonShard(
            Canvas c, Paint p, float cx, float cy, float size, float angleDeg, int rgb) {
        c.save();
        c.rotate(angleDeg, cx, cy);
        Path path = new Path();
        path.moveTo(cx, cy - size);
        path.lineTo(cx + size * 0.72f, cy);
        path.lineTo(cx, cy + size * 1.1f);
        path.lineTo(cx - size * 0.72f, cy);
        path.close();

        p.setStyle(Paint.Style.FILL);
        p.setColor(0x55000000 | rgb);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, size * 0.08f));
        p.setColor(0xFF000000 | rgb);
        c.drawPath(path, p);
        c.restore();
    }
}
