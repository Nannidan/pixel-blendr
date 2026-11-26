package com.nannidan.pixelblendr;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * UI controller for Tab 3: 16-Preset Physics & Gravity Particle Live Wallpaper Studio.
 */
public final class ParticleTabController {
    private final Activity activity;
    private final ParticlePreviewView previewView;
    private final TextView tvActiveSummary;
    private final Button btnBurstTest;
    private final Button btnSetWallpaper;
    private final LinearLayout containerPresets;
    private final Button[] presetButtons = new Button[ParticleConfig.PRESET_COUNT];

    private final Button[] touchModeButtons = new Button[4];
    private final TextView tvGravity;
    private final SeekBar sbGravity;
    private final TextView tvCount;
    private final SeekBar sbCount;
    private final TextView tvSpeed;
    private final SeekBar sbSpeed;
    private final TextView tvTouchForce;
    private final SeekBar sbTouchForce;
    private final TextView tvBounce;
    private final SeekBar sbBounce;

    private final Switch swMonetSync;
    private final LinearLayout layoutCustomColors;
    private final EditText etPrimaryHex;
    private final EditText etSecondaryHex;
    private final Button btnApplyColors;
    private final Switch swLayerParallax;

    private boolean suppressEvents = false;

    public ParticleTabController(Activity activity, View root) {
        this.activity = activity;

        previewView = root.findViewById(R.id.view_particle_preview);
        tvActiveSummary = root.findViewById(R.id.tv_ptc_active_summary);
        btnBurstTest = root.findViewById(R.id.btn_ptc_burst_test);
        btnSetWallpaper = root.findViewById(R.id.btn_ptc_set_wallpaper);
        containerPresets = root.findViewById(R.id.container_particle_presets);

        touchModeButtons[0] = root.findViewById(R.id.btn_ptc_touch_attract);
        touchModeButtons[1] = root.findViewById(R.id.btn_ptc_touch_repel);
        touchModeButtons[2] = root.findViewById(R.id.btn_ptc_touch_vortex);
        touchModeButtons[3] = root.findViewById(R.id.btn_ptc_touch_burst);

        tvGravity = root.findViewById(R.id.tv_ptc_gravity);
        sbGravity = root.findViewById(R.id.sb_ptc_gravity);
        tvCount = root.findViewById(R.id.tv_ptc_count);
        sbCount = root.findViewById(R.id.sb_ptc_count);
        tvSpeed = root.findViewById(R.id.tv_ptc_speed);
        sbSpeed = root.findViewById(R.id.sb_ptc_speed);
        tvTouchForce = root.findViewById(R.id.tv_ptc_touch_force);
        sbTouchForce = root.findViewById(R.id.sb_ptc_touch_force);
        tvBounce = root.findViewById(R.id.tv_ptc_bounce);
        sbBounce = root.findViewById(R.id.sb_ptc_bounce);

        swMonetSync = root.findViewById(R.id.sw_ptc_monet_sync);
        layoutCustomColors = root.findViewById(R.id.layout_ptc_custom_colors);
        etPrimaryHex = root.findViewById(R.id.et_ptc_primary_hex);
        etSecondaryHex = root.findViewById(R.id.et_ptc_secondary_hex);
        btnApplyColors = root.findViewById(R.id.btn_ptc_apply_colors);
        swLayerParallax = root.findViewById(R.id.sw_ptc_layer_parallax);

        buildPresetGrid();
        wireListeners();
        syncUi();
    }

    private void buildPresetGrid() {
        containerPresets.removeAllViews();
        float d = activity.getResources().getDisplayMetrics().density;
        for (int i = 0; i < ParticleConfig.PRESET_COUNT; i += 2) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = (int) (6 * d);
            row.setLayoutParams(rowLp);

            for (int col = 0; col < 2; col++) {
                final int idx = i + col;
                Button btn = new Button(activity);
                btn.setText(ParticleConfig.PRESET_NAMES[idx]);
                btn.setAllCaps(false);
                btn.setTextSize(11f);
                btn.setSingleLine(true);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (36 * d), 1f);
                if (col == 0) {
                    lp.rightMargin = (int) (6 * d);
                }
                btn.setLayoutParams(lp);
                btn.setOnClickListener(v -> {
                    ParticleConfig.setPresetIndex(activity, idx);
                    syncUi();
                    previewView.syncFromConfig();
                });
                presetButtons[idx] = btn;
                row.addView(btn);
            }
            containerPresets.addView(row);
        }
    }

    private void wireListeners() {
        btnBurstTest.setOnClickListener(v -> previewView.triggerBurstTest());

        btnSetWallpaper.setOnClickListener(v -> {
            Intent intent = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
            intent.putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    new ComponentName(activity, PixelParticleWallpaperService.class));
            try {
                activity.startActivity(intent);
            } catch (Throwable t) {
                try {
                    activity.startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
                } catch (Throwable ignored) {
                    toast("Live Wallpaper chooser unavailable");
                }
            }
        });

        for (int i = 0; i < touchModeButtons.length; i++) {
            final int mode = i;
            touchModeButtons[i].setOnClickListener(v -> {
                ParticleConfig.setTouchMode(activity, mode);
                syncUi();
            });
        }

        sbGravity.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    float g = progress / 100f;
                    ParticleConfig.setGravityStrength(activity, g);
                    tvGravity.setText(String.format(Locale.US, "Gravity Strength: %.2fx", g));
                }
            }
        });

        sbCount.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    int cnt = 15 + progress;
                    ParticleConfig.setParticleCount(activity, cnt);
                    tvCount.setText("Particle Count: " + cnt);
                }
            }
        });

        sbSpeed.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    float spd = (20 + progress) / 100f;
                    ParticleConfig.setSpeedDamping(activity, spd);
                    tvSpeed.setText(String.format(Locale.US, "Speed / Damping: %.2fx", spd));
                }
            }
        });

        sbTouchForce.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    float tf = progress / 100f;
                    ParticleConfig.setTouchForce(activity, tf);
                    tvTouchForce.setText(String.format(Locale.US, "Touch Force: %.2fx", tf));
                }
            }
        });

        sbBounce.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    float b = (10 + progress) / 100f;
                    ParticleConfig.setCollisionBounce(activity, b);
                    tvBounce.setText(String.format(Locale.US, "Collision Bounce: %.2f", b));
                }
            }
        });

        swMonetSync.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressEvents) {
                ParticleConfig.setMonetColorSync(activity, checked);
                syncUi();
                previewView.syncFromConfig();
            }
        });

        btnApplyColors.setOnClickListener(v -> {
            String pRaw = etPrimaryHex.getText() == null ? "" : etPrimaryHex.getText().toString().trim();
            String sRaw = etSecondaryHex.getText() == null ? "" : etSecondaryHex.getText().toString().trim();
            if (!BlendrConfig.isValidHexInput(pRaw) || !BlendrConfig.isValidHexInput(sRaw)) {
                toast("Enter valid 6-digit hex colors (e.g. #00F0FF)");
                return;
            }
            ParticleConfig.setMonetColorSync(activity, false);
            ParticleConfig.setCustomPrimaryHex(activity, pRaw);
            ParticleConfig.setCustomSecondaryHex(activity, sRaw);
            syncUi();
            previewView.syncFromConfig();
            toast("Applied custom particle colors");
        });

        swLayerParallax.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressEvents) {
                ParticleConfig.setLayerOverParallax(activity, checked);
                previewView.syncFromConfig();
            }
        });
    }

    public void setPreviewActive(boolean active) {
        previewView.setPreviewActive(active);
    }

    public void onMonetChanged() {
        previewView.syncFromConfig();
    }

    public void syncUi() {
        suppressEvents = true;
        try {
            ParticleConfig.Snapshot snap = ParticleConfig.getSnapshot(activity);
            String name = ParticleConfig.PRESET_NAMES[snap.presetIndex];
            tvActiveSummary.setText("Preset: " + name + " (" + snap.particleCount + " particles) • Tilt & Multi-Touch");

            for (int i = 0; i < presetButtons.length; i++) {
                boolean selected = i == snap.presetIndex;
                presetButtons[i].setBackgroundResource(
                        selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
                presetButtons[i].setTextColor(activity.getColor(
                        selected ? R.color.neon_cyan : R.color.text_secondary));
            }

            for (int i = 0; i < touchModeButtons.length; i++) {
                boolean selected = i == snap.touchMode;
                touchModeButtons[i].setBackgroundResource(
                        selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
                touchModeButtons[i].setTextColor(activity.getColor(
                        selected ? R.color.neon_cyan : R.color.text_secondary));
            }

            sbGravity.setProgress(Math.max(0, Math.min(300, Math.round(snap.gravityStrength * 100f))));
            tvGravity.setText(String.format(Locale.US, "Gravity Strength: %.2fx", snap.gravityStrength));

            sbCount.setProgress(Math.max(0, Math.min(335, snap.particleCount - 15)));
            tvCount.setText("Particle Count: " + snap.particleCount);

            sbSpeed.setProgress(Math.max(0, Math.min(230, Math.round(snap.speedDamping * 100f) - 20)));
            tvSpeed.setText(String.format(Locale.US, "Speed / Damping: %.2fx", snap.speedDamping));

            sbTouchForce.setProgress(Math.max(0, Math.min(300, Math.round(snap.touchForce * 100f))));
            tvTouchForce.setText(String.format(Locale.US, "Touch Force: %.2fx", snap.touchForce));

            sbBounce.setProgress(Math.max(0, Math.min(88, Math.round(snap.collisionBounce * 100f) - 10)));
            tvBounce.setText(String.format(Locale.US, "Collision Bounce: %.2f", snap.collisionBounce));

            swMonetSync.setChecked(snap.monetColorSync);
            layoutCustomColors.setAlpha(snap.monetColorSync ? 0.55f : 1.0f);
            etPrimaryHex.setText("#" + snap.customPrimaryHex);
            etSecondaryHex.setText("#" + snap.customSecondaryHex);
            swLayerParallax.setChecked(snap.layerOverParallax);
        } finally {
            suppressEvents = false;
        }
    }

    private void toast(String msg) {
        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();
    }

    private abstract static class SimpleSeekListener implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {}

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {}
    }
}
