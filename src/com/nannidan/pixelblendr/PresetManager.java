package com.nannidan.pixelblendr;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Manages user-saved and built-in Monet presets in SharedPreferences,
 * including Save, Load, Rename, Delete, and JSON Export/Import.
 */
public final class PresetManager {
    private static final String TAG = "PixelBlendrPresets";
    private static final String PREFS_NAME = "pixel_blendr_presets";
    private static final String KEY_PRESETS_JSON = "presets_json_v1";
    private static final String KEY_SEEDED = "presets_seeded_v1";

    /** Immutable-friendly preset record serialized to JSON. */
    public static final class Preset {
        public String id;
        public String name;
        public String seedHex;
        public String accentHex;
        public boolean useSeparateAccent;
        public String colorSource;
        public String themeStyle;
        public float contrastLevel;
        public int colorBoth;
        public int colorIndex;
        public boolean amoledPureContrast;

        public Preset(
                String id,
                String name,
                String seedHex,
                String accentHex,
                boolean useSeparateAccent,
                String colorSource,
                String themeStyle,
                float contrastLevel,
                int colorBoth,
                int colorIndex,
                boolean amoledPureContrast) {
            this.id = (id == null || id.trim().isEmpty()) ? UUID.randomUUID().toString() : id.trim();
            this.name = (name == null || name.trim().isEmpty()) ? "Untitled Preset" : name.trim();
            this.seedHex = BlendrConfig.sanitizeHex6(seedHex, "00F0FF");
            this.accentHex = BlendrConfig.sanitizeHex6(accentHex, this.seedHex);
            this.useSeparateAccent = useSeparateAccent;
            this.colorSource = BlendrConfig.sanitizeColorSource(colorSource);
            this.themeStyle = BlendrConfig.sanitizeStyle(themeStyle);
            this.contrastLevel = BlendrConfig.clampContrast(contrastLevel);
            this.colorBoth = colorBoth == 0 ? 0 : 1;
            this.colorIndex = BlendrConfig.clampColorIndex(colorIndex);
            this.amoledPureContrast = amoledPureContrast;
        }

        public JSONObject toJson() {
            JSONObject obj = new JSONObject();
            try {
                obj.put("id", id);
                obj.put("name", name);
                obj.put("seedHex", seedHex);
                obj.put("accentHex", accentHex);
                obj.put("useSeparateAccent", useSeparateAccent);
                obj.put("colorSource", colorSource);
                obj.put("themeStyle", themeStyle);
                obj.put("contrastLevel", (double) contrastLevel);
                obj.put("colorBoth", colorBoth);
                obj.put("colorIndex", colorIndex);
                obj.put("amoledPureContrast", amoledPureContrast);
            } catch (Exception ignored) {
            }
            return obj;
        }

        public static Preset fromJson(JSONObject obj) {
            if (obj == null) {
                return null;
            }
            return new Preset(
                    obj.optString("id", UUID.randomUUID().toString()),
                    obj.optString("name", "Imported Preset"),
                    obj.optString("seedHex", "00F0FF"),
                    obj.optString("accentHex", "FF00AA"),
                    obj.optBoolean("useSeparateAccent", false),
                    obj.optString("colorSource", BlendrConfig.SOURCE_PRESET),
                    obj.optString("themeStyle", BlendrConfig.STYLE_VIBRANT),
                    (float) obj.optDouble("contrastLevel", 0.0d),
                    obj.optInt("colorBoth", 1),
                    obj.optInt("colorIndex", 0),
                    obj.optBoolean("amoledPureContrast", false)
            );
        }

        public static Preset fromSnapshot(String name, BlendrConfig.Snapshot snap) {
            return new Preset(
                    UUID.randomUUID().toString(),
                    name,
                    snap.seedHex,
                    snap.accentHex,
                    snap.useSeparateAccent,
                    snap.colorSource,
                    snap.themeStyle,
                    snap.contrastLevel,
                    snap.colorBoth,
                    snap.colorIndex,
                    snap.amoledPureContrast
            );
        }
    }

    private PresetManager() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Returns all saved presets, seeding built-in PixelBlendr cyberpunk presets on first run. */
    public static synchronized List<Preset> getPresets(Context context) {
        SharedPreferences p = prefs(context);
        if (!p.getBoolean(KEY_SEEDED, false)) {
            List<Preset> defaults = buildDefaultPresets();
            saveAll(context, defaults);
            p.edit().putBoolean(KEY_SEEDED, true).apply();
            return defaults;
        }
        String raw = p.getString(KEY_PRESETS_JSON, "[]");
        List<Preset> list = parsePresetArrayJson(raw);
        if (list.isEmpty()) {
            list = buildDefaultPresets();
            saveAll(context, list);
        }
        return list;
    }

    /** Saves a new preset or updates one with a matching name. */
    public static synchronized Preset saveSnapshotAsPreset(
            Context context, String name, BlendrConfig.Snapshot snap) {
        List<Preset> list = getPresets(context);
        String cleanName = (name == null || name.trim().isEmpty())
                ? "Preset " + (list.size() + 1)
                : name.trim();
        Preset created = Preset.fromSnapshot(cleanName, snap);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equalsIgnoreCase(cleanName)) {
                created.id = list.get(i).id;
                list.set(i, created);
                saveAll(context, list);
                return created;
            }
        }
        list.add(0, created);
        saveAll(context, list);
        return created;
    }

    public static synchronized boolean renamePreset(Context context, String id, String newName) {
        if (id == null || newName == null || newName.trim().isEmpty()) {
            return false;
        }
        List<Preset> list = getPresets(context);
        for (Preset preset : list) {
            if (id.equals(preset.id)) {
                preset.name = newName.trim();
                saveAll(context, list);
                return true;
            }
        }
        return false;
    }

    public static synchronized boolean deletePreset(Context context, String id) {
        if (id == null) {
            return false;
        }
        List<Preset> list = getPresets(context);
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (id.equals(list.get(i).id)) {
                list.remove(i);
                removed = true;
            }
        }
        if (removed) {
            saveAll(context, list);
        }
        return removed;
    }

    /** Exports all presets into a formatted JSON bundle suitable for sharing or backup. */
    public static synchronized String exportJson(Context context) {
        List<Preset> list = getPresets(context);
        JSONObject root = new JSONObject();
        try {
            root.put("app", "PixelBlendr");
            root.put("schema", 1);
            JSONArray arr = new JSONArray();
            for (Preset preset : list) {
                arr.put(preset.toJson());
            }
            root.put("presets", arr);
            return root.toString(2);
        } catch (Exception e) {
            return "[]";
        }
    }

    /** Imports presets from either a bundle object ({presets:[...]}) or raw JSONArray/JSONObject. */
    public static synchronized int importJson(Context context, String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return 0;
        }
        List<Preset> incoming = parseAnyPresetPayload(rawJson);
        if (incoming.isEmpty()) {
            return 0;
        }
        List<Preset> current = getPresets(context);
        int addedOrUpdated = 0;
        for (Preset p : incoming) {
            boolean replaced = false;
            for (int i = 0; i < current.size(); i++) {
                if (current.get(i).name.equalsIgnoreCase(p.name)) {
                    p.id = current.get(i).id;
                    current.set(i, p);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                current.add(0, p);
            }
            addedOrUpdated++;
        }
        saveAll(context, current);
        return addedOrUpdated;
    }

    /** Pure helper parsing bundle JSON, JSONArray, or single preset JSONObject safely. */
    public static List<Preset> parseAnyPresetPayload(String rawJson) {
        List<Preset> out = new ArrayList<>();
        if (rawJson == null) {
            return out;
        }
        String trimmed = rawJson.trim();
        if (trimmed.isEmpty()) {
            return out;
        }
        try {
            if (trimmed.startsWith("[")) {
                return parsePresetArrayJson(trimmed);
            }
            JSONObject obj = new JSONObject(trimmed);
            if (obj.has("presets") && obj.optJSONArray("presets") != null) {
                JSONArray arr = obj.getJSONArray("presets");
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject item = arr.optJSONObject(i);
                    Preset parsed = Preset.fromJson(item);
                    if (parsed != null) {
                        out.add(parsed);
                    }
                }
            } else if (obj.has("seedHex") || obj.has("themeStyle") || obj.has("name")) {
                Preset single = Preset.fromJson(obj);
                if (single != null) {
                    out.add(single);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Malformed preset import JSON: " + e.getMessage());
        }
        return out;
    }

    private static List<Preset> parsePresetArrayJson(String rawArray) {
        List<Preset> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(rawArray);
            for (int i = 0; i < arr.length(); i++) {
                Preset p = Preset.fromJson(arr.optJSONObject(i));
                if (p != null) {
                    list.add(p);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed parsing presets array: " + e.getMessage());
        }
        return list;
    }

    private static void saveAll(Context context, List<Preset> list) {
        JSONArray arr = new JSONArray();
        for (Preset preset : list) {
            arr.put(preset.toJson());
        }
        prefs(context).edit()
                .putBoolean(KEY_SEEDED, true)
                .putString(KEY_PRESETS_JSON, arr.toString())
                .apply();
    }

    private static List<Preset> buildDefaultPresets() {
        List<Preset> list = new ArrayList<>();
        list.add(new Preset(
                "preset_cyber_cyan", "Cyber Cyan", "00F0FF", "FF00AA",
                true, BlendrConfig.SOURCE_PRESET, BlendrConfig.STYLE_VIBRANT,
                0.50f, 1, 0, true));
        list.add(new Preset(
                "preset_synth_magenta", "Synth Magenta", "FF00AA", "00F0FF",
                true, BlendrConfig.SOURCE_PRESET, BlendrConfig.STYLE_EXPRESSIVE,
                0.50f, 1, 1, true));
        list.add(new Preset(
                "preset_acid_matrix", "Acid Matrix", "39FF14", "00FFC8",
                true, BlendrConfig.SOURCE_PRESET, BlendrConfig.STYLE_VIBRANT,
                0.35f, 1, 2, true));
        list.add(new Preset(
                "preset_holo_violet", "Holo Ultraviolet", "9D00FF", "00F0FF",
                true, BlendrConfig.SOURCE_PRESET, BlendrConfig.STYLE_FRUIT_SALAD,
                0.40f, 1, 0, false));
        list.add(new Preset(
                "preset_pure_mono", "Pure Monochrome", "FFFFFF", "FFFFFF",
                false, BlendrConfig.SOURCE_PRESET, BlendrConfig.STYLE_MONOCHROMATIC,
                1.00f, 1, 0, true));
        return list;
    }
}
