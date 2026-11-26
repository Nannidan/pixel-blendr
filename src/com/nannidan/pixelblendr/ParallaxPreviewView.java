package com.nannidan.pixelblendr;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

/**
 * Interactive 60-120fps preview of the 5-layer 3D Parallax Wallpaper engine.
 * Pauses sensors & Choreographer whenever detached, hidden, or tab is inactive.
 */
public class ParallaxPreviewView extends View implements Choreographer.FrameCallback {
    private final ParallaxRenderer renderer = new ParallaxRenderer();
    private final ParallaxSensorController sensorController;
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean previewActive = false;
    private boolean attached = false;
    private boolean frameScheduled = false;

    private boolean touchActive = false;
    private float touchNormX = 0f;
    private float touchNormY = 0f;

    public ParallaxPreviewView(Context context) {
        super(context);
        sensorController = new ParallaxSensorController(context);
        init();
    }

    public ParallaxPreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        sensorController = new ParallaxSensorController(context);
        init();
    }

    public ParallaxPreviewView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        sensorController = new ParallaxSensorController(context);
        init();
    }

    private void init() {
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(2f);
        borderPaint.setColor(0xFF00F0FF);
        labelPaint.setColor(0xFFB8DCE8);
        labelPaint.setTextSize(10f * getResources().getDisplayMetrics().density);
    }

    public void setPreviewActive(boolean active) {
        if (this.previewActive == active) {
            return;
        }
        this.previewActive = active;
        updateRunningState();
    }

    public void recenterTilt() {
        sensorController.recenter();
        touchNormX = 0f;
        touchNormY = 0f;
        invalidate();
    }

    public void refreshNow() {
        int w = getWidth();
        int h = getHeight();
        if (w > 0 && h > 0) {
            renderer.ensureLoaded(getContext(), w, h);
        }
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        updateRunningState();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        updateRunningState();
        renderer.release();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateRunningState();
    }

    private void updateRunningState() {
        boolean shouldRun = attached && previewActive && getVisibility() == VISIBLE && getWindowVisibility() == VISIBLE;
        if (shouldRun) {
            sensorController.start();
            if (!frameScheduled) {
                frameScheduled = true;
                Choreographer.getInstance().postFrameCallback(this);
            }
        } else {
            sensorController.stop();
            if (frameScheduled) {
                frameScheduled = false;
                Choreographer.getInstance().removeFrameCallback(this);
            }
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        frameScheduled = false;
        if (!(attached && previewActive && getVisibility() == VISIBLE && getWindowVisibility() == VISIBLE)) {
            return;
        }
        invalidate();
        frameScheduled = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event == null) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            touchActive = true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            touchActive = false;
            touchNormX = 0f;
            touchNormY = 0f;
        }
        if (touchActive && getWidth() > 0 && getHeight() > 0) {
            touchNormX = Math.max(-1f, Math.min(1f, (event.getX() / getWidth() - 0.5f) * 2f));
            touchNormY = Math.max(-1f, Math.min(1f, (event.getY() / getHeight() - 0.5f) * 2f));
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        renderer.ensureLoaded(getContext(), w, h);
        ParallaxConfig.Snapshot snap = ParallaxConfig.getSnapshot(getContext());
        float tx = touchActive ? touchNormX : sensorController.getRawTiltX();
        float ty = touchActive ? touchNormY : sensorController.getRawTiltY();
        renderer.stepSmoothing(tx, ty, 0f, snap);
        renderer.draw(canvas, w, h);

        canvas.drawRect(1f, 1f, w - 1f, h - 1f, borderPaint);
        String hint = touchActive ? "TOUCH TEST" : (sensorController.hasSensor() ? "GYRO LIVE • DRAG TO TEST" : "DRAG TO TEST");
        canvas.drawText(hint, 12f, h - 12f, labelPaint);
    }
}
