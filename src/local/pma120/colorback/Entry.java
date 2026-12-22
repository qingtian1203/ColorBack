package local.pma120.colorback;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.util.Log;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.error.XposedFrameworkError;

/** One instance per process. Extra application scopes are selected manually in LSPosed. */
public final class Entry extends XposedModule {
    private static final String TAG = "ColorBack";
    private static final String READER = "com.android.server.wm.OplusGlobalPredictiveBackAppReader";
    private volatile Policy snapshot = Policy.OFF;
    private final AtomicBoolean first = new AtomicBoolean(true);
    private final AtomicBoolean failed = new AtomicBoolean();
    private SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener update = (p, key) -> reload(p);
    private String process;
    private boolean installed;
    final Trace trace = new Trace();
    private final ThreadLocal<int[]> probe = new ThreadLocal<>();
    private volatile InApp inApp;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        process = param.isSystemServer() ? null : param.getProcessName();
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (installed || process == null || !Policy.matchesDevice() || !param.isFirstPackage()
                || !process.equals(param.getPackageName())) return;
        installed = true;
        try {
            if (!Policy.UI.equals(process)) {
                if (Policy.LAUNCHER.equals(process)) {
                    // Optional manual scope. The launcher's own depth blur is the
                    // return-to-home flash; the wallpaper zoom stays stock.
                    watchPolicy();
                    LauncherBlur.install(this, param.getClassLoader());
                    log(Log.INFO, TAG, "Launcher blur hook registered");
                    return;
                }
                ApplicationInfo info = param.getApplicationInfo();
                if (info == null || (info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                        || info.uid % 100000 < 10000 || process.equals("local.pma120.colorback")
                        || process.equals("com.android.launcher") || process.equals("com.android.settings")) return;
                watchPolicy();
                if (!snapshot.allowsPage(process)) return;
                inApp = new InApp(this, process, param.getClassLoader());
                inApp.install();
                log(Log.INFO, TAG, "In-app progress observer registered");
                return;
            }
            watchPolicy();
            SystemArrow.install(this, param.getClassLoader());
            Direction direction = new Direction(this, param.getClassLoader());
            direction.install();
            log(Log.INFO, TAG, "SystemUI: directional page transitions registered");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
            warn(e);
        }
    }

    Policy policy() { return snapshot; }

    private void watchPolicy() {
        prefs = getRemotePreferences(Policy.GROUP);
        prefs.registerOnSharedPreferenceChangeListener(update);
        reload(prefs);
    }

    private void reload(SharedPreferences p) {
        try {
            snapshot = Policy.from(p);
        } catch (RuntimeException e) {
            snapshot = Policy.OFF;
            warn(e);
        }
        if (process == null || Policy.UI.equals(process) || InApp.WECHAT.equals(process)) trace.update(p);
        InApp local = inApp;
        if (local != null) local.refresh();
    }

    void warn(Throwable error) {
        if (failed.compareAndSet(false, true)) {
            log(Log.WARN, TAG, "Skipped extension: " + error.getClass().getSimpleName());
        }
    }

    @Override public void onSystemServerStarting(SystemServerStartingParam param) {
        if (!Policy.matchesDevice()) return;
        try {
            Class<?> reader = Class.forName(READER, false, param.getClassLoader());
            Method config = reader.getDeclaredMethod("getGlobalPredictiveBackConfig",
                    String.class, ComponentName.class, Bundle.class);
            Field feature = reader.getDeclaredField("mPredictBackFeatureEnabled");
            if (config.getReturnType() != void.class || Modifier.isStatic(config.getModifiers())
                    || feature.getType() != boolean.class || Modifier.isStatic(feature.getModifiers())) {
                log(Log.WARN, TAG, "Unknown ROM signature; leaving defaults intact");
                return;
            }
            feature.setAccessible(true);
            watchPolicy();
            hook(config).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed(); // exactly once; never consume a framework exception
                try {
                    Policy policy = snapshot;
                    if (policy.enabled && chain.getArg(1) == null && feature.getBoolean(chain.getThisObject())
                            && policy.extend((String) chain.getArg(0), (Bundle) chain.getArg(2))
                            && first.compareAndSet(true, false)) {
                        log(Log.INFO, TAG, "First native back configuration supplied");
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    warn(e);
                }
                return result;
            });
            log(Log.INFO, TAG, "PMA120: system configuration hook registered");
            extendPageTypes(reader, feature);
            firstSwipe(param.getClassLoader(), reader, feature);
            HomeDim.install(this, param.getClassLoader());
            log(Log.INFO, TAG, "Launcher dim blur hook registered");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
            warn(e);
        }
    }

    private void firstSwipe(ClassLoader loader, Class<?> reader, Field feature) throws ReflectiveOperationException {
        Class<?> controller = Class.forName("com.android.server.wm.OplusPredictiveBackAnimController", false, loader);
        Method delay = controller.getDeclaredMethod("checkForPredictiveDelayTime", Bundle.class, int.class, String.class);
        Method singleton = reader.getDeclaredMethod("getInstance");
        Field setting = reader.getDeclaredField("mSettingsPredictBackEnabled");
        if (delay.getReturnType() != int.class || Modifier.isStatic(delay.getModifiers())
                || !Modifier.isStatic(singleton.getModifiers()) || singleton.getReturnType() != reader
                || setting.getType() != boolean.class || Modifier.isStatic(setting.getModifiers())) return;
        singleton.setAccessible(true);
        setting.setAccessible(true);
        AtomicBoolean noted = new AtomicBoolean();
        hook(delay).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object original = chain.proceed();
            try {
                if (!(original instanceof Integer value) || value != 1 || (int) chain.getArg(1) != 1) return original;
                Bundle config = (Bundle) chain.getArg(0);
                String component = (String)chain.getArg(2);
                if (!snapshot.immediateHome(config, 1, component, value)) return original;
                Object source = singleton.invoke(null);
                if (source == null || !feature.getBoolean(source) || !setting.getBoolean(source)) return original;
                if (noted.compareAndSet(false, true)) log(Log.INFO, TAG, "First swipe: default home delay cleared");
                // Zero is the OEM's no-delay branch. Never forge a navigation result or issue back.
                mark(Trace.TIMING);
                return 0;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
                warn(e);
                return original;
            }
        });
        for (Method method : controller.getDeclaredMethods()) {
            if (!method.getName().equals("shouldInterceptPredictiveBackAnimation")) continue;
            try { deoptimize(method); } catch (RuntimeException | XposedFrameworkError ignored) { }
        }
        log(Log.INFO, TAG, "First swipe: home timing hook registered");
        observeHomeCheck(controller, loader);
    }

    private void mark(int code) {
        if (!trace.active()) return;
        int[] active = probe.get();
        if (active != null) active[0] = code;
    }

    /** Only observe the ROM decision during the timed self-test. Never replace an interception result. */
    private void observeHomeCheck(Class<?> controller, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> window = Class.forName("com.android.server.wm.WindowState", false, loader);
        Class<?> callback = Class.forName("android.window.OnBackInvokedCallbackInfo", false, loader);
        Method decision = controller.getDeclaredMethod("shouldInterceptPredictiveBackAnimation", window, callback, int.class);
        Field context = window.getDeclaredField("mContext");
        if (decision.getReturnType() != boolean.class || context.getType() != Context.class) return;
        context.setAccessible(true);
        hook(decision).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if (!trace.active() || (int)chain.getArg(2) != 1 || chain.getArg(0) == null || probe.get() != null)
                return chain.proceed();
            int[] status = {0};
            probe.set(status);
            Object answer;
            try { answer = chain.proceed(); } finally { probe.remove(); }
            try {
                int event = Boolean.TRUE.equals(answer) ? (status[0] == Trace.DEFERRED_CHAT ? Trace.DEFERRED_CHAT : Trace.HELD)
                        : (status[0] == Trace.TIMING ? Trace.TIMING : Trace.PASS);
                trace.emit((Context)context.get(chain.getArg(0)), event);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { }
            return answer;
        });
    }

    private void extendPageTypes(Class<?> reader, Field feature) throws ReflectiveOperationException {
        Method check = reader.getDeclaredMethod("isBackAnimTypeUnsupported", String.class, int.class);
        Field setting = reader.getDeclaredField("mSettingsPredictBackEnabled");
        if (check.getReturnType() != boolean.class || Modifier.isStatic(check.getModifiers())
                || setting.getType() != boolean.class || Modifier.isStatic(setting.getModifiers())) return;
        setting.setAccessible(true);
        hook(check).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object original = chain.proceed();
            // This method only checks the OEM package's backType bitmask. Other
            // gates (IME, page opt-outs, keyguard and app callbacks) stay intact.
            if (Boolean.TRUE.equals(original) && snapshot.extendType((String) chain.getArg(0),
                    (Integer) chain.getArg(1)) && feature.getBoolean(chain.getThisObject())
                    && setting.getBoolean(chain.getThisObject())) return false;
            return original;
        });
        log(Log.INFO, TAG, "Cross-activity and cross-task type check registered");
    }
}
