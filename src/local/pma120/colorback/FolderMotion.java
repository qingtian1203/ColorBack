package local.pma120.colorback;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.util.Log;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.error.XposedFrameworkError;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** On PMA120 the folder's 1.0 ↔ 0.92 mirror scale travels in the same
 * OplusBlurParam transaction as its blur. Let the launcher own those frames. */
final class FolderMotion extends AnimatorListenerAdapter {
    // The drag layer starts/cancels animations on the UI thread. Render callbacks
    // can read this state elsewhere. Never retain a launcher, view or animator.
    private volatile int preparing;
    private volatile WeakReference<Animator> playing;
    private volatile boolean ready;

    boolean ready() { return ready; }

    boolean suppress(Policy policy) {
        if (!ready || !policy.enabled || !policy.home || preparing != 0) return false;
        WeakReference<Animator> current = playing;
        return current == null || current.get() == null;
    }

    void install(Entry owner, ClassLoader loader) {
        try {
            Class<?> layer = Class.forName("com.android.launcher3.OplusDragLayer", false, loader);
            Method show = layer.getDeclaredMethod("showGaussianBlurViewForFolder");
            Method hide = layer.getDeclaredMethod("hideGaussianBlurViewForFolder", boolean.class);
            Field pair = layer.getDeclaredField("mLauncherContentAnimForFolder");
            // Kotlin Pair.first is the primary animator, for both
            // the AnimatorSet and the render-node variant. The second can be null.
            Field first = pair.getType().getDeclaredField("first");
            if (Modifier.isStatic(pair.getModifiers()) || Modifier.isStatic(first.getModifiers())
                    || first.getType() != Object.class || Modifier.isStatic(show.getModifiers())
                    || Modifier.isStatic(hide.getModifiers()) || show.getReturnType() != void.class
                    || hide.getReturnType() != void.class) throw new NoSuchMethodException("folder animation");
            pair.setAccessible(true);
            first.setAccessible(true);
            for (Method m : new Method[]{show, hide}) {
                owner.hook(m).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (!ready) return chain.proceed();
                    // The first frame and the seed reads happen inside the call.
                    preparing++;
                    try {
                        Object result = chain.proceed();
                        try {
                            Object value = pair.get(chain.getThisObject());
                            watch(value == null ? null : (Animator)first.get(value));
                        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                            ready = false;
                            owner.warn(e);
                        }
                        return result;
                    } finally { preparing--; }
                });
            }
            ready = true;
            // ART may inline the short drag-layer entry points into these callers.
            try {
                Class<?> folder = Class.forName("com.android.launcher3.folder.Folder", false, loader);
                owner.deoptimize(folder.getDeclaredMethod("animateOpen", int.class, java.util.List.class));
                owner.deoptimize(folder.getDeclaredMethod("handleClose", boolean.class));
                Class<?> ext = Class.forName("com.android.launcher3.folder.FolderExtImplV2", false, loader);
                owner.deoptimize(ext.getDeclaredMethod("fadeGaussianBlurState", boolean.class, boolean.class));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError ignored) { }
            owner.log(Log.INFO, "ColorBack", "Launcher: stock folder motion preserved");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
            // If the ROM has changed, don't suppress the launcher's shared blur pipeline.
            owner.warn(e);
        }
    }

    private void watch(Animator animator) {
        playing = null;
        if (animator == null || !animator.isStarted()) return; // immediate close or animations off
        animator.addListener(this);
        playing = new WeakReference<>(animator);
    }

    @Override public void onAnimationEnd(Animator animator) {
        // Android also ends a cancelled animation. A replacement may already be playing.
        WeakReference<Animator> current = playing;
        if (current != null && current.get() == animator) playing = null;
        animator.removeListener(this);
    }
}
