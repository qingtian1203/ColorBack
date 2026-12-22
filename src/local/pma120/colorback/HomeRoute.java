package local.pma120.colorback;

import android.content.Context;
import android.util.SparseArray;
import android.view.SurfaceControl;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.error.XposedFrameworkError;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Only the Shell navigation thread owns the temporary type-1 slot. No input or WM decision changes. */
final class HomeRoute {
    private static final int HOME = 1, TASK = 3;
    private final Entry owner;
    private final Field registry, definitions, remotes, current, info, edge;
    private final Method begin, receive, finish, register, unregister, getType, prepared, getContext;
    private volatile boolean ready;
    private Object controller, table, supplied, prior, transition;
    private SparseArray<Object> slots, remote;
    private boolean waiting, selected;
    private Context context;

    HomeRoute(Entry owner, ClassLoader loader) throws ReflectiveOperationException {
        this.owner = owner;
        String base = "com.android.wm.shell.back.";
        Class<?> c = Class.forName(base + "BackAnimationController", false, loader);
        Class<?> reg = Class.forName(base + "ShellBackAnimationRegistry", false, loader);
        Class<?> runner = Class.forName(base + "BackAnimationRunner", false, loader);
        Class<?> nav = Class.forName("android.window.BackNavigationInfo", false, loader);
        Class<?> tracker = Class.forName("android.window.BackTouchTracker", false, loader);
        registry = field(c, "mShellBackAnimationRegistry", reg);
        definitions = field(reg, "mAnimationDefinition", SparseArray.class);
        remotes = field(c, "mRemoteTransitionDefinition", SparseArray.class);
        current = field(c, "mCurrentTracker", tracker);
        edge = field(tracker, "mSwipeEdge", int.class);
        info = field(c, "mBackNavigationInfo", nav);
        begin = c.getDeclaredMethod("startBackNavigation", tracker);
        receive = c.getDeclaredMethod("onBackNavigationInfoReceived", nav, tracker);
        finish = c.getDeclaredMethod("finishBackNavigation", boolean.class);
        getContext = c.getDeclaredMethod("getContext");
        register = reg.getDeclaredMethod("registerAnimation", int.class, runner);
        unregister = reg.getDeclaredMethod("unregisterAnimation", int.class);
        getType = nav.getDeclaredMethod("getType");
        prepared = nav.getDeclaredMethod("isPrepareRemoteAnimation");
        for (Method m : new Method[]{register, unregister, getType, prepared, getContext}) m.setAccessible(true);
    }

    private static Field field(Class<?> c, String name, Class<?> expected) throws ReflectiveOperationException {
        Field f = c.getDeclaredField(name);
        if (f.getType() != expected) throw new NoSuchFieldException(name);
        f.setAccessible(true);
        return f;
    }

    void install() {
        owner.hook(finish).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object c = chain.getThisObject();
            try { return chain.proceed(); } finally { if (controller == c) restore(); }
        });
        owner.hook(receive).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object c = chain.getThisObject();
            try {
                if (ready && isEdge(c, chain.getArg(1))) arrived(c, chain.getArg(0));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                if (controller == c) restore();
                owner.warn(e);
            }
            return chain.proceed();
        });
        owner.hook(begin).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object c = chain.getThisObject();
            boolean started = false;
            try {
                if (ready && isEdge(c, chain.getArg(0)) && info.get(c) == null) {
                    if (controller == c) restore(); // Last navigation lost its terminal event.
                    if (controller == null && enabled()) { prepare(c); started = true; }
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                if (controller == c) restore();
                owner.warn(e);
            }
            boolean completed = false;
            try {
                Object value = chain.proceed();
                completed = true;
                return value;
            } finally { if (started && controller == c && (!selected || !completed)) restore(); }
        });
        for (Method m : begin.getDeclaringClass().getDeclaredMethods()) {
            String n = m.getName();
            if (n.equals("onGestureStarted") || n.equals("startBackNavigation") || n.equals("finishBackAnimation")
                    || n.equals("onGestureFinished") || n.equals("resetTouchTracker")) {
                try { owner.deoptimize(m); } catch (RuntimeException | XposedFrameworkError ignored) { }
            }
        }
        ready = true;
    }

    private boolean isEdge(Object c, Object tracker) throws IllegalAccessException {
        if (tracker == null || tracker != current.get(c)) return false;
        int e = edge.getInt(tracker);
        return e == 0 || e == 1;
    }

    private boolean enabled() {
        Policy p = owner.policy();
        // The focused package is not yet known here. Prefer a false negative to affecting an exclusion.
        return p.enabled && p.home && p.excluded.isEmpty();
    }

    @SuppressWarnings("unchecked") private void prepare(Object c) throws ReflectiveOperationException {
        Object r = registry.get(c);
        if (r == null) return;
        SparseArray<Object> a = (SparseArray<Object>) definitions.get(r);
        SparseArray<Object> b = (SparseArray<Object>) remotes.get(c);
        if (a == null || b == null || a.get(TASK) == null || b.get(TASK) != null) return;
        controller = c; table = r; slots = a; remote = b;
        prior = a.get(HOME);
        supplied = a.get(TASK);
        // Re-advertise a missing slot BEFORE the adapter's supported types are sent to WM.
        if (prior == null && b.get(HOME) == null) register.invoke(r, HOME, supplied);
    }

    private void arrived(Object c, Object nav) throws ReflectiveOperationException {
        if (!owner.trace.active() && controller != c) return;
        int type = nav == null ? -1 : (int) getType.invoke(nav);
        boolean animate = nav != null && (boolean) prepared.invoke(nav);
        int code = Trace.route(type, animate);
        if (controller == c && !selected && type == HOME && animate && enabled()
                && slots.get(TASK) == supplied && slots.get(HOME) == (prior == null ? supplied : prior)) {
            // The launcher may have registered both a runner and a paired merge transition.
            // Both must belong to the same provider for the entire gesture, including cancellation.
            transition = remote.get(HOME);
            if (prior != null) {
                slots.set(HOME, supplied); // type set unchanged, no duplicate registry entries
                selected = true;
                if (transition != null) remote.remove(HOME);
            }
            selected = true;
            code = Trace.HOME;
        } else if (controller == c && !selected) restore();
        if (owner.trace.active()) {
            Context ctx = (Context) getContext.invoke(c);
            owner.trace.emit(ctx, code);
            if (selected && controller == c) { context = ctx; waiting = true; }
        }
    }

    boolean waitingForFrame() { return waiting; }

    /** After the cross-task runner creates its color layers, but before its first
     * apply. Only the borrowed runner for this HOME gesture may be adjusted. */
    void installHomeLayers(ClassLoader loader) throws ReflectiveOperationException {
        String base = "com.android.wm.shell.back.";
        Class<?> task = Class.forName(base + "CrossTaskBackAnimation", false, loader);
        Class<?> bg = Class.forName(base + "BackAnimationBackground", false, loader);
        Class<?> target = Class.forName("android.view.RemoteAnimationTarget", false, loader);
        Field runner = field(task, "mBackAnimationRunner", register.getParameterTypes()[1]);
        Field entering = field(task, "mEnteringTarget", target);
        Field closing = field(task, "mClosingTarget", target);
        Field leash = field(target, "leash", SurfaceControl.class);
        Field transaction = field(task, "mTransaction", SurfaceControl.Transaction.class);
        Field scrim = field(task, "mScrimLayer", SurfaceControl.class);
        Field background = field(task, "mBackground", bg);
        Field fill = field(bg, "mBackgroundSurface", SurfaceControl.class);
        Method start = task.getDeclaredMethod("startBackAnimation");
        if (start.getReturnType() != void.class || java.lang.reflect.Modifier.isStatic(start.getModifiers()))
            throw new NoSuchMethodException("startBackAnimation");
        Method blur = blurMethod();
        owner.hook(start).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            if (!selected || controller == null) return result;
            Object animation = chain.getThisObject();
            try {
                Object nav = info.get(controller);
                if (nav == null || (int)getType.invoke(nav) != HOME || runner.get(animation) != supplied
                        || slots.get(HOME) != supplied || slots.get(TASK) != supplied) return result;
                Object open = entering.get(animation), close = closing.get(animation);
                if (open == null || close == null) return result;
                SurfaceControl home = (SurfaceControl)leash.get(open), app = (SurfaceControl)leash.get(close);
                SurfaceControl.Transaction tx = (SurfaceControl.Transaction)transaction.get(animation);
                if (tx == null || home == null || app == null || !home.isValid() || !app.isValid()) return result;
                // Alpha is animated again on drag, cancel and commit. Visibility is not.
                // Leave allocation, continuation state and finish-time cleanup to Shell.
                Object backing = background.get(animation);
                hide(tx, (SurfaceControl)scrim.get(animation));
                if (backing != null) hide(tx, (SurfaceControl)fill.get(backing));
                if (blur != null) {
                    // These are transient remote animation leashes, not the app windows.
                    blur.invoke(tx, home, 0);
                    blur.invoke(tx, app, 0);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { owner.warn(e); }
            return result;
        });
        for (Method m : task.getDeclaredMethods()) {
            if (m.getName().endsWith("$mstartBackAnimation")) {
                try { owner.deoptimize(m); } catch (RuntimeException | XposedFrameworkError ignored) { }
            }
        }
        Class<?> callback = Class.forName(base + "CrossTaskBackAnimation$Runner", false, loader);
        for (Method m : callback.getDeclaredMethods()) {
            if (m.getName().equals("onAnimationStart")) {
                try { owner.deoptimize(m); } catch (RuntimeException | XposedFrameworkError ignored) { }
            }
        }
    }

    private static Method blurMethod() {
        try {
            Method m = SurfaceControl.Transaction.class.getDeclaredMethod("setBackgroundBlurRadius", SurfaceControl.class, int.class);
            m.setAccessible(true);
            return m;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { return null; }
    }

    private static void hide(SurfaceControl.Transaction tx, SurfaceControl layer) {
        if (layer != null && layer.isValid()) tx.setVisibility(layer, false);
    }

    void frame(float x) {
        if (waiting && Float.isFinite(x) && Math.abs(x) > 1) {
            waiting = false;
            owner.trace.emit(context, Trace.FRAME);
        }
    }

    private void restore() {
        try {
            if (slots != null && slots.get(HOME) == supplied) {
                if (prior == null) unregister.invoke(table, HOME);
                else if (selected) {
                    slots.set(HOME, prior);
                    if (transition != null && remote.get(HOME) == null) remote.set(HOME, transition);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { owner.warn(e); }
        finally {
            controller = table = prior = supplied = transition = null;
            slots = remote = null;
            waiting = selected = false;
            context = null;
        }
    }
}
