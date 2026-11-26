package com.nannidan.pixelblendr;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * UI controller for Tab 4: APK Icon Studio (Icons8 Integration, Installed App Scanner,
 * Live Shape/Glow/Tint Canvas Editor, Rootless Shortcut Pinning, and PNG Pack Export).
 */
public final class IconStudioTabController {
    private final Activity activity;
    private final IconPreviewView previewView;
    private final TextView tvTargetSummary;
    private final TextView tvExportStatus;
    private final Button btnPinShortcut;
    private final Button btnExportPng;
    private final Button btnExportBatch;
    private final Button btnToggleBgGrid;

    private final Button btnPickApp;
    private final Button btnUseAppGlyph;
    private final Switch swAdaptiveFg;
    private final EditText etShortcutLabel;

    private final Button btnApiKey;
    private final EditText etSearchQuery;
    private final Button btnSearch;
    private final Map<String, Button> styleButtons = new LinkedHashMap<>();
    private final TextView tvSearchStatus;
    private final LinearLayout containerResults;

    private final Button[] shapeButtons = new Button[6];
    private final Button[] bgButtons = new Button[4];
    private final EditText etBgHex;
    private final Button btnApplyBgHex;

    private final TextView tvScale;
    private final SeekBar sbScale;
    private final TextView tvStroke;
    private final SeekBar sbStroke;
    private final TextView tvGlow;
    private final SeekBar sbGlow;
    private final Switch swMonetEffects;
    private final EditText etStrokeHex;
    private final EditText etSecondaryHex;
    private final Button btnApplyStrokeHex;
    private final Button[] tintButtons = new Button[3];
    private final Switch swDropShadow;

    private List<InstalledAppScanner.AppEntry> cachedApps = null;
    private InstalledAppScanner.AppEntry selectedApp = null;
    private String selectedGlyphLabel = "Bolt (Offline Vector)";
    private boolean suppressEvents = false;
    private AlertDialog activeDialog = null;

    public IconStudioTabController(Activity activity, View root) {
        this.activity = activity;

        previewView = root.findViewById(R.id.view_icon_preview);
        tvTargetSummary = root.findViewById(R.id.tv_ico_target_summary);
        tvExportStatus = root.findViewById(R.id.tv_ico_export_status);
        btnPinShortcut = root.findViewById(R.id.btn_ico_pin_shortcut);
        btnExportPng = root.findViewById(R.id.btn_ico_export_png);
        btnExportBatch = root.findViewById(R.id.btn_ico_export_batch);
        btnToggleBgGrid = root.findViewById(R.id.btn_ico_toggle_bg_grid);

        btnPickApp = root.findViewById(R.id.btn_ico_pick_app);
        btnUseAppGlyph = root.findViewById(R.id.btn_ico_use_app_glyph);
        swAdaptiveFg = root.findViewById(R.id.sw_ico_adaptive_fg);
        etShortcutLabel = root.findViewById(R.id.et_ico_shortcut_label);

        btnApiKey = root.findViewById(R.id.btn_ico_api_key);
        etSearchQuery = root.findViewById(R.id.et_ico_search_query);
        btnSearch = root.findViewById(R.id.btn_ico_search);
        styleButtons.put("neon", root.findViewById(R.id.btn_ico_style_neon));
        styleButtons.put("fluency", root.findViewById(R.id.btn_ico_style_fluency));
        styleButtons.put("color", root.findViewById(R.id.btn_ico_style_color));
        styleButtons.put("ios-glyphs", root.findViewById(R.id.btn_ico_style_ios));
        styleButtons.put("dusk", root.findViewById(R.id.btn_ico_style_dusk));
        styleButtons.put("3d-fluency", root.findViewById(R.id.btn_ico_style_3d));
        tvSearchStatus = root.findViewById(R.id.tv_ico_search_status);
        containerResults = root.findViewById(R.id.container_icons8_results);

        shapeButtons[IconStudioConfig.SHAPE_CIRCLE] = root.findViewById(R.id.btn_ico_shape_circle);
        shapeButtons[IconStudioConfig.SHAPE_SQUIRCLE] = root.findViewById(R.id.btn_ico_shape_squircle);
        shapeButtons[IconStudioConfig.SHAPE_ROUNDED_SQUARE] = root.findViewById(R.id.btn_ico_shape_roundsq);
        shapeButtons[IconStudioConfig.SHAPE_HEXAGON] = root.findViewById(R.id.btn_ico_shape_hex);
        shapeButtons[IconStudioConfig.SHAPE_TEARDROP] = root.findViewById(R.id.btn_ico_shape_tear);
        shapeButtons[IconStudioConfig.SHAPE_ADAPTIVE_NONE] = root.findViewById(R.id.btn_ico_shape_none);

        bgButtons[IconStudioConfig.BG_AMOLED_BLACK] = root.findViewById(R.id.btn_ico_bg_amoled);
        bgButtons[IconStudioConfig.BG_MONET_SYNC] = root.findViewById(R.id.btn_ico_bg_monet);
        bgButtons[IconStudioConfig.BG_CUSTOM_HEX] = root.findViewById(R.id.btn_ico_bg_custom);
        bgButtons[IconStudioConfig.BG_TRANSPARENT] = root.findViewById(R.id.btn_ico_bg_trans);
        etBgHex = root.findViewById(R.id.et_ico_bg_hex);
        btnApplyBgHex = root.findViewById(R.id.btn_ico_apply_bg_hex);

        tvScale = root.findViewById(R.id.tv_ico_scale);
        sbScale = root.findViewById(R.id.sb_ico_scale);
        tvStroke = root.findViewById(R.id.tv_ico_stroke);
        sbStroke = root.findViewById(R.id.sb_ico_stroke);
        tvGlow = root.findViewById(R.id.tv_ico_glow);
        sbGlow = root.findViewById(R.id.sb_ico_glow);
        swMonetEffects = root.findViewById(R.id.sw_ico_monet_effects);
        etStrokeHex = root.findViewById(R.id.et_ico_stroke_hex);
        etSecondaryHex = root.findViewById(R.id.et_ico_secondary_hex);
        btnApplyStrokeHex = root.findViewById(R.id.btn_ico_apply_stroke_hex);
        tintButtons[IconStudioConfig.TINT_NONE] = root.findViewById(R.id.btn_ico_tint_none);
        tintButtons[IconStudioConfig.TINT_MONOCHROME] = root.findViewById(R.id.btn_ico_tint_mono);
        tintButtons[IconStudioConfig.TINT_DUOTONE] = root.findViewById(R.id.btn_ico_tint_duo);
        swDropShadow = root.findViewById(R.id.sw_ico_drop_shadow);

        IconStudioConfig.Snapshot initCfg = IconStudioConfig.getSnapshot(activity);
        if (!initCfg.targetPackage.isEmpty() && !initCfg.targetActivity.isEmpty()) {
            selectedApp = new InstalledAppScanner.AppEntry(
                    initCfg.targetLabel.isEmpty() ? initCfg.targetPackage : initCfg.targetLabel,
                    initCfg.targetPackage,
                    initCfg.targetActivity);
            etShortcutLabel.setText(selectedApp.label);
        }

        wireListeners();
        syncUi();
        previewView.rebuildPreview();
        renderIcons8ResultsGrid(Icons8Client.buildLocalFallbackList("", initCfg.icons8Style));
        tvSearchStatus.setText("Showing 24 local vector glyphs • Tap Search for live Icons8 PNGs");
        if (Icons8Client.hasActiveNetwork(activity)) {
            runIcons8Search();
        }
    }

    private void wireListeners() {
        btnToggleBgGrid.setOnClickListener(v -> {
            boolean next = !previewView.isShowCheckerboard();
            previewView.setShowCheckerboard(next);
            styleChip(btnToggleBgGrid, next);
        });

        btnPinShortcut.setOnClickListener(v -> {
            String customLbl = etShortcutLabel.getText() == null ? "" : etShortcutLabel.getText().toString().trim();
            String finalLabel = !customLbl.isEmpty()
                    ? customLbl
                    : (selectedApp != null ? selectedApp.label : "PixelBlendr");
            String msg = IconStudioRenderer.pinShortcutToHome(
                    activity,
                    selectedApp,
                    finalLabel,
                    previewView.getSourceGlyph(),
                    IconStudioConfig.getSnapshot(activity),
                    BlendrConfig.getSnapshot(activity));
            tvExportStatus.setText(msg);
            toast(msg);
        });

        btnExportPng.setOnClickListener(v -> {
            String name = selectedApp != null ? selectedApp.packageName : selectedGlyphLabel;
            tvExportStatus.setText("Exporting 512x512 PNG...");
            IconStudioRenderer.exportSinglePngAsync(
                    activity,
                    name,
                    previewView.getSourceGlyph(),
                    IconStudioConfig.getSnapshot(activity),
                    BlendrConfig.getSnapshot(activity),
                    (ok, msg) -> {
                        if (!isAlive()) {
                            return;
                        }
                        tvExportStatus.setText(msg);
                        tvExportStatus.setTextColor(activity.getColor(
                                ok ? R.color.neon_green : R.color.neon_red));
                        toast(msg);
                    });
        });

        btnExportBatch.setOnClickListener(v -> {
            tvExportStatus.setText("Batch styling & exporting launcher icon pack (24 apps)...");
            IconStudioRenderer.exportBatchPackAsync(
                    activity,
                    cachedApps,
                    IconStudioConfig.getSnapshot(activity),
                    BlendrConfig.getSnapshot(activity),
                    24,
                    (ok, msg) -> {
                        if (!isAlive()) {
                            return;
                        }
                        tvExportStatus.setText(msg);
                        tvExportStatus.setTextColor(activity.getColor(
                                ok ? R.color.neon_green : R.color.neon_red));
                        toast(msg);
                    });
        });

        btnPickApp.setOnClickListener(v -> openInstalledAppPicker());

        btnUseAppGlyph.setOnClickListener(v -> {
            if (selectedApp == null) {
                openInstalledAppPicker();
                return;
            }
            loadSelectedAppGlyph();
        });

        swAdaptiveFg.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressEvents) {
                IconStudioConfig.setExtractAdaptiveForeground(activity, checked);
                if (selectedApp != null) {
                    loadSelectedAppGlyph();
                }
            }
        });

        btnApiKey.setOnClickListener(v -> showApiKeyDialog());

        btnSearch.setOnClickListener(v -> runIcons8Search());
        etSearchQuery.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runIcons8Search();
                return true;
            }
            return false;
        });

        for (Map.Entry<String, Button> entry : styleButtons.entrySet()) {
            final String style = entry.getKey();
            entry.getValue().setOnClickListener(v -> {
                IconStudioConfig.setIcons8Style(activity, style);
                syncUi();
                runIcons8Search();
            });
        }

        for (int i = 0; i < shapeButtons.length; i++) {
            final int shape = i;
            shapeButtons[i].setOnClickListener(v -> {
                IconStudioConfig.setShapeMask(activity, shape);
                syncUi();
                previewView.rebuildPreview();
            });
        }

        for (int i = 0; i < bgButtons.length; i++) {
            final int bg = i;
            bgButtons[i].setOnClickListener(v -> {
                IconStudioConfig.setBgMode(activity, bg);
                syncUi();
                previewView.rebuildPreview();
            });
        }

        btnApplyBgHex.setOnClickListener(v -> {
            String raw = etBgHex.getText() == null ? "" : etBgHex.getText().toString().trim();
            if (!BlendrConfig.isValidHexInput(raw)) {
                toast("Enter a valid hex color (e.g. #09151E)");
                return;
            }
            IconStudioConfig.setCustomBgHex(activity, raw);
            IconStudioConfig.setBgMode(activity, IconStudioConfig.BG_CUSTOM_HEX);
            syncUi();
            previewView.rebuildPreview();
        });

        sbScale.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    int pct = 40 + progress;
                    IconStudioConfig.setIconScalePct(activity, pct);
                    tvScale.setText("Icon Scale / Padding: " + pct + "%");
                    previewView.rebuildPreview();
                }
            }
        });

        sbStroke.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    IconStudioConfig.setStrokeWidthPx(activity, progress);
                    tvStroke.setText("Neon Border Stroke: " + progress + " px");
                    previewView.rebuildPreview();
                }
            }
        });

        sbGlow.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!suppressEvents && fromUser) {
                    IconStudioConfig.setOuterGlowPct(activity, progress);
                    tvGlow.setText("Outer Neon Glow: " + progress + "%");
                    previewView.rebuildPreview();
                }
            }
        });

        swMonetEffects.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressEvents) {
                IconStudioConfig.setMonetSyncEffects(activity, checked);
                syncUi();
                previewView.rebuildPreview();
            }
        });

        btnApplyStrokeHex.setOnClickListener(v -> {
            String raw = etStrokeHex.getText() == null ? "" : etStrokeHex.getText().toString().trim();
            String secRaw = etSecondaryHex.getText() == null ? "" : etSecondaryHex.getText().toString().trim();
            if (!BlendrConfig.isValidHexInput(raw) || !BlendrConfig.isValidHexInput(secRaw)) {
                toast("Enter valid hex colors (e.g. #00F0FF and #FF00AA)");
                return;
            }
            IconStudioConfig.setMonetSyncEffects(activity, false);
            IconStudioConfig.setStrokeHex(activity, raw);
            IconStudioConfig.setTintPrimaryHex(activity, raw);
            IconStudioConfig.setTintSecondaryHex(activity, secRaw);
            syncUi();
            previewView.rebuildPreview();
        });

        for (int i = 0; i < tintButtons.length; i++) {
            final int mode = i;
            tintButtons[i].setOnClickListener(v -> {
                IconStudioConfig.setTintMode(activity, mode);
                syncUi();
                previewView.rebuildPreview();
            });
        }

        swDropShadow.setOnCheckedChangeListener((b, checked) -> {
            if (!suppressEvents) {
                IconStudioConfig.setDropShadow(activity, checked);
                previewView.rebuildPreview();
            }
        });
    }

    private void runIcons8Search() {
        String q = etSearchQuery.getText() == null ? "cyber" : etSearchQuery.getText().toString().trim();
        IconStudioConfig.Snapshot cfg = IconStudioConfig.getSnapshot(activity);
        tvSearchStatus.setText("Searching Icons8 (" + cfg.icons8Style + ") for \"" + q + "\"...");
        Icons8Client.searchIconsAsync(activity, q, cfg.icons8Style, cfg.icons8ApiKey, result -> {
            if (!isAlive()) {
                return;
            }
            tvSearchStatus.setText(result.statusMessage);
            tvSearchStatus.setTextColor(activity.getColor(
                    result.fromOfflineFallback ? R.color.neon_amber : R.color.neon_green));
            renderIcons8ResultsGrid(result.items);
        });
    }

    private void renderIcons8ResultsGrid(List<Icons8Client.IconItem> items) {
        containerResults.removeAllViews();
        float d = activity.getResources().getDisplayMetrics().density;
        IconStudioConfig.Snapshot cfg = IconStudioConfig.getSnapshot(activity);
        BlendrConfig.Snapshot monet = BlendrConfig.getSnapshot(activity);
        String fetchHex = cfg.monetSyncEffects ? monet.seedHex : cfg.strokeHex;

        for (int i = 0; i < items.size(); i += 4) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = (int) (6 * d);
            row.setLayoutParams(rowLp);

            for (int col = 0; col < 4; col++) {
                int idx = i + col;
                LinearLayout cell = new LinearLayout(activity);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setPadding((int) (4 * d), (int) (6 * d), (int) (4 * d), (int) (6 * d));
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                if (col < 3) {
                    cellLp.rightMargin = (int) (6 * d);
                }
                cell.setLayoutParams(cellLp);

                if (idx >= items.size()) {
                    cell.setVisibility(View.INVISIBLE);
                    row.addView(cell);
                    continue;
                }

                final Icons8Client.IconItem item = items.get(idx);
                cell.setBackgroundResource(R.drawable.bg_chip_unselected);

                final ImageView iv = new ImageView(activity);
                int imgDim = (int) (42 * d);
                iv.setLayoutParams(new LinearLayout.LayoutParams(imgDim, imgDim));
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);

                TextView tv = new TextView(activity);
                tv.setText(item.name);
                tv.setTextColor(activity.getColor(R.color.text_secondary));
                tv.setTextSize(10f);
                tv.setSingleLine(true);
                tv.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                tvLp.topMargin = (int) (3 * d);
                tv.setLayoutParams(tvLp);

                cell.addView(iv);
                cell.addView(tv);
                row.addView(cell);

                Icons8Client.fetchIconBitmapAsync(activity, item, fetchHex, (bmp, fallback) -> {
                    if (!isAlive() || bmp == null || bmp.isRecycled()) {
                        return;
                    }
                    iv.setImageBitmap(bmp);
                });

                cell.setOnClickListener(v -> {
                    Icons8Client.fetchIconBitmapAsync(activity, item, fetchHex, (bmp, fallback) -> {
                        if (!isAlive() || bmp == null || bmp.isRecycled()) {
                            return;
                        }
                        selectedGlyphLabel = item.name + (fallback ? " (Vector)" : " (Icons8)");
                        previewView.setSourceGlyph(bmp);
                        updateTargetSummary();
                        toast("Loaded glyph: " + item.name);
                    });
                });
            }
            containerResults.addView(row);
        }
    }

    private void openInstalledAppPicker() {
        if (cachedApps != null && !cachedApps.isEmpty()) {
            showAppPickerDialog(cachedApps);
            return;
        }
        toast("Scanning installed apps...");
        InstalledAppScanner.scanAppsAsync(activity, apps -> {
            if (!isAlive()) {
                return;
            }
            cachedApps = apps;
            showAppPickerDialog(apps);
        });
    }

    private void showAppPickerDialog(List<InstalledAppScanner.AppEntry> allApps) {
        dismissActiveDialog();
        float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (8 * d));

        EditText filterEt = new EditText(activity);
        filterEt.setHint("Filter apps by name or package...");
        filterEt.setTextColor(activity.getColor(R.color.text_primary));
        filterEt.setHintTextColor(activity.getColor(R.color.text_muted));
        filterEt.setBackgroundResource(R.drawable.bg_input_box);
        filterEt.setPadding((int) (10 * d), (int) (10 * d), (int) (10 * d), (int) (10 * d));
        root.addView(filterEt);

        ScrollView sv = new ScrollView(activity);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (320 * d));
        svLp.topMargin = (int) (8 * d);
        sv.setLayoutParams(svLp);

        LinearLayout listCol = new LinearLayout(activity);
        listCol.setOrientation(LinearLayout.VERTICAL);
        sv.addView(listCol);
        root.addView(sv);

        Runnable populate = () -> {
            listCol.removeAllViews();
            String q = filterEt.getText() == null ? "" : filterEt.getText().toString().trim().toLowerCase(Locale.US);
            List<InstalledAppScanner.AppEntry> shown = new ArrayList<>();
            for (InstalledAppScanner.AppEntry e : allApps) {
                if (q.isEmpty()
                        || e.label.toLowerCase(Locale.US).contains(q)
                        || e.packageName.toLowerCase(Locale.US).contains(q)) {
                    shown.add(e);
                    if (shown.size() >= 60) {
                        break;
                    }
                }
            }
            for (InstalledAppScanner.AppEntry entry : shown) {
                Button rowBtn = new Button(activity);
                rowBtn.setText(entry.label + "  (" + entry.packageName + ")");
                rowBtn.setAllCaps(false);
                rowBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                rowBtn.setTextSize(12f);
                rowBtn.setTextColor(activity.getColor(R.color.text_primary));
                rowBtn.setBackgroundResource(R.drawable.bg_chip_unselected);
                rowBtn.setPadding((int) (10 * d), (int) (6 * d), (int) (10 * d), (int) (6 * d));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = (int) (5 * d);
                rowBtn.setLayoutParams(lp);
                rowBtn.setOnClickListener(v -> {
                    selectedApp = entry;
                    IconStudioConfig.setTargetApp(activity, entry.packageName, entry.activityName, entry.label);
                    etShortcutLabel.setText(entry.label);
                    loadSelectedAppGlyph();
                    dismissActiveDialog();
                });
                listCol.addView(rowBtn);
            }
        };

        filterEt.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                populate.run();
            }
        });
        populate.run();

        activeDialog = new AlertDialog.Builder(activity, R.style.NeonDialogTheme)
                .setTitle("Select Target App (" + allApps.size() + ")")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();
        activeDialog.show();
    }

    private void loadSelectedAppGlyph() {
        if (selectedApp == null) {
            return;
        }
        Bitmap appBmp = InstalledAppScanner.loadAppIconBitmap(activity, selectedApp, 256);
        if (appBmp != null) {
            selectedGlyphLabel = selectedApp.label + " (App Icon)";
            previewView.setSourceGlyph(appBmp);
            updateTargetSummary();
        } else {
            toast("Unable to read app icon");
        }
    }

    private void showApiKeyDialog() {
        dismissActiveDialog();
        EditText input = new EditText(activity);
        input.setHint("Optional Icons8 API key (leave blank for public endpoint)");
        input.setText(IconStudioConfig.getSnapshot(activity).icons8ApiKey);
        input.setTextColor(activity.getColor(R.color.text_primary));
        input.setHintTextColor(activity.getColor(R.color.text_muted));
        input.setBackgroundResource(R.drawable.bg_input_box);
        input.setPadding(24, 20, 24, 20);

        activeDialog = new AlertDialog.Builder(activity, R.style.NeonDialogTheme)
                .setTitle("Icons8 API Key (Optional)")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String key = input.getText() == null ? "" : input.getText().toString().trim();
                    IconStudioConfig.setIcons8ApiKey(activity, key);
                    toast(key.isEmpty() ? "Cleared Icons8 API key" : "Saved Icons8 API key");
                })
                .setNegativeButton("Cancel", null)
                .create();
        activeDialog.show();
    }

    public void onMonetChanged() {
        previewView.rebuildPreview();
    }

    public void dismissActiveDialog() {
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

    public void syncUi() {
        suppressEvents = true;
        try {
            IconStudioConfig.Snapshot cfg = IconStudioConfig.getSnapshot(activity);

            for (Map.Entry<String, Button> entry : styleButtons.entrySet()) {
                styleChip(entry.getValue(), entry.getKey().equals(cfg.icons8Style));
            }
            for (int i = 0; i < shapeButtons.length; i++) {
                styleChip(shapeButtons[i], i == cfg.shapeMask);
            }
            for (int i = 0; i < bgButtons.length; i++) {
                styleChip(bgButtons[i], i == cfg.bgMode);
            }
            etBgHex.setText("#" + cfg.customBgHex);

            sbScale.setProgress(Math.max(0, Math.min(75, cfg.iconScalePct - 40)));
            tvScale.setText("Icon Scale / Padding: " + cfg.iconScalePct + "%");

            sbStroke.setProgress(Math.max(0, Math.min(6, cfg.strokeWidthPx)));
            tvStroke.setText("Neon Border Stroke: " + cfg.strokeWidthPx + " px");

            sbGlow.setProgress(Math.max(0, Math.min(100, cfg.outerGlowPct)));
            tvGlow.setText("Outer Neon Glow: " + cfg.outerGlowPct + "%");

            swMonetEffects.setChecked(cfg.monetSyncEffects);
            etStrokeHex.setText("#" + cfg.strokeHex);
            etSecondaryHex.setText("#" + cfg.tintSecondaryHex);
            swAdaptiveFg.setChecked(cfg.extractAdaptiveForeground);

            for (int i = 0; i < tintButtons.length; i++) {
                styleChip(tintButtons[i], i == cfg.tintMode);
            }
            swDropShadow.setChecked(cfg.dropShadow);
            updateTargetSummary();
        } finally {
            suppressEvents = false;
        }
    }

    private void updateTargetSummary() {
        String appName = selectedApp != null ? selectedApp.label : "PixelBlendr";
        tvTargetSummary.setText("Target App: " + appName + " • Glyph: " + selectedGlyphLabel);
    }

    private void styleChip(Button btn, boolean selected) {
        btn.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        btn.setTextColor(activity.getColor(selected ? R.color.neon_cyan : R.color.text_secondary));
    }

    private boolean isAlive() {
        return !activity.isFinishing() && !activity.isDestroyed();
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
