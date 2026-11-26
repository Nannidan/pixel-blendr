package com.nannidan.pixelblendr;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Main AMOLED control dashboard for PixelBlendr.
 * Wraps all Monet, Shizuku, Contrast, Wallpaper Extractor, Auto-Reapply,
 * Quick Settings Tile, and Preset Manager controls inside a ScrollView.
 */
public class MainActivity extends Activity implements ShizukuBridge.StateListener {
    private static final int REQ_EXPORT_JSON_FILE = 4101;
    private static final int REQ_IMPORT_JSON_FILE = 4102;
    private static final int REQ_POST_NOTIFICATIONS = 4103;
    private static final String UI_PREFS = "pixel_blendr_ui";
    private static final String KEY_ACTIVE_TAB = "active_tab_idx";

    private View rootShell;
    private final Button[] tabButtons = new Button[4];
    private final ScrollView[] tabScrolls = new ScrollView[4];
    private int activeTabIndex = 0;

    private ParallaxTabController parallaxController;
    private ParticleTabController particleController;
    private IconStudioTabController iconController;

    private View viewShizukuDot;
    private TextView tvShizukuStatus;
    private TextView tvPrivilegeDetail;
    private Button btnGrantShizuku;
    private Button btnRefreshStatus;
    private Button btnInspectJson;

    private TextView tvPreviewSummary;
    private TonalPaletteView tonalPaletteView;

    private Button btnRefreshWallpaper;
    private TextView tvWallpaperHints;
    private final Button[] wpHomeButtons = new Button[3];
    private final Button[] wpLockButtons = new Button[3];

    private Button btnSourcePreset;
    private Button btnSourceWallpaper;
    private Switch swPinSeedWallpaper;
    private Switch swSeparateAccent;
    private Button btnTargetSeed;
    private Button btnTargetAccent;
    private View viewActiveSwatch;
    private EditText etHexInput;
    private Button btnApplyHex;
    private TextView tvHexValidation;
    private TextView tvHueLabel;
    private SeekBar sbHue;
    private TextView tvSatLabel;
    private SeekBar sbSat;
    private TextView tvValLabel;
    private SeekBar sbVal;

    private final Map<String, Button> styleButtons = new LinkedHashMap<>();

    private TextView tvContrastValue;
    private SeekBar sbContrast;
    private Button btnContrastMin;
    private Button btnContrastLow;
    private Button btnContrastStd;
    private Button btnContrastMed;
    private Button btnContrastHigh;
    private Switch swColorBoth;
    private final Button[] indexButtons = new Button[4];
    private Button btnNightAuto;
    private Button btnNightLight;
    private Button btnNightDark;
    private Button btnNightAmoled;
    private Switch swAmoledPureContrast;
    private Switch swHighTextContrast;

    private Button btnApplyNow;
    private Button btnForceReapply;
    private Button btnResetStock;
    private TextView tvApplyResult;
    private Switch swAutoReapplyService;
    private Switch swReapplyWallpaper;
    private Switch swReapplyShizuku;
    private Button btnTileCyclePresets;
    private Button btnTileCyberMono;

    private Button btnSavePreset;
    private Button btnExportCopy;
    private Button btnImportPaste;
    private Button btnExportFile;
    private Button btnImportFile;
    private LinearLayout containerPresets;

    private boolean editingAccent = false;
    private boolean suppressUiEvents = false;
    private boolean configReceiverRegistered = false;
    private AlertDialog activeDialog = null;

    private final BroadcastReceiver configChangedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && BlendrConfig.ACTION_CONFIG_CHANGED.equals(intent.getAction())) {
                syncAllUiFromConfig();
                if (parallaxController != null) {
                    parallaxController.onMonetChanged();
                }
                if (particleController != null) {
                    particleController.onMonetChanged();
                }
                if (iconController != null) {
                    iconController.onMonetChanged();
                }
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        applyEdgeToEdgeInsets();
        wireListeners();

        parallaxController = new ParallaxTabController(this, rootShell);
        particleController = new ParticleTabController(this, rootShell);
        iconController = new IconStudioTabController(this, rootShell);

        SharedPreferences uiPrefs = getSharedPreferences(UI_PREFS, MODE_PRIVATE);
        switchTab(uiPrefs.getInt(KEY_ACTIVE_TAB, 0));

        ShizukuBridge.init();
        ShizukuBridge.addListener(this);

        IntentFilter filter = new IntentFilter(BlendrConfig.ACTION_CONFIG_CHANGED);
        registerReceiver(configChangedReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        configReceiverRegistered = true;

        syncAllUiFromConfig();
        refreshWallpaperSwatches();
        refreshShizukuUi();

        if (BlendrConfig.isAutoReapplyEnabled(this)) {
            AutoReapplyService.startDaemon(this);
        }
        if (ShizukuBridge.isReady()) {
            ShizukuBridge.grantSelfPermissionsAsync(this, () -> {
                if (!isFinishing() && !isDestroyed()) {
                    refreshShizukuUi();
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshShizukuUi();
        syncAllUiFromConfig();
        updatePreviewActivityStates(true);
    }

    @Override
    protected void onPause() {
        updatePreviewActivityStates(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        updatePreviewActivityStates(false);
        dismissActiveDialog();
        if (iconController != null) {
            iconController.dismissActiveDialog();
        }
        ShizukuBridge.removeListener(this);
        if (configReceiverRegistered) {
            try {
                unregisterReceiver(configChangedReceiver);
            } catch (Throwable ignored) {
            }
            configReceiverRegistered = false;
        }
        super.onDestroy();
    }

    private void applyEdgeToEdgeInsets() {
        if (rootShell == null) {
            return;
        }
        rootShell.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets sys = insets.getInsets(
                    WindowInsets.Type.systemBars()
                            | WindowInsets.Type.displayCutout()
                            | WindowInsets.Type.ime());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return insets;
        });
    }

    private void switchTab(int index) {
        activeTabIndex = Math.max(0, Math.min(3, index));
        getSharedPreferences(UI_PREFS, MODE_PRIVATE)
                .edit()
                .putInt(KEY_ACTIVE_TAB, activeTabIndex)
                .apply();

        for (int i = 0; i < 4; i++) {
            boolean selected = i == activeTabIndex;
            if (tabScrolls[i] != null) {
                tabScrolls[i].setVisibility(selected ? View.VISIBLE : View.GONE);
            }
            if (tabButtons[i] != null) {
                int bg = selected
                        ? (i % 2 == 0 ? R.drawable.bg_tab_selected_cyan : R.drawable.bg_tab_selected_magenta)
                        : R.drawable.bg_tab_unselected;
                int fg = selected
                        ? (i % 2 == 0 ? R.color.neon_cyan : R.color.neon_magenta)
                        : R.color.text_secondary;
                tabButtons[i].setBackgroundResource(bg);
                tabButtons[i].setTextColor(getColor(fg));
            }
        }
        updatePreviewActivityStates(true);
    }

    private void updatePreviewActivityStates(boolean resumed) {
        if (parallaxController != null) {
            parallaxController.setPreviewActive(resumed && activeTabIndex == 1);
        }
        if (particleController != null) {
            particleController.setPreviewActive(resumed && activeTabIndex == 2);
        }
    }

    private void bindViews() {
        rootShell = findViewById(R.id.root_shell);
        tabButtons[0] = findViewById(R.id.btn_tab_monet);
        tabButtons[1] = findViewById(R.id.btn_tab_parallax);
        tabButtons[2] = findViewById(R.id.btn_tab_particles);
        tabButtons[3] = findViewById(R.id.btn_tab_icons);

        tabScrolls[0] = findViewById(R.id.scroll_tab_monet);
        tabScrolls[1] = findViewById(R.id.scroll_tab_parallax);
        tabScrolls[2] = findViewById(R.id.scroll_tab_particles);
        tabScrolls[3] = findViewById(R.id.scroll_tab_icons);

        viewShizukuDot = findViewById(R.id.view_shizuku_dot);
        tvShizukuStatus = findViewById(R.id.tv_shizuku_status);
        tvPrivilegeDetail = findViewById(R.id.tv_privilege_detail);
        btnGrantShizuku = findViewById(R.id.btn_grant_shizuku);
        btnRefreshStatus = findViewById(R.id.btn_refresh_status);
        btnInspectJson = findViewById(R.id.btn_inspect_json);

        tvPreviewSummary = findViewById(R.id.tv_preview_summary);
        tonalPaletteView = findViewById(R.id.view_tonal_palette);

        btnRefreshWallpaper = findViewById(R.id.btn_refresh_wallpaper);
        tvWallpaperHints = findViewById(R.id.tv_wallpaper_hints);
        wpHomeButtons[0] = findViewById(R.id.btn_wp_home_1);
        wpHomeButtons[1] = findViewById(R.id.btn_wp_home_2);
        wpHomeButtons[2] = findViewById(R.id.btn_wp_home_3);
        wpLockButtons[0] = findViewById(R.id.btn_wp_lock_1);
        wpLockButtons[1] = findViewById(R.id.btn_wp_lock_2);
        wpLockButtons[2] = findViewById(R.id.btn_wp_lock_3);

        btnSourcePreset = findViewById(R.id.btn_source_preset);
        btnSourceWallpaper = findViewById(R.id.btn_source_wallpaper);
        swPinSeedWallpaper = findViewById(R.id.sw_pin_seed_wallpaper);
        swSeparateAccent = findViewById(R.id.sw_separate_accent);
        btnTargetSeed = findViewById(R.id.btn_target_seed);
        btnTargetAccent = findViewById(R.id.btn_target_accent);
        viewActiveSwatch = findViewById(R.id.view_active_swatch);
        etHexInput = findViewById(R.id.et_hex_input);
        btnApplyHex = findViewById(R.id.btn_apply_hex);
        tvHexValidation = findViewById(R.id.tv_hex_validation);
        tvHueLabel = findViewById(R.id.tv_hue_label);
        sbHue = findViewById(R.id.sb_hue);
        tvSatLabel = findViewById(R.id.tv_sat_label);
        sbSat = findViewById(R.id.sb_sat);
        tvValLabel = findViewById(R.id.tv_val_label);
        sbVal = findViewById(R.id.sb_val);

        styleButtons.put(BlendrConfig.STYLE_TONAL_SPOT, findViewById(R.id.btn_style_tonal_spot));
        styleButtons.put(BlendrConfig.STYLE_VIBRANT, findViewById(R.id.btn_style_vibrant));
        styleButtons.put(BlendrConfig.STYLE_EXPRESSIVE, findViewById(R.id.btn_style_expressive));
        styleButtons.put(BlendrConfig.STYLE_SPRITZ, findViewById(R.id.btn_style_spritz));
        styleButtons.put(BlendrConfig.STYLE_RAINBOW, findViewById(R.id.btn_style_rainbow));
        styleButtons.put(BlendrConfig.STYLE_FRUIT_SALAD, findViewById(R.id.btn_style_fruit_salad));
        styleButtons.put(BlendrConfig.STYLE_MONOCHROMATIC, findViewById(R.id.btn_style_monochromatic));
        styleButtons.put(BlendrConfig.STYLE_CLOCK, findViewById(R.id.btn_style_clock));
        styleButtons.put(BlendrConfig.STYLE_CLOCK_VIBRANT, findViewById(R.id.btn_style_clock_vibrant));

        tvContrastValue = findViewById(R.id.tv_contrast_value);
        sbContrast = findViewById(R.id.sb_contrast);
        btnContrastMin = findViewById(R.id.btn_contrast_min);
        btnContrastLow = findViewById(R.id.btn_contrast_low);
        btnContrastStd = findViewById(R.id.btn_contrast_std);
        btnContrastMed = findViewById(R.id.btn_contrast_med);
        btnContrastHigh = findViewById(R.id.btn_contrast_high);
        swColorBoth = findViewById(R.id.sw_color_both);
        indexButtons[0] = findViewById(R.id.btn_idx_0);
        indexButtons[1] = findViewById(R.id.btn_idx_1);
        indexButtons[2] = findViewById(R.id.btn_idx_2);
        indexButtons[3] = findViewById(R.id.btn_idx_3);
        btnNightAuto = findViewById(R.id.btn_night_auto);
        btnNightLight = findViewById(R.id.btn_night_light);
        btnNightDark = findViewById(R.id.btn_night_dark);
        btnNightAmoled = findViewById(R.id.btn_night_amoled);
        swAmoledPureContrast = findViewById(R.id.sw_amoled_pure_contrast);
        swHighTextContrast = findViewById(R.id.sw_high_text_contrast);

        btnApplyNow = findViewById(R.id.btn_apply_now);
        btnForceReapply = findViewById(R.id.btn_force_reapply);
        btnResetStock = findViewById(R.id.btn_reset_stock);
        tvApplyResult = findViewById(R.id.tv_apply_result);
        swAutoReapplyService = findViewById(R.id.sw_auto_reapply_service);
        swReapplyWallpaper = findViewById(R.id.sw_reapply_wallpaper);
        swReapplyShizuku = findViewById(R.id.sw_reapply_shizuku);
        btnTileCyclePresets = findViewById(R.id.btn_tile_cycle_presets);
        btnTileCyberMono = findViewById(R.id.btn_tile_cyber_mono);

        btnSavePreset = findViewById(R.id.btn_save_preset);
        btnExportCopy = findViewById(R.id.btn_export_copy);
        btnImportPaste = findViewById(R.id.btn_import_paste);
        btnExportFile = findViewById(R.id.btn_export_file);
        btnImportFile = findViewById(R.id.btn_import_file);
        containerPresets = findViewById(R.id.container_presets);
    }

    private void wireListeners() {
        for (int i = 0; i < tabButtons.length; i++) {
            final int tabIdx = i;
            if (tabButtons[i] != null) {
                tabButtons[i].setOnClickListener(v -> switchTab(tabIdx));
            }
        }

        btnGrantShizuku.setOnClickListener(v -> {
            if (!ShizukuBridge.isBinderAlive()) {
                toast("Start Shizuku / Shizuku+ first, then tap Grant.");
                refreshShizukuUi();
                return;
            }
            if (ShizukuBridge.hasPermission()) {
                ShizukuBridge.grantSelfPermissionsAsync(this, () -> {
                    if (!isFinishing() && !isDestroyed()) {
                        refreshShizukuUi();
                        toast("Shizuku & WRITE_SECURE_SETTINGS verified.");
                    }
                });
            } else {
                ShizukuBridge.requestPermission();
            }
        });

        btnRefreshStatus.setOnClickListener(v -> {
            if (ShizukuBridge.isReady()) {
                ShizukuBridge.grantSelfPermissionsAsync(this, () -> {
                    if (!isFinishing() && !isDestroyed()) {
                        refreshShizukuUi();
                    }
                });
            } else {
                refreshShizukuUi();
            }
        });

        btnInspectJson.setOnClickListener(v -> showLiveSystemJsonDialog());
        btnRefreshWallpaper.setOnClickListener(v -> refreshWallpaperSwatches());

        btnSourcePreset.setOnClickListener(v -> {
            BlendrConfig.setColorSource(this, BlendrConfig.SOURCE_PRESET);
            syncAllUiFromConfig();
        });
        btnSourceWallpaper.setOnClickListener(v -> {
            BlendrConfig.setColorSource(this, BlendrConfig.SOURCE_WALLPAPER);
            syncAllUiFromConfig();
        });
        swPinSeedWallpaper.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressUiEvents) {
                BlendrConfig.setPinSeedInWallpaperMode(this, checked);
                updatePreviewCard();
            }
        });
        swSeparateAccent.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressUiEvents) {
                BlendrConfig.setUseSeparateAccent(this, checked);
                if (!checked) {
                    editingAccent = false;
                }
                syncAllUiFromConfig();
            }
        });
        btnTargetSeed.setOnClickListener(v -> {
            editingAccent = false;
            syncColorEditorFromConfig();
        });
        btnTargetAccent.setOnClickListener(v -> {
            editingAccent = true;
            if (!BlendrConfig.getSnapshot(this).useSeparateAccent) {
                BlendrConfig.setUseSeparateAccent(this, true);
            }
            syncAllUiFromConfig();
        });

        etHexInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressUiEvents) {
                    return;
                }
                String raw = s == null ? "" : s.toString().trim();
                boolean valid = BlendrConfig.isValidHexInput(raw);
                etHexInput.setBackgroundResource(valid ? R.drawable.bg_input_box : R.drawable.bg_input_error);
                if (!valid) {
                    tvHexValidation.setText("Invalid hex — enter 6 hex digits like #00F0FF");
                    tvHexValidation.setTextColor(getColor(R.color.neon_red));
                } else {
                    String clean = BlendrConfig.sanitizeHex6(raw, "00F0FF");
                    applyEditedHex(clean, false);
                }
            }
        });

        btnApplyHex.setOnClickListener(v -> {
            String raw = etHexInput.getText() == null ? "" : etHexInput.getText().toString().trim();
            if (!BlendrConfig.isValidHexInput(raw)) {
                toast("Enter a valid hex color (e.g. #00F0FF)");
                return;
            }
            String clean = BlendrConfig.sanitizeHex6(raw, "00F0FF");
            applyEditedHex(clean, true);
        });

        SeekBar.OnSeekBarChangeListener hsvListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (suppressUiEvents || !fromUser) {
                    return;
                }
                float[] hsv = new float[]{
                        sbHue.getProgress(),
                        sbSat.getProgress() / 100.0f,
                        sbVal.getProgress() / 100.0f
                };
                int color = Color.HSVToColor(hsv);
                String hex = BlendrConfig.toHex6(color);
                applyEditedHex(hex, true);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        };
        sbHue.setOnSeekBarChangeListener(hsvListener);
        sbSat.setOnSeekBarChangeListener(hsvListener);
        sbVal.setOnSeekBarChangeListener(hsvListener);

        for (Map.Entry<String, Button> entry : styleButtons.entrySet()) {
            final String styleKey = entry.getKey();
            entry.getValue().setOnClickListener(v -> {
                BlendrConfig.setThemeStyle(this, styleKey);
                syncAllUiFromConfig();
            });
        }

        sbContrast.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (suppressUiEvents || !fromUser) {
                    return;
                }
                float val = (progress - 100) / 100.0f;
                BlendrConfig.setContrastLevel(MainActivity.this, val);
                if (val < 0.99f && BlendrConfig.getSnapshot(MainActivity.this).amoledPureContrast) {
                    BlendrConfig.setAmoledPureContrast(MainActivity.this, false);
                }
                syncContrastAndModeUi();
                updatePreviewCard();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnContrastMin.setOnClickListener(v -> setContrastPreset(-1.0f));
        btnContrastLow.setOnClickListener(v -> setContrastPreset(-0.5f));
        btnContrastStd.setOnClickListener(v -> setContrastPreset(0.0f));
        btnContrastMed.setOnClickListener(v -> setContrastPreset(0.5f));
        btnContrastHigh.setOnClickListener(v -> setContrastPreset(1.0f));

        swColorBoth.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressUiEvents) {
                BlendrConfig.setColorBoth(this, checked ? 1 : 0);
            }
        });

        for (int i = 0; i < indexButtons.length; i++) {
            final int idx = i;
            indexButtons[i].setOnClickListener(v -> {
                BlendrConfig.setColorIndex(this, idx);
                syncContrastAndModeUi();
            });
        }

        btnNightAuto.setOnClickListener(v -> setNightModeSelection(BlendrConfig.NIGHT_AUTO));
        btnNightLight.setOnClickListener(v -> setNightModeSelection(BlendrConfig.NIGHT_LIGHT));
        btnNightDark.setOnClickListener(v -> setNightModeSelection(BlendrConfig.NIGHT_DARK));
        btnNightAmoled.setOnClickListener(v -> {
            BlendrConfig.setNightModeChoice(this, BlendrConfig.NIGHT_AMOLED_BLACK);
            BlendrConfig.setAmoledPureContrast(this, true);
            BlendrConfig.setContrastLevel(this, 1.0f);
            syncAllUiFromConfig();
        });

        swAmoledPureContrast.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressUiEvents) {
                BlendrConfig.setAmoledPureContrast(this, checked);
                if (checked) {
                    BlendrConfig.setContrastLevel(this, 1.0f);
                }
                syncContrastAndModeUi();
                updatePreviewCard();
            }
        });
        swHighTextContrast.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressUiEvents) {
                BlendrConfig.setHighTextContrast(this, checked);
            }
        });

        btnApplyNow.setOnClickListener(v -> executeApply(false));
        btnForceReapply.setOnClickListener(v -> executeApply(true));
        btnResetStock.setOnClickListener(v -> {
            tvApplyResult.setText("Restoring stock wallpaper Monet defaults...");
            MonetEngine.resetToStockAsync(this, report -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                tvApplyResult.setText(report.message);
                tvApplyResult.setTextColor(getColor(report.success ? R.color.neon_green : R.color.neon_red));
                toast(report.message);
            });
        });

        swAutoReapplyService.setOnCheckedChangeListener((b, checked) -> {
            if (suppressUiEvents) {
                return;
            }
            BlendrConfig.setAutoReapplyEnabled(this, checked);
            if (checked) {
                ensureNotificationPermission();
                AutoReapplyService.startDaemon(this);
                toast("Auto-Reapply Daemon started");
            } else {
                AutoReapplyService.stopDaemon(this);
                toast("Auto-Reapply Daemon stopped");
            }
        });
        swReapplyWallpaper.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressUiEvents) {
                BlendrConfig.setReapplyOnWallpaper(this, checked);
            }
        });
        swReapplyShizuku.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressUiEvents) {
                BlendrConfig.setReapplyOnShizuku(this, checked);
            }
        });

        btnTileCyclePresets.setOnClickListener(v -> {
            BlendrConfig.setQsTileMode(this, BlendrConfig.TILE_MODE_CYCLE_PRESETS);
            syncDaemonAndTileUi();
            toast("QS Tile set to Cycle Saved Presets");
        });
        btnTileCyberMono.setOnClickListener(v -> {
            BlendrConfig.setQsTileMode(this, BlendrConfig.TILE_MODE_CYBER_MONO);
            syncDaemonAndTileUi();
            toast("QS Tile set to Cyber / Monochrome Toggle");
        });

        btnSavePreset.setOnClickListener(v -> showSavePresetDialog());
        btnExportCopy.setOnClickListener(v -> {
            String json = PresetManager.exportJson(this);
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("PixelBlendr Presets", json));
                toast("Exported presets JSON to clipboard");
            }
        });
        btnImportPaste.setOnClickListener(v -> showImportJsonDialog());
        btnExportFile.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "pixelblendr_presets.json");
            try {
                startActivityForResult(intent, REQ_EXPORT_JSON_FILE);
            } catch (Throwable t) {
                toast("File picker unavailable; use Copy JSON");
            }
        });
        btnImportFile.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            try {
                startActivityForResult(intent, REQ_IMPORT_JSON_FILE);
            } catch (Throwable t) {
                toast("File picker unavailable; use Import JSON");
            }
        });
    }

    private void setContrastPreset(float val) {
        BlendrConfig.setContrastLevel(this, val);
        if (val < 0.99f && BlendrConfig.getSnapshot(this).amoledPureContrast) {
            BlendrConfig.setAmoledPureContrast(this, false);
        }
        syncContrastAndModeUi();
        updatePreviewCard();
    }

    private void setNightModeSelection(int mode) {
        BlendrConfig.setNightModeChoice(this, mode);
        if (mode != BlendrConfig.NIGHT_AMOLED_BLACK && BlendrConfig.getSnapshot(this).amoledPureContrast) {
            BlendrConfig.setAmoledPureContrast(this, false);
        }
        syncContrastAndModeUi();
        updatePreviewCard();
    }

    private void applyEditedHex(String cleanHex6, boolean updateInputText) {
        if (editingAccent) {
            BlendrConfig.setAccentHex(this, cleanHex6);
        } else {
            BlendrConfig.setSeedHex(this, cleanHex6);
        }
        if (updateInputText) {
            suppressUiEvents = true;
            etHexInput.setText("#" + cleanHex6);
            etHexInput.setSelection(etHexInput.getText().length());
            etHexInput.setBackgroundResource(R.drawable.bg_input_box);
            suppressUiEvents = false;
        }
        syncColorEditorIndicators(cleanHex6);
        updatePreviewCard();
    }

    private void executeApply(boolean forceReapply) {
        BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(this);
        tvApplyResult.setText(forceReapply
                ? "Pulsing _applied_timestamp & applying Monet overlay..."
                : "Applying Monet overlay & contrast...");
        tvApplyResult.setTextColor(getColor(R.color.neon_cyan));
        MonetEngine.applyThemeAsync(this, snap, forceReapply, report -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            tvApplyResult.setText(report.message + " (ts=" + report.appliedTimestamp + ")");
            tvApplyResult.setTextColor(getColor(report.success ? R.color.neon_green : R.color.neon_red));
            refreshShizukuUi();
            toast(report.success ? (forceReapply ? "Force-reapplied!" : "Monet theme applied!") : report.message);
        });
    }

    private void syncAllUiFromConfig() {
        suppressUiEvents = true;
        try {
            BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(this);

            boolean isPresetSrc = BlendrConfig.SOURCE_PRESET.equals(snap.colorSource);
            styleChip(btnSourcePreset, isPresetSrc);
            styleChip(btnSourceWallpaper, !isPresetSrc);
            swPinSeedWallpaper.setChecked(snap.pinSeedInWallpaperMode);
            swSeparateAccent.setChecked(snap.useSeparateAccent);

            syncColorEditorFromConfig();

            for (Map.Entry<String, Button> entry : styleButtons.entrySet()) {
                styleChip(entry.getValue(), entry.getKey().equals(snap.themeStyle));
            }

            syncContrastAndModeUi();
            syncDaemonAndTileUi();
            updatePreviewCard();
            renderPresetList();

            String lastSummary = BlendrConfig.getLastApplySummary(this);
            if (!lastSummary.isEmpty()) {
                tvApplyResult.setText(lastSummary);
            }
        } finally {
            suppressUiEvents = false;
        }
    }

    private void syncColorEditorFromConfig() {
        suppressUiEvents = true;
        try {
            BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(this);
            styleChip(btnTargetSeed, !editingAccent);
            styleChip(btnTargetAccent, editingAccent);

            String activeHex = editingAccent ? snap.accentHex : snap.seedHex;
            etHexInput.setText("#" + activeHex);
            etHexInput.setBackgroundResource(R.drawable.bg_input_box);
            syncColorEditorIndicators(activeHex);
        } finally {
            suppressUiEvents = false;
        }
    }

    private void syncColorEditorIndicators(String activeHex6) {
        BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(this);
        int argb = BlendrConfig.parseOpaqueColor(activeHex6, 0xFF00F0FF);
        GradientDrawable swatchBg = new GradientDrawable();
        swatchBg.setColor(argb);
        swatchBg.setCornerRadius(12f);
        swatchBg.setStroke(2, 0xFF00F0FF);
        viewActiveSwatch.setBackground(swatchBg);

        tvHexValidation.setTextColor(getColor(R.color.text_secondary));
        tvHexValidation.setText("Seed: #" + snap.seedHex + " | Accent: #"
                + (snap.useSeparateAccent ? snap.accentHex : snap.seedHex + " (synced)"));

        float[] hsv = new float[3];
        Color.colorToHSV(argb, hsv);
        boolean prev = suppressUiEvents;
        suppressUiEvents = true;
        int hue = Math.round(hsv[0]);
        int sat = Math.round(hsv[1] * 100f);
        int val = Math.round(hsv[2] * 100f);
        sbHue.setProgress(Math.max(0, Math.min(360, hue)));
        sbSat.setProgress(Math.max(0, Math.min(100, sat)));
        sbVal.setProgress(Math.max(0, Math.min(100, val)));
        tvHueLabel.setText("Hue: " + hue + "°");
        tvSatLabel.setText("Saturation: " + sat + "%");
        tvValLabel.setText("Brightness: " + val + "%");
        suppressUiEvents = prev;
    }

    private void syncContrastAndModeUi() {
        boolean prev = suppressUiEvents;
        suppressUiEvents = true;
        try {
            BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(this);
            float effective = snap.amoledPureContrast ? 1.0f : snap.contrastLevel;
            int prog = Math.round((effective + 1.0f) * 100f);
            sbContrast.setProgress(Math.max(0, Math.min(200, prog)));
            String label;
            if (effective >= 0.85f) {
                label = "High";
            } else if (effective >= 0.35f) {
                label = "Medium";
            } else if (effective <= -0.35f) {
                label = "Soft";
            } else {
                label = "Standard";
            }
            tvContrastValue.setText(String.format(Locale.US, "contrast_level: %.2f (%s)", effective, label));

            styleChip(btnContrastMin, Math.abs(effective - (-1.0f)) < 0.05f);
            styleChip(btnContrastLow, Math.abs(effective - (-0.5f)) < 0.05f);
            styleChip(btnContrastStd, Math.abs(effective - 0.0f) < 0.05f);
            styleChip(btnContrastMed, Math.abs(effective - 0.5f) < 0.05f);
            styleChip(btnContrastHigh, Math.abs(effective - 1.0f) < 0.05f);

            swColorBoth.setChecked(snap.colorBoth == 1);
            for (int i = 0; i < indexButtons.length; i++) {
                styleChip(indexButtons[i], i == snap.colorIndex);
            }

            styleChip(btnNightAuto, snap.nightModeChoice == BlendrConfig.NIGHT_AUTO);
            styleChip(btnNightLight, snap.nightModeChoice == BlendrConfig.NIGHT_LIGHT);
            styleChip(btnNightDark, snap.nightModeChoice == BlendrConfig.NIGHT_DARK);
            styleChip(btnNightAmoled, snap.nightModeChoice == BlendrConfig.NIGHT_AMOLED_BLACK);

            swAmoledPureContrast.setChecked(snap.amoledPureContrast);
            swHighTextContrast.setChecked(snap.highTextContrast);
        } finally {
            suppressUiEvents = prev;
        }
    }

    private void syncDaemonAndTileUi() {
        boolean prev = suppressUiEvents;
        suppressUiEvents = true;
        try {
            swAutoReapplyService.setChecked(BlendrConfig.isAutoReapplyEnabled(this));
            swReapplyWallpaper.setChecked(BlendrConfig.isReapplyOnWallpaper(this));
            swReapplyShizuku.setChecked(BlendrConfig.isReapplyOnShizuku(this));
            int tileMode = BlendrConfig.getQsTileMode(this);
            styleChip(btnTileCyclePresets, tileMode == BlendrConfig.TILE_MODE_CYCLE_PRESETS);
            styleChip(btnTileCyberMono, tileMode == BlendrConfig.TILE_MODE_CYBER_MONO);
        } finally {
            suppressUiEvents = prev;
        }
    }

    private void updatePreviewCard() {
        BlendrConfig.Snapshot snap = BlendrConfig.getSnapshot(this);
        float c = snap.amoledPureContrast ? 1.0f : snap.contrastLevel;
        tvPreviewSummary.setText(String.format(
                Locale.US,
                "%s • %s • #%s • Contrast %.2f%s",
                snap.themeStyle,
                snap.colorSource,
                snap.seedHex,
                c,
                snap.amoledPureContrast ? " (AMOLED)" : ""));
        tonalPaletteView.setPalette(TonalPaletteGenerator.generate(snap));
    }

    private void refreshShizukuUi() {
        boolean alive = ShizukuBridge.isBinderAlive();
        boolean ready = ShizukuBridge.isReady();
        boolean direct = ShizukuBridge.hasDirectWriteSecure(this);

        tvShizukuStatus.setText(ShizukuBridge.describeStatus(this));
        if (ready) {
            viewShizukuDot.setBackgroundColor(getColor(R.color.neon_green));
            tvShizukuStatus.setTextColor(getColor(R.color.neon_green));
        } else if (alive || direct) {
            viewShizukuDot.setBackgroundColor(getColor(R.color.neon_amber));
            tvShizukuStatus.setTextColor(getColor(R.color.neon_amber));
        } else {
            viewShizukuDot.setBackgroundColor(getColor(R.color.neon_red));
            tvShizukuStatus.setTextColor(getColor(R.color.neon_red));
        }
        tvPrivilegeDetail.setText(
                "WRITE_SECURE_SETTINGS: " + (direct ? "GRANTED" : "VIA SHIZUKU IPC/SHELL")
                        + "  |  Binder: " + (alive ? "ONLINE" : "OFFLINE"));
    }

    private void refreshWallpaperSwatches() {
        WallpaperColorHelper.WallpaperPalette home =
                WallpaperColorHelper.extract(this, WallpaperManager.FLAG_SYSTEM);
        WallpaperColorHelper.WallpaperPalette lock =
                WallpaperColorHelper.extract(this, WallpaperManager.FLAG_LOCK);

        bindWallpaperSwatch(wpHomeButtons[0], home.primary);
        bindWallpaperSwatch(wpHomeButtons[1], home.secondary);
        bindWallpaperSwatch(wpHomeButtons[2], home.tertiary);

        bindWallpaperSwatch(wpLockButtons[0], lock.primary);
        bindWallpaperSwatch(wpLockButtons[1], lock.secondary);
        bindWallpaperSwatch(wpLockButtons[2], lock.tertiary);

        tvWallpaperHints.setText(home.fromSystem
                ? "Live Pixel WallpaperColors extracted (" + (home.supportsDarkTheme ? "Dark-friendly" : "Light") + "). Tap any swatch to load."
                : "Using fallback neon swatches (live WallpaperColors unavailable). Tap to load.");
    }

    private void bindWallpaperSwatch(Button btn, int argb) {
        String hex = BlendrConfig.toHex6(argb);
        btn.setText("#" + hex);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF000000 | (argb & 0x00FFFFFF));
        bg.setCornerRadius(10f);
        bg.setStroke(2, 0xFF00F0FF);
        btn.setBackground(bg);
        btn.setTextColor(Color.luminance(argb) > 0.45f ? 0xFF000000 : 0xFFFFFFFF);
        btn.setOnClickListener(v -> {
            applyEditedHex(hex, true);
            toast("Loaded #" + hex + (editingAccent ? " into Accent" : " into Seed"));
        });
    }

    private void renderPresetList() {
        containerPresets.removeAllViews();
        List<PresetManager.Preset> presets = PresetManager.getPresets(this);
        float density = getResources().getDisplayMetrics().density;

        for (int i = 0; i < presets.size(); i++) {
            final int presetIdx = i;
            final PresetManager.Preset preset = presets.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundResource(R.drawable.bg_chip_unselected);
            int pad = (int) (10 * density);
            row.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = (int) (8 * density);
            row.setLayoutParams(rowLp);

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            View swatch = new View(this);
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                    (int) (22 * density), (int) (22 * density));
            swLp.rightMargin = (int) (8 * density);
            swatch.setLayoutParams(swLp);
            GradientDrawable swBg = new GradientDrawable();
            swBg.setColor(BlendrConfig.parseOpaqueColor(preset.seedHex, 0xFF00F0FF));
            swBg.setCornerRadius(6 * density);
            swBg.setStroke(2, BlendrConfig.parseOpaqueColor(preset.accentHex, 0xFFFF00AA));
            swatch.setBackground(swBg);
            top.addView(swatch);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView nameTv = new TextView(this);
            nameTv.setText(preset.name);
            nameTv.setTextColor(getColor(R.color.text_primary));
            nameTv.setTextSize(13f);
            textCol.addView(nameTv);

            TextView metaTv = new TextView(this);
            metaTv.setText(String.format(
                    Locale.US,
                    "%s • #%s%s • c=%.2f",
                    preset.themeStyle,
                    preset.seedHex,
                    preset.useSeparateAccent ? "/#" + preset.accentHex : "",
                    preset.contrastLevel));
            metaTv.setTextColor(getColor(R.color.text_muted));
            metaTv.setTextSize(11f);
            textCol.addView(metaTv);

            top.addView(textCol);
            row.addView(top);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            actLp.topMargin = (int) (6 * density);
            actions.setLayoutParams(actLp);

            Button loadBtn = makePresetActionButton("Load & Apply", R.drawable.bg_btn_cyan, R.color.neon_cyan);
            loadBtn.setOnClickListener(v -> {
                BlendrConfig.setActivePresetIndex(this, presetIdx);
                BlendrConfig.applyPresetToConfig(this, preset);
                syncAllUiFromConfig();
                executeApply(true);
            });

            Button renameBtn = makePresetActionButton("Rename", R.drawable.bg_chip_unselected, R.color.text_secondary);
            renameBtn.setOnClickListener(v -> showRenamePresetDialog(preset));

            Button delBtn = makePresetActionButton("Delete", R.drawable.bg_btn_magenta, R.color.neon_red);
            delBtn.setOnClickListener(v -> {
                PresetManager.deletePreset(this, preset.id);
                renderPresetList();
                toast("Deleted " + preset.name);
            });

            actions.addView(loadBtn);
            actions.addView(renameBtn);
            actions.addView(delBtn);
            row.addView(actions);
            containerPresets.addView(row);
        }
    }

    private Button makePresetActionButton(String label, int bgRes, int textColorRes) {
        float d = getResources().getDisplayMetrics().density;
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(11f);
        btn.setTextColor(getColor(textColorRes));
        btn.setBackgroundResource(bgRes);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, (int) (34 * d), 1f);
        lp.rightMargin = (int) (4 * d);
        btn.setLayoutParams(lp);
        return btn;
    }

    private void showSavePresetDialog() {
        dismissActiveDialog();
        final EditText input = new EditText(this);
        input.setHint("Preset name (e.g. Pixel Neon)");
        input.setTextColor(getColor(R.color.text_primary));
        input.setHintTextColor(getColor(R.color.text_muted));
        input.setBackgroundResource(R.drawable.bg_input_box);
        input.setPadding(24, 20, 24, 20);

        activeDialog = new AlertDialog.Builder(this, R.style.NeonDialogTheme)
                .setTitle("Save Monet Preset")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String name = input.getText() == null ? "" : input.getText().toString().trim();
                    if (name.isEmpty()) {
                        name = "Custom #" + BlendrConfig.getSnapshot(this).seedHex;
                    }
                    PresetManager.Preset saved = PresetManager.saveSnapshotAsPreset(
                            this, name, BlendrConfig.getSnapshot(this));
                    renderPresetList();
                    toast("Saved preset: " + saved.name);
                })
                .setNegativeButton("Cancel", null)
                .create();
        activeDialog.show();
    }

    private void showRenamePresetDialog(PresetManager.Preset preset) {
        dismissActiveDialog();
        final EditText input = new EditText(this);
        input.setText(preset.name);
        input.setSelection(preset.name.length());
        input.setTextColor(getColor(R.color.text_primary));
        input.setHintTextColor(getColor(R.color.text_muted));
        input.setBackgroundResource(R.drawable.bg_input_box);
        input.setPadding(24, 20, 24, 20);

        activeDialog = new AlertDialog.Builder(this, R.style.NeonDialogTheme)
                .setTitle("Rename Preset")
                .setView(input)
                .setPositiveButton("Rename", (d, w) -> {
                    String name = input.getText() == null ? "" : input.getText().toString().trim();
                    if (!name.isEmpty()) {
                        PresetManager.renamePreset(this, preset.id, name);
                        renderPresetList();
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        activeDialog.show();
    }

    private void showImportJsonDialog() {
        dismissActiveDialog();
        final EditText input = new EditText(this);
        input.setHint("Paste PixelBlendr presets JSON here...");
        input.setMinLines(5);
        input.setMaxLines(10);
        input.setTextColor(getColor(R.color.text_primary));
        input.setHintTextColor(getColor(R.color.text_muted));
        input.setBackgroundResource(R.drawable.bg_input_box);
        input.setPadding(24, 20, 24, 20);

        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (clip != null && clip.toString().trim().startsWith("{")) {
                input.setText(clip.toString());
            }
        }

        activeDialog = new AlertDialog.Builder(this, R.style.NeonDialogTheme)
                .setTitle("Import Presets JSON")
                .setView(input)
                .setPositiveButton("Import", (d, w) -> {
                    String raw = input.getText() == null ? "" : input.getText().toString();
                    int count = PresetManager.importJson(this, raw);
                    renderPresetList();
                    toast(count > 0 ? ("Imported " + count + " preset(s)") : "No valid presets found in JSON");
                })
                .setNegativeButton("Cancel", null)
                .create();
        activeDialog.show();
    }

    private void showLiveSystemJsonDialog() {
        toast("Reading live Settings.Secure...");
        MonetEngine.inspectSystemStateAsync(this, state -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            dismissActiveDialog();
            String report = "theme_customization_overlay_packages:\n"
                    + state.overlayJsonPretty
                    + "\n\ncontrast_level: " + state.contrastLevel
                    + "\nhigh_text_contrast_enabled: " + state.highTextContrast
                    + "\nui_night_mode: " + state.uiNightMode;

            ScrollView sv = new ScrollView(this);
            TextView tv = new TextView(this);
            tv.setText(report);
            tv.setTextIsSelectable(true);
            tv.setTextColor(getColor(R.color.text_primary));
            tv.setTextSize(12f);
            tv.setPadding(32, 24, 32, 24);
            tv.setTypeface(android.graphics.Typeface.MONOSPACE);
            sv.addView(tv);

            activeDialog = new AlertDialog.Builder(this, R.style.NeonDialogTheme)
                    .setTitle("Live Android Monet Settings")
                    .setView(sv)
                    .setPositiveButton("Copy", (d, w) -> {
                        ClipboardManager cm = getSystemService(ClipboardManager.class);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("Monet State", report));
                            toast("Copied live system state");
                        }
                    })
                    .setNegativeButton("Close", null)
                    .create();
            activeDialog.show();
        });
    }

    private void dismissActiveDialog() {
        if (activeDialog != null) {
            try {
                if (activeDialog.isShowing()) {
                    activeDialog.dismiss();
                }
            } catch (Throwable ignored) {
            }
            activeDialog = null;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_JSON_FILE) {
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                if (os != null) {
                    os.write(PresetManager.exportJson(this).getBytes(StandardCharsets.UTF_8));
                    toast("Exported presets to .json file");
                }
            } catch (Throwable t) {
                toast("Export failed: " + t.getMessage());
            }
        } else if (requestCode == ParallaxTabController.REQ_PICK_PARALLAX_IMAGE) {
            if (parallaxController != null) {
                parallaxController.onImagePicked(uri);
            }
        } else if (requestCode == REQ_IMPORT_JSON_FILE) {
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is != null) {
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(is, StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                    int count = PresetManager.importJson(this, sb.toString());
                    renderPresetList();
                    toast(count > 0 ? ("Imported " + count + " preset(s)") : "Invalid preset file");
                }
            } catch (Throwable t) {
                toast("Import failed: " + t.getMessage());
            }
        }
    }

    private void ensureNotificationPermission() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_POST_NOTIFICATIONS);
        }
    }

    private void styleChip(Button btn, boolean selected) {
        btn.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btn.setTextColor(getColor(selected ? R.color.neon_cyan : R.color.text_secondary));
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onBinderReady(boolean permissionGranted) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (permissionGranted) {
            ShizukuBridge.grantSelfPermissionsAsync(this, () -> {
                if (!isFinishing() && !isDestroyed()) {
                    refreshShizukuUi();
                }
            });
        } else {
            refreshShizukuUi();
        }
    }

    @Override
    public void onBinderDead() {
        if (!isFinishing() && !isDestroyed()) {
            refreshShizukuUi();
        }
    }

    @Override
    public void onPermissionResult(boolean granted) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (granted) {
            ShizukuBridge.grantSelfPermissionsAsync(this, () -> {
                if (!isFinishing() && !isDestroyed()) {
                    refreshShizukuUi();
                }
            });
        } else {
            refreshShizukuUi();
            toast("Shizuku permission denied");
        }
    }
}
