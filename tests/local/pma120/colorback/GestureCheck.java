package local.pma120.colorback;

import android.content.SharedPreferences;
import android.view.SurfaceControl;
import android.window.BackMotionEvent;
import android.window.BackNavigationInfo;
import android.window.BackTouchTracker;
import android.os.Handler;
import com.android.wm.shell.back.BackAnimationController;
import com.android.wm.shell.back.CrossBackAnimationExt;
import com.android.wm.shell.back.CrossTaskBackAnimation;
import com.android.wm.shell.back.BackAnimationRunner;
import com.android.wm.shell.back.ShellBackAnimation;
import com.android.wm.shell.back.ShellBackAnimationRegistry;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.*;
import io.github.libxposed.api.XposedModuleInterface.*;
import java.lang.reflect.*;
import java.util.*;

public final class GestureCheck {
    private static final String START="onBackStarted", MOVE="applyTransformClosingTarget";
    private static final String OPEN="applyTransformForOpeningTarget", END="applyTransformForCommitClosingTarget";
    private static final String END_OPEN="applyTransformForCommitOpeningTarget";
    private static final Map<String,Hooker> hooks = new HashMap<>();
    private static final Map<String,Executable> originals = new HashMap<>();
    private static int checks, frames;
    private static boolean active = true;
    private static boolean homeOn = true, arrowOn = true;
    private static Set<String> exclude = Set.of();
    private static SharedPreferences.OnSharedPreferenceChangeListener update;
    private static void expect(boolean b) { if(!b) throw new AssertionError("check " + (checks+1)); checks++; }
    private static <T> T proxy(Class<T> type, InvocationHandler fn) {
        return type.cast(Proxy.newProxyInstance(GestureCheck.class.getClassLoader(),new Class[]{type},fn));
    }
    private static void call(CrossBackAnimationExt ext, String name, Object arg) throws Throwable {
        int[] seen = {0};
        Chain chain = proxy(Chain.class,(o,m,a)->switch(m.getName()) {
            case "getArg" -> arg;
            case "getThisObject" -> ext;
            case "proceed" -> { seen[0]++; yield ((Method)originals.get(name)).invoke(ext,arg); }
            default -> throw new AssertionError(m);
        });
        hooks.get(name).intercept(chain);
        expect(seen[0] == 1);
    }
    private static void frame(CrossBackAnimationExt ext, boolean commit, boolean mirror, float x, float opened) throws Throwable {
        SurfaceControl front = new SurfaceControl(), back = new SurfaceControl();
        ext.mCurrentClosingSpringPos = commit ? 17 : x;
        ext.mTempPoint.x = commit ? x : 31;
        ext.mCurrentOpenSpringPos = opened;
        call(ext,commit?END:MOVE,front); call(ext,commit?END_OPEN:OPEN,back);
        expect(front.x == (mirror ? -x : x) && back.x == (mirror ? -opened : opened));
        expect(front.y == 0 && back.y == 0 && front.writes == (mirror?2:1) && front.writes == back.writes);
        expect(ext.mCurrentClosingSpringPos == (commit ? 17 : x) && ext.mCurrentOpenSpringPos == opened);
        frames++;
    }
    interface Original { void invoke() throws Throwable; }
    static void intercept(Object c, String name, Original original, Object... args) throws Throwable {
        int[] hits = {0};
        Chain chain = proxy(Chain.class,(o,m,a)->switch(m.getName()) {
            case "getArg" -> args[(int)a[0]];
            case "getThisObject" -> c;
            case "proceed" -> { hits[0]++; original.invoke(); yield null; }
            default -> throw new AssertionError(m);
        });
        try { hooks.get(name).intercept(chain); } finally { expect(hits[0]==1); }
        Handler.advance(0);
    }
    static void start(BackAnimationController c, int type, boolean prepared, Object expected) throws Throwable {
        BackTouchTracker t = c.mCurrentTracker;
        intercept(c,"startBackNavigation",()->{
            expect(c.mShellBackAnimationRegistry.mAnimationDefinition.get(1)==expected);
            c.mBackNavigationInfo = type<0 ? null : new BackNavigationInfo(type,prepared);
            intercept(c,"onBackNavigationInfoReceived",()->{},c.mBackNavigationInfo,t);
        },t);
    }
    static void end(BackAnimationController c, boolean commit) throws Throwable {
        intercept(c,"finishBackNavigation",()->c.finishBackNavigation(commit),commit);
    }
    static void layers(BackAnimationRunner runner, boolean clean) throws Throwable {
        var task = new CrossTaskBackAnimation(runner);
        intercept(task,"startBackAnimation",task::startBackAnimation);
        expect(task.mScrimLayer.visible == !clean && task.mBackground.mBackgroundSurface.visible == !clean);
        expect(task.mTransaction.visibilityChanges == (clean ? 2 : 0));
        expect(task.mTransaction.blurChanges == (clean ? 2 : 0));
        for (var leash : new SurfaceControl[]{task.mEnteringTarget.leash,task.mClosingTarget.leash}) {
            expect(leash.visible && leash.writes==0 && leash.blur==(clean ? 0 : 48));
        }
    }
    static void incompleteLayers(BackAnimationRunner runner) throws Throwable {
        var task = new CrossTaskBackAnimation(runner);
        task.mEnteringTarget.leash.valid=false;
        intercept(task,"startBackAnimation",task::startBackAnimation);
        expect(task.mScrimLayer.visible && task.mTransaction.blurChanges==0);
        task.mEnteringTarget=null;
        intercept(task,"startBackAnimation",task::startBackAnimation);
        expect(task.mTransaction.visibilityChanges==0 && task.mTransaction.blurChanges==0);
        var invalid = new CrossTaskBackAnimation(runner);
        intercept(invalid,"startBackAnimation",()->{
            invalid.startBackAnimation(); invalid.mScrimLayer.valid=false; invalid.mBackground.mBackgroundSurface=null;
        });
        expect(invalid.mTransaction.visibilityChanges==0 && invalid.mTransaction.blurChanges==2);
    }
    static void arrows(SharedPreferences prefs) throws Throwable {
        var panel = new com.android.systemui.navigationbar.gestural.BackPanel();
        var motion = new android.view.MotionEvent();
        for (int mode : new int[]{0,1,2,0}) {
            active = mode != 1; arrowOn = mode != 2;
            update.onSharedPreferenceChanged(prefs, Policy.HINT);
            for (boolean rtl : new boolean[]{false,true}) for (int side : new int[]{0,1,0,2}) {
                boolean inward = side == 0;
                if (side != 2) {
                    panel.isLeftPanel = inward; panel.arrowsPointLeft = rtl;
                    for (int frame = 0; frame < 3; frame++) {
                        intercept(panel,"onDraw",()->panel.onDraw(null),(Object)null);
                        expect(panel.pointsRight == (mode == 0 ? inward : rtl));
                        expect(panel.isLeftPanel == inward && panel.arrowsPointLeft == rtl);
                    }
                }
                var calc = new com.oplus.systemui.navigationbar.gesture.sidegesture.view.animcalculator.BaseBezierCalculator(side);
                Object[] args = {motion, rtl ? 1 : 0, 3};
                int[] calls = {0};
                Chain chain = proxy(Chain.class,(o,m,a)->switch(m.getName()) {
                    case "getThisObject" -> calc;
                    case "getArg" -> args[(int)a[0]];
                    case "proceed" -> {
                        calls[0]++;
                        yield ((Method)originals.get("onDownEvent")).invoke(calc,a==null ? args : (Object[])a[0]);
                    }
                    default -> throw new AssertionError(m);
                });
                hooks.get("onDownEvent").intercept(chain);
                expect(calls[0]==1 && calc.event==motion && calc.rotation==3 && calc.position==side);
                expect(calc.layoutDirection==(mode==0 && side<2 ? 1-side : (int)args[1]));
            }
        }
        panel.isLeftPanel = true; panel.arrowsPointLeft = false;
        try {
            intercept(panel,"onDraw",()->{ throw new IllegalStateException("draw"); },(Object)null);
            throw new AssertionError();
        } catch (IllegalStateException e) { expect("draw".equals(e.getMessage()) && !panel.arrowsPointLeft); }
    }
    public static void main(String[] args) throws Throwable {
        SharedPreferences prefs=proxy(SharedPreferences.class,(o,m,a)->switch(m.getName()) {
            case "getString" -> TraceCheck.session();
            case "getBoolean" -> Policy.HOME.equals(a[0]) ? homeOn : Policy.HINT.equals(a[0]) ? arrowOn : active;
            case "getStringSet" -> exclude;
            case "registerOnSharedPreferenceChangeListener" -> { update=(SharedPreferences.OnSharedPreferenceChangeListener)a[0]; yield null; }
            default -> throw new AssertionError(m);
        });
        XposedInterface fw=proxy(XposedInterface.class,(o,m,a)->switch(m.getName()) {
            case "getRemotePreferences" -> prefs;
            case "hook" -> {
                Executable original = (Executable)a[0]; original.setAccessible(true);
                String key = original instanceof Constructor<?> c
                        ? "ctor#" + c.getDeclaringClass().getName() : ((Method)original).getName();
                originals.put(key,original);
                yield proxy(HookBuilder.class,(b,k,params)->switch(k.getName()) {
                    case "setExceptionMode" -> { expect(params[0] == ExceptionMode.PROTECTIVE); yield b; }
                    case "intercept" -> { expect(hooks.put(key,(Hooker)params[0]) == null); yield null; }
                    default -> throw new AssertionError(k);
                });
            }
            case "deoptimize" -> true;
            case "log" -> { System.out.println("[fwlog] " + a[2]); yield null; }
            default -> throw new AssertionError(m);
        });
        Entry module = new Entry(); module.attachFramework(fw,()->{});
        PackageReadyParam pkg = proxy(PackageReadyParam.class,(o,m,a)->switch(m.getName()) {
            case "isFirstPackage" -> true;
            case "getPackageName" -> Policy.UI;
            case "getClassLoader" -> GestureCheck.class.getClassLoader();
            default -> throw new AssertionError(m);
        });
        for (String name : new String[]{Policy.UI+":screenshot", Policy.UI}) {
            module.onModuleLoaded(proxy(ModuleLoadedParam.class,(o,m,a)->switch(m.getName()) {
                case "isSystemServer" -> false;
                case "getProcessName" -> name;
                default -> throw new AssertionError(m);
            }));
            module.onPackageReady(pkg);
            expect(hooks.size() == (Policy.UI.equals(name)?11:0));
        }
        module.onPackageReady(pkg);
        arrows(prefs);
        CrossBackAnimationExt ext = new CrossBackAnimationExt(), other = new CrossBackAnimationExt();
        for (int width : new int[]{720,1440,3168}) for (boolean right : new boolean[]{true,false,true}) {
            call(ext,START,new BackMotionEvent(right));
            call(other,START,new BackMotionEvent(!right));
            for (float p : new float[]{0,.16f,.7f,.3f,.08f,0}) {
                frame(ext,false,right,width*p,-width*(1-p)/4);
                frame(other,false,!right,width*p,-width*(1-p)/4);
            }
            call(ext,START,new BackMotionEvent(right));
            frame(ext,false,right,width*.4f,-width*.15f);
            frame(ext,true,right,width*.8f,-width*.05f);
            frame(ext,true,right,width,0);
        }
        active=false; update.onSharedPreferenceChanged(prefs,Policy.ON);
        frame(ext,true,true,877,-31); // in-flight gesture still uses original direction
        call(ext,START,new BackMotionEvent(true)); frame(ext,false,false,110,-300);
        active=true; exclude=Set.of("example.reader"); update.onSharedPreferenceChanged(prefs,Policy.EXCLUDE);
        call(ext,START,new BackMotionEvent(true)); frame(ext,false,false,175,-280);
        ext.mClosingPackageName="example.allowed";
        call(ext,START,new BackMotionEvent(true)); frame(ext,false,true,144,-271);
        // No constructor hook: simulate a registry created before the module, then late launcher replacement.
        BackAnimationRunner runner = new BackAnimationRunner() {};
        ShellBackAnimation crossTask = new ShellBackAnimation() { public BackAnimationRunner getRunner() { return runner; } };
        ShellBackAnimationRegistry registry = new ShellBackAnimationRegistry(null, crossTask, null, null, null);
        BackAnimationController c = new BackAnimationController(registry);
        var slots = registry.mAnimationDefinition;
        start(c,1,true,null); expect(slots.get(1)==null); layers(runner,false); end(c,false); // nonempty exclusions
        exclude=Set.of(); update.onSharedPreferenceChanged(prefs,Policy.EXCLUDE);
        start(c,1,true,runner); expect(slots.get(1)==runner);
        layers(runner,true); layers(new BackAnimationRunner(){},false); incompleteLayers(runner);
        call(ext,START,new BackMotionEvent(true)); frame(ext,false,true,440,-23); Handler.advance(0);
        expect(c.getContext().events.stream().anyMatch(i->i.code==Trace.HOME));
        expect(c.getContext().events.stream().anyMatch(i->i.code==Trace.FRAME));
        end(c,false); expect(slots.get(1)==null); layers(runner,false);
        start(c,1,true,runner); layers(runner,true); end(c,true); expect(slots.get(1)==null && slots.get(3)==runner);
        for (int type : new int[]{-1,0,2,3,4,5,100}) {
            start(c,type,true,runner); expect(slots.get(1)==null); layers(runner,false); end(c,false);
        }
        start(c,1,false,runner); expect(slots.get(1)==null); layers(runner,false); end(c,true);
        BackAnimationRunner launcher = new BackAnimationRunner() {};
        registry.registerAnimation(1, launcher);
        Object transition = new Object(); c.mRemoteTransitionDefinition.set(1,transition);
        start(c,2,true,launcher); expect(slots.get(1)==launcher && c.mRemoteTransitionDefinition.get(1)==transition); end(c,true);
        start(c,1,true,launcher); expect(slots.get(1)==runner && c.mRemoteTransitionDefinition.get(1)==null);
        layers(runner,true); layers(launcher,false);
        homeOn = false; update.onSharedPreferenceChanged(prefs, Policy.HOME);
        expect(slots.get(1)==runner); end(c,false);
        expect(slots.get(1)==launcher && c.mRemoteTransitionDefinition.get(1)==transition);
        start(c,1,true,launcher); expect(slots.get(1)==launcher); layers(runner,false); end(c,true);
        homeOn = true; update.onSharedPreferenceChanged(prefs, Policy.HOME);
        start(c,1,true,launcher); expect(slots.get(1)==runner); end(c,true);
        expect(slots.get(1)==launcher && c.mRemoteTransitionDefinition.get(1)==transition);
        BackAnimationRunner newer = new BackAnimationRunner() {}; Object otherRemote=new Object();
        start(c,1,true,launcher); registry.registerAnimation(1,newer); c.mRemoteTransitionDefinition.set(1,otherRemote);
        layers(runner,false); end(c,true);
        expect(slots.get(1)==newer && c.mRemoteTransitionDefinition.get(1)==otherRemote);
        start(c,1,true,newer); registry.unregisterAnimation(1); end(c,false);
        expect(slots.get(1)==null && c.mRemoteTransitionDefinition.get(1)==null);
        intercept(c,"startBackNavigation",()->expect(slots.get(1)==null),new BackTouchTracker());
        c.mCurrentTracker.mSwipeEdge=2;
        int seen = c.getContext().events.size();
        start(c,1,true,null); end(c,true); expect(slots.get(1)==null && c.getContext().events.size()==seen);
        c.mCurrentTracker.mSwipeEdge=1;
        start(c,1,true,runner); expect(slots.get(1)==runner); end(c,true);
        try {
            intercept(c,"startBackNavigation",()->{ throw new IllegalStateException("framework"); },c.mCurrentTracker);
            throw new AssertionError();
        } catch (IllegalStateException actual) { expect("framework".equals(actual.getMessage())); }
        expect(slots.get(1)==null && slots.get(3)==runner);
        registry.registerAnimation(1,launcher); c.mRemoteTransitionDefinition.set(1,transition);
        try {
            intercept(c,"startBackNavigation",()->{
                intercept(c,"onBackNavigationInfoReceived",()->{},new BackNavigationInfo(1,true),c.mCurrentTracker);
                expect(slots.get(1)==runner && c.mRemoteTransitionDefinition.get(1)==null);
                throw new IllegalStateException("after registration");
            },c.mCurrentTracker);
            throw new AssertionError();
        } catch (IllegalStateException actual) { expect("after registration".equals(actual.getMessage())); }
        expect(slots.get(1)==launcher && c.mRemoteTransitionDefinition.get(1)==transition);
        SurfaceControl invalid=new SurfaceControl(); invalid.valid=false;
        call(ext,MOVE,invalid); expect(invalid.writes==0); call(ext,END_OPEN,null);
        System.out.println(checks+" gesture assertions passed, "+frames+" simulated two-layer frames");
    }
}
