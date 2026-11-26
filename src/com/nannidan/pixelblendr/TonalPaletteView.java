package com.nannidan.pixelblendr;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Custom AMOLED view rendering a simulated Material 3 UI bar plus 4 real-time
 * tonal swatch strips (Primary, Secondary, Tertiary, Surface) across tones 10..95.
 */
public class TonalPaletteView extends View {
    private static final String[] ROW_LABELS = {"PRI", "SEC", "TER", "SRF"};

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tempRect = new RectF();

    private TonalPaletteGenerator.Palette palette;

    public TonalPaletteView(Context context) {
        super(context);
        init();
    }

    public TonalPaletteView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public TonalPaletteView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(1.5f);
        strokePaint.setColor(0xFF23323D);
        textPaint.setTextSize(dp(10f));
        textPaint.setFakeBoldText(true);
        palette = TonalPaletteGenerator.generate(BlendrConfig.getSnapshot(getContext()));
    }

    public void setPalette(TonalPaletteGenerator.Palette palette) {
        if (palette != null) {
            this.palette = palette;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredHeight = (int) dp(220f);
        int w = resolveSize((int) dp(320f), widthMeasureSpec);
        int h = resolveSize(desiredHeight, heightMeasureSpec);
        setMeasuredDimension(w, Math.max(h, (int) dp(180f)));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (palette == null) {
            return;
        }
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) {
            return;
        }

        // Pure AMOLED backdrop
        canvas.drawColor(0xFF000000);

        float pad = dp(6f);
        float previewH = dp(48f);

        // Simulated Material 3 mini surface bar
        tempRect.set(pad, pad, w - pad, pad + previewH);
        fillPaint.setColor(palette.previewBackground);
        canvas.drawRoundRect(tempRect, dp(8f), dp(8f), fillPaint);
        strokePaint.setColor(0xFF00F0FF);
        canvas.drawRoundRect(tempRect, dp(8f), dp(8f), strokePaint);

        float chipTop = pad + dp(10f);
        float chipBottom = pad + previewH - dp(10f);
        float leftCursor = pad + dp(10f);

        // Primary Pill
        float pillW = Math.min(dp(86f), w * 0.25f);
        tempRect.set(leftCursor, chipTop, leftCursor + pillW, chipBottom);
        fillPaint.setColor(palette.previewPrimary);
        canvas.drawRoundRect(tempRect, dp(14f), dp(14f), fillPaint);
        textPaint.setColor(palette.previewOnPrimary);
        textPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("PRIMARY", tempRect.centerX(), tempRect.centerY() + dp(3.5f), textPaint);

        // Secondary Chip
        leftCursor += pillW + dp(8f);
        float secW = Math.min(dp(74f), w * 0.22f);
        tempRect.set(leftCursor, chipTop, leftCursor + secW, chipBottom);
        fillPaint.setColor(palette.previewSecondary);
        canvas.drawRoundRect(tempRect, dp(8f), dp(8f), fillPaint);
        textPaint.setColor(0xFF050505);
        canvas.drawText("SEC", tempRect.centerX(), tempRect.centerY() + dp(3.5f), textPaint);

        // Tertiary Chip
        leftCursor += secW + dp(8f);
        float terW = Math.min(dp(74f), w * 0.22f);
        tempRect.set(leftCursor, chipTop, leftCursor + terW, chipBottom);
        fillPaint.setColor(palette.previewTertiary);
        canvas.drawRoundRect(tempRect, dp(8f), dp(8f), fillPaint);
        canvas.drawText("TER", tempRect.centerX(), tempRect.centerY() + dp(3.5f), textPaint);

        // Surface Label on right
        textPaint.setColor(palette.previewText);
        textPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("M3 LIVE", w - pad - dp(10f), tempRect.centerY() + dp(3.5f), textPaint);

        // Tone header row
        float labelColW = dp(34f);
        float headerY = pad + previewH + dp(18f);
        float gridLeft = pad + labelColW;
        float gridRight = w - pad;
        float colW = (gridRight - gridLeft) / TonalPaletteGenerator.TONES.length;

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(0xFFB8DCE8);
        for (int c = 0; c < TonalPaletteGenerator.TONES.length; c++) {
            float cx = gridLeft + colW * (c + 0.5f);
            canvas.drawText(String.valueOf(TonalPaletteGenerator.TONES[c]), cx, headerY, textPaint);
        }

        // 4 Tonal Swatch Rows
        float rowsTop = headerY + dp(6f);
        float rowsBottom = h - pad;
        float rowGap = dp(5f);
        float rowH = Math.max(dp(18f), (rowsBottom - rowsTop - rowGap * 3f) / 4f);

        int[][] channels = {
                palette.primary,
                palette.secondary,
                palette.tertiary,
                palette.surface
        };

        strokePaint.setColor(0xFF20303B);
        for (int r = 0; r < 4; r++) {
            float ryTop = rowsTop + r * (rowH + rowGap);
            float ryBot = ryTop + rowH;

            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setColor(0xFF00F0FF);
            canvas.drawText(ROW_LABELS[r], pad + dp(2f), (ryTop + ryBot) * 0.5f + dp(3.5f), textPaint);

            for (int c = 0; c < TonalPaletteGenerator.TONES.length; c++) {
                float cxLeft = gridLeft + c * colW + dp(1f);
                float cxRight = gridLeft + (c + 1) * colW - dp(1f);
                tempRect.set(cxLeft, ryTop, cxRight, ryBot);
                fillPaint.setColor(channels[r][c]);
                canvas.drawRoundRect(tempRect, dp(3f), dp(3f), fillPaint);
                canvas.drawRoundRect(tempRect, dp(3f), dp(3f), strokePaint);
            }
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
