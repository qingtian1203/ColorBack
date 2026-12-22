package local.pma120.colorback;

import android.util.Log;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.error.XposedFrameworkError;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** ColorOS blurs the launcher's wallpaper surface while an app exits to home
 * (OplusDepthController.setBlur). On a fast return that depth blur collapses
 * into a one-frame flash. Runs in the 系统桌面 scope. Wallpaper zoom stays stock. */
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
        FolderMotion folders = new FolderMotion();
        folders.install(owner, loader);
        // Never swallow resets: the launcher clears the previous effect before
        // opening a folder and may submit its last zero after animation end.
        owner.hook(blur).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if ((float)chain.getArg(0) > 0f && folders.suppress(owner.policy())) return false;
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
            int radius = m.getParameterTypes()[0] == view ? 1 : 2;
            owner.hook(m).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if ((int)chain.getArg(radius) > 0 && folders.suppress(owner.policy())) return null;
                return chain.proceed();
            });
        }
        Method transaction = tx.getDeclaredMethod("setBackgroundBlurRadius", surface, int.class);
        if (Modifier.isStatic(transaction.getModifiers()) || transaction.getReturnType() != tx)
            throw new NoSuchMethodException("Transaction.setBackgroundBlurRadius");
        owner.hook(transaction).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if ((int)chain.getArg(1) > 0 && folders.suppress(owner.policy())) return chain.getThisObject();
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
        for (Method m : new Method[]{instant, iconBlur, iconInstant}) {
            owner.hook(m).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if ((float)chain.getArg(0) > 0f && folders.suppress(owner.policy())) return null;
                return chain.proceed();
            });
        }
        for (Method m : new Method[]{currentBlur, currentIcon}) {
            owner.hook(m).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain ->
                    folders.suppress(owner.policy()) ? 0f : chain.proceed());
        }
        try {
            installBackIcons(owner, loader);
            owner.log(Log.INFO, "ColorBack", "Launcher: icon guard scoped to predictive back");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
            owner.warn(e); // Optional: icon flash fix must never disable blur suppression.
        }
        try {
            installAsyncIcons(owner, loader);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
            owner.warn(e); // Same: independent optional block.
        }
        // The static bridge that feeds the wallpaper zoom animator's blur frames.
        try {
            owner.deoptimize(depth.getDeclaredMethod("g", depth, float.class));
        } catch (ReflectiveOperationException | RuntimeException | XposedFrameworkError ignored) { }
        if (folders.ready()) owner.log(Log.INFO, "ColorBack", "Launcher: wallpaper depth blur suppressed");
    }

    /** Swipe-up needs the original icon hidden while the floating icon lands.
     * Only the predictive-back controller's synchronous hide is redundant. */
    private static void installBackIcons(Entry owner, ClassLoader loader) throws ReflectiveOperationException {
        String base = "com.android.launcher3.";
        Class<?> transitions = Class.forName(base + "QuickstepTransitionManager", false, loader);
        Class<?> back = transitions.getDeclaredMethod("getBackAnimationController").getReturnType();
        // PMA120: LauncherBackAnimationController.v(false) locates the view and
        // creates a record before hiding it. v(true) restores and frees the record.
        Method visibility = back.getDeclaredMethod("v", boolean.class);
        Field view = back.getDeclaredField("L"), record = back.getDeclaredField("R");
        if (view.getType() != android.view.View.class || record.getType() != int.class
                || Modifier.isStatic(view.getModifiers()) || Modifier.isStatic(record.getModifiers()))
            throw new NoSuchFieldException("back icon target");
        view.setAccessible(true);
        record.setAccessible(true);
        Class<?> icon = Class.forName(base + "anim.iconsurfacemanager.api.IconSurfaceVisibilityCoordinator", false, loader);
        Class<?> bubble = Class.forName(base + "OplusBubbleTextView", false, loader);
        Method hide = icon.getDeclaredMethod("hideIcon", int.class,
                Class.forName(base + "Launcher", false, loader), boolean.class);
        Method visible = bubble.getDeclaredMethod("setIconVisibleForFIView", boolean.class);
        for (Method m : new Method[]{visibility, hide, visible}) {
            if (m.getReturnType() != void.class || Modifier.isStatic(m.getModifiers()))
                throw new NoSuchMethodException("back icon visibility");
        }

        // Install the scope last: even a partial install must leave stock hides intact.
        ThreadLocal<Object> hiding = new ThreadLocal<>();
        owner.hook(hide).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object current = hiding.get();
            if (current != null && Boolean.TRUE.equals(chain.getArg(2))) {
                int id = record.getInt(current);
                if (id != -1 && Integer.valueOf(id).equals(chain.getArg(0))) return null;
            }
            return chain.proceed();
        });
        owner.hook(visible).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object current = hiding.get();
            if (current != null && Boolean.FALSE.equals(chain.getArg(0))
                    && view.get(current) == chain.getThisObject()) return null;
            return chain.proceed();
        });
        owner.hook(visibility).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Policy p = owner.policy();
            boolean guard = p.enabled && p.home && p.excluded.isEmpty() && Boolean.FALSE.equals(chain.getArg(0));
            Object previous = hiding.get();
            hiding.set(guard ? chain.getThisObject() : null);
            try { return chain.proceed(); }
            finally {
                if (previous == null) hiding.remove();
                else hiding.set(previous);
            }
        });
    }

    /** The launcher hides the original icon a second time once the floating
     * icon surface has loaded, after the back function has returned. Only
     * transitions flagged to hide the original icon are redundant: swipe-up
     * and app launch keep their own hides, so their flag stays false. */
    private static void installAsyncIcons(Entry owner, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> launcher = Class.forName("com.android.launcher3.Launcher", false, loader);
        Class<?> drawer = Class.forName("com.android.launcher3.anim.iconsurfacemanager.loader.IconDrawableLoader", false, loader);
        Class<?> floating = Class.forName("com.android.launcher3.views.OplusFloatingIconView", false, loader);
        Method hide = drawer.getDeclaredMethod("hideOriginalIcon", launcher, boolean.class);
        Method flagged = drawer.getDeclaredMethod("isHideOriginal");
        Method view = floating.getDeclaredMethod("hideOriginalIcon", android.view.View.class);
        Method viewFlag = floating.getMethod("getHideOriginal");
        if (hide.getReturnType() != void.class || Modifier.isStatic(hide.getModifiers())
                || flagged.getReturnType() != boolean.class || Modifier.isStatic(flagged.getModifiers())
                || view.getReturnType() != void.class || Modifier.isStatic(view.getModifiers())
                || viewFlag.getReturnType() != boolean.class || Modifier.isStatic(viewFlag.getModifiers()))
            throw new NoSuchMethodException("async icon hide");
        Method[] flags = {flagged, viewFlag};
        Method[] hooks = {hide, view};
        for (int i = 0; i < hooks.length; i++) {
            Method method = hooks[i], flag = flags[i];
            owner.hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Policy p = owner.policy();
                if (p.enabled && p.home && p.excluded.isEmpty()) {
                    try {
                        if (Boolean.TRUE.equals(flag.invoke(chain.getThisObject()))) return null;
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                        owner.warn(e); // Unknown state: keep the stock hide.
                    }
                }
                return chain.proceed();
            });
        }
        owner.log(Log.INFO, "ColorBack", "Launcher: async close icon hide skipped");
    }
}
