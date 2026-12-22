package local.pma120.colorback;

import android.graphics.Canvas;
import android.view.MotionEvent;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.error.XposedFrameworkError;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Only change the native chevron's orientation, not the edge, panel or touch stream. */
final class SystemArrow {
    private static final String SIDE = "com.oplus.systemui.navigationbar.gesture.sidegesture.view.";

    static void install(Entry owner, ClassLoader loader) {
        try { panel(owner, loader); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) { owner.warn(e); }
        try { side(owner, loader); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) { owner.warn(e); }
    }

    private static Field field(Class<?> c, String name, Class<?> type) throws ReflectiveOperationException {
        Field f = c.getDeclaredField(name);
        if (f.getType() != type || Modifier.isStatic(f.getModifiers())) throw new NoSuchFieldException(name);
        f.setAccessible(true);
        return f;
    }

    private static void panel(Entry owner, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> c = Class.forName("com.android.systemui.navigationbar.gestural.BackPanel", false, loader);
        Method draw = c.getDeclaredMethod("onDraw", Canvas.class);
        Field left = field(c, "isLeftPanel", boolean.class);
        Field flag = field(c, "arrowsPointLeft", boolean.class);
        if (draw.getReturnType() != void.class || Modifier.isStatic(draw.getModifiers())
                || Modifier.isFinal(flag.getModifiers())) throw new NoSuchMethodException("BackPanel.onDraw");
        owner.hook(draw).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            if (!p.enabled || !p.arrow) return chain.proceed();
            Object panel = chain.getThisObject();
            boolean original = flag.getBoolean(panel);
            // PMA120 draws '<', mirrors the whole right panel and mirrors just the
            // path when flag == isLeftPanel. Despite its name this flag is the RTL bit.
            boolean inward = left.getBoolean(panel);
            if (original == inward) return chain.proceed();
            flag.setBoolean(panel, inward);
            try { return chain.proceed(); }
            finally { flag.setBoolean(panel, original); }
        });
    }

    private static void side(Entry owner, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> c = Class.forName(SIDE + "animcalculator.BaseBezierCalculator", false, loader);
        Method start = c.getDeclaredMethod("onDownEvent", MotionEvent.class, int.class, int.class);
        Field edge = field(c, "position", int.class);
        if (start.getReturnType() != void.class || Modifier.isStatic(start.getModifiers()))
            throw new NoSuchMethodException("BaseBezierCalculator.onDownEvent");
        owner.hook(start).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            if (!p.enabled || !p.arrow) return chain.proceed();
            int side = edge.getInt(chain.getThisObject());
            if (side != 0 && side != 1) return chain.proceed();
            // Only calculateMatrix reads this calculator-local layout hint. It
            // rotates the stock left-facing bitmap by 180 degrees for value 1.
            return chain.proceed(new Object[]{chain.getArg(0), 1 - side, chain.getArg(2)});
        });
        Class<?> view = Class.forName(SIDE + "SideGestureNavView", false, loader);
        try { owner.deoptimize(view.getDeclaredMethod("onDownEvent", MotionEvent.class, int.class)); }
        catch (RuntimeException | XposedFrameworkError ignored) { }
    }
}
