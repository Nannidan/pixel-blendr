package com.nannidan.pixelblendr;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.SurfaceHolder;

/**
 * Native Android 17 WallpaperService for the 16-Preset Physics & Gravity Particle Engine.
 * Supports Choreographer 60-120fps LTPO pacing, multi-touch fields, device gravity,
 * Monet color sync, and optional compositing over the Parallax Wallpaper layers.
 */
public class PixelParticleWallpaperService extends WallpaperService {
    private static final String TAG = "PixelParticleService";

    @Override
    public Engine onCreateEngine() {
        return new ParticleEngine();
    }

    private final class ParticleEngine extends Engine
            implements Choreographer.FrameCallback, SensorEventListener {
        private final ParticlePhysicsEngine physics = new ParticlePhysicsEngine();
        private final ParallaxRenderer parallaxRenderer = new ParallaxRenderer();
        private ParallaxSensorController parallaxSensors;
        private SensorManager sensorManager;
        private Sensor gravitySensor;
        private Sensor accelSensor;

        private boolean visible = false;
        private boolean frameScheduled = false;
        private boolean sensorRegistered = false;
        private boolean receiverRegistered = false;
        private int surfaceW = 0;
        private int surfaceH = 0;
        private long lastFrameNanos = 0L;
        private volatile float swipeNormX = 0f;

        private final BroadcastReceiver updateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent != null && ParallaxConfig.ACTION_RECENTER_TILT.equals(intent.getAction())) {
                    if (parallaxSensors != null) {
                        parallaxSensors.recenter();
                    }
                    return;
                }
                ParticleConfig.Snapshot snap = ParticleConfig.getSnapshot(PixelParticleWallpaperService.this);
                physics.syncColors(PixelParticleWallpaperService.this, snap);
                if (visible) {
                    if (snap.layerOverParallax && parallaxSensors != null) {
                        parallaxSensors.start();
                    } else if (parallaxSensors != null) {
                        parallaxSensors.stop();
                    }
                    scheduleFrame();
                }
            }
        };

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            setTouchEventsEnabled(true);
            parallaxSensors = new ParallaxSensorController(PixelParticleWallpaperService.this);
            sensorManager = getSystemService(SensorManager.class);
            if (sensorManager != null) {
                gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
                accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            }
            physics.syncColors(PixelParticleWallpaperService.this,
                    ParticleConfig.getSnapshot(PixelParticleWallpaperService.this));

            IntentFilter filter = new IntentFilter();
            filter.addAction(ParticleConfig.ACTION_PARTICLES_CHANGED);
            filter.addAction(ParallaxConfig.ACTION_PARALLAX_CHANGED);
            filter.addAction(ParallaxConfig.ACTION_RECENTER_TILT);
            filter.addAction(BlendrConfig.ACTION_CONFIG_CHANGED);
            registerReceiver(updateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            receiverRegistered = true;
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            surfaceW = width;
            surfaceH = height;
            drawFrame(holder, 0.016f);
        }

        @Override
        public void onOffsetsChanged(
                float xOffset, float yOffset, float xOffsetStep, float yOffsetStep,
                int xPixelOffset, int yPixelOffset) {
            super.onOffsetsChanged(xOffset, yOffset, xOffsetStep, yOffsetStep, xPixelOffset, yPixelOffset);
            swipeNormX = (xOffset - 0.5f) * 2f;
        }

        @Override
        public void onTouchEvent(MotionEvent event) {
            super.onTouchEvent(event);
            if (surfaceW <= 0 || surfaceH <= 0) {
                return;
            }
            ParticleConfig.Snapshot snap = ParticleConfig.getSnapshot(PixelParticleWallpaperService.this);
            physics.onTouchEvent(event, snap, surfaceW, surfaceH);
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            super.onVisibilityChanged(visible);
            this.visible = visible;
            if (visible) {
                startActive();
            } else {
                pauseImmediately();
            }
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            visible = false;
            pauseImmediately();
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onDestroy() {
            visible = false;
            pauseImmediately();
            if (receiverRegistered) {
                try {
                    unregisterReceiver(updateReceiver);
                } catch (Throwable ignored) {
                }
                receiverRegistered = false;
            }
            parallaxRenderer.release();
            super.onDestroy();
        }

        private void startActive() {
            if (!sensorRegistered && sensorManager != null) {
                Sensor target = gravitySensor != null ? gravitySensor : accelSensor;
                if (target != null) {
                    sensorManager.registerListener(this, target, SensorManager.SENSOR_DELAY_GAME);
                    sensorRegistered = true;
                }
            }
            ParticleConfig.Snapshot snap = ParticleConfig.getSnapshot(PixelParticleWallpaperService.this);
            if (snap.layerOverParallax && parallaxSensors != null) {
                parallaxSensors.start();
            }
            lastFrameNanos = 0L;
            scheduleFrame();
        }

        private void pauseImmediately() {
            if (sensorRegistered && sensorManager != null) {
                try {
                    sensorManager.unregisterListener(this);
                } catch (Throwable ignored) {
                }
                sensorRegistered = false;
            }
            if (parallaxSensors != null) {
                parallaxSensors.stop();
            }
            if (frameScheduled) {
                frameScheduled = false;
                Choreographer.getInstance().removeFrameCallback(this);
            }
        }

        private void scheduleFrame() {
            if (!visible || frameScheduled) {
                return;
            }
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
        public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            if (!visible) {
                return;
            }
            float dt = lastFrameNanos == 0L ? 0.016f : (frameTimeNanos - lastFrameNanos) / 1_000_000_000f;
            lastFrameNanos = frameTimeNanos;
            drawFrame(getSurfaceHolder(), dt);
            if (visible) {
                scheduleFrame();
            }
        }

        private void drawFrame(SurfaceHolder holder, float dt) {
            if (holder == null || surfaceW <= 0 || surfaceH <= 0) {
                return;
            }
            Canvas canvas = null;
            try {
                canvas = holder.lockHardwareCanvas();
            } catch (Throwable ignored) {
            }
            if (canvas == null) {
                try {
                    canvas = holder.lockCanvas();
                } catch (Throwable t) {
                    Log.w(TAG, "lockCanvas failed: " + t.getMessage());
                    return;
                }
            }
            if (canvas == null) {
                return;
            }
            try {
                ParticleConfig.Snapshot snap = ParticleConfig.getSnapshot(PixelParticleWallpaperService.this);
                physics.syncColors(PixelParticleWallpaperService.this, snap);
                if (snap.layerOverParallax) {
                    parallaxRenderer.ensureLoaded(PixelParticleWallpaperService.this, surfaceW, surfaceH);
                    ParallaxConfig.Snapshot pSnap = ParallaxConfig.getSnapshot(PixelParticleWallpaperService.this);
                    float tx = parallaxSensors != null ? parallaxSensors.getRawTiltX() : 0f;
                    float ty = parallaxSensors != null ? parallaxSensors.getRawTiltY() : 0f;
                    parallaxRenderer.stepSmoothing(tx, ty, swipeNormX, pSnap);
                    parallaxRenderer.draw(canvas, surfaceW, surfaceH);
                    physics.stepAndDraw(canvas, surfaceW, surfaceH, dt, snap, false);
                } else {
                    physics.stepAndDraw(canvas, surfaceW, surfaceH, dt, snap, true);
                }
            } finally {
                try {
                    holder.unlockCanvasAndPost(canvas);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
