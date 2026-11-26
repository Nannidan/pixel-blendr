package com.nannidan.pixelblendr;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * Pixel 8 Pro sensor fusion helper for 3D Parallax.
 * Prefers TYPE_GAME_ROTATION_VECTOR for drift-free orientation and falls back
 * to TYPE_ACCELEROMETER when unavailable. Supports instant recentering and
 * battery-safe start/stop lifecycle.
 */
public final class ParallaxSensorController implements SensorEventListener {
    private final SensorManager sensorManager;
    private final Sensor gameRotationSensor;
    private final Sensor accelSensor;

    private final float[] rotMatrix = new float[9];
    private final float[] orientAngles = new float[3];

    private boolean registered = false;
    private boolean hasBaseline = false;
    private float baseAzimuth = 0f;
    private float basePitch = 0f;
    private float baseRoll = 0f;

    private volatile float rawTiltX = 0f;
    private volatile float rawTiltY = 0f;

    public ParallaxSensorController(Context context) {
        sensorManager = context != null ? context.getSystemService(SensorManager.class) : null;
        if (sensorManager != null) {
            gameRotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        } else {
            gameRotationSensor = null;
            accelSensor = null;
        }
    }

    public boolean hasSensor() {
        return gameRotationSensor != null || accelSensor != null;
    }

    public synchronized void start() {
        if (registered || sensorManager == null) {
            return;
        }
        hasBaseline = false;
        Sensor target = gameRotationSensor != null ? gameRotationSensor : accelSensor;
        if (target != null) {
            sensorManager.registerListener(this, target, SensorManager.SENSOR_DELAY_GAME);
            registered = true;
        }
    }

    public synchronized void stop() {
        if (!registered || sensorManager == null) {
            return;
        }
        try {
            sensorManager.unregisterListener(this);
        } catch (Throwable ignored) {
        }
        registered = false;
    }

    public synchronized void recenter() {
        hasBaseline = false;
        rawTiltX = 0f;
        rawTiltY = 0f;
    }

    public float getRawTiltX() {
        return rawTiltX;
    }

    public float getRawTiltY() {
        return rawTiltY;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.values == null) {
            return;
        }
        if (event.sensor.getType() == Sensor.TYPE_GAME_ROTATION_VECTOR && event.values.length >= 3) {
            SensorManager.getRotationMatrixFromVector(rotMatrix, event.values);
            SensorManager.getOrientation(rotMatrix, orientAngles);
            float azimuth = orientAngles[0];
            float pitch = orientAngles[1];
            float roll = orientAngles[2];
            if (!hasBaseline) {
                baseAzimuth = azimuth;
                basePitch = pitch;
                baseRoll = roll;
                hasBaseline = true;
            }
            float dRoll = wrapDelta(roll - baseRoll);
            float dPitch = wrapDelta(pitch - basePitch);
            float dYaw = wrapDelta(azimuth - baseAzimuth) * 0.25f;

            rawTiltX = clampUnit((dRoll + dYaw) * 1.9f);
            rawTiltY = clampUnit(dPitch * 1.9f);
        } else if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER && event.values.length >= 3) {
            float ax = event.values[0] / SensorManager.GRAVITY_EARTH;
            float ay = event.values[1] / SensorManager.GRAVITY_EARTH;
            if (!hasBaseline) {
                baseRoll = ax;
                basePitch = ay;
                hasBaseline = true;
            }
            rawTiltX = clampUnit(-(ax - baseRoll) * 1.6f);
            rawTiltY = clampUnit((ay - basePitch) * 1.6f);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // No-op
    }

    private static float wrapDelta(float rad) {
        while (rad > Math.PI) {
            rad -= (float) (2.0 * Math.PI);
        }
        while (rad < -Math.PI) {
            rad += (float) (2.0 * Math.PI);
        }
        return rad;
    }

    private static float clampUnit(float v) {
        return Math.max(-1f, Math.min(1f, v));
    }
}
