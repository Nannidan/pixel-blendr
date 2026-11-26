package com.nannidan.pixelblendr;

import android.Manifest;
import android.content.AttributionSource;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuBinderWrapper;
import rikka.shizuku.SystemServiceHelper;

/**
 * Privileged Shizuku bridge providing:
 * 1) Direct Settings.Secure when WRITE_SECURE_SETTINGS is granted,
 * 2) Wrapped IContentProvider / IUiModeManager Binder IPC over Shizuku,
 * 3) Safe POSIX-escaped Shizuku shell fallback.
 */
public final class ShizukuBridge {
    private static final String TAG = "PixelBlendrShizuku";
    public static final int PERM_REQUEST_CODE = 3107;
    private static final long SHELL_TIMEOUT_MS = 5000L;

    /** Main-thread listener for Shizuku binder and permission transitions. */
    public interface StateListener {
        void onBinderReady(boolean permissionGranted);
        void onBinderDead();
        void onPermissionResult(boolean granted);
    }

    /** Result of a synchronous shell execution via Shizuku. */
    public static final class ShellResult {
        public final int exitCode;
        public final String stdout;
        public final String stderr;

        public ShellResult(int exitCode, String stdout, String stderr) {
            this.exitCode = exitCode;
            this.stdout = stdout == null ? "" : stdout;
            this.stderr = stderr == null ? "" : stderr;
        }

        public boolean isOk() {
            return exitCode == 0;
        }
    }

    private static final CopyOnWriteArraySet<StateListener> LISTENERS = new CopyOnWriteArraySet<>();
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "PixelBlendr-Shizuku");
        t.setDaemon(true);
        return t;
    });

    private static volatile Method newProcessMethod;
    private static volatile Object cachedSettingsProvider;
    private static volatile Object cachedUiModeManager;

    private static final Shizuku.OnBinderReceivedListener BINDER_RECEIVED_LISTENER = () -> {
        boolean granted = hasPermission();
        Log.i(TAG, "Shizuku binder received (uid=" + getServerUid() + ", granted=" + granted + ")");
        MAIN_HANDLER.post(() -> {
            for (StateListener listener : LISTENERS) {
                listener.onBinderReady(granted);
            }
        });
    };

    private static final Shizuku.OnBinderDeadListener BINDER_DEAD_LISTENER = () -> {
        Log.w(TAG, "Shizuku binder dead; clearing cached proxies");
        invalidateCache();
        MAIN_HANDLER.post(() -> {
            for (StateListener listener : LISTENERS) {
                listener.onBinderDead();
            }
        });
    };

    private static final Shizuku.OnRequestPermissionResultListener PERMISSION_RESULT_LISTENER =
            (requestCode, grantResult) -> {
                if (requestCode != PERM_REQUEST_CODE) {
                    return;
                }
                boolean granted = grantResult == PackageManager.PERMISSION_GRANTED;
                Log.i(TAG, "Shizuku permission result: granted=" + granted);
                MAIN_HANDLER.post(() -> {
                    for (StateListener listener : LISTENERS) {
                        listener.onPermissionResult(granted);
                    }
                });
            };

    private ShizukuBridge() {}

    /** Idempotently registers Shizuku binder and permission lifecycle callbacks. */
    public static void init() {
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        try {
            Shizuku.addBinderReceivedListenerSticky(BINDER_RECEIVED_LISTENER);
            Shizuku.addBinderDeadListener(BINDER_DEAD_LISTENER);
            Shizuku.addRequestPermissionResultListener(PERMISSION_RESULT_LISTENER);
        } catch (Throwable t) {
            INITIALIZED.set(false);
            Log.e(TAG, "Failed to register Shizuku listeners", t);
        }
    }

    public static void addListener(StateListener listener) {
        if (listener == null) {
            return;
        }
        init();
        LISTENERS.add(listener);
    }

    public static void removeListener(StateListener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    public static void invalidateCache() {
        cachedSettingsProvider = null;
        cachedUiModeManager = null;
    }

    /** Returns true if Shizuku binder responds to ping without throwing. */
    public static boolean isBinderAlive() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Returns true if Shizuku v11+ permission is granted. */
    public static boolean hasPermission() {
        try {
            return isBinderAlive()
                    && !Shizuku.isPreV11()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isReady() {
        return hasPermission();
    }

    public static int getServerUid() {
        if (!isBinderAlive()) {
            return -1;
        }
        try {
            return Shizuku.getUid();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Returns true if app already holds direct WRITE_SECURE_SETTINGS permission. */
    public static boolean hasDirectWriteSecure(Context context) {
        if (context == null) {
            return false;
        }
        try {
            return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Returns true if either Shizuku is ready or WRITE_SECURE_SETTINGS is already granted. */
    public static boolean canModifySecureSettings(Context context) {
        return isReady() || hasDirectWriteSecure(context);
    }

    /** Requests Shizuku permission if binder is alive and permission is not yet granted. */
    public static void requestPermission() {
        init();
        try {
            if (isBinderAlive()
                    && !Shizuku.isPreV11()
                    && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(PERM_REQUEST_CODE);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Unable to request Shizuku permission: " + t.getMessage());
        }
    }

    /** Grants WRITE_SECURE_SETTINGS and POST_NOTIFICATIONS to self via Shizuku if ready. */
    public static void grantSelfPermissionsAsync(Context context, Runnable onDone) {
        if (context == null || !isReady()) {
            if (onDone != null) {
                MAIN_HANDLER.post(onDone);
            }
            return;
        }
        String pkg = context.getApplicationContext().getPackageName();
        String quotedPkg = shellQuote(pkg);
        String cmd = "pm grant " + quotedPkg + " android.permission.WRITE_SECURE_SETTINGS 2>/dev/null || true; "
                + "pm grant " + quotedPkg + " android.permission.POST_NOTIFICATIONS 2>/dev/null || true";
        EXEC.execute(() -> {
            runShellSync(cmd, SHELL_TIMEOUT_MS);
            if (onDone != null) {
                MAIN_HANDLER.post(onDone);
            }
        });
    }

    /** Reads a Settings.Secure key via direct ContentResolver, IContentProvider, or shell fallback. */
    public static String readSecureSetting(Context context, String key) {
        if (context == null || key == null || key.isEmpty()) {
            return null;
        }
        try {
            String direct = Settings.Secure.getString(context.getContentResolver(), key);
            if (direct != null) {
                return direct;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Direct Settings.Secure read failed for " + key + ": " + t.getMessage());
        }
        if (!isReady()) {
            return null;
        }
        String viaProvider = callSettingsProviderGet(key);
        if (viaProvider != null) {
            return viaProvider;
        }
        ShellResult res = runShellSync("settings get secure " + shellQuote(key), SHELL_TIMEOUT_MS);
        if (res.isOk()) {
            String trimmed = res.stdout.trim();
            if ("null".equals(trimmed) || trimmed.isEmpty()) {
                return null;
            }
            return trimmed;
        }
        return null;
    }

    /** Writes a Settings.Secure key via direct API (if permitted), wrapped IContentProvider, or shell. */
    public static boolean writeSecureSetting(Context context, String key, String value) {
        if (context == null || key == null || key.isEmpty()) {
            return false;
        }
        if (hasDirectWriteSecure(context)) {
            try {
                if (Settings.Secure.putString(context.getContentResolver(), key, value)) {
                    return true;
                }
            } catch (Throwable t) {
                Log.w(TAG, "Direct Settings.Secure.putString failed for " + key, t);
            }
        }
        if (!isReady()) {
            return false;
        }
        if (callSettingsProviderPut(key, value)) {
            return true;
        }
        String cmd;
        if (value == null) {
            cmd = "settings delete secure " + shellQuote(key);
        } else {
            cmd = "settings put secure " + shellQuote(key) + " " + shellQuote(value);
        }
        ShellResult res = runShellSync(cmd, SHELL_TIMEOUT_MS);
        if (!res.isOk()) {
            Log.w(TAG, "Shell settings write failed (" + res.exitCode + "): " + res.stderr);
        }
        return res.isOk();
    }

    /** Sets system UI night mode (UiModeManager.MODE_NIGHT_*) via wrapped IUiModeManager or cmd uimode. */
    public static boolean setSystemNightMode(int uiModeConstant) {
        if (!isReady()) {
            return false;
        }
        if (invokeUiModeSetNightMode(uiModeConstant)) {
            return true;
        }
        String arg;
        switch (uiModeConstant) {
            case android.app.UiModeManager.MODE_NIGHT_NO:
                arg = "no";
                break;
            case android.app.UiModeManager.MODE_NIGHT_YES:
                arg = "yes";
                break;
            case android.app.UiModeManager.MODE_NIGHT_AUTO:
            default:
                arg = "auto";
                break;
        }
        ShellResult res = runShellSync("cmd uimode night " + arg, SHELL_TIMEOUT_MS);
        return res.isOk();
    }

    /** POSIX single-quote escapes any arbitrary string for safe sh -c execution. */
    public static String shellQuote(String s) {
        if (s == null) {
            return "''";
        }
        return "'" + s.replace("'", "'\"'\"'") + "'";
    }

    private static synchronized Object getSettingsProviderProxy() {
        if (cachedSettingsProvider != null) {
            return cachedSettingsProvider;
        }
        if (!isReady()) {
            return null;
        }
        try {
            IBinder amRaw = SystemServiceHelper.getSystemService("activity");
            if (amRaw == null) {
                return null;
            }
            Class<?> iAmStub = Class.forName("android.app.IActivityManager$Stub");
            Method asInterface = iAmStub.getMethod("asInterface", IBinder.class);
            Object am = asInterface.invoke(null, new ShizukuBinderWrapper(amRaw));

            Method getCp = null;
            for (Method m : am.getClass().getMethods()) {
                if ("getContentProviderExternal".equals(m.getName()) && m.getParameterTypes().length == 4) {
                    getCp = m;
                    break;
                }
            }
            if (getCp == null) {
                return null;
            }
            Object holder = getCp.invoke(am, "settings", 0, new Binder(), "*settings*");
            if (holder == null) {
                return null;
            }
            Field providerField = holder.getClass().getField("provider");
            Object providerObj = providerField.get(holder);
            if (!(providerObj instanceof IInterface)) {
                return null;
            }
            IBinder rawProviderBinder = ((IInterface) providerObj).asBinder();
            Class<?> iCpStub = Class.forName("android.content.IContentProvider$Stub");
            Method cpAsInterface = iCpStub.getMethod("asInterface", IBinder.class);
            cachedSettingsProvider = cpAsInterface.invoke(null, new ShizukuBinderWrapper(rawProviderBinder));
            return cachedSettingsProvider;
        } catch (Throwable t) {
            Log.d(TAG, "IContentProvider proxy init skipped: " + t.getMessage());
            cachedSettingsProvider = null;
            return null;
        }
    }

    private static String callSettingsProviderGet(String key) {
        Bundle res = invokeSettingsProviderCall("GET_secure", key, null);
        if (res == null) {
            return null;
        }
        String val = res.getString("value");
        if (val == null || "null".equalsIgnoreCase(val.trim())) {
            return null;
        }
        return val;
    }

    private static boolean callSettingsProviderPut(String key, String value) {
        Bundle extras = new Bundle();
        extras.putString("value", value);
        Bundle res = invokeSettingsProviderCall("PUT_secure", key, extras);
        return res != null;
    }

    private static Bundle invokeSettingsProviderCall(String methodName, String arg, Bundle extras) {
        Object provider = getSettingsProviderProxy();
        if (provider == null) {
            return null;
        }
        try {
            int uid = getServerUid();
            if (uid < 0) {
                uid = 2000;
            }
            AttributionSource attr = new AttributionSource.Builder(uid)
                    .setPackageName(uid == 0 ? "android" : "com.android.shell")
                    .build();
            for (Method m : provider.getClass().getMethods()) {
                if (!"call".equals(m.getName())) {
                    continue;
                }
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 5
                        && AttributionSource.class.isAssignableFrom(p[0])
                        && p[1] == String.class
                        && p[2] == String.class
                        && p[3] == String.class
                        && p[4] == Bundle.class) {
                    Object out = m.invoke(provider, attr, "settings", methodName, arg, extras);
                    return out instanceof Bundle ? (Bundle) out : new Bundle();
                }
            }
        } catch (Throwable t) {
            Log.d(TAG, "IContentProvider.call(" + methodName + ") fallback to shell: " + t.getMessage());
            cachedSettingsProvider = null;
        }
        return null;
    }

    private static boolean invokeUiModeSetNightMode(int mode) {
        if (!isReady()) {
            return false;
        }
        try {
            Object uiMgr = cachedUiModeManager;
            if (uiMgr == null) {
                IBinder raw = SystemServiceHelper.getSystemService("uimode");
                if (raw == null) {
                    return false;
                }
                Class<?> stub = Class.forName("android.app.IUiModeManager$Stub");
                Method asInterface = stub.getMethod("asInterface", IBinder.class);
                uiMgr = asInterface.invoke(null, new ShizukuBinderWrapper(raw));
                cachedUiModeManager = uiMgr;
            }
            Method setNightMode = uiMgr.getClass().getMethod("setNightMode", int.class);
            setNightMode.invoke(uiMgr, mode);
            return true;
        } catch (Throwable t) {
            Log.d(TAG, "IUiModeManager.setNightMode fallback to cmd uimode: " + t.getMessage());
            cachedUiModeManager = null;
            return false;
        }
    }

    /** Executes a shell command synchronously through Shizuku. Must not run on main thread. */
    public static ShellResult runShellSync(String command, long timeoutMs) {
        if (!isReady() || command == null || command.isEmpty()) {
            return new ShellResult(-1, "", "Shizuku not ready");
        }
        Process process = null;
        try {
            Method method = newProcessMethod;
            if (method == null) {
                method = Shizuku.class.getDeclaredMethod(
                        "newProcess", String[].class, String[].class, String.class);
                method.setAccessible(true);
                newProcessMethod = method;
            }
            process = (Process) method.invoke(
                    null, new Object[]{new String[]{"sh", "-c", command}, null, null});
            if (process == null) {
                return new ShellResult(-1, "", "Null Shizuku process");
            }
            final Process proc = process;
            final StringBuilder out = new StringBuilder();
            final StringBuilder err = new StringBuilder();
            Thread tOut = new Thread(() -> drainStream(proc.getInputStream(), out), "PB-ShellOut");
            Thread tErr = new Thread(() -> drainStream(proc.getErrorStream(), err), "PB-ShellErr");
            tOut.setDaemon(true);
            tErr.setDaemon(true);
            tOut.start();
            tErr.start();

            boolean finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
            }
            tOut.join(250L);
            tErr.join(250L);
            int code = finished ? process.exitValue() : -2;
            return new ShellResult(code, out.toString(), err.toString());
        } catch (Throwable t) {
            return new ShellResult(-1, "", t.getClass().getSimpleName() + ": " + t.getMessage());
        } finally {
            if (process != null) {
                try {
                    process.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void drainStream(java.io.InputStream is, StringBuilder sb) {
        if (is == null) {
            return;
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(line);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Convenience diagnostic helper summarizing Android version + Shizuku privilege state. */
    public static String describeStatus(Context context) {
        boolean alive = isBinderAlive();
        boolean perm = hasPermission();
        boolean direct = hasDirectWriteSecure(context);
        if (perm) {
            return "SHIZUKU READY (UID " + getServerUid() + " • API " + Build.VERSION.SDK_INT + ")";
        }
        if (alive) {
            return direct
                    ? "SHIZUKU PERMISSION NEEDED (Direct Secure Settings Active)"
                    : "SHIZUKU CONNECTED — TAP GRANT PERMISSION";
        }
        return direct
                ? "SHIZUKU OFFLINE (Direct WRITE_SECURE_SETTINGS Active)"
                : "SHIZUKU DISCONNECTED — START SHIZUKU";
    }
}
