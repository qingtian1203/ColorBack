package local.pma120.colorback;

import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** No framework or app UI references: this class also runs inside system_server. */
final class Policy {
    static final String GROUP = "colorback_v1", ON = "enabled", EXCLUDE = "excluded";
    static final String UI = "com.android.systemui", HOME = "return_home", HINT = "hint_arrow";
    static final String LAUNCHER = "com.android.launcher";
    static final String SWITCH = "isSettingEnableForPredictiveAnimation";
    static final String CONFIG = "app_config";
    static final Policy OFF = new Policy(false, Collections.emptySet());
    final boolean enabled;
    final boolean home;
    final boolean arrow;
    final Set<String> excluded;

    Policy(boolean on, Set<String> packages) {
        this(on, packages, true, true);
    }

    Policy(boolean on, Set<String> packages, boolean returnHome, boolean showArrow) {
        enabled = on;
        home = returnHome;
        arrow = showArrow;
        excluded = Collections.unmodifiableSet(new HashSet<>(packages));
    }

    static boolean matchesDevice() {
        return Build.VERSION.SDK_INT == 37 && "OPPO".equalsIgnoreCase(Build.MANUFACTURER)
                && "PMA120".equalsIgnoreCase(Build.MODEL);
    }

    static Policy from(SharedPreferences prefs) {
        return new Policy(prefs.getBoolean(ON, true),
                prefs.getStringSet(EXCLUDE, Collections.emptySet()), prefs.getBoolean(HOME, true),
                prefs.getBoolean(HINT, true));
    }

    boolean allowsPage(String pkg) {
        return enabled && pkg != null && !pkg.isEmpty() && !excluded.contains(pkg)
                && !pkg.equals("android") && !pkg.equals(UI) && !pkg.equals("com.android.launcher");
    }

    boolean extendType(String pkg, int type) {
        // BackNavigationInfo: CROSS_ACTIVITY = 2, CROSS_TASK = 3. Never reclassify
        // a dialog, return-to-home, callback, or an application-owned router.
        return (type == 2 || type == 3) && allowsPage(pkg);
    }

    /** The ROM delays the first predictive animation by default (1). The user opts into
     * first-swipe feedback globally, so only genuine opt-outs keep the delay. */
    boolean immediateHome(Bundle config, int type, String component, int delay) {
        if (!enabled || !home || type != 1 || delay != 1) return false;
        if (config != null) {
            if (config.getBoolean("isDisableAnim", false)) return false;
            String pkg = config.getString("packageName");
            if (pkg != null && !pkg.isEmpty() && excluded.contains(pkg)) return false;
        }
        return true;
    }

    /** Called once per process bind, after the ROM has filled the outgoing bundle.
     * The third-party setting is deliberately absent for system/OPlus processes.
     * Never mutate the ROM's nested bundle or replace an explicit compatibility rule.
     */
    boolean extend(String pkg, Bundle out) {
        if (!allowsPage(pkg) || out == null || !out.getBoolean(SWITCH, false)
                || pkg.equals("com.android.settings")) return false;

        Bundle prior = out.getBundle(CONFIG);
        if (prior == null && out.containsKey(CONFIG)) return false;
        Bundle app;
        if (prior != null) {
            if (!pkg.equals(prior.getString("packageName")) || prior.getBoolean("systemApp", false)
                    || prior.getBoolean("isSystemApp", false) || prior.getBoolean("isDisableAnim", false))
                return false;
            int enabledFlag = prior.getInt("enable", -1);
            int mode = prior.getInt("whitelist_enforce", -1);
            if ((mode != -1 && mode != 1) || (enabledFlag != -1 && enabledFlag != 1)
                    || (mode == 1 && enabledFlag == 1)) return false;
            app = new Bundle(prior);
        } else {
            app = new Bundle();
            app.putString("packageName", pkg);
            app.putBoolean("systemApp", false);
            app.putInt("enable_onbackpressed", -1);
        }
        // Keep the app's isOverride and all explicit page configuration intact.
        app.putInt("enable", 1);
        app.putInt("whitelist_enforce", 1);
        out.putBundle(CONFIG, app);
        return true;
    }
}
