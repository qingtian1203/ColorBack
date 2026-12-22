package local.pma120.colorback;

import android.util.Log;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.error.XposedFrameworkError;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** The WMS transition dimmer can blur what sits behind a launcher window whose
 * layout asks for blur-behind (e.g. its blur scrim window). That dim surface is
 * the other half of the return-to-home blur flash. Zero only the launcher's
 * dim blur; every other window keeps its own. Runs in system_server. */
final class HomeDim {
    static void install(Entry owner, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> dimmer = Class.forName("com.android.server.wm.Dimmer", false, loader);
        Class<?> window = Class.forName("com.android.server.wm.WindowState", false, loader);
        Method appearance = dimmer.getDeclaredMethod("adjustAppearance", window, float.class, int.class, long.class);
        Method pkg = window.getDeclaredMethod("getOwningPackage");
        if (appearance.getReturnType() != void.class || Modifier.isStatic(appearance.getModifiers())
                || pkg.getReturnType() != String.class)
            throw new NoSuchMethodException("Dimmer.adjustAppearance");
        owner.hook(appearance).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            try {
                Object win = chain.getArg(0);
                if (p.enabled && p.home && (int)chain.getArg(2) != 0
                        && Policy.LAUNCHER.equals((String)pkg.invoke(win)))
                    return chain.proceed(new Object[]{win, chain.getArg(1), 0, chain.getArg(3)});
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { owner.warn(e); }
            return chain.proceed();
        });
        owner.log(Log.INFO, "ColorBack", "WMS: launcher dim blur cleared");
    }
}
