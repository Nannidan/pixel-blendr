package com.nannidan.pixelblendr;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.MotionEvent;

import java.util.Random;

/**
 * Real-time 2D physics & particle engine supporting 16 distinct AMOLED presets,
 * live device gravity vector (TYPE_GRAVITY / TYPE_ACCELEROMETER), multi-touch
 * interaction (Attract, Repel, Vortex, Burst), and Monet Color Sync.
 * Uses pre-allocated primitive arrays for allocation-free 60-120fps rendering.
 */
public final class ParticlePhysicsEngine {
    public static final int MAX_PARTICLES = 360;
    private static final int MAX_RIPPLES = 36;
    private static final int MAX_TOUCHES = 5;
    private static final String MATRIX_GLYPHS = "01ABCDEF9XZ#@*%+";

    private final float[] px = new float[MAX_PARTICLES];
    private final float[] py = new float[MAX_PARTICLES];
    private final float[] vx = new float[MAX_PARTICLES];
    private final float[] vy = new float[MAX_PARTICLES];
    private final float[] pz = new float[MAX_PARTICLES];
    private final float[] pr = new float[MAX_PARTICLES];
    private final float[] pPhase = new float[MAX_PARTICLES];
    private final float[] pRot = new float[MAX_PARTICLES];
    private final float[] pSpin = new float[MAX_PARTICLES];
    private final int[] pSlot = new int[MAX_PARTICLES];

    private final float[] ripX = new float[MAX_RIPPLES];
    private final float[] ripY = new float[MAX_RIPPLES];
    private final float[] ripR = new float[MAX_RIPPLES];
    private final float[] ripMax = new float[MAX_RIPPLES];
    private final float[] ripAlpha = new float[MAX_RIPPLES];
    private final int[] ripColorIdx = new int[MAX_RIPPLES];
    private int rippleCursor = 0;

    private final boolean[] touchDown = new boolean[MAX_TOUCHES];
    private final float[] touchX = new float[MAX_TOUCHES];
    private final float[] touchY = new float[MAX_TOUCHES];
    private int activeTouchCount = 0;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tempPath = new Path();
    private final Random rng = new Random(2026L);

    private int lastW = -1;
    private int lastH = -1;
    private int lastPreset = -1;
    private float simTime = 0f;

    private volatile float gravX = 0f;
    private volatile float gravY = 0.98f;

    private int cPrimary = 0xFF00F0FF;
    private int cSecondary = 0xFFFF00AA;
    private int cTertiary = 0xFF39FF14;
    private int cAccentSoft = 0xFF9D00FF;

    public ParticlePhysicsEngine() {
        strokePaint.setStyle(Paint.Style.STROKE);
        glyphPaint.setTypeface(Typeface.MONOSPACE);
        glyphPaint.setFakeBoldText(true);
    }

    public void setDeviceGravity(float normGx, float normGy) {
        this.gravX = Math.max(-2.5f, Math.min(2.5f, normGx));
        this.gravY = Math.max(-2.5f, Math.min(2.5f, normGy));
    }

    public int getActiveTouchCount() {
        return activeTouchCount;
    }

    public void triggerCenterBurst(int w, int h, ParticleConfig.Snapshot snap) {
        if (w <= 0 || h <= 0) {
            return;
        }
        float cx = w * 0.5f;
        float cy = h * 0.5f;
        spawnRipple(cx, cy, Math.min(w, h) * 0.48f, 0);
        spawnRipple(cx, cy, Math.min(w, h) * 0.34f, 1);
        int count = Math.min(MAX_PARTICLES, snap.particleCount);
        if (snap.presetIndex == 2) {
            for (int i = 0; i < count; i++) {
                pz[i] = Math.max(0.05f, pz[i] * 0.55f);
            }
            return;
        }
        if (snap.presetIndex == 12) {
            float impulse = 320f * Math.max(0.4f, snap.touchForce);
            for (int i = 0; i < count; i++) {
                vx[i] += (px[i] >= cx ? 1f : -1f) * impulse * (0.4f + 0.6f * pz[i]);
                pz[i] = Math.min(0.99f, pz[i] + 0.14f);
            }
            return;
        }
        float impulse = 420f * Math.max(0.4f, snap.touchForce);
        for (int i = 0; i < count; i++) {
            float dx = px[i] - cx;
            float dy = py[i] - cy;
            float dist = (float) Math.hypot(dx, dy) + 12f;
            vx[i] += (dx / dist) * impulse;
            vy[i] += (dy / dist) * impulse;
        }
    }

    public void onTouchEvent(MotionEvent event, ParticleConfig.Snapshot snap, int w, int h) {
        if (event == null) {
            return;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            activeTouchCount = 0;
            for (int i = 0; i < MAX_TOUCHES; i++) {
                touchDown[i] = false;
            }
            return;
        }
        int pCount = event.getPointerCount();
        int upIdx = (action == MotionEvent.ACTION_POINTER_UP) ? event.getActionIndex() : -1;
        int slotCount = 0;
        for (int i = 0; i < pCount && slotCount < MAX_TOUCHES; i++) {
            if (i == upIdx) {
                continue;
            }
            touchDown[slotCount] = true;
            touchX[slotCount] = event.getX(i);
            touchY[slotCount] = event.getY(i);
            slotCount++;
        }
        activeTouchCount = slotCount;
        for (int i = slotCount; i < MAX_TOUCHES; i++) {
            touchDown[i] = false;
        }

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int idx = event.getActionIndex();
            float ex = event.getX(idx);
            float ey = event.getY(idx);
            spawnRipple(ex, ey, Math.max(160f, Math.min(w, h) * 0.42f), idx % 3);
            if (snap != null && snap.presetIndex == 10) {
                popNearbyBubbles(ex, ey, snap);
            } else if (snap != null && snap.touchMode == ParticleConfig.TOUCH_BURST) {
                applyBurstAt(ex, ey, snap, w, h);
            }
        } else if (action == MotionEvent.ACTION_MOVE && snap != null) {
            if (snap.presetIndex == 14) {
                for (int t = 0; t < activeTouchCount; t++) {
                    if (rng.nextFloat() < 0.35f) {
                        spawnRipple(touchX[t], touchY[t], Math.max(130f, Math.min(w, h) * 0.30f), t % 3);
                    }
                }
            } else if (snap.presetIndex == 10) {
                for (int t = 0; t < activeTouchCount; t++) {
                    popNearbyBubbles(touchX[t], touchY[t], snap);
                }
            }
        }
    }

    private void popNearbyBubbles(float tx, float ty, ParticleConfig.Snapshot snap) {
        int count = Math.min(MAX_PARTICLES, snap.particleCount);
        for (int i = 0; i < count; i++) {
            float dx = px[i] - tx;
            float dy = py[i] - ty;
            float hitR = pr[i] + 34f;
            if (dx * dx + dy * dy <= hitR * hitR) {
                spawnRipple(px[i], py[i], pr[i] * 3.0f, pSlot[i] % 3);
                py[i] = lastH + pr[i] + 10f;
                px[i] = rng.nextFloat() * Math.max(1, lastW);
                vy[i] = -(70f + rng.nextFloat() * 110f);
            }
        }
    }

    private void applyBurstAt(float tx, float ty, ParticleConfig.Snapshot snap, int w, int h) {
        int count = Math.min(MAX_PARTICLES, snap.particleCount);
        if (snap.presetIndex == 2) {
            for (int i = 0; i < count; i++) {
                float sx = w * 0.5f + (px[i] / Math.max(0.05f, pz[i])) * (w * 0.48f);
                float sy = h * 0.5f + (py[i] / Math.max(0.05f, pz[i])) * (h * 0.48f);
                float dx = sx - tx;
                float dy = sy - ty;
                float d = (float) Math.hypot(dx, dy) + 16f;
                if (d < 460f) {
                    float push = (1f - d / 460f) * 0.32f * Math.max(0.3f, snap.touchForce);
                    px[i] += (dx / d) * push;
                    py[i] += (dy / d) * push;
                }
            }
            return;
        }
        float force = 520f * Math.max(0.25f, snap.touchForce);
        for (int i = 0; i < count; i++) {
            float dx = px[i] - tx;
            float dy = py[i] - ty;
            float d2 = dx * dx + dy * dy + 80f;
            float d = (float) Math.sqrt(d2);
            if (d < 460f) {
                float mag = force * (1f - d / 460f);
                vx[i] += (dx / d) * mag;
                vy[i] += (dy / d) * mag;
            }
        }
    }

    private void spawnRipple(float x, float y, float maxRadius, int colorIdx) {
        ripX[rippleCursor] = x;
        ripY[rippleCursor] = y;
        ripR[rippleCursor] = 4f;
        ripMax[rippleCursor] = Math.max(60f, maxRadius);
        ripAlpha[rippleCursor] = 255f;
        ripColorIdx[rippleCursor] = colorIdx;
        rippleCursor = (rippleCursor + 1) % MAX_RIPPLES;
    }

    public void syncColors(Context context, ParticleConfig.Snapshot snap) {
        if (snap.monetColorSync && context != null) {
            BlendrConfig.Snapshot monet = BlendrConfig.getSnapshot(context);
            TonalPaletteGenerator.Palette pal = TonalPaletteGenerator.generate(monet);
            cPrimary = pal.previewPrimary;
            cSecondary = pal.previewSecondary;
            cTertiary = pal.previewTertiary;
            cAccentSoft = pal.primary[6];
        } else {
            cPrimary = BlendrConfig.parseOpaqueColor(snap.customPrimaryHex, 0xFF00F0FF);
            cSecondary = BlendrConfig.parseOpaqueColor(snap.customSecondaryHex, 0xFFFF00AA);
            cTertiary = shiftHue(cPrimary, 110f);
            cAccentSoft = shiftHue(cSecondary, 45f);
        }
    }

    public void stepAndDraw(
            Canvas canvas, int w, int h, float dtSec, ParticleConfig.Snapshot snap, boolean clearBg) {
        if (canvas == null || w <= 0 || h <= 0 || snap == null) {
            return;
        }
        float dt = Math.max(0.001f, Math.min(0.045f, dtSec));
        simTime += dt * snap.speedDamping;

        if (lastW != w || lastH != h || lastPreset != snap.presetIndex) {
            initParticles(w, h, snap.presetIndex);
            lastW = w;
            lastH = h;
            lastPreset = snap.presetIndex;
        }

        if (clearBg) {
            canvas.drawColor(0xFF000000);
        }

        int count = Math.min(MAX_PARTICLES, snap.particleCount);
        stepPhysics(w, h, dt, count, snap);
        drawParticles(canvas, w, h, count, snap);
        stepAndDrawRipples(canvas, dt, snap);
    }

    private void initParticles(int w, int h, int preset) {
        for (int i = 0; i < MAX_PARTICLES; i++) {
            pSlot[i] = i;
            pPhase[i] = rng.nextFloat() * 6.28318f;
            pRot[i] = rng.nextFloat() * 360f;
            pSpin[i] = (rng.nextFloat() - 0.5f) * 240f;
            px[i] = rng.nextFloat() * w;
            py[i] = rng.nextFloat() * h;
            pz[i] = 0.25f + rng.nextFloat() * 0.95f;

            switch (preset) {
                case 0: // Neon Rain
                    pr[i] = 10f + rng.nextFloat() * 24f;
                    vx[i] = -35f + rng.nextFloat() * 18f;
                    vy[i] = 420f + rng.nextFloat() * 440f;
                    break;
                case 1: // Gravity Orbs
                    pr[i] = 6f + rng.nextFloat() * 14f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 200f;
                    vy[i] = (rng.nextFloat() - 0.5f) * 200f;
                    break;
                case 2: // Starfield Warp
                    px[i] = (rng.nextFloat() - 0.5f) * 2f;
                    py[i] = (rng.nextFloat() - 0.5f) * 2f;
                    pz[i] = 0.08f + rng.nextFloat() * 0.92f;
                    pr[i] = 1.4f + rng.nextFloat() * 2.5f;
                    vx[i] = 0f;
                    vy[i] = 0f;
                    break;
                case 3: // Matrix Code Rain
                    pr[i] = 12f + (i % 5) * 3f;
                    vx[i] = 0f;
                    vy[i] = 180f + rng.nextFloat() * 260f;
                    break;
                case 4: // Fireflies
                    pr[i] = 3.5f + rng.nextFloat() * 6.5f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 70f;
                    vy[i] = (rng.nextFloat() - 0.5f) * 70f;
                    break;
                case 5: // Magnetic Field
                case 9: // Plasma Vortex
                    float ang = rng.nextFloat() * 6.28318f;
                    float rad = 24f + rng.nextFloat() * Math.min(w, h) * 0.45f;
                    px[i] = w * 0.5f + (float) Math.cos(ang) * rad;
                    py[i] = h * 0.5f + (float) Math.sin(ang) * rad;
                    pr[i] = 2.5f + rng.nextFloat() * 5.0f;
                    vx[i] = -(float) Math.sin(ang) * 140f;
                    vy[i] = (float) Math.cos(ang) * 140f;
                    break;
                case 6: // Embers & Ash
                    pr[i] = 2.2f + rng.nextFloat() * 5.2f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 45f;
                    vy[i] = -(70f + rng.nextFloat() * 170f);
                    break;
                case 7: // Snowfall Drift
                    pr[i] = 2.0f + pz[i] * 5.5f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 35f;
                    vy[i] = 45f + pz[i] * 85f;
                    break;
                case 8: // Constellation Web
                    pr[i] = 2.8f + rng.nextFloat() * 3.2f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 90f;
                    vy[i] = (rng.nextFloat() - 0.5f) * 90f;
                    break;
                case 10: // Bubble Float
                    pr[i] = 10f + rng.nextFloat() * 20f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 30f;
                    vy[i] = -(50f + rng.nextFloat() * 90f);
                    break;
                case 11: // Pixel Confetti
                    pr[i] = 6f + rng.nextFloat() * 8f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 120f;
                    vy[i] = 60f + rng.nextFloat() * 140f;
                    break;
                case 12: // Laser Grid Pulses
                    pr[i] = 3.5f + rng.nextFloat() * 3.5f;
                    vx[i] = 0f;
                    vy[i] = 180f + rng.nextFloat() * 240f;
                    break;
                case 13: // Liquid Mercury
                    pr[i] = 7f + rng.nextFloat() * 9f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 80f;
                    vy[i] = (rng.nextFloat() - 0.5f) * 80f;
                    break;
                case 14: // Shockwave Ripples
                    pr[i] = 2.5f + rng.nextFloat() * 3.5f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 50f;
                    vy[i] = (rng.nextFloat() - 0.5f) * 50f;
                    break;
                case 15: // AMOLED Void Dust
                default:
                    pr[i] = 1.2f + rng.nextFloat() * 2.4f;
                    vx[i] = (rng.nextFloat() - 0.5f) * 26f;
                    vy[i] = (rng.nextFloat() - 0.5f) * 26f;
                    break;
            }
        }
    }

    private void stepPhysics(int w, int h, float dt, int count, ParticleConfig.Snapshot snap) {
        int preset = snap.presetIndex;
        float spd = snap.speedDamping;
        float gScale = snap.gravityStrength * 460f;
        float gx = gravX * gScale;
        float gy = gravY * gScale;
        float bounce = snap.collisionBounce;

        if (preset == 2) {
            // Starfield Warp uses normalized [-1..1] coordinates & pz depth + multi-touch warp steering
            float warpSpeed = (0.42f + 0.25f * snap.gravityStrength) * spd;
            float tForce = snap.touchForce * 1.45f;
            for (int i = 0; i < count; i++) {
                pz[i] -= dt * warpSpeed;
                px[i] += gravX * dt * 0.16f;
                py[i] += gravY * dt * 0.08f;

                if (tForce > 0.01f && activeTouchCount > 0) {
                    for (int t = 0; t < activeTouchCount; t++) {
                        float tnx = (touchX[t] / Math.max(1f, w) - 0.5f) * 2f * pz[i];
                        float tny = (touchY[t] / Math.max(1f, h) - 0.5f) * 2f * pz[i];
                        float dx = tnx - px[i];
                        float dy = tny - py[i];
                        float d = (float) Math.sqrt(dx * dx + dy * dy + 0.04f);
                        float nx = dx / d;
                        float ny = dy / d;
                        if (snap.touchMode == ParticleConfig.TOUCH_ATTRACT) {
                            px[i] += nx * tForce * dt * 0.55f;
                            py[i] += ny * tForce * dt * 0.55f;
                        } else if (snap.touchMode == ParticleConfig.TOUCH_REPEL
                                || snap.touchMode == ParticleConfig.TOUCH_BURST) {
                            px[i] -= nx * tForce * dt * 0.70f;
                            py[i] -= ny * tForce * dt * 0.70f;
                        } else if (snap.touchMode == ParticleConfig.TOUCH_VORTEX) {
                            px[i] += (-ny * 1.2f + nx * 0.25f) * tForce * dt * 0.65f;
                            py[i] += (nx * 1.2f + ny * 0.25f) * tForce * dt * 0.65f;
                        }
                    }
                }

                if (pz[i] <= 0.04f) {
                    px[i] = (rng.nextFloat() - 0.5f) * 2.0f;
                    py[i] = (rng.nextFloat() - 0.5f) * 2.0f;
                    pz[i] = 0.95f + rng.nextFloat() * 0.25f;
                }
            }
            return;
        }

        if (preset == 12) {
            // Laser Grid Pulses travel down perspective lanes + reactive multi-touch lateral deflection
            float horizonY = h * 0.52f;
            float tForce = snap.touchForce * 900f;
            for (int i = 0; i < count; i++) {
                pz[i] += dt * (0.28f + 0.2f * spd);
                if (pz[i] > 1.0f) {
                    pz[i] -= 1.0f;
                    pSlot[i] = rng.nextInt(13) - 6;
                    vx[i] = 0f;
                }
                float f = pz[i] * pz[i];
                float baseX = w * 0.5f + pSlot[i] * (w * 0.06f + f * w * 0.19f) + gravX * 40f * f;
                py[i] = horizonY + f * (h - horizonY);

                if (tForce > 1f && activeTouchCount > 0) {
                    for (int t = 0; t < activeTouchCount; t++) {
                        float dx = touchX[t] - (baseX + vx[i] * 0.25f);
                        float dy = touchY[t] - py[i];
                        float d = (float) Math.sqrt(dx * dx + dy * dy + 625f);
                        if (d < 480f) {
                            float falloff = 1f - d / 480f;
                            float nx = dx / d;
                            float ny = dy / d;
                            if (snap.touchMode == ParticleConfig.TOUCH_ATTRACT) {
                                vx[i] += nx * tForce * falloff * dt;
                            } else if (snap.touchMode == ParticleConfig.TOUCH_REPEL
                                    || snap.touchMode == ParticleConfig.TOUCH_BURST) {
                                vx[i] -= nx * tForce * 1.25f * falloff * dt;
                            } else if (snap.touchMode == ParticleConfig.TOUCH_VORTEX) {
                                vx[i] += (-ny * 1.2f + nx * 0.3f) * tForce * falloff * dt;
                            }
                        }
                    }
                }
                vx[i] *= 0.94f;
                px[i] = baseX + vx[i] * 0.25f;
            }
            return;
        }

        if (preset == 14 && rng.nextFloat() < 0.045f * spd) {
            spawnRipple(rng.nextFloat() * w, rng.nextFloat() * h, Math.min(w, h) * 0.42f, rng.nextInt(3));
        }

        // Core 2D physics loop
        for (int i = 0; i < count; i++) {
            switch (preset) {
                case 0: // Neon Rain
                    vx[i] += (gx * 0.55f) * dt;
                    vy[i] = Math.max(260f, vy[i] + Math.max(120f, Math.abs(gy)) * 0.45f * dt);
                    break;
                case 1: // Gravity Orbs
                    vx[i] += gx * dt;
                    vy[i] += gy * dt;
                    break;
                case 3: { // Matrix Code Rain (smoothly relaxes back to stream velocity after touch scatter)
                    float targetVx = gravX * 35f;
                    float targetVy = (170f + (i % 7) * 38f) * (0.6f + 0.4f * snap.gravityStrength);
                    float relax = Math.min(1f, dt * 4.5f);
                    vx[i] += (targetVx - vx[i]) * relax;
                    vy[i] += (targetVy - vy[i]) * relax;
                    break;
                }
                case 4: // Fireflies
                    float wander = simTime * 1.8f + pPhase[i];
                    vx[i] += ((float) Math.cos(wander) * 95f + gx * 0.12f) * dt;
                    vy[i] += ((float) Math.sin(wander * 1.3f) * 95f + gy * 0.12f) * dt;
                    vx[i] *= 0.97f;
                    vy[i] *= 0.97f;
                    break;
                case 5: { // Magnetic Field (orbit two virtual dipole poles + touch)
                    float p1x = w * 0.35f;
                    float p1y = h * 0.42f;
                    float p2x = w * 0.65f;
                    float p2y = h * 0.58f;
                    float dx1 = p1x - px[i];
                    float dy1 = p1y - py[i];
                    float d1 = (float) Math.sqrt(dx1 * dx1 + dy1 * dy1 + 400f);
                    float dx2 = p2x - px[i];
                    float dy2 = p2y - py[i];
                    float d2 = (float) Math.sqrt(dx2 * dx2 + dy2 * dy2 + 400f);
                    vx[i] += ((-dy1 / d1 + dx2 / d2) * 180f + gx * 0.25f) * dt;
                    vy[i] += ((dx1 / d1 + dy2 / d2) * 180f + gy * 0.25f) * dt;
                    vx[i] *= 0.985f;
                    vy[i] *= 0.985f;
                    break;
                }
                case 6: // Embers & Ash (thermal buoyancy opposite gravity Y)
                    vx[i] += ((float) Math.sin(simTime * 2.4f + pPhase[i]) * 75f + gx * 0.35f) * dt;
                    vy[i] += (-(130f + Math.abs(gy) * 0.45f)) * dt;
                    vx[i] *= 0.98f;
                    vy[i] = Math.max(-340f, vy[i]);
                    break;
                case 7: // Snowfall Drift
                    vx[i] += ((float) Math.sin(simTime * 1.6f + pPhase[i]) * 55f + gx * 0.30f) * dt;
                    vy[i] += (Math.max(40f, gy * 0.28f) - vy[i]) * 1.2f * dt;
                    vx[i] *= 0.97f;
                    break;
                case 8: // Constellation Web
                    vx[i] += gx * 0.08f * dt;
                    vy[i] += gy * 0.08f * dt;
                    break;
                case 9: { // Plasma Vortex
                    float dx = w * 0.5f - px[i];
                    float dy = h * 0.5f - py[i];
                    float d = (float) Math.sqrt(dx * dx + dy * dy + 220f);
                    float pull = 230f * (0.4f + 0.6f * snap.gravityStrength);
                    vx[i] += ((dx / d) * pull - (dy / d) * 320f + gx * 0.2f) * dt;
                    vy[i] += ((dy / d) * pull + (dx / d) * 320f + gy * 0.2f) * dt;
                    vx[i] *= 0.985f;
                    vy[i] *= 0.985f;
                    break;
                }
                case 10: // Bubble Float
                    vx[i] += ((float) Math.sin(simTime * 1.9f + pPhase[i]) * 45f + gx * 0.30f) * dt;
                    vy[i] -= (110f + 70f * snap.gravityStrength) * dt;
                    vx[i] *= 0.98f;
                    vy[i] = Math.max(-220f, vy[i]);
                    break;
                case 11: // Pixel Confetti
                    pRot[i] += pSpin[i] * dt * spd;
                    vx[i] += ((float) Math.cos(simTime * 3.0f + pPhase[i]) * 90f + gx * 0.45f) * dt;
                    vy[i] += Math.max(70f, gy * 0.45f) * dt;
                    vx[i] *= 0.97f;
                    vy[i] *= 0.985f;
                    break;
                case 13: // Liquid Mercury (gravity + center-of-screen basin cohesion)
                    vx[i] += gx * 0.95f * dt;
                    vy[i] += gy * 0.95f * dt;
                    vx[i] *= 0.985f;
                    vy[i] *= 0.985f;
                    break;
                case 14: // Shockwave Ripples
                case 15: // AMOLED Void Dust
                default:
                    vx[i] += ((float) Math.sin(simTime + pPhase[i]) * 18f + gx * 0.08f) * dt;
                    vy[i] += ((float) Math.cos(simTime * 0.9f + pPhase[i]) * 18f + gy * 0.08f) * dt;
                    vx[i] *= 0.99f;
                    vy[i] *= 0.99f;
                    break;
            }

            // Apply multi-touch fields
            float tForce = snap.touchForce * 950f;
            if (tForce > 1f) {
                for (int t = 0; t < MAX_TOUCHES; t++) {
                    if (!touchDown[t]) {
                        continue;
                    }
                    float dx = touchX[t] - px[i];
                    float dy = touchY[t] - py[i];
                    float d2 = dx * dx + dy * dy + 625f;
                    float d = (float) Math.sqrt(d2);
                    if (d < 520f) {
                        float falloff = 1f - d / 520f;
                        float nx = dx / d;
                        float ny = dy / d;
                        if (snap.touchMode == ParticleConfig.TOUCH_ATTRACT) {
                            vx[i] += nx * tForce * falloff * dt;
                            vy[i] += ny * tForce * falloff * dt;
                        } else if (snap.touchMode == ParticleConfig.TOUCH_REPEL
                                || snap.touchMode == ParticleConfig.TOUCH_BURST) {
                            vx[i] -= nx * tForce * 1.25f * falloff * dt;
                            vy[i] -= ny * tForce * 1.25f * falloff * dt;
                        } else if (snap.touchMode == ParticleConfig.TOUCH_VORTEX) {
                            vx[i] += (-ny * 1.2f + nx * 0.3f) * tForce * falloff * dt;
                            vy[i] += (nx * 1.2f + ny * 0.3f) * tForce * falloff * dt;
                        }
                    }
                }
            }

            // Integrate position
            px[i] += vx[i] * dt * spd;
            py[i] += vy[i] * dt * spd;

            // Preset-specific boundary behavior
            if (preset == 0 || preset == 3 || preset == 7 || preset == 11) {
                // Falling wrap-around
                if (py[i] > h + 30f) {
                    if (preset == 0 && rng.nextFloat() < 0.25f) {
                        spawnRipple(px[i], h - 4f, 28f, pSlot[i] % 2);
                    }
                    py[i] = -25f;
                    px[i] = rng.nextFloat() * w;
                    if (preset == 0) {
                        vy[i] = 420f + rng.nextFloat() * 440f;
                        vx[i] = -35f + rng.nextFloat() * 18f;
                    }
                } else if (py[i] < -40f) {
                    py[i] = h + 20f;
                }
                if (px[i] < -20f) {
                    px[i] += w + 40f;
                } else if (px[i] > w + 20f) {
                    px[i] -= w + 40f;
                }
            } else if (preset == 6 || preset == 10) {
                // Rising wrap-around
                if (py[i] < -35f) {
                    py[i] = h + 30f;
                    px[i] = rng.nextFloat() * w;
                } else if (py[i] > h + 45f) {
                    py[i] = -25f;
                }
                if (px[i] < -20f) {
                    px[i] += w + 40f;
                } else if (px[i] > w + 20f) {
                    px[i] -= w + 40f;
                }
            } else {
                // Bouncy containment walls
                float r = pr[i];
                if (px[i] < r) {
                    px[i] = r;
                    vx[i] = Math.abs(vx[i]) * bounce;
                } else if (px[i] > w - r) {
                    px[i] = w - r;
                    vx[i] = -Math.abs(vx[i]) * bounce;
                }
                if (py[i] < r) {
                    py[i] = r;
                    vy[i] = Math.abs(vy[i]) * bounce;
                } else if (py[i] > h - r) {
                    py[i] = h - r;
                    vy[i] = -Math.abs(vy[i]) * bounce;
                }
            }
        }

        // Elastic orb collisions for Gravity Orbs (1) & Liquid Mercury cohesion (13)
        if (preset == 1) {
            int limit = Math.min(count, 140);
            for (int i = 0; i < limit; i++) {
                for (int j = i + 1; j < limit; j++) {
                    float dx = px[j] - px[i];
                    float dy = py[j] - py[i];
                    float minD = pr[i] + pr[j];
                    float d2 = dx * dx + dy * dy;
                    if (d2 > 0.01f && d2 < minD * minD) {
                        float d = (float) Math.sqrt(d2);
                        float nx = dx / d;
                        float ny = dy / d;
                        float overlap = (minD - d) * 0.5f;
                        px[i] -= nx * overlap;
                        py[i] -= ny * overlap;
                        px[j] += nx * overlap;
                        py[j] += ny * overlap;
                        float rvx = vx[j] - vx[i];
                        float rvy = vy[j] - vy[i];
                        float sepVel = rvx * nx + rvy * ny;
                        if (sepVel < 0f) {
                            float imp = -(1f + bounce) * sepVel * 0.5f;
                            vx[i] -= imp * nx;
                            vy[i] -= imp * ny;
                            vx[j] += imp * nx;
                            vy[j] += imp * ny;
                        }
                    }
                }
            }
        } else if (preset == 13) {
            int limit = Math.min(count, 110);
            for (int i = 0; i < limit; i++) {
                for (int j = i + 1; j < limit; j++) {
                    float dx = px[j] - px[i];
                    float dy = py[j] - py[i];
                    float d2 = dx * dx + dy * dy;
                    float cohDist = (pr[i] + pr[j]) * 3.4f;
                    if (d2 > 1f && d2 < cohDist * cohDist) {
                        float d = (float) Math.sqrt(d2);
                        float nx = dx / d;
                        float ny = dy / d;
                        float minD = (pr[i] + pr[j]) * 0.85f;
                        if (d < minD) {
                            float push = (minD - d) * 26f * dt;
                            vx[i] -= nx * push;
                            vy[i] -= ny * push;
                            vx[j] += nx * push;
                            vy[j] += ny * push;
                        } else {
                            float pull = 65f * dt;
                            vx[i] += nx * pull;
                            vy[i] += ny * pull;
                            vx[j] -= nx * pull;
                            vy[j] -= ny * pull;
                        }
                    }
                }
            }
        }
    }

    private void drawParticles(Canvas canvas, int w, int h, int count, ParticleConfig.Snapshot snap) {
        int preset = snap.presetIndex;
        if (preset == 12) {
            drawLaserGridBackground(canvas, w, h);
        } else if (preset == 8) {
            drawConstellationLines(canvas, w, h, count);
        }

        for (int i = 0; i < count; i++) {
            int col = pickColor(i);
            switch (preset) {
                case 0: { // Neon Rain
                    strokePaint.setStrokeWidth(2.4f);
                    strokePaint.setColor(withAlpha(col, 65));
                    float len = pr[i];
                    float dx = vx[i] * 0.04f;
                    float dy = len;
                    canvas.drawLine(px[i], py[i], px[i] + dx, py[i] + dy, strokePaint);
                    strokePaint.setStrokeWidth(1.3f);
                    strokePaint.setColor(withAlpha(col, 235));
                    canvas.drawLine(px[i], py[i], px[i] + dx, py[i] + dy, strokePaint);
                    break;
                }
                case 1: // Gravity Orbs
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(col, 48));
                    canvas.drawCircle(px[i], py[i], pr[i] * 1.65f, fillPaint);
                    fillPaint.setColor(withAlpha(col, 215));
                    canvas.drawCircle(px[i], py[i], pr[i], fillPaint);
                    fillPaint.setColor(0x99FFFFFF);
                    canvas.drawCircle(px[i] - pr[i] * 0.28f, py[i] - pr[i] * 0.28f, pr[i] * 0.30f, fillPaint);
                    break;
                case 2: { // Starfield Warp
                    float z = Math.max(0.05f, pz[i]);
                    float sx = w * 0.5f + (px[i] / z) * (w * 0.48f);
                    float sy = h * 0.5f + (py[i] / z) * (h * 0.48f);
                    float prevZ = z + 0.06f;
                    float ox = w * 0.5f + (px[i] / prevZ) * (w * 0.48f);
                    float oy = h * 0.5f + (py[i] / prevZ) * (h * 0.48f);
                    if (sx >= -40 && sx <= w + 40 && sy >= -40 && sy <= h + 40) {
                        int a = Math.max(40, Math.min(255, Math.round((1f - z) * 255f)));
                        strokePaint.setStrokeWidth(Math.max(1.2f, (1f - z) * 3.8f));
                        strokePaint.setColor(withAlpha(col, a));
                        canvas.drawLine(ox, oy, sx, sy, strokePaint);
                    }
                    break;
                }
                case 3: { // Matrix Code Rain
                    glyphPaint.setTextSize(pr[i]);
                    int trailLen = 4;
                    for (int t = 0; t < trailLen; t++) {
                        int a = t == 0 ? 255 : Math.max(28, 175 - t * 48);
                        glyphPaint.setColor(t == 0 ? 0xFFFFFFFF : withAlpha(col, a));
                        int glyphIdx = Math.abs((i * 7 + t + (int) (simTime * 5f)) % MATRIX_GLYPHS.length());
                        canvas.drawText(
                                MATRIX_GLYPHS, glyphIdx, 1,
                                px[i], py[i] - t * pr[i] * 1.05f, glyphPaint);
                    }
                    break;
                }
                case 4: { // Fireflies
                    float pulse = 0.45f + 0.55f * (float) Math.sin(simTime * 3.2f + pPhase[i]);
                    int a = Math.round(60 + pulse * 190);
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(col, a / 4));
                    canvas.drawCircle(px[i], py[i], pr[i] * 2.4f, fillPaint);
                    fillPaint.setColor(withAlpha(col, a));
                    canvas.drawCircle(px[i], py[i], pr[i], fillPaint);
                    break;
                }
                case 6: { // Embers & Ash
                    float lifeFade = Math.max(0.2f, Math.min(1.0f, py[i] / Math.max(1f, h)));
                    int emberCol = (i % 4 == 0) ? cSecondary : cPrimary;
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(emberCol, Math.round(lifeFade * 70)));
                    canvas.drawCircle(px[i], py[i], pr[i] * 2.1f, fillPaint);
                    fillPaint.setColor(withAlpha(emberCol, Math.round(lifeFade * 245)));
                    canvas.drawCircle(px[i], py[i], pr[i], fillPaint);
                    break;
                }
                case 7: // Snowfall Drift
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(i % 5 == 0 ? col : 0xFFFFFFFF, Math.round(110 + pz[i] * 135)));
                    canvas.drawCircle(px[i], py[i], pr[i], fillPaint);
                    break;
                case 10: // Bubble Float
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(col, 24));
                    canvas.drawCircle(px[i], py[i], pr[i], fillPaint);
                    strokePaint.setStrokeWidth(2.2f);
                    strokePaint.setColor(withAlpha(col, 210));
                    canvas.drawCircle(px[i], py[i], pr[i], strokePaint);
                    fillPaint.setColor(0x99FFFFFF);
                    canvas.drawCircle(px[i] - pr[i] * 0.35f, py[i] - pr[i] * 0.35f, pr[i] * 0.16f, fillPaint);
                    break;
                case 11: { // Pixel Confetti
                    canvas.save();
                    canvas.translate(px[i], py[i]);
                    canvas.rotate(pRot[i]);
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(col, 230));
                    float r = pr[i];
                    if (i % 2 == 0) {
                        canvas.drawRect(-r, -r * 0.55f, r, r * 0.55f, fillPaint);
                    } else {
                        tempPath.reset();
                        tempPath.moveTo(0f, -r);
                        tempPath.lineTo(r * 0.85f, r * 0.7f);
                        tempPath.lineTo(-r * 0.85f, r * 0.7f);
                        tempPath.close();
                        canvas.drawPath(tempPath, fillPaint);
                    }
                    canvas.restore();
                    break;
                }
                case 13: // Liquid Mercury
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(col, 55));
                    canvas.drawCircle(px[i], py[i], pr[i] * 1.45f, fillPaint);
                    fillPaint.setColor(0xFFD6E4EC);
                    canvas.drawCircle(px[i], py[i], pr[i], fillPaint);
                    fillPaint.setColor(withAlpha(col, 165));
                    canvas.drawCircle(px[i] + pr[i] * 0.15f, py[i] + pr[i] * 0.15f, pr[i] * 0.65f, fillPaint);
                    fillPaint.setColor(0xFFFFFFFF);
                    canvas.drawCircle(px[i] - pr[i] * 0.3f, py[i] - pr[i] * 0.3f, pr[i] * 0.25f, fillPaint);
                    break;
                case 15: // AMOLED Void Dust
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(col, 130));
                    canvas.drawCircle(px[i], py[i], pr[i], fillPaint);
                    break;
                default: // Magnetic Field (5), Constellation Nodes (8), Plasma Vortex (9), Laser Pulses (12), Ripples Motes (14)
                    fillPaint.setStyle(Paint.Style.FILL);
                    fillPaint.setColor(withAlpha(col, 55));
                    canvas.drawCircle(px[i], py[i], pr[i] * 2.0f, fillPaint);
                    fillPaint.setColor(withAlpha(col, 230));
                    canvas.drawCircle(px[i], py[i], pr[i], fillPaint);
                    break;
            }
        }
    }

    private void drawConstellationLines(Canvas canvas, int w, int h, int count) {
        int limit = Math.min(count, 110);
        float maxDist = Math.min(w, h) * 0.22f;
        float maxDist2 = maxDist * maxDist;
        strokePaint.setStrokeWidth(1.5f);
        for (int i = 0; i < limit; i++) {
            for (int j = i + 1; j < limit; j++) {
                float dx = px[j] - px[i];
                float dy = py[j] - py[i];
                float d2 = dx * dx + dy * dy;
                if (d2 < maxDist2) {
                    float d = (float) Math.sqrt(d2);
                    int a = Math.round((1f - d / maxDist) * 180f);
                    strokePaint.setColor(withAlpha(cPrimary, a));
                    canvas.drawLine(px[i], py[i], px[j], py[j], strokePaint);
                }
            }
        }
    }

    private void drawLaserGridBackground(Canvas canvas, int w, int h) {
        float horizonY = h * 0.52f;
        strokePaint.setStrokeWidth(1.6f);
        for (int r = 0; r < 10; r++) {
            float f = ((r / 10.0f) + (simTime * 0.25f)) % 1.0f;
            float y = horizonY + f * f * (h - horizonY);
            strokePaint.setColor(withAlpha(cSecondary, Math.round(35 + f * 150)));
            canvas.drawLine(0f, y, w, y, strokePaint);
        }
        for (int col = -6; col <= 6; col++) {
            float topX = w * 0.5f + col * (w * 0.06f);
            float botX = w * 0.5f + col * (w * 0.25f) + gravX * 40f;
            strokePaint.setColor(withAlpha(cPrimary, 95));
            canvas.drawLine(topX, horizonY, botX, h, strokePaint);
        }
    }

    private void stepAndDrawRipples(Canvas canvas, float dt, ParticleConfig.Snapshot snap) {
        strokePaint.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < MAX_RIPPLES; i++) {
            if (ripAlpha[i] <= 1f) {
                continue;
            }
            ripR[i] += 260f * dt * snap.speedDamping;
            ripAlpha[i] -= 195f * dt * snap.speedDamping;
            if (ripAlpha[i] > 1f && ripR[i] < ripMax[i]) {
                int col = pickColor(ripColorIdx[i]);
                int a = Math.max(0, Math.min(255, Math.round(ripAlpha[i])));
                strokePaint.setStrokeWidth(3.2f);
                strokePaint.setColor(withAlpha(col, a / 3));
                canvas.drawCircle(ripX[i], ripY[i], ripR[i], strokePaint);
                strokePaint.setStrokeWidth(1.5f);
                strokePaint.setColor(withAlpha(col, a));
                canvas.drawCircle(ripX[i], ripY[i], ripR[i], strokePaint);
            } else {
                ripAlpha[i] = 0f;
            }
        }
    }

    private int pickColor(int idx) {
        int m = Math.abs(idx) % 4;
        if (m == 0) {
            return cPrimary;
        }
        if (m == 1) {
            return cSecondary;
        }
        if (m == 2) {
            return cTertiary;
        }
        return cAccentSoft;
    }

    private static int withAlpha(int color, int alpha) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (color & 0x00FFFFFF);
    }

    private static int shiftHue(int argb, float deltaDeg) {
        float[] hsv = new float[3];
        Color.colorToHSV(argb, hsv);
        hsv[0] = (hsv[0] + deltaDeg) % 360f;
        if (hsv[0] < 0f) {
            hsv[0] += 360f;
        }
        hsv[1] = Math.max(0.6f, hsv[1]);
        hsv[2] = Math.max(0.7f, hsv[2]);
        return Color.HSVToColor(hsv);
    }
}
