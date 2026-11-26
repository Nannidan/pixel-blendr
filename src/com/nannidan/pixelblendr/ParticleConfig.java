package com.nannidan.pixelblendr;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Persistent configuration store for Module 3 (16-Preset Physics & Gravity Particle Wallpaper).
 */
public final class ParticleConfig {
    private static final String PREFS_NAME = "pixel_blendr_particles";
    public static final String ACTION_PARTICLES_CHANGED = "com.nannidan.pixelblendr.ACTION_PARTICLES_CHANGED";

    public static final int TOUCH_ATTRACT = 0;
    public static final int TOUCH_REPEL = 1;
    public static final int TOUCH_VORTEX = 2;
    public static final int TOUCH_BURST = 3;

    public static final String[] PRESET_NAMES = {
            "Neon Rain",
            "Gravity Orbs",
            "Starfield Warp",
            "Matrix Code Rain",
            "Fireflies",
            "Magnetic Field",
            "Embers & Ash",
            "Snowfall Drift",
            "Constellation Web",
            "Plasma Vortex",
            "Bubble Float",
            "Pixel Confetti",
            "Laser Grid Pulses",
            "Liquid Mercury",
            "Shockwave Ripples",
            "AMOLED Void Dust"
    };

    public static final int PRESET_COUNT = PRESET_NAMES.length;

    /** Immutable snapshot of particle physics & color configuration. */
    public static final class Snapshot {
        public final int presetIndex;
        public final float gravityStrength;
        public final int particleCount;
        public final float speedDamping;
        public final float touchForce;
        public final float collisionBounce;
        public final int touchMode;
        public final boolean monetColorSync;
        public final String customPrimaryHex;
        public final String customSecondaryHex;
        public final boolean layerOverParallax;

        public Snapshot(
                int presetIndex,
                float gravityStrength,
                int particleCount,
                float speedDamping,
                float touchForce,
                float collisionBounce,
                int touchMode,
                boolean monetColorSync,
                String customPrimaryHex,
                String customSecondaryHex,
                boolean layerOverParallax) {
            this.presetIndex = Math.max(0, Math.min(PRESET_COUNT - 1, presetIndex));
            this.gravityStrength = clamp(gravityStrength, 0.0f, 3.0f);
            this.particleCount = Math.max(15, Math.min(350, particleCount));
            this.speedDamping = clamp(speedDamping, 0.20f, 2.50f);
            this.touchForce = clamp(touchForce, 0.0f, 3.0f);
            this.collisionBounce = clamp(collisionBounce, 0.10f, 0.98f);
            this.touchMode = Math.max(0, Math.min(3, touchMode));
            this.monetColorSync = monetColorSync;
            this.customPrimaryHex = BlendrConfig.sanitizeHex6(customPrimaryHex, "00F0FF");
            this.customSecondaryHex = BlendrConfig.sanitizeHex6(customSecondaryHex, "FF00AA");
            this.layerOverParallax = layerOverParallax;
        }
    }

    private ParticleConfig() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static Snapshot getSnapshot(Context context) {
        SharedPreferences p = prefs(context);
        return new Snapshot(
                p.getInt("preset_idx", 0),
                p.getFloat("gravity_strength", 1.0f),
                p.getInt("particle_count", 120),
                p.getFloat("speed_damping", 1.0f),
                p.getFloat("touch_force", 1.3f),
                p.getFloat("collision_bounce", 0.78f),
                p.getInt("touch_mode", TOUCH_ATTRACT),
                p.getBoolean("monet_sync", true),
                p.getString("primary_hex", "00F0FF"),
                p.getString("secondary_hex", "FF00AA"),
                p.getBoolean("layer_over_parallax", false)
        );
    }

    public static void setPresetIndex(Context context, int idx) {
        prefs(context).edit().putInt("preset_idx", Math.max(0, Math.min(PRESET_COUNT - 1, idx))).apply();
        notifyChanged(context);
    }

    public static void setGravityStrength(Context context, float val) {
        prefs(context).edit().putFloat("gravity_strength", clamp(val, 0.0f, 3.0f)).apply();
        notifyChanged(context);
    }

    public static void setParticleCount(Context context, int count) {
        prefs(context).edit().putInt("particle_count", Math.max(15, Math.min(350, count))).apply();
        notifyChanged(context);
    }

    public static void setSpeedDamping(Context context, float val) {
        prefs(context).edit().putFloat("speed_damping", clamp(val, 0.20f, 2.50f)).apply();
        notifyChanged(context);
    }

    public static void setTouchForce(Context context, float val) {
        prefs(context).edit().putFloat("touch_force", clamp(val, 0.0f, 3.0f)).apply();
        notifyChanged(context);
    }

    public static void setCollisionBounce(Context context, float val) {
        prefs(context).edit().putFloat("collision_bounce", clamp(val, 0.10f, 0.98f)).apply();
        notifyChanged(context);
    }

    public static void setTouchMode(Context context, int mode) {
        prefs(context).edit().putInt("touch_mode", Math.max(0, Math.min(3, mode))).apply();
        notifyChanged(context);
    }

    public static void setMonetColorSync(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("monet_sync", enabled).apply();
        notifyChanged(context);
    }

    public static void setCustomPrimaryHex(Context context, String hex) {
        prefs(context).edit().putString("primary_hex", BlendrConfig.sanitizeHex6(hex, "00F0FF")).apply();
        notifyChanged(context);
    }

    public static void setCustomSecondaryHex(Context context, String hex) {
        prefs(context).edit().putString("secondary_hex", BlendrConfig.sanitizeHex6(hex, "FF00AA")).apply();
        notifyChanged(context);
    }

    public static void setLayerOverParallax(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("layer_over_parallax", enabled).apply();
        notifyChanged(context);
    }

    public static void notifyChanged(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        Intent intent = new Intent(ACTION_PARTICLES_CHANGED);
        intent.setPackage(app.getPackageName());
        app.sendBroadcast(intent);
    }

    private static float clamp(float v, float min, float max) {
        if (Float.isNaN(v)) {
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }
}
