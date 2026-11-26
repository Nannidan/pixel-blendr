package com.nannidan.pixelblendr;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.Choreographer;
import android.view.SurfaceHolder;

/**
 * Native Android 17 WallpaperService for Wonderland-style multi-layer 3D Parallax.
 * Pauses all sensor listeners and Choreographer rendering immediately on onVisibilityChanged(false).
 */
public class PixelParallaxWallpaperService extends WallpaperService {
    private static final String TAG = "PixelParallaxService";

    @Override
    public Engine onCreateEngine() {
        return new ParallaxEngine();
    }

    private final class ParallaxEngine extends Engine implements Choreographer.FrameCallback {
        private final ParallaxRenderer renderer = new ParallaxRenderer();
        private ParallaxSensorController sensorController;
        private boolean visible = false;
        private boolean frameScheduled = false;
        private boolean receiverRegistered = false;
        private int surfaceW = 0;
        private int surfaceH = 0;
        private volatile float swipeNormX = 0f;

        private final BroadcastReceiver updateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent != null && ParallaxConfig.ACTION_RECENTER_TILT.equals(intent.getAction())) {
                    if (sensorController != null) {
                        sensorController.recenter();
                    }
                    return;
                }
                if (surfaceW > 0 && surfaceH > 0) {
                    renderer.ensureLoaded(PixelParallaxWallpaperService.this, surfaceW, surfaceH);
                    if (visible) {
                        scheduleFrame();
                    }
                }
            }
        };

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            sensorController = new ParallaxSensorController(PixelParallaxWallpaperService.this);
            IntentFilter filter = new IntentFilter();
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
            renderer.ensureLoaded(PixelParallaxWallpaperService.this, width, height);
            drawOnce(holder);
        }

        @Override
        public void onOffsetsChanged(
                float xOffset, float yOffset, float xOffsetStep, float yOffsetStep,
                int xPixelOffset, int yPixelOffset) {
            super.onOffsetsChanged(xOffset, yOffset, xOffsetStep, yOffsetStep, xPixelOffset, yPixelOffset);
            swipeNormX = (xOffset - 0.5f) * 2f;
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            super.onVisibilityChanged(visible);
            this.visible = visible;
            if (visible) {
                if (sensorController != null) {
                    sensorController.start();
                }
                scheduleFrame();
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
            renderer.release();
            super.onDestroy();
        }

        private void scheduleFrame() {
            if (!visible || frameScheduled) {
                return;
            }
            frameScheduled = true;
            Choreographer.getInstance().postFrameCallback(this);
        }

        private void pauseImmediately() {
            if (sensorController != null) {
                sensorController.stop();
            }
            if (frameScheduled) {
                frameScheduled = false;
                Choreographer.getInstance().removeFrameCallback(this);
            }
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            if (!visible) {
                return;
            }
            drawOnce(getSurfaceHolder());
            if (visible) {
                scheduleFrame();
            }
        }

        private void drawOnce(SurfaceHolder holder) {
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
                renderer.ensureLoaded(PixelParallaxWallpaperService.this, surfaceW, surfaceH);
                ParallaxConfig.Snapshot snap = ParallaxConfig.getSnapshot(PixelParallaxWallpaperService.this);
                float tx = sensorController != null ? sensorController.getRawTiltX() : 0f;
                float ty = sensorController != null ? sensorController.getRawTiltY() : 0f;
                renderer.stepSmoothing(tx, ty, swipeNormX, snap);
                renderer.draw(canvas, surfaceW, surfaceH);
            } finally {
                try {
                    holder.unlockCanvasAndPost(canvas);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
