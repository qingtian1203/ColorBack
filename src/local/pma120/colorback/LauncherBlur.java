package local.pma120.colorback;

import android.util.Log;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.error.XposedFrameworkError;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** ColorOS blurs the launcher's wallpaper surface while an app exits to home
 * (OplusDepthController.setBlur). On a fast return that depth blur collapses
 * into a one-frame flash. Runs in the launcher process, which the user opts in
 * to via the extra "系统桌面" scope. The wallpaper zoom itself is untouched:
 * its scale lives server-side and is already handled by WallpaperZoom. */
final class LauncherBlur {
    private static final String DEPTH = "com.android.launcher3.uioverrides.states.OplusDepthController";

    static void install(Entry owner, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> depth = Class.forName(DEPTH, false, loader);
        Class<?> manager = Class.forName("com.oplus.graphics.OplusBlurManager", false, loader);
        Class<?> param = Class.forName("com.oplus.graphics.OplusBlurParam", false, loader);
        Class<?> surface = Class.forName("android.view.SurfaceControl", false, loader);
        Class<?> tx = Class.forName("android.view.SurfaceControl$Transaction", false, loader);
        Class<?> view = Class.forName("android.view.View", false, loader);
        Method blur = depth.getDeclaredMethod("setBlur", float.class, boolean.class);
        Method instant = depth.getDeclaredMethod("setBlurWithoutAnim", float.class, boolean.class);
        if (blur.getReturnType() != boolean.class || Modifier.isStatic(blur.getModifiers())
                || instant.getReturnType() != void.class || Modifier.isStatic(instant.getModifiers()))
            throw new NoSuchMethodException("OplusDepthController blur");
        owner.hook(blur).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            return (p.enabled && p.home) ? false : chain.proceed();
        });
        owner.hook(instant).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            if (p.enabled && p.home) return null;
            return chain.proceed();
        });
        // Every other launcher background blur funnels through these two chokes:
        // the OEM blur manager and the platform transaction API.
        for (Method m : new Method[]{
                manager.getDeclaredMethod("setBackgroundBlurRadius", tx, surface, int.class),
                manager.getDeclaredMethod("setBackgroundBlurRadius", tx, surface, int.class, param),
                manager.getDeclaredMethod("setBackgroundBlurRadius", view, int.class, param)}) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class)
                throw new NoSuchMethodException("OplusBlurManager overload");
            owner.hook(m).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Policy p = owner.policy();
                if (p.enabled && p.home) return null;
                return chain.proceed();
            });
        }
        Method transaction = tx.getDeclaredMethod("setBackgroundBlurRadius", surface, int.class);
        if (Modifier.isStatic(transaction.getModifiers()) || transaction.getReturnType() != tx)
            throw new NoSuchMethodException("Transaction.setBackgroundBlurRadius");
        owner.hook(transaction).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            if (p.enabled && p.home) return chain.getThisObject();
            return chain.proceed();
        });
        // View-level icon blur: WorkSpaceScrimView applies a RenderEffect over
        // icons and wallpaper without touching any Surface transaction, so the
        // choke points above never see it. Also neutralize the two blur seeds
        // the launcher's content blur animation reads.
        Class<?> scrim = Class.forName("com.android.launcher3.views.WorkSpaceScrimView", false, loader);
        Method iconBlur = scrim.getDeclaredMethod("setIconBlur", float.class, boolean.class);
        Method iconInstant = depth.getDeclaredMethod("setIconBlurWithoutAnim", float.class, boolean.class);
        Method currentBlur = depth.getDeclaredMethod("getCurrentBlur");
        Method currentIcon = depth.getDeclaredMethod("getCurrentIconBlur");
        if (iconBlur.getReturnType() != void.class || Modifier.isStatic(iconBlur.getModifiers())
                || iconInstant.getReturnType() != void.class || Modifier.isStatic(iconInstant.getModifiers())
                || currentBlur.getReturnType() != float.class || Modifier.isStatic(currentBlur.getModifiers())
                || currentIcon.getReturnType() != float.class || Modifier.isStatic(currentIcon.getModifiers()))
            throw new NoSuchMethodException("icon blur");
        owner.hook(iconBlur).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            if (p.enabled && p.home) return null;
            return chain.proceed();
        });
        owner.hook(iconInstant).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            if (p.enabled && p.home) return null;
            return chain.proceed();
        });
        owner.hook(currentBlur).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            return (p.enabled && p.home) ? 0f : chain.proceed();
        });
        owner.hook(currentIcon).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            return (p.enabled && p.home) ? 0f : chain.proceed();
        });
        // The back animation hides the opened app's icon (icon surface and
        // bubble icons) and restores it at the end; on fast returns that reads
        // as a flicker. Keep the icon visible; the arrow hint is untouched.
        try {
            Class<?> icon = Class.forName("com.android.launcher3.anim.iconsurfacemanager.api.IconSurfaceVisibilityCoordinator", false, loader);
            Class<?> bubble = Class.forName("com.android.launcher3.OplusBubbleTextView", false, loader);
            Method hideIcon = icon.getDeclaredMethod("hideIcon", int.class,
                    Class.forName("com.android.launcher3.Launcher", false, loader), boolean.class);
            Method iconVisible = bubble.getDeclaredMethod("setIconVisibleForFIView", boolean.class);
            if (hideIcon.getReturnType() != void.class || Modifier.isStatic(hideIcon.getModifiers())
                    || iconVisible.getReturnType() != void.class || Modifier.isStatic(iconVisible.getModifiers()))
                throw new NoSuchMethodException("icon visibility");
            owner.hook(hideIcon).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Policy p = owner.policy();
                if (p.enabled && p.home) return null;
                return chain.proceed();
            });
            owner.hook(iconVisible).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Policy p = owner.policy();
                // Only skip the hide; the restore call keeps running.
                if (p.enabled && p.home && Boolean.FALSE.equals(chain.getArg(0))) return null;
                return chain.proceed();
            });
            owner.log(Log.INFO, "ColorBack", "Launcher: back icon hide skipped");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
            owner.warn(e); // Optional: icon flash fix must never disable blur suppression.
        }
        // The static bridge that feeds the wallpaper zoom animator's blur frames.
        try {
            owner.deoptimize(depth.getDeclaredMethod("g", depth, float.class));
        } catch (ReflectiveOperationException | RuntimeException | XposedFrameworkError ignored) { }
        owner.log(Log.INFO, "ColorBack", "Launcher: wallpaper depth blur suppressed");
    }
}
