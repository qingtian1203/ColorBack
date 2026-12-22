package local.pma120.colorback;

import android.graphics.PointF;
import android.view.SurfaceControl;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.error.XposedFrameworkError;

/** Mirror only the translation produced by ColorOS, never pixels, touches or velocity. */
final class Direction {
    private static final String EXT = "com.android.wm.shell.back.CrossBackAnimationExt";
    private final Entry owner;
    private final Class<?> ext;
    private final Field right, app, tx, closing, opening, point;
    private final Method start, dragClose, dragOpen, commitClose, commitOpen;
    private HomeRoute route;
    // The shell may have separate animators for tasks, activities and displays.
    // Decisions last through cancellation/commit and are replaced on the next start.
    private final Map<Object, Policy> gestures = Collections.synchronizedMap(new WeakHashMap<>());
    private volatile boolean ready;

    Direction(Entry owner, ClassLoader loader) throws ReflectiveOperationException {
        this.owner = owner;
        ext = Class.forName(EXT, false, loader);
        right = field("mIsRightEdge", boolean.class);
        app = field("mClosingPackageName", String.class);
        tx = field("mTransaction", SurfaceControl.Transaction.class);
        closing = field("mCurrentClosingSpringPos", float.class);
        opening = field("mCurrentOpenSpringPos", float.class);
        point = field("mTempPoint", PointF.class);
        start = method("onBackStarted", Class.forName("android.window.BackMotionEvent", false, loader));
        dragClose = method("applyTransformClosingTarget", SurfaceControl.class);
        dragOpen = method("applyTransformForOpeningTarget", SurfaceControl.class);
        commitClose = method("applyTransformForCommitClosingTarget", SurfaceControl.class);
        commitOpen = method("applyTransformForCommitOpeningTarget", SurfaceControl.class);
        try {
            route = new HomeRoute(owner, loader);
            route.install();
            route.installHomeLayers(loader);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
            owner.warn(e); // Optional layer cleanup must not disable translation or home preview.
        }
    }

    private Field field(String name, Class<?> type) throws ReflectiveOperationException {
        Field f = ext.getDeclaredField(name);
        if (f.getType() != type || Modifier.isStatic(f.getModifiers())) throw new NoSuchFieldException(name);
        f.setAccessible(true);
        return f;
    }

    private Method method(String name, Class<?> arg) throws ReflectiveOperationException {
        Method m = ext.getDeclaredMethod(name, arg);
        if (m.getReturnType() != void.class || Modifier.isStatic(m.getModifiers()))
            throw new NoSuchMethodException(name);
        return m;
    }

    void install() {
        owner.hook(start).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object controller = chain.getThisObject();
            gestures.remove(controller);
            Object result = chain.proceed(); // ColorOS latches the edge here.
            if (ready && right.getBoolean(controller)) gestures.put(controller, owner.policy());
            return result;
        });
        adjust(dragClose, closing);
        adjust(dragOpen, opening);
        adjust(commitClose, point);
        adjust(commitOpen, opening);
        // Deoptimize only callers that could inline the private positioning methods.
        for (Method m : ext.getDeclaredMethods()) {
            String n = m.getName();
            if (n.equals("initSpringAnimationOnProgress") || n.equals("lambda$initSpringAnimationOnProgress$0")
                    || n.equals("lambda$initSpringAnimationOnCancelProgress$2")
                    || n.equals("lambda$initSpringAnimationOnCommit$4")) {
                try { owner.deoptimize(m); } catch (RuntimeException | XposedFrameworkError ignored) { /* optional */ }
            }
        }
        ready = true; // Partial installations must never mirror just one layer.
    }

    private void adjust(Method method, Field position) {
        owner.hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object result = chain.proceed();
            Object controller = chain.getThisObject();
            if (method == dragClose && route != null && route.waitingForFrame())
                route.frame(closing.getFloat(controller));
            if (!ready || !right.getBoolean(controller)) return result;
            Policy policy = gestures.get(controller);
            if (policy == null || !policy.enabled) return result;
            String pkg = (String) app.get(controller);
            if (pkg == null ? !policy.excluded.isEmpty() : !policy.allowsPage(pkg)) return result;
            SurfaceControl layer = (SurfaceControl) chain.getArg(0);
            if (layer == null || !layer.isValid()) return result;
            // Drag & cancel store their final X in the spring fields. Commit's
            // outgoing surface instead uses the current point, not the drag X.
            float x = position == point ? ((PointF) point.get(controller)).x : position.getFloat(controller);
            SurfaceControl.Transaction transaction = (SurfaceControl.Transaction) tx.get(controller);
            if (transaction != null && Float.isFinite(x)) {
                // Same pending transaction, before apply(). Keep crop, radius, dim,
                // alpha and both OEM spring states unchanged, including overshoot.
                transaction.setPosition(layer, -x, 0f);
            }
            return result;
        });
    }
}
