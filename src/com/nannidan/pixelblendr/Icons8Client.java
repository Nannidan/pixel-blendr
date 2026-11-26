package com.nannidan.pixelblendr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Background-threaded Icons8 Search & PNG Renderer client with LRU + disk caching
 * and a 24-glyph deterministic offline vector fallback when offline or rate-limited.
 */
public final class Icons8Client {
    private static final String TAG = "PixelBlendrIcons8";
    private static final int CONNECT_TIMEOUT_MS = 6000;
    private static final int READ_TIMEOUT_MS = 8000;

    private static final String[] LOCAL_CATALOG = {
            "phone", "messages", "camera", "browser", "terminal", "music",
            "gallery", "settings", "clock", "mail", "map", "files",
            "shield", "bolt", "code", "gamepad", "cloud", "wallet",
            "calendar", "calculator", "mic", "wifi", "bluetooth", "star"
    };

    /** Represents a searchable Icons8 or offline fallback icon result. */
    public static final class IconItem {
        public final String id;
        public final String name;
        public final String slug;
        public final String style;
        public final boolean isColor;
        public final boolean offlineFallback;

        public IconItem(
                String id,
                String name,
                String slug,
                String style,
                boolean isColor,
                boolean offlineFallback) {
            this.id = id;
            this.name = name;
            this.slug = slug;
            this.style = style;
            this.isColor = isColor;
            this.offlineFallback = offlineFallback;
        }
    }

    public static final class SearchResult {
        public final List<IconItem> items;
        public final boolean fromOfflineFallback;
        public final String statusMessage;

        public SearchResult(List<IconItem> items, boolean fromOfflineFallback, String statusMessage) {
            this.items = items;
            this.fromOfflineFallback = fromOfflineFallback;
            this.statusMessage = statusMessage;
        }
    }

    public interface SearchCallback {
        void onResult(SearchResult result);
    }

    public interface BitmapCallback {
        void onBitmap(Bitmap bitmap, boolean fromFallback);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService NET_EXEC = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "PixelBlendr-Icons8");
        t.setDaemon(true);
        return t;
    });

    private static final LruCache<String, Bitmap> MEM_CACHE = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };

    private Icons8Client() {}

    public static void searchIconsAsync(
            Context context,
            String query,
            String style,
            String apiKey,
            SearchCallback callback) {
        if (context == null || callback == null) {
            return;
        }
        Context app = context.getApplicationContext();
        String cleanQuery = (query == null || query.trim().isEmpty()) ? "neon" : query.trim();
        String cleanStyle = (style == null || style.trim().isEmpty()) ? "neon" : style.trim();
        String cleanKey = apiKey == null ? "" : apiKey.trim();

        NET_EXEC.execute(() -> {
            SearchResult res = searchBlocking(app, cleanQuery, cleanStyle, cleanKey);
            MAIN.post(() -> callback.onResult(res));
        });
    }

    private static SearchResult searchBlocking(
            Context context, String query, String style, String apiKey) {
        if (!hasActiveNetwork(context)) {
            List<IconItem> local = buildLocalFallbackList(query, style);
            return new SearchResult(local, true, "Offline mode — showing " + local.size() + " local vector icons");
        }
        boolean anyHttp200 = false;
        try {
            String qEnc = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
            String searchPlatform = "3d-fluency".equals(style) ? "fluency" : style;
            String sEnc = URLEncoder.encode(searchPlatform, StandardCharsets.UTF_8.name());
            StringBuilder urlSb = new StringBuilder(
                    "https://search.icons8.com/api/iconsets/v5/search?term=")
                    .append(qEnc)
                    .append("&amount=24&platform=")
                    .append(sEnc);
            if (!apiKey.isEmpty()) {
                urlSb.append("&token=").append(URLEncoder.encode(apiKey, StandardCharsets.UTF_8.name()));
            }

            byte[] bytes = httpGetBytes(urlSb.toString());
            if (bytes != null && bytes.length > 0) {
                anyHttp200 = true;
                List<IconItem> parsed = parseSearchJson(bytes, style, "3d-fluency".equals(style));
                if (!parsed.isEmpty()) {
                    return new SearchResult(
                            parsed,
                            false,
                            "Icons8 (" + style + "): " + parsed.size() + " icons loaded");
                }
            }

            // Empty result with platform filter — retry once without platform filter
            StringBuilder broadSb = new StringBuilder(
                    "https://search.icons8.com/api/iconsets/v5/search?term=")
                    .append(qEnc)
                    .append("&amount=24");
            if (!apiKey.isEmpty()) {
                broadSb.append("&token=").append(URLEncoder.encode(apiKey, StandardCharsets.UTF_8.name()));
            }
            byte[] broadBytes = httpGetBytes(broadSb.toString());
            if (broadBytes != null && broadBytes.length > 0) {
                anyHttp200 = true;
                List<IconItem> parsedBroad = parseSearchJson(broadBytes, style, "3d-fluency".equals(style));
                if (!parsedBroad.isEmpty()) {
                    return new SearchResult(
                            parsedBroad,
                            false,
                            "Icons8 (" + style + "): " + parsedBroad.size() + " icons loaded");
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Icons8 search failed, falling back to local catalog: " + t.getMessage());
        }

        List<IconItem> fallback = buildLocalFallbackList(query, style);
        String msg = anyHttp200
                ? "No Icons8 match for '" + query + "' — showing " + fallback.size() + " local vector icons"
                : "Icons8 unavailable/rate-limited — showing " + fallback.size() + " local vector icons";
        return new SearchResult(fallback, true, msg);
    }

    private static List<IconItem> parseSearchJson(byte[] bytes, String requestedStyle, boolean stripIdFor3d) {
        List<IconItem> parsed = new ArrayList<>();
        java.util.Set<String> seenSlugs = new java.util.HashSet<>();
        try {
            String jsonStr = new String(bytes, StandardCharsets.UTF_8);
            JSONObject root = new JSONObject(jsonStr);
            JSONArray icons = root.optJSONArray("icons");
            if (icons == null || icons.length() == 0) {
                return parsed;
            }
            for (int i = 0; i < icons.length() && parsed.size() < 24; i++) {
                JSONObject item = icons.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String id = stripIdFor3d ? "" : item.optString("id", "");
                String name = item.optString("name", "");
                String common = item.optString("commonName", name);
                String slugSource = (common != null && !common.isEmpty()) ? common : name;
                String slug = slugify(slugSource);
                if (stripIdFor3d) {
                    String base = slug.replaceAll("-v[0-9]+$", "");
                    if (!base.isEmpty()) {
                        slug = base;
                    }
                    if (seenSlugs.contains(slug)) {
                        continue;
                    }
                    seenSlugs.add(slug);
                }
                if (slug.isEmpty() && id.isEmpty()) {
                    continue;
                }
                boolean isColor = !"ios-glyphs".equals(requestedStyle) && item.optBoolean("isColor", true);
                parsed.add(new IconItem(
                        id,
                        name.isEmpty() ? slug : name,
                        slug,
                        requestedStyle,
                        isColor,
                        false));
            }
        } catch (Throwable t) {
            Log.w(TAG, "Icons8 JSON parse failed: " + t.getMessage());
        }
        return parsed;
    }

    public static void fetchIconBitmapAsync(
            Context context, IconItem item, String colorHex6, BitmapCallback callback) {
        if (context == null || item == null || callback == null) {
            return;
        }
        Context app = context.getApplicationContext();
        String hex = BlendrConfig.sanitizeHex6(colorHex6, "00F0FF");
        String cacheKey = item.style + "_" + item.slug + "_" + item.id + "_" + hex + "_" + item.offlineFallback;

        Bitmap memHit = MEM_CACHE.get(cacheKey);
        if (memHit != null && !memHit.isRecycled()) {
            callback.onBitmap(memHit, item.offlineFallback);
            return;
        }

        NET_EXEC.execute(() -> {
            Bitmap bmp = null;
            boolean usedFallback = item.offlineFallback;

            if (!item.offlineFallback) {
                bmp = readDiskCache(app, cacheKey);
                if (bmp == null && hasActiveNetwork(app)) {
                    bmp = downloadIcons8Png(item, hex);
                    if (bmp != null) {
                        writeDiskCache(app, cacheKey, bmp);
                    }
                }
            }
            if (bmp == null) {
                bmp = renderLocalVectorGlyph(item.slug, item.style, BlendrConfig.parseOpaqueColor(hex, 0xFF00F0FF));
                usedFallback = true;
            }
            if (bmp != null) {
                MEM_CACHE.put(cacheKey, bmp);
            }
            final Bitmap finalBmp = bmp;
            final boolean finalFallback = usedFallback;
            MAIN.post(() -> callback.onBitmap(finalBmp, finalFallback));
        });
    }

    private static Bitmap downloadIcons8Png(IconItem item, String hex6) {
        List<String> candidates = new ArrayList<>();
        try {
            String styleEnc = URLEncoder.encode(item.style, StandardCharsets.UTF_8.name());
            String slugEnc = !item.slug.isEmpty()
                    ? URLEncoder.encode(item.slug, StandardCharsets.UTF_8.name())
                    : "";
            String idEnc = !item.id.isEmpty()
                    ? URLEncoder.encode(item.id, StandardCharsets.UTF_8.name())
                    : "";

            if (!item.isColor) {
                if (!slugEnc.isEmpty()) {
                    candidates.add("https://img.icons8.com/" + styleEnc + "/256/" + hex6 + "/" + slugEnc + ".png");
                }
                if (!idEnc.isEmpty()) {
                    candidates.add("https://img.icons8.com/?id=" + idEnc + "&format=png&size=256&color=" + hex6);
                }
                if (!slugEnc.isEmpty()) {
                    candidates.add("https://img.icons8.com/" + styleEnc + "/256/" + slugEnc + ".png");
                }
            } else {
                if (!idEnc.isEmpty()) {
                    candidates.add("https://img.icons8.com/?id=" + idEnc + "&format=png&size=256");
                }
                if (!slugEnc.isEmpty()) {
                    candidates.add("https://img.icons8.com/" + styleEnc + "/256/" + slugEnc + ".png");
                    candidates.add("https://img.icons8.com/" + styleEnc + "/256/" + hex6 + "/" + slugEnc + ".png");
                }
            }
        } catch (Throwable ignored) {
        }

        for (String urlStr : candidates) {
            byte[] data = httpGetBytes(urlStr);
            if (data != null && data.length > 0) {
                Bitmap decoded = BitmapLoader.decodeBytesSafe(data, 256, 256);
                if (decoded != null) {
                    return decoded;
                }
            }
        }
        return null;
    }

    private static byte[] httpGetBytes(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "PixelBlendr/2.0 (Android)");
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                return null;
            }
            try (InputStream is = conn.getInputStream();
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = is.read(buf)) != -1) {
                    total += n;
                    if (total > 2 * 1024 * 1024) {
                        return null;
                    }
                    bos.write(buf, 0, n);
                }
                return bos.toByteArray();
            }
        } catch (Throwable t) {
            Log.d(TAG, "HTTP GET failed for " + urlStr + ": " + t.getMessage());
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public static boolean hasActiveNetwork(Context context) {
        try {
            ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
            if (cm == null) {
                return false;
            }
            android.net.Network net = cm.getActiveNetwork();
            if (net == null) {
                return false;
            }
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Throwable t) {
            return false;
        }
    }

    private static Bitmap readDiskCache(Context context, String key) {
        try {
            File f = new File(new File(context.getCacheDir(), "icons8_png"), safeFileKey(key) + ".png");
            if (f.exists() && f.length() > 0) {
                return BitmapLoader.decodeFileSafe(f.getAbsolutePath(), 256, 256);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void writeDiskCache(Context context, String key, Bitmap bmp) {
        try {
            File dir = new File(context.getCacheDir(), "icons8_png");
            if (!dir.exists() && !dir.mkdirs()) {
                return;
            }
            File f = new File(dir, safeFileKey(key) + ".png");
            try (FileOutputStream fos = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 95, fos);
            }
        } catch (Throwable ignored) {
        }
    }

    private static String safeFileKey(String key) {
        return key.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    private static String slugify(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
    }

    public static List<IconItem> buildLocalFallbackList(String query, String style) {
        String q = (query == null ? "" : query).toLowerCase(Locale.US);
        List<IconItem> matched = new ArrayList<>();
        List<IconItem> rest = new ArrayList<>();
        for (int i = 0; i < LOCAL_CATALOG.length; i++) {
            String slug = LOCAL_CATALOG[i];
            IconItem item = new IconItem("local_" + i, capitalize(slug), slug, style, false, true);
            if (slug.contains(q) || q.contains(slug)) {
                matched.add(item);
            } else {
                rest.add(item);
            }
        }
        matched.addAll(rest);
        return matched;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return "Icon";
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Renders crisp 256x256 procedural vector glyphs for offline/rate-limited fallback. */
    public static Bitmap renderLocalVectorGlyph(String slug, String style, int primaryColor) {
        int size = 256;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        int col = primaryColor;
        int sec = ("dusk".equals(style) || "3d-fluency".equals(style))
                ? 0xFFFF00AA
                : 0xFF00FFC8;
        if ("color".equals(style)) {
            col = 0xFF00E5FF;
        } else if ("ios-glyphs".equals(style)) {
            col = 0xFFFFFFFF;
        }

        float cx = size * 0.5f;
        float cy = size * 0.5f;
        float r = size * 0.30f;

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(14f);
        p.setColor(col);

        String key = slug == null ? "" : slug.toLowerCase(Locale.US);
        Path path = new Path();
        if (key.contains("phone") || key.contains("call")) {
            path.moveTo(cx - r * 0.55f, cy - r * 0.6f);
            path.quadTo(cx - r * 0.7f, cy + r * 0.1f, cx + r * 0.55f, cy + r * 0.6f);
            c.drawPath(path, p);
            c.drawCircle(cx - r * 0.48f, cy - r * 0.55f, 12f, p);
            c.drawCircle(cx + r * 0.48f, cy + r * 0.55f, 12f, p);
        } else if (key.contains("messag") || key.contains("chat")) {
            RectF box = new RectF(cx - r, cy - r * 0.75f, cx + r, cy + r * 0.55f);
            c.drawRoundRect(box, 28f, 28f, p);
            c.drawLine(cx - r * 0.35f, cy + r * 0.55f, cx - r * 0.65f, cy + r * 0.95f, p);
        } else if (key.contains("camera") || key.contains("photo")) {
            RectF body = new RectF(cx - r, cy - r * 0.65f, cx + r, cy + r * 0.75f);
            c.drawRoundRect(body, 22f, 22f, p);
            c.drawCircle(cx, cy + r * 0.08f, r * 0.40f, p);
        } else if (key.contains("browser") || key.contains("globe") || key.contains("web")) {
            c.drawCircle(cx, cy, r, p);
            c.drawOval(new RectF(cx - r * 0.48f, cy - r, cx + r * 0.48f, cy + r), p);
            c.drawLine(cx - r, cy, cx + r, cy, p);
        } else if (key.contains("terminal") || key.contains("code")) {
            RectF box = new RectF(cx - r, cy - r * 0.8f, cx + r, cy + r * 0.8f);
            c.drawRoundRect(box, 20f, 20f, p);
            c.drawLine(cx - r * 0.55f, cy - r * 0.25f, cx - r * 0.15f, cy, p);
            c.drawLine(cx - r * 0.55f, cy + r * 0.25f, cx - r * 0.15f, cy, p);
            p.setColor(sec);
            c.drawLine(cx + r * 0.05f, cy + r * 0.28f, cx + r * 0.55f, cy + r * 0.28f, p);
        } else if (key.contains("music") || key.contains("audio")) {
            c.drawCircle(cx - r * 0.42f, cy + r * 0.48f, r * 0.28f, p);
            c.drawCircle(cx + r * 0.42f, cy + r * 0.35f, r * 0.28f, p);
            c.drawLine(cx - r * 0.14f, cy + r * 0.48f, cx - r * 0.14f, cy - r * 0.65f, p);
            c.drawLine(cx + r * 0.70f, cy + r * 0.35f, cx + r * 0.70f, cy - r * 0.78f, p);
            c.drawLine(cx - r * 0.14f, cy - r * 0.65f, cx + r * 0.70f, cy - r * 0.78f, p);
        } else if (key.contains("setting") || key.contains("gear")) {
            c.drawCircle(cx, cy, r * 0.45f, p);
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0;
                c.drawLine(
                        cx + (float) Math.cos(a) * r * 0.65f,
                        cy + (float) Math.sin(a) * r * 0.65f,
                        cx + (float) Math.cos(a) * r * 0.96f,
                        cy + (float) Math.sin(a) * r * 0.96f, p);
            }
        } else if (key.contains("clock") || key.contains("time")) {
            c.drawCircle(cx, cy, r, p);
            c.drawLine(cx, cy, cx, cy - r * 0.55f, p);
            p.setColor(sec);
            c.drawLine(cx, cy, cx + r * 0.48f, cy + r * 0.18f, p);
        } else if (key.contains("mail")) {
            RectF env = new RectF(cx - r, cy - r * 0.68f, cx + r, cy + r * 0.68f);
            c.drawRoundRect(env, 18f, 18f, p);
            c.drawLine(cx - r * 0.92f, cy - r * 0.58f, cx, cy + r * 0.1f, p);
            c.drawLine(cx + r * 0.92f, cy - r * 0.58f, cx, cy + r * 0.1f, p);
        } else if (key.contains("shield") || key.contains("sec")) {
            path.moveTo(cx, cy - r);
            path.lineTo(cx + r * 0.85f, cy - r * 0.55f);
            path.lineTo(cx + r * 0.70f, cy + r * 0.35f);
            path.lineTo(cx, cy + r);
            path.lineTo(cx - r * 0.70f, cy + r * 0.35f);
            path.lineTo(cx - r * 0.85f, cy - r * 0.55f);
            path.close();
            c.drawPath(path, p);
        } else if (key.contains("bolt") || key.contains("flash")) {
            path.moveTo(cx + r * 0.15f, cy - r);
            path.lineTo(cx - r * 0.52f, cy + r * 0.08f);
            path.lineTo(cx + r * 0.05f, cy + r * 0.08f);
            path.lineTo(cx - r * 0.15f, cy + r);
            path.lineTo(cx + r * 0.55f, cy - r * 0.08f);
            path.lineTo(cx - r * 0.02f, cy - r * 0.08f);
            path.close();
            c.drawPath(path, p);
        } else if (key.contains("wifi")) {
            for (int k = 1; k <= 3; k++) {
                float rad = r * (k / 3f);
                c.drawArc(new RectF(cx - rad, cy - rad + r * 0.35f, cx + rad, cy + rad + r * 0.35f),
                        225f, 90f, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy + r * 0.52f, 11f, p);
        } else if (key.contains("cloud")) {
            c.drawArc(new RectF(cx - r * 0.9f, cy - r * 0.3f, cx - r * 0.1f, cy + r * 0.5f), 90f, 180f, false, p);
            c.drawArc(new RectF(cx - r * 0.45f, cy - r * 0.72f, cx + r * 0.45f, cy + r * 0.18f), 180f, 180f, false, p);
            c.drawArc(new RectF(cx + r * 0.1f, cy - r * 0.3f, cx + r * 0.9f, cy + r * 0.5f), 270f, 180f, false, p);
            c.drawLine(cx - r * 0.5f, cy + r * 0.5f, cx + r * 0.5f, cy + r * 0.5f, p);
        } else {
            // Crisp holographic star / gem fallback
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2.0 + i * Math.PI / 5.0;
                float rad = (i % 2 == 0) ? r : r * 0.44f;
                float x = cx + (float) Math.cos(a) * rad;
                float y = cy + (float) Math.sin(a) * rad;
                if (i == 0) {
                    path.moveTo(x, y);
                } else {
                    path.lineTo(x, y);
                }
            }
            path.close();
            c.drawPath(path, p);
        }

        // Subtle second-tone accent dot for visual richness
        p.setStyle(Paint.Style.FILL);
        p.setColor(sec);
        c.drawCircle(cx + r * 0.72f, cy - r * 0.72f, 8f, p);
        return bmp;
    }
}
