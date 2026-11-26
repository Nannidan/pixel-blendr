package com.nannidan.pixelblendr;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

/**
 * Interactive multi-touch & gravity-reactive preview of the 16-preset Particle Engine.
 * Supports optional Parallax compositing underneath and pauses sensors/Choreographer when hidden.
 */
public class ParticlePreviewView extends View implements Choreographer.FrameCallback, SensorEventListener {
    private final ParticlePhysicsEngine physics = new ParticlePhysicsEngine();
    private final ParallaxRenderer parallaxBg = new ParallaxRenderer();
    private final ParallaxSensorController parallaxSensors;
    private final SensorManager sensorManager;
    private final Sensor gravitySensor;
    private final Sensor accelSensor;
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private boolean previewActive = false;
    private boolean attached = false;
    private boolean frameScheduled = false;
    private boolean sensorRegistered = false;
    private long lastFrameNanos = 0L;

    public ParticlePreviewView(Context context) {
        super(context);
        parallaxSensors = new ParallaxSensorController(context);
        sensorManager = context.getSystemService(SensorManager.class);
        gravitySensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY) : null;
        accelSensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        init();
    }

    public ParticlePreviewView(Context context, AttributeSet attrs) {
        super(context, attrs);
        parallaxSensors = new ParallaxSensorController(context);
        sensorManager = context.getSystemService(SensorManager.class);
        gravitySensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY) : null;
        accelSensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        init();
    }

    public ParticlePreviewView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        parallaxSensors = new ParallaxSensorController(context);
        sensorManager = context.getSystemService(SensorManager.class);
        gravitySensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY) : null;
        accelSensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        init();
    }

    private void init() {
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(2f);
        borderPaint.setColor(0xFFFF00AA);
        labelPaint.setColor(0xFFB8DCE8);
        labelPaint.setTextSize(10f * getResources().getDisplayMetrics().density);
        physics.syncColors(getContext(), ParticleConfig.getSnapshot(getContext()));
    }

    public void setPreviewActive(boolean active) {
        if (this.previewActive == active) {
            return;
        }
        this.previewActive = active;
        updateRunningState();
    }

    public void triggerBurstTest() {
        ParticleConfig.Snapshot snap = ParticleConfig.getSnapshot(getContext());
        physics.triggerCenterBurst(getWidth(), getHeight(), snap);
        invalidate();
    }

    public void syncFromConfig() {
        physics.syncColors(getContext(), ParticleConfig.getSnapshot(getContext()));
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
        parallaxBg.release();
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
            if (!sensorRegistered && sensorManager != null) {
                Sensor target = gravitySensor != null ? gravitySensor : accelSensor;
                if (target != null) {
                    sensorManager.registerListener(this, target, SensorManager.SENSOR_DELAY_GAME);
                    sensorRegistered = true;
                }
            }
            if (ParticleConfig.getSnapshot(getContext()).layerOverParallax) {
                parallaxSensors.start();
            } else {
                parallaxSensors.stop();
            }
            if (!frameScheduled) {
                lastFrameNanos = 0L;
                frameScheduled = true;
                Choreographer.getInstance().postFrameCallback(this);
            }
        } else {
            if (sensorRegistered && sensorManager != null) {
                try {
                    sensorManager.unregisterListener(this);
                } catch (Throwable ignored) {
                }
                sensorRegistered = false;
            }
            parallaxSensors.stop();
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
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.values == null || event.values.length < 2) {
            return;
        }
        float gx = -event.values[0] / SensorManager.GRAVITY_EARTH;
        float gy = event.values[1] / SensorManager.GRAVITY_EARTH;
        physics.setDeviceGravity(gx, gy);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // No-op
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event == null) {
            return false;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        physics.onTouchEvent(event, ParticleConfig.getSnapshot(getContext()), getWidth(), getHeight());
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
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : (now - lastFrameNanos) / 1_000_000_000f;
        lastFrameNanos = now;

        ParticleConfig.Snapshot snap = ParticleConfig.getSnapshot(getContext());
        physics.syncColors(getContext(), snap);

        if (snap.layerOverParallax) {
            parallaxSensors.start();
            parallaxBg.ensureLoaded(getContext(), w, h);
            ParallaxConfig.Snapshot pSnap = ParallaxConfig.getSnapshot(getContext());
            parallaxBg.stepSmoothing(parallaxSensors.getRawTiltX(), parallaxSensors.getRawTiltY(), 0f, pSnap);
            parallaxBg.draw(canvas, w, h);
            physics.stepAndDraw(canvas, w, h, dt, snap, false);
        } else {
            parallaxSensors.stop();
            parallaxBg.release();
            physics.stepAndDraw(canvas, w, h, dt, snap, true);
        }

        canvas.drawRect(1f, 1f, w - 1f, h - 1f, borderPaint);
        String name = ParticleConfig.PRESET_NAMES[snap.presetIndex];
        canvas.drawText(name + " • TOUCH & TILT LIVE", 12f, h - 12f, labelPaint);
    }
}
