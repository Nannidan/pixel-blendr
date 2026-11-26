package com.nannidan.pixelblendr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Live Canvas preview for Icon Studio, rendering the styled icon over a crisp AMOLED
 * or transparency checkerboard backdrop so transparent/glowing masks are clearly visible.
 */
public class IconPreviewView extends View {
    private final Paint checkerDark = new Paint();
    private final Paint checkerLight = new Paint();
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF dstRect = new RectF();

    private Bitmap sourceGlyph;
    private Bitmap renderedPreview;
    private boolean showCheckerboard = false;

    public IconPreviewView(Context context) {
        super(context);
        init();
    }

    public IconPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public IconPreviewView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        checkerDark.setColor(0xFF0A0D12);
        checkerLight.setColor(0xFF17202B);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(2f);
        borderPaint.setColor(0xFF00F0FF);
    }

    public void setShowCheckerboard(boolean checker) {
        this.showCheckerboard = checker;
        invalidate();
    }

    public boolean isShowCheckerboard() {
        return showCheckerboard;
    }

    public void setSourceGlyph(Bitmap glyph) {
        if (glyph != null && !glyph.isRecycled()) {
            this.sourceGlyph = glyph;
            rebuildPreview();
        }
    }

    public Bitmap getSourceGlyph() {
        return sourceGlyph;
    }

    public void rebuildPreview() {
        if (sourceGlyph == null || sourceGlyph.isRecycled()) {
            sourceGlyph = Icons8Client.renderLocalVectorGlyph("bolt", "neon", 0xFF00F0FF);
        }
        Bitmap old = renderedPreview;
        renderedPreview = IconStudioRenderer.renderStyledIcon(
                sourceGlyph,
                IconStudioConfig.getSnapshot(getContext()),
                BlendrConfig.getSnapshot(getContext()),
                256);
        if (old != null && old != renderedPreview && !old.isRecycled()) {
            old.recycle();
        }
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (renderedPreview != null && !renderedPreview.isRecycled()) {
            renderedPreview.recycle();
            renderedPreview = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        if (showCheckerboard) {
            int cell = Math.max(12, Math.min(w, h) / 12);
            for (int y = 0; y < h; y += cell) {
                for (int x = 0; x < w; x += cell) {
                    boolean even = ((x / cell) + (y / cell)) % 2 == 0;
                    canvas.drawRect(x, y, Math.min(w, x + cell), Math.min(h, y + cell),
                            even ? checkerDark : checkerLight);
                }
            }
        } else {
            canvas.drawColor(0xFF000000);
        }

        if (renderedPreview == null || renderedPreview.isRecycled()) {
            rebuildPreview();
        }
        if (renderedPreview != null && !renderedPreview.isRecycled()) {
            float dim = Math.min(w, h) * 0.86f;
            float left = (w - dim) * 0.5f;
            float top = (h - dim) * 0.5f;
            dstRect.set(left, top, left + dim, top + dim);
            canvas.drawBitmap(renderedPreview, null, dstRect, bmpPaint);
        }
        canvas.drawRect(1f, 1f, w - 1f, h - 1f, borderPaint);
    }
}
