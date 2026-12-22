package local.pma120.colorback;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import android.view.*;
import android.window.*;
import android.window.WindowOnBackInvokedDispatcher.OnBackInvokedCallbackWrapper;
import com.tencent.mm.ui.LauncherUI;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.*;
import io.github.libxposed.api.XposedModuleInterface.*;
import java.lang.reflect.*;
import java.util.*;

/** JVM test: framework callbacks are deliberately independent from the simulated View tree. */
public final class InAppCheck {
    static int checks;
    static void ok(boolean b) { if (!b) throw new AssertionError("check " + (checks+1)); checks++; }
    static <T> T proxy(Class<T> type, InvocationHandler fn) {
        return type.cast(Proxy.newProxyInstance(InAppCheck.class.getClassLoader(),new Class[]{type},fn));
    }
    static boolean matches(Method m, Object... args) {
        if (m.getParameterCount() != args.length) return false;
        Class<?>[] types = m.getParameterTypes();
        for (int i = 0; i < types.length; i++) {
            Class<?> t = types[i];
            if (args[i] == null) { if (t.isPrimitive()) return false; continue; }
            Class<?> boxed = t == int.class ? Integer.class : t == float.class ? Float.class
                    : t == long.class ? Long.class : t == boolean.class ? Boolean.class
                    : t == double.class ? Double.class : t;
            if (!boxed.isInstance(args[i])) return false;
        }
        return true;
    }
    final Map<Method,Hooker> hooks = new HashMap<>();
    final List<String> logs = new ArrayList<>();
    boolean arrowOn = true, enabled = true, home = true;
    Set<String> exclusions = Set.of();
    SharedPreferences.OnSharedPreferenceChangeListener changed;
    final SharedPreferences prefs = proxy(SharedPreferences.class,(o,m,a)->switch(m.getName()) {
        case "getString" -> TraceCheck.session();
        case "getBoolean" -> Policy.HINT.equals(a[0]) ? arrowOn : Policy.HOME.equals(a[0]) ? home : enabled;
        case "getStringSet" -> exclusions;
        case "registerOnSharedPreferenceChangeListener" -> { changed=(SharedPreferences.OnSharedPreferenceChangeListener)a[0]; yield null; }
        default -> throw new AssertionError(m);
    });
    void load(String pkg, String process, int flags) {
        load(pkg, process, flags, InAppCheck.class.getClassLoader());
    }
    void load(String pkg, String process, int flags, ClassLoader loader) {
        ApplicationInfo info = new ApplicationInfo(); info.flags=flags;
        XposedInterface fw = proxy(XposedInterface.class,(o,m,a)->switch(m.getName()) {
            case "getRemotePreferences" -> prefs;
            case "hook" -> {
                Method method = (Method)a[0]; method.setAccessible(true);
                yield proxy(HookBuilder.class,(b,k,p)->switch(k.getName()) {
                    case "setExceptionMode" -> { ok(p[0] == ExceptionMode.PROTECTIVE); yield b; }
                    case "intercept" -> { ok(hooks.put(method,(Hooker)p[0]) == null); yield null; }
                    default -> throw new AssertionError(k);
                });
            }
            case "log" -> { logs.add((String)a[2]); yield null; }
            default -> throw new AssertionError(m);
        });
        Entry e = new Entry(); e.attachFramework(fw,()->{});
        e.onModuleLoaded(proxy(ModuleLoadedParam.class,(o,m,a)->switch(m.getName()) {
            case "isSystemServer" -> false;
            case "getProcessName" -> process;
            default -> throw new AssertionError(m);
        }));
        PackageReadyParam ready = proxy(PackageReadyParam.class,(o,m,a)->switch(m.getName()) {
            case "isFirstPackage" -> true;
            case "getPackageName" -> pkg;
            case "getApplicationInfo" -> info;
            case "getClassLoader" -> loader;
            default -> throw new AssertionError(m);
        });
        e.onPackageReady(ready); e.onPackageReady(ready);
    }
    void emit(Object receiver, String name, Object... args) throws Throwable {
        Method target = hooks.keySet().stream().filter(m -> m.getName().equals(name) && m.getDeclaringClass().isInstance(receiver)).findFirst().orElseThrow();
        int[] count = {0};
        Chain chain = proxy(Chain.class,(o,m,a)->switch(m.getName()) {
            case "getArg" -> args[(Integer)a[0]];
            case "getThisObject" -> receiver;
            case "proceed" -> { count[0]++; yield target.invoke(receiver,args); }
            default -> throw new AssertionError(m);
        });
        hooks.get(target).intercept(chain);
        ok(count[0] == 1);
        Handler.advance(0);
    }
    Object invoke(Object receiver, String name, boolean expectCall, Object... args) throws Throwable {
        Method target = hooks.keySet().stream()
                .filter(m -> m.getName().equals(name) && matches(m, args))
                .filter(m -> Modifier.isStatic(m.getModifiers()) || m.getDeclaringClass().isInstance(receiver))
                .findFirst().orElseThrow();
        int[] count = {0};
        Chain chain = proxy(Chain.class,(o,m,a)->switch(m.getName()) {
            case "getArg" -> args[(Integer)a[0]];
            case "getThisObject" -> receiver;
            case "proceed" -> { count[0]++; yield target.invoke(Modifier.isStatic(target.getModifiers()) ? null : receiver, args); }
            default -> throw new AssertionError(m);
        });
        Object result = hooks.get(target).intercept(chain);
        ok(count[0] == (expectCall ? 1 : 0));
        Handler.advance(0);
        return result;
    }
    void exerciseLauncherIcons() throws Throwable {
        var controller = new com.android.launcher3.QuickstepTransitionManager().getBackAnimationController();
        var icon = new com.android.launcher3.anim.iconsurfacemanager.api.IconSurfaceVisibilityCoordinator();
        var launcher = new com.android.launcher3.Launcher();
        var bubble = new com.android.launcher3.OplusBubbleTextView();
        var other = new com.android.launcher3.OplusBubbleTextView();

        // Swipe up creates an icon surface and hides the original without entering back.
        invoke(icon, "hideIcon", true, 5, launcher, false);
        invoke(icon, "hideIcon", true, 5, launcher, true);
        invoke(bubble, "setIconVisibleForFIView", true, false);
        invoke(bubble, "setIconVisibleForFIView", true, true);
        ok(icon.hideCalls == 2 && bubble.hideCalls == 1 && bubble.showCalls == 1);

        // The controller may resolve its target *inside* v(false). Don't skip that work.
        controller.action = visible -> {
            if (visible) {
                invoke(bubble, "setIconVisibleForFIView", true, true);
                controller.R = -1; // the OEM releases its record on cancel/finish
            } else {
                controller.L = bubble;
                controller.R = 5;
                invoke(icon, "hideIcon", false, 5, launcher, true);
                invoke(icon, "hideIcon", true, 6, launcher, true);
                invoke(icon, "hideIcon", true, 5, launcher, false);
                controller.R = -1; // legacy direct-view path
                invoke(bubble, "setIconVisibleForFIView", false, false);
                invoke(other, "setIconVisibleForFIView", true, false);
                invoke(bubble, "setIconVisibleForFIView", true, true);
            }
        };
        invoke(controller, "v", true, false);
        ok(icon.hideCalls == 4 && bubble.hideCalls == 1 && other.hideCalls == 1);
        // Another bottom swipe can begin before the back gesture's restore callback.
        invoke(bubble, "setIconVisibleForFIView", true, false);
        invoke(controller, "v", true, true);
        ok(bubble.hideCalls == 2 && bubble.showCalls == 3 && controller.R == -1);

        // A reentrant restore must suspend, then restore, the outer guard.
        controller.action = visible -> {
            if (visible) {
                invoke(bubble, "setIconVisibleForFIView", true, false);
            } else {
                invoke(controller, "v", true, true);
                invoke(bubble, "setIconVisibleForFIView", false, false);
            }
        };
        invoke(controller, "v", true, false);
        ok(bubble.hideCalls == 3);

        controller.action = visible -> { throw new IllegalStateException("interrupted"); };
        try { invoke(controller, "v", true, false); throw new AssertionError("lost exception"); }
        catch (InvocationTargetException e) { ok(e.getCause() instanceof IllegalStateException); }
        invoke(bubble, "setIconVisibleForFIView", true, false);

        controller.action = visible -> {
            controller.R = 5;
            invoke(icon, "hideIcon", true, 5, launcher, true);
            invoke(bubble, "setIconVisibleForFIView", true, false);
        };
        home = false; changed.onSharedPreferenceChanged(prefs, Policy.HOME);
        invoke(controller, "v", true, false);
        home = true; exclusions = Set.of("other.app"); changed.onSharedPreferenceChanged(prefs, Policy.EXCLUDE);
        invoke(controller, "v", true, false);
        exclusions = Set.of(); enabled = false; changed.onSharedPreferenceChanged(prefs, Policy.ON);
        invoke(controller, "v", true, false);
        enabled = true; changed.onSharedPreferenceChanged(prefs, Policy.ON);
        ok(icon.hideCalls == 7 && bubble.hideCalls == 7);
    }
    void exerciseFolderMotion() throws Throwable {
        var layer = new com.android.launcher3.OplusDragLayer();
        var depth = new com.android.launcher3.uioverrides.states.OplusDepthController();
        var scrim = new com.android.launcher3.views.WorkSpaceScrimView();
        var tx = new android.view.SurfaceControl.Transaction();
        var sc = new android.view.SurfaceControl();
        var param = new com.oplus.graphics.OplusBlurParam();
        // animateOpen resets icon blur before the drag layer builds the animation.
        invoke(depth, "setIconBlurWithoutAnim", true, 0f, false);
        invoke(scrim, "setIconBlur", true, 0f, false);
        layer.prepare = () -> {
            ok((float)invoke(depth, "getCurrentBlur", true) == depth.blur);
            ok((float)invoke(depth, "getCurrentIconBlur", true) == depth.iconBlur);
            invoke(depth, "setBlurWithoutAnim", true, 0.45f, true);
        };
        var opening = layer.next = new android.animation.Animator();
        invoke(layer, "showGaussianBlurViewForFolder", true);
        // Later frames carry mirror scale in the vendor blur transaction.
        ok(Boolean.TRUE.equals(invoke(depth, "setBlur", true, 0.75f, true)));
        invoke(null, "setBackgroundBlurRadius", true, tx, sc, 135, param);
        invoke(null, "setBackgroundBlurRadius", true, tx, sc, 135);
        invoke(null, "setBackgroundBlurRadius", true, new View(), 135, param);
        ok(invoke(tx, "setBackgroundBlurRadius", true, sc, 135) == tx && sc.blur == 135);
        invoke(depth, "setIconBlurWithoutAnim", true, 0.5f, true);
        invoke(scrim, "setIconBlur", true, 0.5f, true);
        var closing = layer.next = new android.animation.Animator();
        invoke(layer, "hideGaussianBlurViewForFolder", true, true);
        opening.cancel(); // a late end from the old animation must not end the new one
        ok(Boolean.TRUE.equals(invoke(depth, "setBlur", true, 0.2f, true)));
        closing.end();
        ok(Boolean.FALSE.equals(invoke(depth, "setBlur", false, 0.2f, true)));
        invoke(null, "setBackgroundBlurRadius", false, tx, sc, 135, param);
        // Delayed zero-radius cleanup is safe even after the animation ends.
        invoke(depth, "setBlurWithoutAnim", true, 0f, true);
        invoke(depth, "setBlur", true, 0f, true);
        invoke(null, "setBackgroundBlurRadius", true, tx, sc, 0, param);
        ok(invoke(tx, "setBackgroundBlurRadius", true, sc, 0) == tx && sc.blur == 0);

        var interrupted = layer.next = new android.animation.Animator();
        invoke(layer, "showGaussianBlurViewForFolder", true);
        interrupted.cancel();
        invoke(scrim, "setIconBlur", false, 0.5f, true);
        layer.next = new android.animation.Animator() {
            @Override public void start() { super.start(); end(); }
        };
        invoke(layer, "showGaussianBlurViewForFolder", true);
        invoke(depth, "setBlur", false, 0.2f, true);
        invoke(layer, "hideGaussianBlurViewForFolder", true, false);
        ok((float)invoke(depth, "getCurrentBlur", false) == 0f);
        layer.prepare = () -> { throw new IllegalStateException("interrupted"); };
        try { invoke(layer, "showGaussianBlurViewForFolder", true); throw new AssertionError("lost exception"); }
        catch (InvocationTargetException e) { ok(e.getCause() instanceof IllegalStateException); }
        invoke(depth, "setBlur", false, 0.7f, true);
    }
    void exerciseAsyncIcons() throws Throwable {
        var launcher = new com.android.launcher3.Launcher();
        var loader = new com.android.launcher3.anim.iconsurfacemanager.loader.IconDrawableLoader();
        var fiv = new com.android.launcher3.views.OplusFloatingIconView();
        // Close and predictive returns are flagged to hide the original icon.
        loader.hideOriginal = true; fiv.hideOriginal = true;
        invoke(loader, "hideOriginalIcon", false, launcher, false);
        invoke(loader, "hideOriginalIcon", false, launcher, true);
        invoke(fiv, "hideOriginalIcon", false, new View());
        ok(loader.hideCalls == 0 && fiv.hideCalls == 0);
        // Swipe-up and app launch keep their own hides: the flag stays false.
        loader.hideOriginal = false; fiv.hideOriginal = false;
        invoke(loader, "hideOriginalIcon", true, launcher, false);
        invoke(fiv, "hideOriginalIcon", true, new View());
        ok(loader.hideCalls == 1 && fiv.hideCalls == 1);
        // Disabled switches fall back to stock hides even when flagged.
        loader.hideOriginal = true; fiv.hideOriginal = true;
        home = false; changed.onSharedPreferenceChanged(prefs, Policy.HOME);
        invoke(loader, "hideOriginalIcon", true, launcher, false);
        invoke(fiv, "hideOriginalIcon", true, new View());
        home = true; exclusions = Set.of("other.app"); changed.onSharedPreferenceChanged(prefs, Policy.EXCLUDE);
        invoke(loader, "hideOriginalIcon", true, launcher, false);
        invoke(fiv, "hideOriginalIcon", true, new View());
        exclusions = Set.of(); enabled = false; changed.onSharedPreferenceChanged(prefs, Policy.ON);
        invoke(loader, "hideOriginalIcon", true, launcher, false);
        invoke(fiv, "hideOriginalIcon", true, new View());
        enabled = true; changed.onSharedPreferenceChanged(prefs, Policy.ON);
        ok(loader.hideCalls == 4 && fiv.hideCalls == 4);
    }
    void exerciseUnknownFolder() throws Throwable {
        ClassLoader unknown = new ClassLoader(InAppCheck.class.getClassLoader()) {
            @Override public Class<?> loadClass(String name) throws ClassNotFoundException {
                if (name.equals("com.android.launcher3.OplusDragLayer")) throw new ClassNotFoundException(name);
                return super.loadClass(name);
            }
        };
        load(Policy.LAUNCHER, Policy.LAUNCHER, ApplicationInfo.FLAG_SYSTEM, unknown);
        var depth = new com.android.launcher3.uioverrides.states.OplusDepthController();
        ok(Boolean.TRUE.equals(invoke(depth, "setBlur", true, 0.8f, true)));
        ok((float)invoke(depth, "getCurrentBlur", true) == depth.blur);
        ok(!logs.contains("Launcher: wallpaper depth blur suppressed"));
        exerciseLauncherIcons();
    }
    void exerciseUnknownLauncher() throws Throwable {
        ClassLoader unknown = new ClassLoader(InAppCheck.class.getClassLoader()) {
            @Override public Class<?> loadClass(String name) throws ClassNotFoundException {
                if (name.equals("com.android.launcher3.QuickstepTransitionManager")) throw new ClassNotFoundException(name);
                return super.loadClass(name);
            }
        };
        load(Policy.LAUNCHER, Policy.LAUNCHER, ApplicationInfo.FLAG_SYSTEM, unknown);
        ok(hooks.size() == 14 && hooks.keySet().stream().noneMatch(m ->
                m.getName().equals("hideIcon") || m.getName().equals("setIconVisibleForFIView")));
        var depth = new com.android.launcher3.uioverrides.states.OplusDepthController();
        ok(Boolean.FALSE.equals(invoke(depth, "setBlur", false, 0.3f, false)));
    }
    void exerciseLauncher() throws Throwable {
        load(Policy.LAUNCHER, Policy.LAUNCHER, ApplicationInfo.FLAG_SYSTEM);
        exerciseLauncherIcons();
        exerciseFolderMotion();
        exerciseAsyncIcons();
        ok(hooks.size() == 17);
        var depth = new com.android.launcher3.uioverrides.states.OplusDepthController();
        ok(Boolean.FALSE.equals(invoke(depth, "setBlur", false, 0.3f, false)) && depth.blurCalls == 0);
        ok(invoke(depth, "setBlurWithoutAnim", false, 0.5f, true) == null && depth.instantCalls == 0);
        var scrim = new com.android.launcher3.views.WorkSpaceScrimView();
        invoke(scrim, "setIconBlur", false, 0.4f, true); ok(scrim.iconBlurCalls == 0);
        invoke(depth, "setIconBlurWithoutAnim", false, 0.4f, true); ok(depth.iconInstantCalls == 0);
        ok((float)invoke(depth, "getCurrentBlur", false) == 0f && (float)invoke(depth, "getCurrentIconBlur", false) == 0f);
        var tx = new android.view.SurfaceControl.Transaction();
        var sc = new android.view.SurfaceControl();
        var param = new com.oplus.graphics.OplusBlurParam();
        com.oplus.graphics.OplusBlurManager.calls = com.oplus.graphics.OplusBlurManager.viewCalls = 0;
        invoke(null, "setBackgroundBlurRadius", false, tx, sc, 80);
        invoke(null, "setBackgroundBlurRadius", false, tx, sc, 80, param);
        invoke(null, "setBackgroundBlurRadius", false, new android.view.View(), 80, param);
        ok(com.oplus.graphics.OplusBlurManager.calls == 0 && com.oplus.graphics.OplusBlurManager.viewCalls == 0);
        ok(invoke(tx, "setBackgroundBlurRadius", false, sc, 80) == tx && tx.blurChanges == 0 && sc.blur == 48);
        enabled = false; changed.onSharedPreferenceChanged(prefs, Policy.ON); Handler.advance(1);
        ok(Boolean.TRUE.equals(invoke(depth, "setBlur", true, 0.3f, false)) && depth.blurCalls == 1);
        invoke(depth, "setBlurWithoutAnim", true, 0.5f, true); ok(depth.instantCalls == 1);
        invoke(scrim, "setIconBlur", true, 0.4f, true); ok(scrim.iconBlurCalls == 1);
        invoke(depth, "setIconBlurWithoutAnim", true, 0.4f, true); ok(depth.iconInstantCalls == 1);
        ok((float)invoke(depth, "getCurrentBlur", true) == 0.4f && (float)invoke(depth, "getCurrentIconBlur", true) == 0.3f);
        invoke(null, "setBackgroundBlurRadius", true, tx, sc, 80);
        invoke(null, "setBackgroundBlurRadius", true, tx, sc, 80, param);
        invoke(null, "setBackgroundBlurRadius", true, new android.view.View(), 80, param);
        ok(com.oplus.graphics.OplusBlurManager.calls == 2 && com.oplus.graphics.OplusBlurManager.viewCalls == 1);
        ok(invoke(tx, "setBackgroundBlurRadius", true, sc, 80) == tx && tx.blurChanges == 1 && sc.blur == 80);
        enabled = true; changed.onSharedPreferenceChanged(prefs, Policy.ON); Handler.advance(1);
        ok(logs.contains("Launcher: wallpaper depth blur suppressed"));
    }
    void begin(OnBackInvokedCallbackWrapper w, int side) throws Throwable {
        emit(w,"onBackStarted",new BackMotionEvent(side,0,side==0?0:1000));
    }
    void drag(Object w, int side) throws Throwable {
        emit(w,"onBackProgressed",new BackMotionEvent(side,.35f,side==0?320:680));
    }
    void exerciseChat() throws Throwable {
        String pkg = InApp.WECHAT;
        load(pkg,pkg+":push",0); load(pkg,pkg,1); load(pkg,pkg,128);
        exclusions = Set.of(pkg); load(pkg,pkg,0);
        exclusions = Set.of(); load(pkg,pkg,0); ok(hooks.size()==7);
        LauncherUI a = new LauncherUI();
        WindowOnBackInvokedDispatcher d = a.d;
        d.config.putBoolean("isOverride",false); d.config.putInt("enable",1); d.config.putInt("whitelist_enforce",1);
        ViewGroup root = a.getWindow().content, home = new ViewGroup(), chat = new ViewGroup();
        root.addView(home); root.addView(chat);
        emit(a,"onPostResume"); Handler.advance(100); ok(d.getTopCallback()==a.system);
        ChatFooter footer = new ChatFooter(); chat.addView(footer);
        ViewTreeObserver tree = root.getViewTreeObserver();
        footer.clipped=true; tree.listener.onGlobalLayout(); Handler.advance(100);
        ok(d.getTopCallback()==a.system); footer.clipped=false;
        a.focus=false; tree.focus.onWindowFocusChanged(false); Handler.advance(100);
        ok(d.getTopCallback()==a.system); a.focus=true; tree.focus.onWindowFocusChanged(true);
        tree.listener.onGlobalLayout(); Handler.advance(100);
        ok(d.getTopCallback()!=a.system && d.mAllCallbacks.size()==2);
        ok(d.getTopCallback() instanceof OnBackAnimationCallback);
        OnBackAnimationCallback sdk = (OnBackAnimationCallback)d.getTopCallback();
        sdk.onBackStarted(new BackEvent(1,0,1000,900)); sdk.onBackProgressed(new BackEvent(1,.6f,412,900));
        ok(chat.getTranslationX()==-588 && root.getChildCount()==3);
        ok(root.children().stream().anyMatch(v -> Math.abs(v.getRotation()-25.2f)<0.01f));
        sdk.onBackCancelled(); Handler.advance(300);
        ok(chat.getTranslationX()==0 && a.commits==0 && root.getChildCount()==2);
        ok(a.events.stream().anyMatch(e->e.code==Trace.ARMED) && a.events.stream().anyMatch(e->e.code==Trace.LAYERS));
        d.config.putBoolean("isOverride",true);
        var w = d.new OnBackInvokedCallbackWrapper();
        for (int edge : new int[]{0,1}) {
            begin(w,edge); ok(chat.getTranslationX()==0);
            drag(w,edge); float delta=edge==0?320:-320;
            ok(chat.getTranslationX()==delta && home.getTranslationX()==0 && root.getTranslationX()==0);
            emit(w,"onBackCancelled"); Handler.advance(50);
            ok(Math.abs(chat.getTranslationX()) < 320 && chat.getTranslationX()!=0);
            Handler.advance(300); ok(chat.getTranslationX()==0 && a.commits==0);
        }
        arrowOn=false; changed.onSharedPreferenceChanged(prefs,Policy.HINT); Handler.advance(1);
        begin(w,1); drag(w,1); ok(chat.getTranslationX()==-320 && root.getChildCount()==2);
        emit(w,"onBackCancelled"); Handler.advance(300); ok(chat.getTranslationX()==0);
        arrowOn=true; changed.onSharedPreferenceChanged(prefs,Policy.HINT); Handler.advance(1);
        begin(w,0); drag(w,0); emit(w,"onBackInvoked");
        ok(a.commits==1 && chat.getTranslationX()==0 && root.getChildCount()==2);
        begin(w,0); drag(w,0); chat.setTranslationX(16); emit(w,"onBackCancelled"); Handler.advance(260);
        ok(chat.getTranslationX()==16); chat.setTranslationX(0);
        begin(w,1); drag(w,1); Handler.advance(4100); ok(chat.getTranslationX()==0);
        begin(w,0); drag(w,0); emit(w,"onBackCancelled"); begin(w,1); drag(w,1); Handler.advance(300);
        ok(chat.getTranslationX()==-320); emit(w,"onBackCancelled"); Handler.advance(300);
        begin(w,0); drag(w,0); root.insets.keyboard=true; drag(w,0); ok(chat.getTranslationX()==0);
        for (int i=0; i<6; i++) {
            root.insets.keyboard=i==0; a.focus=i!=1; a.multi=i==2; a.getWindow().getAttributes().flags=i==3?8192:0;
            d.config.putBoolean("isDisableAnim",i==4);
            int side=i==5?2:0; begin(w,side); drag(w,side);
            ok(chat.getTranslationX()==0 && root.getTranslationX()==0);
        }
        home.visibility=4; begin(w,0); drag(w,0);
        ok(root.getTranslationX()>0 && root.getTranslationX()<96 && home.visibility==4 && chat.getTranslationX()==0);
        emit(w,"onBackCancelled"); Handler.advance(300); ok(root.getTranslationX()==0);
        home.visibility=0; chat.visibility=8; tree.listener.onGlobalLayout(); Handler.advance(110);
        ok(d.getTopCallback()==a.system && d.mAllCallbacks.size()==1);
        OnBackAnimationCallback custom = () -> a.commits++;
        d.registerOnBackInvokedCallback(0,custom); chat.visibility=0; tree.listener.onGlobalLayout(); Handler.advance(110);
        ok(d.getTopCallback()==custom && d.mAllCallbacks.size()==2);
        var local=d.new OnBackInvokedCallbackWrapper();
        begin(local,1); drag(local,1); ok(chat.getTranslationX()==0);
        drag(local.mProgressAnimator,1); ok(chat.getTranslationX()==-320);
        emit(w,"onBackCancelled"); ok(chat.getTranslationX()==-320);
        emit(local,"onBackInvoked"); ok(chat.getTranslationX()==0 && a.commits==2);
        d.unregisterOnBackInvokedCallback(custom); tree.listener.onGlobalLayout(); Handler.advance(110);
        ok(d.getTopCallback()!=a.system);
        d.registerOnBackInvokedCallback(0,custom); tree.listener.onGlobalLayout(); Handler.advance(110);
        ok(d.mAllCallbacks.size()==2 && d.getTopCallback()==custom);
        d.unregisterOnBackInvokedCallback(custom); d.config.putInt("whitelist_enforce",0);
        tree.listener.onGlobalLayout(); Handler.advance(110); ok(d.getTopCallback()==a.system);
        d.config.putInt("whitelist_enforce",1); tree.listener.onGlobalLayout(); Handler.advance(110);
        ok(d.getTopCallback()!=a.system);
        var again=d.new OnBackInvokedCallbackWrapper(); begin(again,0); drag(again,0);
        exclusions=Set.of(pkg); changed.onSharedPreferenceChanged(prefs,Policy.EXCLUDE); Handler.advance(1);
        ok(chat.getTranslationX()==0 && d.getTopCallback()==a.system && tree.listener==null && tree.focus==null);
        sdk.onBackStarted(new BackEvent(0,0,0,0)); sdk.onBackProgressed(new BackEvent(0,.7f,640,0));
        ok(chat.getTranslationX()==0 && root.getTranslationX()==0);
        emit(a,"onPause"); ok(logs.contains("In-app: layers") && logs.contains("In-app: light"));
        ok(logs.stream().noneMatch(s->s.startsWith("Skipped") || s.contains(pkg)));
    }
    void exerciseComposer() throws Throwable {
        load(InApp.WECHAT,InApp.WECHAT,0);
        LauncherUI a = new LauncherUI();
        a.d.config.putInt("enable",1); a.d.config.putInt("whitelist_enforce",1);
        ViewGroup root=a.getWindow().content, chat=new ViewGroup(), bar=new ViewGroup();
        root.addView(new ViewGroup()); root.addView(chat); chat.addView(bar);
        bar.height=200; bar.screenY=1790;
        var input=new android.widget.EditText(); input.width=620; input.height=130; input.screenX=135;
        View left=new View(), right=new View();
        left.width=right.width=100; left.height=right.height=140; right.screenX=790;
        bar.addView(left); bar.addView(input); bar.addView(right);
        input.screenY=left.screenY=right.screenY=25;
        ok(Reveal.chatMarker(root)==null);
        input.screenY=left.screenY=right.screenY=1810;
        right.visibility=8; ok(Reveal.chatMarker(root)==null); right.visibility=0;
        input.clipped=true; emit(a,"onPostResume"); Handler.advance(100); ok(a.d.getTopCallback()==a.system);
        input.clipped=false; Handler.advance(400); // only translation changed, no layout notification
        ok(a.d.getTopCallback() instanceof OnBackAnimationCallback);
        var cb=(OnBackAnimationCallback)a.d.getTopCallback();
        cb.onBackStarted(new BackEvent(0,0,0,0)); cb.onBackProgressed(new BackEvent(0,.5f,444,0));
        ok(chat.getTranslationX()==444 && root.getTranslationX()==0);
        cb.onBackInvoked(); ok(a.commits==1 && chat.getTranslationX()==0);
        chat.visibility=8; Handler.advance(100); ok(a.d.getTopCallback()==a.system);
        emit(a,"onPause"); chat.visibility=0; Handler.advance(800); ok(a.d.getTopCallback()==a.system);
    }

    void exerciseOrdinaryApp() throws Throwable {
        load("example.app","example.app",0); ok(hooks.size()==5);
        Activity a = new Activity(); ViewGroup root=a.getWindow().content;
        var nativeOnly=a.d.new OnBackInvokedCallbackWrapper(); begin(nativeOnly,0); emit(nativeOnly,"onBackInvoked");
        ok(root.getTranslationX()==0 && a.commits==1);
        a.d.registerOnBackInvokedCallback(0,()->a.commits++);
        var w=a.d.new OnBackInvokedCallbackWrapper(); begin(w,1); drag(w,1);
        ok(root.getTranslationX()<0 && root.getTranslationX()>-96);
        emit(w,"onBackProgressed",new BackMotionEvent(1,Float.NaN,0)); ok(root.getTranslationX()==0);
        begin(w,0); drag(w,0); emit(w,"onBackInvoked"); ok(a.commits==2 && root.getTranslationX()==0);
        a.d.registerOnBackInvokedCallback(1000000,()->a.commits++);
        var overlay=a.d.new OnBackInvokedCallbackWrapper(); begin(overlay,0); drag(overlay,0); ok(root.getTranslationX()==0);
        ok(logs.stream().noneMatch(s->s.startsWith("Skipped")));
    }
    public static void main(String[] args) throws Throwable {
        new InAppCheck().exerciseLauncher();
        new InAppCheck().exerciseUnknownFolder();
        new InAppCheck().exerciseUnknownLauncher();
        new InAppCheck().exerciseChat(); new InAppCheck().exerciseComposer(); new InAppCheck().exerciseOrdinaryApp();
        System.out.println(checks+" app adapter assertions passed (synthetic layout + callback chains)");
    }
}
