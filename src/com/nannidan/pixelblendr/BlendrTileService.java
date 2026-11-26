package com.nannidan.pixelblendr;

import android.content.ComponentName;
import android.content.Context;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

import java.util.List;

/**
 * Quick Settings Tile allowing one-tap cycling through saved Monet presets
 * or instant Cyberpunk <-> Monochrome switching from the notification shade.
 */
public class BlendrTileService extends TileService {
    private static final String TAG = "PixelBlendrTile";

    public static void requestSync(Context context) {
        if (context == null) {
            return;
        }
        try {
            TileService.requestListeningState(
                    context.getApplicationContext(),
                    new ComponentName(context.getApplicationContext(), BlendrTileService.class));
        } catch (Throwable t) {
            Log.d(TAG, "requestListeningState skipped: " + t.getMessage());
        }
    }

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        syncTileUi();
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        syncTileUi();
    }

    @Override
    public void onClick() {
        super.onClick();
        int mode = BlendrConfig.getQsTileMode(this);
        if (mode == BlendrConfig.TILE_MODE_CYBER_MONO) {
            handleCyberMonoToggle();
        } else {
            handleCyclePreset();
        }
    }

    private void handleCyclePreset() {
        List<PresetManager.Preset> presets = PresetManager.getPresets(this);
        if (presets.isEmpty()) {
            syncTileUi();
            return;
        }
        int nextIdx = (BlendrConfig.getActivePresetIndex(this) + 1) % presets.size();
        BlendrConfig.setActivePresetIndex(this, nextIdx);
        PresetManager.Preset chosen = presets.get(nextIdx);
        BlendrConfig.applyPresetToConfig(this, chosen);
        syncTileUi("Applying " + chosen.name + "...", true);

        MonetEngine.applyThemeAsync(this, BlendrConfig.getSnapshot(this), true, report -> {
            if (report.success) {
                syncTileUi("Preset: " + chosen.name, true);
            } else {
                syncTileUi("Shizuku needed", false);
            }
        });
    }

    private void handleCyberMonoToggle() {
        boolean toMono = !BlendrConfig.getCyberMonoState(this);
        BlendrConfig.applyCyberOrMono(this, toMono);

        syncTileUi(toMono ? "Switching Mono..." : "Switching Cyber...", true);
        MonetEngine.applyThemeAsync(this, BlendrConfig.getSnapshot(this), true, report -> {
            if (report.success) {
                syncTileUi(toMono ? "Monochrome AMOLED" : "Cyberpunk #00F0FF", true);
            } else {
                syncTileUi("Shizuku needed", false);
            }
        });
    }

    private void syncTileUi() {
        BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(this);
        int mode = BlendrConfig.getQsTileMode(this);
        String subtitle;
        if (mode == BlendrConfig.TILE_MODE_CYBER_MONO) {
            boolean mono = BlendrConfig.STYLE_MONOCHROMATIC.equals(snap.themeStyle);
            subtitle = mono ? "Mode: Monochrome" : "Mode: Cyber #" + snap.seedHex;
        } else {
            List<PresetManager.Preset> presets = PresetManager.getPresets(this);
            int idx = presets.isEmpty() ? 0 : (BlendrConfig.getActivePresetIndex(this) % presets.size());
            String name = presets.isEmpty() ? snap.themeStyle : presets.get(idx).name;
            subtitle = name + " (#" + snap.seedHex + ")";
        }
        boolean ready = ShizukuBridge.canModifySecureSettings(this);
        syncTileUi(subtitle, ready);
    }

    private void syncTileUi(String subtitle, boolean active) {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        tile.setLabel("PixelBlendr");
        tile.setSubtitle(subtitle);
        tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
