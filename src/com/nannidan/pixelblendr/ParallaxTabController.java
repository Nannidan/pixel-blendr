package com.nannidan.pixelblendr;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * UI controller for Tab 2: Wonderland-style 5-Layer 3D Parallax Live Wallpaper Studio.
 */
public final class ParallaxTabController {
    public static final int REQ_PICK_PARALLAX_IMAGE = 4201;

    private final Activity activity;
    private final ParallaxPreviewView previewView;
    private final Button[] slotButtons = new Button[ParallaxConfig.LAYER_COUNT];
    private final TextView tvLayerSource;
    private final Switch swLayerEnabled;
    private final Button btnPickImage;
    private final Button btnUseBuiltin;
    private final Button btnClearLayer;
    private final Button btnRecenter;
    private final Button btnReset;
    private final Button btnSetWallpaper;

    private final TextView tvPx;
    private final SeekBar sbPx;
    private final TextView tvPy;
    private final SeekBar sbPy;
    private final TextView tvScale;
    private final SeekBar sbScale;
    private final TextView tvOpacity;
    private final SeekBar sbOpacity;
    private final TextView tvZOrder;
    private final Button btnZDown;
    private final Button btnZUp;

    private final TextView tvSensitivity;
    private final SeekBar sbSensitivity;
    private final TextView tvSmoothing;
    private final SeekBar sbSmoothing;
    private final Switch swSwipe;
    private final Switch swMonetTint;

    private int activeSlot = 0;
    private boolean suppressEvents = false;

    public ParallaxTabController(Activity activity, View root) {
        this.activity = activity;

        previewView = root.findViewById(R.id.view_parallax_preview);
        btnRecenter = root.findViewById(R.id.btn_parallax_recenter);
        btnReset = root.findViewById(R.id.btn_parallax_reset);
        btnSetWallpaper = root.findViewById(R.id.btn_parallax_set_wallpaper);

        slotButtons[0] = root.findViewById(R.id.btn_plx_slot_0);
        slotButtons[1] = root.findViewById(R.id.btn_plx_slot_1);
        slotButtons[2] = root.findViewById(R.id.btn_plx_slot_2);
        slotButtons[3] = root.findViewById(R.id.btn_plx_slot_3);
        slotButtons[4] = root.findViewById(R.id.btn_plx_slot_4);

        tvLayerSource = root.findViewById(R.id.tv_plx_layer_source);
        swLayerEnabled = root.findViewById(R.id.sw_plx_layer_enabled);
        btnPickImage = root.findViewById(R.id.btn_plx_pick_image);
        btnUseBuiltin = root.findViewById(R.id.btn_plx_use_builtin);
        btnClearLayer = root.findViewById(R.id.btn_plx_clear_layer);

        tvPx = root.findViewById(R.id.tv_plx_px);
        sbPx = root.findViewById(R.id.sb_plx_px);
        tvPy = root.findViewById(R.id.tv_plx_py);
        sbPy = root.findViewById(R.id.sb_plx_py);
        tvScale = root.findViewById(R.id.tv_plx_scale);
        sbScale = root.findViewById(R.id.sb_plx_scale);
        tvOpacity = root.findViewById(R.id.tv_plx_opacity);
        sbOpacity = root.findViewById(R.id.sb_plx_opacity);
        tvZOrder = root.findViewById(R.id.tv_plx_zorder);
        btnZDown = root.findViewById(R.id.btn_plx_z_down);
        btnZUp = root.findViewById(R.id.btn_plx_z_up);

        tvSensitivity = root.findViewById(R.id.tv_plx_sensitivity);
        sbSensitivity = root.findViewById(R.id.sb_plx_sensitivity);
        tvSmoothing = root.findViewById(R.id.tv_plx_smoothing);
        sbSmoothing = root.findViewById(R.id.sb_plx_smoothing);
        swSwipe = root.findViewById(R.id.sw_plx_swipe);
        swMonetTint = root.findViewById(R.id.sw_plx_monet_tint);

        wireListeners();
        syncUi();
    }

    private void wireListeners() {
        btnRecenter.setOnClickListener(v -> {
            previewView.recenterTilt();
            ParallaxConfig.broadcastRecenter(activity);
            toast("Gyro baseline recentered");
        });

        btnReset.setOnClickListener(v -> {
            ParallaxConfig.resetDefaults(activity);
            syncUi();
            previewView.refreshNow();
            toast("Parallax layers reset to AMOLED defaults");
        });

        btnSetWallpaper.setOnClickListener(v -> launchLiveWallpaperChooser(
                PixelParallaxWallpaperService.class));

        for (int i = 0; i < slotButtons.length; i++) {
            final int slot = i;
            slotButtons[i].setOnClickListener(v -> {
                activeSlot = slot;
                syncUi();
            });
        }

        swLayerEnabled.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressEvents) {
                ParallaxConfig.setLayerEnabled(activity, activeSlot, checked);
                previewView.refreshNow();
            }
        });

        btnPickImage.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("image/*");
            try {
                activity.startActivityForResult(intent, REQ_PICK_PARALLAX_IMAGE);
            } catch (Throwable t) {
                toast("Document picker unavailable");
            }
        });

        btnUseBuiltin.setOnClickListener(v -> {
            ParallaxConfig.setLayerBuiltin(activity, activeSlot);
            syncUi();
            previewView.refreshNow();
            toast("Slot " + activeSlot + " switched to built-in artwork");
        });

        btnClearLayer.setOnClickListener(v -> {
            ParallaxConfig.clearLayer(activity, activeSlot);
            syncUi();
            previewView.refreshNow();
            toast(activeSlot == 0 ? "Background reset to AMOLED horizon" : "Cutout layer " + activeSlot + " cleared");
        });

        sbPx.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    ParallaxConfig.setLayerParallaxX(activity, activeSlot, progress);
                    tvPx.setText("Parallax X Strength: " + progress + " px");
                }
            }
        });

        sbPy.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    ParallaxConfig.setLayerParallaxY(activity, activeSlot, progress);
                    tvPy.setText("Parallax Y Strength: " + progress + " px");
                }
            }
        });

        sbScale.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    float scale = (25 + progress) / 100f;
                    ParallaxConfig.setLayerScale(activity, activeSlot, scale);
                    tvScale.setText(String.format(Locale.US, "Layer Scale: %.2fx", scale));
                }
            }
        });

        sbOpacity.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    ParallaxConfig.setLayerOpacity(activity, activeSlot, progress);
                    int pct = Math.round((progress / 255f) * 100f);
                    tvOpacity.setText("Opacity: " + pct + "%");
                }
            }
        });

        btnZDown.setOnClickListener(v -> {
            ParallaxConfig.LayerSpec spec = ParallaxConfig.getSnapshot(activity).layers[activeSlot];
            ParallaxConfig.setLayerZOrder(activity, activeSlot, spec.zOrder - 1);
            syncUi();
        });

        btnZUp.setOnClickListener(v -> {
            ParallaxConfig.LayerSpec spec = ParallaxConfig.getSnapshot(activity).layers[activeSlot];
            ParallaxConfig.setLayerZOrder(activity, activeSlot, spec.zOrder + 1);
            syncUi();
        });

        sbSensitivity.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    float sens = (20 + progress) / 100f;
                    ParallaxConfig.setSensorSensitivity(activity, sens);
                    tvSensitivity.setText(String.format(Locale.US, "Gyro Sensitivity: %.2fx", sens));
                }
            }
        });

        sbSmoothing.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    float alpha = (4 + progress) / 100f;
                    ParallaxConfig.setSmoothingAlpha(activity, alpha);
                    tvSmoothing.setText(String.format(Locale.US, "Low-Pass Smoothing: %.2f", alpha));
                }
            }
        });

        swSwipe.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressEvents) {
                ParallaxConfig.setSwipeParallaxEnabled(activity, checked);
            }
        });

        swMonetTint.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressEvents) {
                ParallaxConfig.setMonetTintBuiltin(activity, checked);
                previewView.refreshNow();
            }
        });
    }

    public void onImagePicked(Uri uri) {
        if (uri == null) {
            return;
        }
        final int targetSlot = activeSlot;
        toast("Downsampling & importing layer " + targetSlot + "...");
        new Thread(() -> {
            String savedPath = BitmapLoader.importParallaxLayer(activity, uri, targetSlot);
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                if (savedPath != null) {
                    ParallaxConfig.setLayerCustomFile(activity, targetSlot, savedPath);
                    syncUi();
                    previewView.refreshNow();
                    toast("Imported layer " + targetSlot + " safely");
                } else {
                    toast("Unable to decode selected image");
                }
            });
        }, "PixelBlendr-ImportLayer").start();
    }

    public void setPreviewActive(boolean active) {
        previewView.setPreviewActive(active);
    }

    public void onMonetChanged() {
        previewView.refreshNow();
    }

    public void syncUi() {
        suppressEvents = true;
        try {
            ParallaxConfig.Snapshot snap = ParallaxConfig.getSnapshot(activity);
            ParallaxConfig.LayerSpec spec = snap.layers[activeSlot];

            for (int i = 0; i < slotButtons.length; i++) {
                boolean selected = i == activeSlot;
                slotButtons[i].setBackgroundResource(
                        selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
                slotButtons[i].setTextColor(activity.getColor(
                        selected ? R.color.neon_cyan : R.color.text_secondary));
            }

            String slotName = activeSlot == 0 ? "Slot 0 (Background)" : "Slot " + activeSlot + " (Cutout)";
            String srcName = (spec.sourceMode == ParallaxConfig.MODE_CUSTOM_FILE && !spec.filePath.isEmpty())
                    ? "Custom Imported PNG"
                    : "Built-in AMOLED Artwork";
            tvLayerSource.setText(slotName + ": " + srcName + (spec.enabled ? " [ON]" : " [OFF]"));
            swLayerEnabled.setChecked(spec.enabled);

            int px = Math.round(spec.parallaxX);
            int py = Math.round(spec.parallaxY);
            sbPx.setProgress(Math.max(0, Math.min(140, px)));
            sbPy.setProgress(Math.max(0, Math.min(140, py)));
            tvPx.setText("Parallax X Strength: " + px + " px");
            tvPy.setText("Parallax Y Strength: " + py + " px");

            int scaleProg = Math.round(spec.scale * 100f) - 25;
            sbScale.setProgress(Math.max(0, Math.min(225, scaleProg)));
            tvScale.setText(String.format(Locale.US, "Layer Scale: %.2fx", spec.scale));

            sbOpacity.setProgress(Math.max(0, Math.min(255, spec.opacity)));
            tvOpacity.setText("Opacity: " + Math.round((spec.opacity / 255f) * 100f) + "%");
            tvZOrder.setText("Z-Order: " + spec.zOrder + " (Back-to-Front)");

            int sensProg = Math.round(snap.sensorSensitivity * 100f) - 20;
            sbSensitivity.setProgress(Math.max(0, Math.min(230, sensProg)));
            tvSensitivity.setText(String.format(Locale.US, "Gyro Sensitivity: %.2fx", snap.sensorSensitivity));

            int smoothProg = Math.round(snap.smoothingAlpha * 100f) - 4;
            sbSmoothing.setProgress(Math.max(0, Math.min(41, smoothProg)));
            tvSmoothing.setText(String.format(Locale.US, "Low-Pass Smoothing: %.2f", snap.smoothingAlpha));

            swSwipe.setChecked(snap.swipeParallaxEnabled);
            swMonetTint.setChecked(snap.monetTintBuiltin);
        } finally {
            suppressEvents = false;
        }
    }

    private void launchLiveWallpaperChooser(Class<?> serviceCls) {
        Intent intent = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        intent.putExtra(
                WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                new ComponentName(activity, serviceCls));
        try {
            activity.startActivity(intent);
        } catch (Throwable t) {
            try {
                activity.startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
            } catch (Throwable ignored) {
                toast("Live Wallpaper chooser unavailable on this launcher");
            }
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
