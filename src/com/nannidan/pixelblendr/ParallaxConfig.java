package com.nannidan.pixelblendr;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Persistent configuration store for Module 2 (Wonderland-style 3D Parallax Live Wallpaper).
 * Slot 0 is the background; slots 1..4 are foreground/midground PNG cutout layers.
 */
public final class ParallaxConfig {
    private static final String PREFS_NAME = "pixel_blendr_parallax";
    public static final String ACTION_PARALLAX_CHANGED = "com.nannidan.pixelblendr.ACTION_PARALLAX_CHANGED";
    public static final String ACTION_RECENTER_TILT = "com.nannidan.pixelblendr.ACTION_RECENTER_TILT";

    public static final int LAYER_COUNT = 5;
    public static final int MODE_BUILTIN = 0;
    public static final int MODE_CUSTOM_FILE = 1;

    private static final float[] DEFAULT_PX = {14f, 30f, 52f, 76f, 96f};
    private static final float[] DEFAULT_PY = {10f, 22f, 40f, 58f, 76f};
    private static final float[] DEFAULT_SCALE = {1.12f, 1.04f, 1.00f, 1.00f, 1.00f};

    /** Immutable per-layer settings. */
    public static final class LayerSpec {
        public final int slot;
        public final boolean enabled;
        public final int sourceMode;
        public final String filePath;
        public final float parallaxX;
        public final float parallaxY;
        public final float scale;
        public final int opacity;
        public final int zOrder;

        public LayerSpec(
                int slot,
                boolean enabled,
                int sourceMode,
                String filePath,
                float parallaxX,
                float parallaxY,
                float scale,
                int opacity,
                int zOrder) {
            this.slot = slot;
            this.enabled = enabled;
            this.sourceMode = sourceMode == MODE_CUSTOM_FILE ? MODE_CUSTOM_FILE : MODE_BUILTIN;
            this.filePath = filePath == null ? "" : filePath;
            this.parallaxX = clamp(parallaxX, 0f, 140f);
            this.parallaxY = clamp(parallaxY, 0f, 140f);
            this.scale = clamp(scale, 0.25f, 2.50f);
            this.opacity = Math.max(0, Math.min(255, opacity));
            this.zOrder = Math.max(0, Math.min(10, zOrder));
        }
    }

    /** Immutable snapshot of all 5 parallax layers and sensor fusion parameters. */
    public static final class Snapshot {
        public final LayerSpec[] layers;
        public final float sensorSensitivity;
        public final float smoothingAlpha;
        public final boolean swipeParallaxEnabled;
        public final boolean monetTintBuiltin;
        public final int version;
        public final int bitmapVersion;

        public Snapshot(
                LayerSpec[] layers,
                float sensorSensitivity,
                float smoothingAlpha,
                boolean swipeParallaxEnabled,
                boolean monetTintBuiltin,
                int version,
                int bitmapVersion) {
            this.layers = layers;
            this.sensorSensitivity = clamp(sensorSensitivity, 0.2f, 2.5f);
            this.smoothingAlpha = clamp(smoothingAlpha, 0.04f, 0.45f);
            this.swipeParallaxEnabled = swipeParallaxEnabled;
            this.monetTintBuiltin = monetTintBuiltin;
            this.version = version;
            this.bitmapVersion = bitmapVersion;
        }
    }

    private ParallaxConfig() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static Snapshot getSnapshot(Context context) {
        SharedPreferences p = prefs(context);
        LayerSpec[] specs = new LayerSpec[LAYER_COUNT];
        for (int i = 0; i < LAYER_COUNT; i++) {
            boolean defEnabled = i < 4;
            specs[i] = new LayerSpec(
                    i,
                    p.getBoolean(k(i, "enabled"), defEnabled),
                    p.getInt(k(i, "mode"), MODE_BUILTIN),
                    p.getString(k(i, "path"), ""),
                    p.getFloat(k(i, "px"), DEFAULT_PX[i]),
                    p.getFloat(k(i, "py"), DEFAULT_PY[i]),
                    p.getFloat(k(i, "scale"), DEFAULT_SCALE[i]),
                    p.getInt(k(i, "opacity"), 255),
                    p.getInt(k(i, "z"), i)
            );
        }
        return new Snapshot(
                specs,
                p.getFloat("sensor_sensitivity", 1.0f),
                p.getFloat("smoothing_alpha", 0.14f),
                p.getBoolean("swipe_parallax", true),
                p.getBoolean("monet_tint_builtin", true),
                p.getInt("version", 1),
                p.getInt("bitmap_version", 1)
        );
    }

    public static void setLayerEnabled(Context context, int slot, boolean enabled) {
        mutate(context, true, ed -> ed.putBoolean(k(slot, "enabled"), enabled));
    }

    public static void setLayerCustomFile(Context context, int slot, String filePath) {
        mutate(context, true, ed -> {
            ed.putInt(k(slot, "mode"), MODE_CUSTOM_FILE);
            ed.putString(k(slot, "path"), filePath == null ? "" : filePath);
            ed.putBoolean(k(slot, "enabled"), true);
        });
    }

    public static void setLayerBuiltin(Context context, int slot) {
        mutate(context, true, ed -> {
            ed.putInt(k(slot, "mode"), MODE_BUILTIN);
            ed.putBoolean(k(slot, "enabled"), true);
        });
    }

    public static void clearLayer(Context context, int slot) {
        mutate(context, true, ed -> {
            ed.putInt(k(slot, "mode"), MODE_BUILTIN);
            ed.putString(k(slot, "path"), "");
            ed.putBoolean(k(slot, "enabled"), slot == 0);
        });
    }

    public static void setLayerParallaxX(Context context, int slot, float px) {
        mutate(context, false, ed -> ed.putFloat(k(slot, "px"), clamp(px, 0f, 140f)));
    }

    public static void setLayerParallaxY(Context context, int slot, float py) {
        mutate(context, false, ed -> ed.putFloat(k(slot, "py"), clamp(py, 0f, 140f)));
    }

    public static void setLayerScale(Context context, int slot, float scale) {
        mutate(context, false, ed -> ed.putFloat(k(slot, "scale"), clamp(scale, 0.25f, 2.50f)));
    }

    public static void setLayerOpacity(Context context, int slot, int opacity) {
        mutate(context, false, ed -> ed.putInt(k(slot, "opacity"), Math.max(0, Math.min(255, opacity))));
    }

    public static void setLayerZOrder(Context context, int slot, int z) {
        mutate(context, false, ed -> ed.putInt(k(slot, "z"), Math.max(0, Math.min(10, z))));
    }

    public static void setSensorSensitivity(Context context, float sensitivity) {
        mutate(context, false, ed -> ed.putFloat("sensor_sensitivity", clamp(sensitivity, 0.2f, 2.5f)));
    }

    public static void setSmoothingAlpha(Context context, float alpha) {
        mutate(context, false, ed -> ed.putFloat("smoothing_alpha", clamp(alpha, 0.04f, 0.45f)));
    }

    public static void setSwipeParallaxEnabled(Context context, boolean enabled) {
        mutate(context, false, ed -> ed.putBoolean("swipe_parallax", enabled));
    }

    public static void setMonetTintBuiltin(Context context, boolean enabled) {
        mutate(context, true, ed -> ed.putBoolean("monet_tint_builtin", enabled));
    }

    public static void resetDefaults(Context context) {
        SharedPreferences p = prefs(context);
        int nextVer = p.getInt("version", 1) + 1;
        int nextBmpVer = p.getInt("bitmap_version", 1) + 1;
        SharedPreferences.Editor ed = p.edit().clear();
        ed.putInt("version", nextVer);
        ed.putInt("bitmap_version", nextBmpVer);
        ed.apply();
        notifyChanged(context);
    }

    private interface EditorOp {
        void apply(SharedPreferences.Editor ed);
    }

    private static void mutate(Context context, boolean affectsBitmaps, EditorOp op) {
        SharedPreferences p = prefs(context);
        int nextVer = p.getInt("version", 1) + 1;
        SharedPreferences.Editor ed = p.edit();
        op.apply(ed);
        ed.putInt("version", nextVer);
        if (affectsBitmaps) {
            ed.putInt("bitmap_version", p.getInt("bitmap_version", 1) + 1);
        }
        ed.apply();
        notifyChanged(context);
    }

    public static void notifyChanged(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        Intent intent = new Intent(ACTION_PARALLAX_CHANGED);
        intent.setPackage(app.getPackageName());
        app.sendBroadcast(intent);
    }

    public static void broadcastRecenter(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        Intent intent = new Intent(ACTION_RECENTER_TILT);
        intent.setPackage(app.getPackageName());
        app.sendBroadcast(intent);
    }

    private static String k(int slot, String field) {
        int s = Math.max(0, Math.min(LAYER_COUNT - 1, slot));
        return "layer_" + s + "_" + field;
    }

    private static float clamp(float v, float min, float max) {
        if (Float.isNaN(v)) {
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }
}
