package local.pma120.colorback;

import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** No framework or app UI references: this class also runs inside system_server. */
final class Policy {
    static final String GROUP = "colorback_v1", ON = "enabled", EXCLUDE = "excluded";
    static final String UI = "com.android.systemui", MORE = "more_pages", HOME = "return_home";
    static final String SWITCH = "isSettingEnableForPredictiveAnimation";
    static final String CONFIG = "app_config";
    static final Policy OFF = new Policy(false, Collections.emptySet());
    final boolean enabled;
    final boolean more;
    final boolean home;
    final Set<String> excluded;

    Policy(boolean on, Set<String> packages) {
        this(on, packages, true, true);
    }

    Policy(boolean on, Set<String> packages, boolean extendPageTypes) {
        this(on, packages, extendPageTypes, true);
    }

    Policy(boolean on, Set<String> packages, boolean extendPageTypes, boolean returnHome) {
        enabled = on;
        more = extendPageTypes;
        home = returnHome;
        excluded = Collections.unmodifiableSet(new HashSet<>(packages));
    }

    static boolean matchesDevice() {
        return Build.VERSION.SDK_INT == 37 && "OPPO".equalsIgnoreCase(Build.MANUFACTURER)
                && "PMA120".equalsIgnoreCase(Build.MODEL);
    }

    static Policy from(SharedPreferences prefs) {
        return new Policy(prefs.getBoolean(ON, true),
                prefs.getStringSet(EXCLUDE, Collections.emptySet()), prefs.getBoolean(MORE, true),
                prefs.getBoolean(HOME, true));
    }

    boolean allowsPage(String pkg) {
        return enabled && pkg != null && !pkg.isEmpty() && !excluded.contains(pkg)
                && !pkg.equals("android") && !pkg.equals(UI) && !pkg.equals("com.android.launcher");
    }

    boolean extendType(String pkg, int type) {
        // BackNavigationInfo: CROSS_ACTIVITY = 2, CROSS_TASK = 3. Never reclassify
        // a dialog, return-to-home, callback, or an application-owned router.
        return more && (type == 2 || type == 3) && allowsPage(pkg);
    }

    /** Only the ROM's implicit 1 (first-swipe deferral), not a package/page-specific value.
     * At this point the system has selected HOME, but has not prepared a transition yet. */
    boolean immediateHome(Bundle config, int type, String component, int delay) {
        if (!enabled || !home || !excluded.isEmpty() || type != 1 || delay != 1
                || config == null || component == null || config.containsKey("delay_time")
                || !config.getBoolean("isOverride", false) || config.getBoolean("isDisableAnim", false)
                || config.getBoolean("systemApp", false) || config.getBoolean("isSystemApp", false)
                || config.getInt("whitelist_enforce", -1) != 1 || config.getInt("enable", -1) != 1) return false;
        String pkg = config.getString("packageName");
        if (!allowsPage(pkg) || pkg.equals("com.android.settings") || !component.startsWith(pkg + "/")
                || component.length() <= pkg.length() + 1) return false;
        // This activity also hosts embedded pages; their default back must not preview the desktop.
        if (pkg.equals("com.tencent.mm") && (component.endsWith("/.ui.LauncherUI")
                || component.endsWith("/com.tencent.mm.ui.LauncherUI"))) return false;
        if (config.containsKey("activity_config")) {
            java.util.ArrayList<Bundle> pages = config.getParcelableArrayList("activity_config", Bundle.class);
            if (pages == null) return false;
            for (Bundle page : pages) {
                if (page == null || page.getString("cmp_name") == null
                        || component.equals(page.getString("cmp_name"))) return false;
            }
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
