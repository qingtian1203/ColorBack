package local.pma120.colorback;

import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import com.android.server.wm.OplusGlobalPredictiveBackAppReader;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.*;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.lang.reflect.Method;
import java.util.Set;

public final class Check {
    private static final String PKG = "example.reader";
    private static final String KEY = "isSettingEnableForPredictiveAnimation";
    private static final String CFG = "app_config";
    private static final OplusGlobalPredictiveBackAppReader rom = OplusGlobalPredictiveBackAppReader.getInstance();
    private static Hooker hooker, typeHook, timingHook, probeHook, dimHook;
    private static boolean home = true;
    private static SharedPreferences.OnSharedPreferenceChangeListener listener;
    private static int checks, calls;
    private static boolean enabled = true;
    private static Set<String> exclude = Set.of();

    private static void expect(boolean ok) {
        if (!ok) throw new AssertionError("check " + (checks+1));
        checks++;
    }

    private static <T> T proxy(Class<T> c, InvocationHandler handler) {
        return c.cast(Proxy.newProxyInstance(Check.class.getClassLoader(), new Class[]{c}, handler));
    }

    private static Bundle call(String pkg, Boolean toggle, Bundle prior, boolean throwOriginal) throws Throwable {
        Bundle out = new Bundle();
        int before = calls;
        Chain chain = proxy(Chain.class, (obj, m, a) -> switch (m.getName()) {
            case "proceed" -> {
                calls++;
                if (throwOriginal) throw new IllegalStateException("original");
                if (toggle != null) out.putBoolean(KEY, toggle);
                if (prior != null) out.putBundle(CFG, prior);
                out.putString("other", "intact");
                yield null;
            }
            case "getArg" -> new Object[]{pkg, null, out}[(int)a[0]];
            case "getThisObject" -> rom;
            default -> throw new AssertionError(m);
        });
        try { expect(hooker.intercept(chain) == null); }
        finally { expect(calls == before + 1); }
        expect("intact".equals(out.getString("other")));
        return out.getBundle(CFG);
    }

    private static boolean unsupported(int type, boolean original) throws Throwable {
        int[] count = {0};
        Chain chain = proxy(Chain.class, (o,m,a) -> switch (m.getName()) {
            case "proceed" -> { count[0]++; yield original; }
            case "getArg" -> (int)a[0] == 0 ? PKG : type;
            case "getThisObject" -> rom;
            default -> throw new AssertionError(m);
        });
        boolean result = (Boolean) typeHook.intercept(chain);
        expect(count[0] == 1);
        return result;
    }

    private static int delay(Bundle b, int type, String name, int original) throws Throwable {
        int[] count = {0};
        Chain chain = proxy(Chain.class,(o,m,a)-> switch(m.getName()) {
            case "proceed" -> {count[0]++; yield original;}
            case "getArg" -> new Object[]{b,type,name}[(int)a[0]];
            default -> throw new AssertionError(m);
        });
        int result = (int)timingHook.intercept(chain);
        expect(count[0]==1);
        return result;
    }

    private static void probeChecks(Bundle b, String name, int type, int expected) throws Throwable {
        var window = new com.android.server.wm.WindowState();
        int[] count={0};
        Chain chain=proxy(Chain.class,(o,m,a)->switch(m.getName()) {
            case "getArg" -> (int)a[0] == 0 ? window : type;
            case "proceed" -> { count[0]++; yield delay(b,type,name,1)!=0; }
            default -> throw new AssertionError(m);
        });
        Object result=probeHook.intercept(chain);
        expect(result.equals(expected!=Trace.TIMING) && count[0]==1);
        android.os.Handler.advance(0);
        expect(expected==0 ? window.mContext.events.isEmpty() : window.mContext.events.size()==1 && window.mContext.events.get(0).code==expected);
    }

    private static void timingChecks(SharedPreferences prefs, Bundle created) throws Throwable {
        String name=PKG+"/.Main";
        Bundle b=new Bundle(created);
        expect(delay(b,1,name,1)==0);
        probeChecks(b,name,1,Trace.TIMING);
        probeChecks(b,name,4,0);
        for(int t : new int[]{0,2,3,4,100}) expect(delay(b,t,name,1)==1);
        for(int old : new int[]{-1,0,2,1000}) expect(delay(b,1,name,old)==old);
        Bundle block=new Bundle(b); block.putBoolean("isDisableAnim",true); expect(delay(block,1,name,1)==1);
        expect(delay(b,1,"unknown/.Main",1)==0);
        Bundle wx=new Bundle(b); wx.putString("packageName","com.tencent.mm");
        expect(delay(wx,1,"com.tencent.mm/.ui.LauncherUI",1)==0);
        probeChecks(wx,"com.tencent.mm/.ui.LauncherUI",1,Trace.TIMING);
        home=false; listener.onSharedPreferenceChanged(prefs,Policy.HOME); expect(delay(b,1,name,1)==1);
        home=true; listener.onSharedPreferenceChanged(prefs,Policy.HOME);
        rom.setSetting(false); expect(delay(b,1,name,1)==1); rom.setSetting(true);
        rom.setFeature(false); expect(delay(b,1,name,1)==1); rom.setFeature(true);
        exclude=Set.of(PKG); listener.onSharedPreferenceChanged(prefs, Policy.EXCLUDE); expect(delay(b,1,name,1)==1);
        exclude=Set.of(); listener.onSharedPreferenceChanged(prefs, Policy.EXCLUDE); expect(delay(b,1,name,1)==0);
    }

    private static void callDim(com.android.server.wm.Dimmer dimmer, com.android.server.wm.WindowState win,
            float alpha, int blur, long color) throws Throwable {
        Object[] args = {win, alpha, blur, color};
        int[] count = {0};
        Chain chain = proxy(Chain.class,(o,m,a)->switch(m.getName()) {
            case "getArg" -> args[(int)a[0]];
            case "getThisObject" -> dimmer;
            case "proceed" -> {
                count[0]++;
                Object[] given = a == null ? args : (Object[])a[0];
                dimmer.adjustAppearance((com.android.server.wm.WindowState)given[0], (float)given[1],
                        (int)given[2], (long)given[3]);
                yield null;
            }
            default -> throw new AssertionError(m);
        });
        try { expect(dimHook.intercept(chain) == null); }
        finally { expect(count[0] == 1); }
    }

    private static void dimChecks(SharedPreferences prefs) throws Throwable {
        var dimmer = new com.android.server.wm.Dimmer();
        var win = new com.android.server.wm.WindowState();
        win.owningPackage = Policy.LAUNCHER;
        callDim(dimmer, win, 0.4f, 300, 123L);
        expect(dimmer.lastBlur == 0 && dimmer.calls == 1);
        win.owningPackage = "example.reader";
        callDim(dimmer, win, 0.4f, 300, 123L);
        expect(dimmer.lastBlur == 300 && dimmer.calls == 2);
        win.owningPackage = Policy.LAUNCHER;
        home = false; listener.onSharedPreferenceChanged(prefs, Policy.HOME);
        callDim(dimmer, win, 0.4f, 300, 123L);
        expect(dimmer.lastBlur == 300 && dimmer.calls == 3);
        home = true; listener.onSharedPreferenceChanged(prefs, Policy.HOME);
        enabled = false; listener.onSharedPreferenceChanged(prefs, Policy.ON);
        callDim(dimmer, win, 0.4f, 300, 123L);
        expect(dimmer.lastBlur == 300 && dimmer.calls == 4);
        enabled = true; listener.onSharedPreferenceChanged(prefs, Policy.ON);
        callDim(dimmer, win, 0.4f, 0, 123L);
        expect(dimmer.lastBlur == 0 && dimmer.calls == 5);
    }

    public static void main(String[] args) throws Throwable {
        SharedPreferences prefs = proxy(SharedPreferences.class, (obj,m,a) -> switch (m.getName()) {
            case "getBoolean" -> Policy.HOME.equals(a[0]) ? home : enabled;
            case "getString" -> TraceCheck.session();
            case "getStringSet" -> exclude;
            case "registerOnSharedPreferenceChangeListener" -> {
                listener = (SharedPreferences.OnSharedPreferenceChangeListener)a[0]; yield null;
            }
            default -> throw new AssertionError(m);
        });
        Method[] target = {null};
        HookBuilder builder = proxy(HookBuilder.class, (obj,m,a) -> switch (m.getName()) {
            case "setExceptionMode" -> { expect(a[0] == ExceptionMode.PROTECTIVE); yield obj; }
            case "intercept" -> {
                switch (target[0].getName()) {
                    case "getGlobalPredictiveBackConfig" -> hooker = (Hooker)a[0];
                    case "isBackAnimTypeUnsupported" -> typeHook = (Hooker)a[0];
                    case "checkForPredictiveDelayTime" -> timingHook = (Hooker)a[0];
                    case "shouldInterceptPredictiveBackAnimation" -> probeHook = (Hooker)a[0];
                    case "adjustAppearance" -> dimHook = (Hooker)a[0];
                    default -> throw new AssertionError(target[0]);
                }
                yield null;
            }
            default -> throw new AssertionError(m);
        });
        XposedInterface fw = proxy(XposedInterface.class, (obj,m,a) -> switch (m.getName()) {
            case "getRemotePreferences" -> prefs;
            case "hook" -> {
                target[0] = (Method)a[0]; yield builder;
            }
            case "log" -> null;
            case "deoptimize" -> true;
            default -> throw new AssertionError(m);
        });
        Entry e = new Entry();
        e.attachFramework(fw, () -> {}); // Test harness plays the role of the framework.
        Build.MODEL = "unsupported";
        e.onSystemServerStarting(Check.class::getClassLoader);
        expect(hooker == null);
        Build.MODEL = "PMA120";
        Build.VERSION.SDK_INT = 38;
        expect(!Policy.matchesDevice());
        Build.VERSION.SDK_INT = 37;
        e.onSystemServerStarting(Check.class::getClassLoader);
        expect(hooker != null && listener != null && typeHook != null && timingHook != null && probeHook != null && dimHook != null);
        for (int t : new int[]{-1,0,1,2,3,4,5,42}) {
            expect(unsupported(t, true) == (t != 2 && t != 3));
            expect(!unsupported(t, false));
        }
        rom.setSetting(false); expect(unsupported(3, true)); rom.setSetting(true);
        expect(call(PKG, null, null, false) == null);
        expect(call(PKG, false, null, false) == null);
        expect(call("com.android.systemui", true, null, false) == null);
        expect(call(null, true, null, false) == null);
        Bundle created = call(PKG, true, null, false);
        expect(timingHook != null); timingChecks(prefs,created);
        dimChecks(prefs);
        expect(PKG.equals(created.getString("packageName")));
        expect(created.getInt("enable", -1) == 1 && created.getInt("whitelist_enforce", -1) == 1);
        expect(call(PKG, true, created, false) == created);
        expect(call("com.android.chrome", true, null, false) != null);
        Bundle original = new Bundle();
        original.putString("packageName", PKG);
        original.putInt("enable", 1);
        original.putInt("whitelist_enforce", -1);
        original.putInt("enable_onbackpressed", 0);
        Bundle activities = new Bundle();
        original.putBundle("activity_config", activities);
        Bundle upgraded = call(PKG, true, original, false);
        expect(upgraded != original && upgraded.getInt("whitelist_enforce", -1) == 1);
        expect(upgraded.getBundle("activity_config") == activities);
        expect(upgraded.getInt("enable_onbackpressed", -1) == 0);
        expect(original.getInt("whitelist_enforce", 0) == -1);
        expect(call("example.other", true, original, false) == original);
        for (String key : new String[]{"systemApp", "isSystemApp", "isDisableAnim"}) {
            Bundle block = new Bundle(original); block.putBoolean(key, true);
            expect(call(PKG, true, block, false) == block);
        }
        for (String key : new String[]{"enable", "whitelist_enforce"}) {
            Bundle block = new Bundle(original); block.putInt(key, 0);
            expect(call(PKG, true, block, false) == block);
        }
        enabled = false; listener.onSharedPreferenceChanged(prefs, Policy.ON);
        expect(unsupported(2, true));
        expect(call(PKG, true, null, false) == null);
        enabled = true; exclude = Set.of(PKG); listener.onSharedPreferenceChanged(prefs, Policy.EXCLUDE);
        expect(unsupported(3, true));
        expect(call(PKG, true, null, false) == null);
        expect(call("example.second", true, null, false) != null);
        rom.setFeature(false);
        exclude = Set.of(); listener.onSharedPreferenceChanged(prefs, Policy.EXCLUDE);
        expect(unsupported(2, true));
        expect(call("example.second", true, null, false) == null);
        try { call(PKG, true, null, true); throw new AssertionError("original exception lost"); }
        catch (IllegalStateException originalError) { expect(originalError.getMessage().equals("original")); }
        System.out.println(checks + " assertions passed, " + calls + " simulated process binds");
    }
}
