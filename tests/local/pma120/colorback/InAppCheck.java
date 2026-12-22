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
    final Map<Method,Hooker> hooks = new HashMap<>();
    final List<String> logs = new ArrayList<>();
    boolean arrowOn = true;
    Set<String> exclusions = Set.of();
    SharedPreferences.OnSharedPreferenceChangeListener changed;
    final SharedPreferences prefs = proxy(SharedPreferences.class,(o,m,a)->switch(m.getName()) {
        case "getString" -> TraceCheck.session();
        case "getBoolean" -> Policy.HINT.equals(a[0]) ? arrowOn : true;
        case "getStringSet" -> exclusions;
        case "registerOnSharedPreferenceChangeListener" -> { changed=(SharedPreferences.OnSharedPreferenceChangeListener)a[0]; yield null; }
        default -> throw new AssertionError(m);
    });
    void load(String pkg, String process, int flags) {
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
            case "getClassLoader" -> InAppCheck.class.getClassLoader();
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
        new InAppCheck().exerciseChat(); new InAppCheck().exerciseComposer(); new InAppCheck().exerciseOrdinaryApp();
        System.out.println(checks+" app adapter assertions passed (synthetic layout + callback chains)");
    }
}
