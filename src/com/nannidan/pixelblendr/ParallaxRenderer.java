package com.nannidan.pixelblendr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

/**
 * Shared 5-layer Wonderland-style 3D Parallax renderer used by both
 * PixelParallaxWallpaperService, ParallaxPreviewView, and optionally
 * PixelParticleWallpaperService when layering particles over parallax.
 */
public final class ParallaxRenderer {
    private final Bitmap[] layerBitmaps = new Bitmap[ParallaxConfig.LAYER_COUNT];
    private final Matrix drawMatrix = new Matrix();
    private final Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final int[] drawOrder = new int[ParallaxConfig.LAYER_COUNT];

    private ParallaxConfig.Snapshot cachedSnap;
    private int cachedBitmapVersion = -1;
    private int cachedW = -1;
    private int cachedH = -1;
    private String cachedColorsKey = "";

    private float smoothX = 0f;
    private float smoothY = 0f;

    public synchronized void ensureLoaded(Context context, int surfaceW, int surfaceH) {
        if (context == null || surfaceW <= 0 || surfaceH <= 0) {
            return;
        }
        ParallaxConfig.Snapshot snap = ParallaxConfig.getSnapshot(context);
        cachedSnap = snap;
        BlendrConfig.Snapshot monet = BlendrConfig.getSnapshot(context);
        String colorsKey = snap.monetTintBuiltin
                ? (monet.seedHex + ":" + (monet.useSeparateAccent ? monet.accentHex : monet.seedHex))
                : "STATIC";

        boolean sizeChanged = Math.abs(surfaceW - cachedW) > 64 || Math.abs(surfaceH - cachedH) > 64;
        if (cachedBitmapVersion == snap.bitmapVersion
                && !sizeChanged
                && colorsKey.equals(cachedColorsKey)) {
            return;
        }

        cachedBitmapVersion = snap.bitmapVersion;
        cachedW = surfaceW;
        cachedH = surfaceH;
        cachedColorsKey = colorsKey;

        int seedColor = snap.monetTintBuiltin
                ? BlendrConfig.parseOpaqueColor(monet.seedHex, 0xFF00F0FF)
                : 0xFF00F0FF;
        int accentColor = snap.monetTintBuiltin
                ? BlendrConfig.parseOpaqueColor(monet.useSeparateAccent ? monet.accentHex : monet.seedHex, 0xFFFF00AA)
                : 0xFFFF00AA;

        for (int i = 0; i < ParallaxConfig.LAYER_COUNT; i++) {
            Bitmap old = layerBitmaps[i];
            layerBitmaps[i] = null;
            if (old != null && !old.isRecycled()) {
                old.recycle();
            }

            ParallaxConfig.LayerSpec spec = snap.layers[i];
            if (!spec.enabled) {
                continue;
            }
            Bitmap loaded = null;
            if (spec.sourceMode == ParallaxConfig.MODE_CUSTOM_FILE && !spec.filePath.isEmpty()) {
                int maxW = Math.min(surfaceW * 2, i == 0 ? BitmapLoader.PIXEL8PRO_BG_MAX_W : BitmapLoader.CUTOUT_MAX_W);
                int maxH = Math.min(surfaceH * 2, i == 0 ? BitmapLoader.PIXEL8PRO_BG_MAX_H : BitmapLoader.CUTOUT_MAX_H);
                loaded = BitmapLoader.decodeFileSafe(spec.filePath, Math.max(480, maxW), Math.max(480, maxH));
            }
            if (loaded == null) {
                loaded = BitmapLoader.createBuiltinParallaxBitmap(
                        i, surfaceW, surfaceH, seedColor, accentColor);
            }
            layerBitmaps[i] = loaded;
        }
    }

    public void stepSmoothing(float targetTiltX, float targetTiltY, float swipeNormX, ParallaxConfig.Snapshot snap) {
        if (snap == null) {
            return;
        }
        float sens = snap.sensorSensitivity;
        float tx = Math.max(-1.4f, Math.min(1.4f, targetTiltX * sens));
        if (snap.swipeParallaxEnabled) {
            tx = Math.max(-1.6f, Math.min(1.6f, tx + swipeNormX * 0.45f));
        }
        float ty = Math.max(-1.4f, Math.min(1.4f, targetTiltY * sens));
        float alpha = snap.smoothingAlpha;
        smoothX += alpha * (tx - smoothX);
        smoothY += alpha * (ty - smoothY);
    }

    public synchronized void draw(Canvas canvas, int width, int height) {
        if (canvas == null || width <= 0 || height <= 0) {
            return;
        }
        canvas.drawColor(0xFF000000);
        if (cachedSnap == null) {
            return;
        }

        // Insertion sort 5 layer indices by zOrder without allocation
        for (int i = 0; i < ParallaxConfig.LAYER_COUNT; i++) {
            drawOrder[i] = i;
        }
        for (int i = 1; i < ParallaxConfig.LAYER_COUNT; i++) {
            int key = drawOrder[i];
            int keyZ = cachedSnap.layers[key].zOrder;
            int j = i - 1;
            while (j >= 0 && cachedSnap.layers[drawOrder[j]].zOrder > keyZ) {
                drawOrder[j + 1] = drawOrder[j];
                j--;
            }
            drawOrder[j + 1] = key;
        }

        float densityScale = Math.max(0.5f, Math.min(width, height) / 1080f);
        for (int k = 0; k < ParallaxConfig.LAYER_COUNT; k++) {
            int slot = drawOrder[k];
            ParallaxConfig.LayerSpec spec = cachedSnap.layers[slot];
            Bitmap bmp = layerBitmaps[slot];
            if (!spec.enabled || spec.opacity <= 0 || bmp == null || bmp.isRecycled()) {
                continue;
            }
            float bw = bmp.getWidth();
            float bh = bmp.getHeight();
            if (bw <= 0f || bh <= 0f) {
                continue;
            }

            boolean isCutout = (slot > 0 && spec.sourceMode == ParallaxConfig.MODE_CUSTOM_FILE);
            float baseScale = isCutout
                    ? Math.min(width / bw, height / bh)
                    : Math.max(width / bw, height / bh);
            float coverScale = baseScale * spec.scale;
            float dx = smoothX * spec.parallaxX * densityScale;
            float dy = smoothY * spec.parallaxY * densityScale;

            drawMatrix.reset();
            drawMatrix.postTranslate(-bw * 0.5f, -bh * 0.5f);
            drawMatrix.postScale(coverScale, coverScale);
            drawMatrix.postTranslate(width * 0.5f + dx, height * 0.5f + dy);

            drawPaint.setAlpha(spec.opacity);
            canvas.drawBitmap(bmp, drawMatrix, drawPaint);
        }
    }

    public synchronized void release() {
        for (int i = 0; i < ParallaxConfig.LAYER_COUNT; i++) {
            if (layerBitmaps[i] != null && !layerBitmaps[i].isRecycled()) {
                layerBitmaps[i].recycle();
            }
            layerBitmaps[i] = null;
        }
        cachedSnap = null;
        cachedBitmapVersion = -1;
    }
}
