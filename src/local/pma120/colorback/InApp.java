package local.pma120.colorback;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewTreeObserver;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.error.XposedFrameworkError;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/** Optional main-process adapter. No touch monitoring, app method hooks or synthesized back events. */
final class InApp {
    static final String WECHAT = "com.tencent.mm";
    static final String LAUNCHER = WECHAT + ".ui.LauncherUI";
    private static final int START = 0, MOVE = 1, CANCEL = 2, COMMIT = 3;
    private final Entry owner;
    private final String pkg;
    private final Class<?> wrapper, motion, animator;
    private final Field dispatcher, callback, handler, animation, priorities, actual;
    private final Method context, top, bundle, edge, progress, touch, y;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean ready;
    // Only the main looper touches state below.
    private Object active, localAnimator;
    private Activity activity;
    private int side;
    private Float startY;
    private long deadline;
    private Reveal current;
    private ArrowHint arrow;
    private ChatWatch watch;
    private boolean loggedStart, loggedLight, loggedLayers;

    InApp(Entry owner, String pkg, ClassLoader loader) throws ReflectiveOperationException {
        this.owner = owner;
        this.pkg = pkg;
        Class<?> window = Class.forName("android.window.WindowOnBackInvokedDispatcher", false, loader);
        Class<?> proxy = Class.forName("android.window.ProxyOnBackInvokedDispatcher", false, loader);
        wrapper = Class.forName(window.getName() + "$OnBackInvokedCallbackWrapper", false, loader);
        motion = Class.forName("android.window.BackMotionEvent", false, loader);
        animator = Class.forName("android.window.BackProgressAnimator", false, loader);
        dispatcher = field(wrapper, "this$0");
        callback = field(wrapper, "mCallback");
        handler = field(wrapper, "mHandler");
        animation = field(wrapper, "mProgressAnimator");
        priorities = field(window, "mAllCallbacks");
        actual = field(proxy, "mActualDispatcher");
        context = method(window, "getPredictiveBackContext");
        top = method(window, "getTopCallback");
        bundle = method(window, "getPredictiveBackBundle");
        edge = method(motion, "getSwipeEdge");
        progress = method(motion, "getProgress");
        touch = method(motion, "getTouchX");
        Method touchY = null;
        try { touchY = method(motion, "getTouchY"); } catch (ReflectiveOperationException missing) { /* optional */ }
        y = touchY;
    }

    private static Field field(Class<?> c, String name) throws ReflectiveOperationException {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static Method method(Class<?> c, String name) throws ReflectiveOperationException {
        Method m = c.getDeclaredMethod(name);
        m.setAccessible(true);
        return m;
    }

    void install() throws ReflectiveOperationException {
        observe(CANCEL, wrapper.getDeclaredMethod("onBackCancelled"));
        observe(COMMIT, wrapper.getDeclaredMethod("onBackInvoked"));
        observe(MOVE, wrapper.getDeclaredMethod("onBackProgressed", motion));
        observe(START, wrapper.getDeclaredMethod("onBackStarted", motion));
        // Some AndroidX callbacks get progress generated in ViewRoot rather than via Binder.
        owner.hook(animator.getDeclaredMethod("onBackProgressed", motion))
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    if (ready && Looper.myLooper() == main.getLooper() && chain.getThisObject() == localAnimator)
                        dispatch(MOVE, active, chain.getArg(0));
                    return result;
                });
        ready = true;
        if (WECHAT.equals(pkg)) {
            try {
                // No permanent back callback on the WeChat home screen.
                owner.hook(Activity.class.getDeclaredMethod("onPause"))
                        .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                            if (activity == chain.getThisObject()) reset(false);
                            if (watch != null && chain.getThisObject() == watch.host) stopWatch();
                            return chain.proceed();
                        });
                owner.hook(Activity.class.getDeclaredMethod("onPostResume"))
                        .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                            Object result = chain.proceed();
                            Activity host = (Activity) chain.getThisObject();
                            if (enabled() && host.getClass().getName().startsWith(WECHAT + ".ui.chatting."))
                                report(host, Trace.SEPARATE);
                            if (LAUNCHER.equals(host.getClass().getName()) && enabled()) {
                                stopWatch();
                                owner.trace.emit(host, Trace.HOST);
                                watch = new ChatWatch(host);
                                watch.start();
                            }
                            return result;
                        });
            } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
                owner.warn(e);
            }
        }
    }

    private void observe(int kind, Method target) {
        owner.hook(target).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            // Enqueue on the SAME handler before the framework enqueues its own callback.
            // In particular restore X before the app performs its navigation on commit.
            try {
                Object token = chain.getThisObject();
                Handler h = (Handler) handler.get(token);
                Object cb = original(token);
                if (ready && h.getLooper() == main.getLooper()
                        && !(cb instanceof ChatRelay)
                        && (kind != MOVE || !(cb instanceof OnBackAnimationCallback))) {
                    Object event = kind == START || kind == MOVE ? chain.getArg(0) : null;
                    h.post(() -> dispatch(kind, token, event));
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { owner.warn(e); }
            return chain.proceed();
        });
    }

    private Object original(Object token) throws IllegalAccessException {
        return ((WeakReference<?>) callback.get(token)).get();
    }

    private Object window(Activity a) throws IllegalAccessException {
        OnBackInvokedDispatcher d = a.getOnBackInvokedDispatcher();
        return actual.getDeclaringClass().isInstance(d) ? actual.get(d) : d;
    }

    private boolean enabled() {
        Policy p = owner.policy();
        return p.allowsPage(pkg);
    }

    private static boolean permitted(Bundle b) {
        return b == null || (!b.getBoolean("isDisableAnim", false) && b.getInt("enable", -1) != 0
                && b.getInt("whitelist_enforce", -1) != 0);
    }

    private void dispatch(int kind, Object token, Object event) {
        try {
            if (kind == START) {
                reset(false);
                if (!enabled()) return;
                int swipe = (int) edge.invoke(event);
                if (swipe != 0 && swipe != 1) return;
                startY = y == null ? null : (Float) y.invoke(event);
                Object d = dispatcher.get(token), cb = original(token);
                if (cb == null || top.invoke(d) != cb) return;
                Object source = context.invoke(d);
                Activity a = source instanceof Activity host ? host : watch == null ? null : watch.host;
                if (a == null || !pkg.equals(a.getPackageName()) || window(a) != d || Reveal.content(a) == null
                        || !permitted((Bundle) bundle.invoke(d))) {
                    report(a, Trace.BLOCK);
                    return;
                }
                Object priority = ((Map<?, ?>) priorities.get(d)).get(cb);
                if (!(priority instanceof Integer n) || (n != 0 && n != -1)
                        || cb.getClass().getName().startsWith("android.view.Ime")
                        || cb.getClass().getName().startsWith("android.window.Ime")) return;
                begin(token, a, swipe, cb instanceof OnBackAnimationCallback ? animation.get(token) : null);
            } else if (token != null && token == active) {
                if (kind != MOVE || !enabled()) { reset(kind == CANCEL); return; }
                drag((int) edge.invoke(event), (float) progress.invoke(event), (float) touch.invoke(event));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
            reset(false);
            owner.warn(e);
        }
    }

    private void report(Activity a, int code) {
        if (WECHAT.equals(pkg)) owner.trace.emit(a, code);
    }

    private void begin(Object token, Activity a, int swipe, Object local) {
        active = token;
        activity = a;
        side = swipe;
        localAnimator = local;
        deadline = SystemClock.uptimeMillis() + 4000;
        main.postDelayed(expire, 4000);
        report(a, Trace.START);
        if (!loggedStart) { loggedStart = true; note("start"); }
    }

    private void drag(int swipe, float p, float touchX) {
        if (swipe != side || !Float.isFinite(p) || !enabled()) { reset(false); return; }
        boolean first = current == null;
        if (first) {
            if (p <= 0) return;
            current = Reveal.create(activity, WECHAT.equals(pkg), side);
            if (current == null) { reset(false); return; }
        }
        if (!current.move(p, touchX)) { reset(false); return; }
        deadline = SystemClock.uptimeMillis() + 4000;
        if (first) report(activity, current.layered() ? Trace.LAYERS : Trace.LIGHT);
        if (arrow == null && owner.policy().arrow) arrow = ArrowHint.show(activity, side, startY);
        if (arrow != null) arrow.update(p);
        if (current.layered()) {
            if (!loggedLayers) { loggedLayers = true; note("layers"); }
        } else if (!loggedLight) { loggedLight = true; note("light"); }
    }

    private void note(String mode) {
        owner.log(Log.INFO, "ColorBack", "In-app: " + mode);
    }

    private final Runnable expire = this::expire;

    private void expire() {
        long remaining = deadline - SystemClock.uptimeMillis();
        if (active != null && remaining > 0) main.postDelayed(expire, remaining);
        else reset(false);
    }

    private void reset(boolean animate) {
        main.removeCallbacks(expire);
        if (active != null && current == null) report(activity, Trace.DROPPED);
        active = localAnimator = activity = null;
        ArrowHint hint = arrow;
        arrow = null;
        if (hint != null) {
            if (animate) hint.cancel();
            else hint.remove();
        }
        if (current != null) {
            if (animate) {
                main.postDelayed(expire, 250); // release the view even if detached during the spring
                current.cancel();
            } else { current.restore(); current = null; }
        }
    }

    void refresh() {
        main.post(() -> {
            if (!enabled()) { reset(false); stopWatch(); }
            else if (watch != null) { watch.last = 0; watch.onGlobalLayout(); }
        });
    }

    private void stopWatch() {
        ChatWatch old = watch;
        watch = null;
        if (old != null) old.stop();
    }

    /** Direct SDK animation callbacks. Do not rely on observing a plain callback's Binder traffic.
     * No press synthesis: the default callback is forwarded exactly once, even with no start. */
    private final class ChatRelay implements OnBackAnimationCallback {
        final ChatWatch source;
        final OnBackInvokedCallback original;
        ChatRelay(ChatWatch source, OnBackInvokedCallback original) {
            this.source = source; this.original = original;
        }
        @Override public void onBackStarted(BackEvent event) {
            try {
                if (watch != source || source.relay != this || !enabled()) return;
                reset(false);
                int edge = event.getSwipeEdge();
                if (edge != 0 && edge != 1) return;
                startY = event.getTouchY();
                Object d = window(source.host);
                if (d == null || top.invoke(d) != this || !allowedRelay((Bundle) bundle.invoke(d))) {
                    source.onGlobalLayout();
                    return;
                }
                View root = Reveal.content(source.host);
                if (root == null || Reveal.chatMarker(root) == null) { source.onGlobalLayout(); return; }
                begin(this, source.host, edge, null);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError | XposedFrameworkError e) {
                reset(false); owner.warn(e);
            }
        }
        @Override public void onBackProgressed(BackEvent event) {
            try {
                if (active == this) drag(event.getSwipeEdge(), event.getProgress(), event.getTouchX());
            } catch (RuntimeException | LinkageError | XposedFrameworkError e) { reset(false); owner.warn(e); }
        }
        @Override public void onBackCancelled() { if (active == this) reset(true); }
        @Override public void onBackInvoked() {
            try { if (active == this) reset(false); }
            finally {
                try { original.onBackInvoked(); }
                finally { if (watch == source) source.onGlobalLayout(); }
            }
        }
    }

    private static boolean allowedRelay(Bundle b) {
        return b != null && permitted(b) && b.getInt("enable", -1) == 1 && b.getInt("whitelist_enforce", -1) == 1;
    }

    /** When only the platform default is registered, the OS can mistake the chat for a
     * home gesture. Temporarily classify just that embedded page as an app callback.
     * Never replace/forward a custom app, keyboard, overlay or animation callback.
     */
    private final class ChatWatch implements ViewTreeObserver.OnGlobalLayoutListener,
            ViewTreeObserver.OnWindowFocusChangeListener {
        final Activity host;
        final View decor;
        final Runnable check = this::sync;
        private boolean queued;
        // A fragment entry animation can finish using translation alone, with no final layout event.
        final Runnable settled = () -> { if (!queued && watch == this) sync(); };
        private OnBackInvokedCallback relay;
        private int last;

        private void state(int code) {
            if (last != code) { last = code; report(host, code); }
        }

        ChatWatch(Activity host) { this.host = host; decor = host.getWindow().getDecorView(); }

        void start() {
            decor.getViewTreeObserver().addOnGlobalLayoutListener(this);
            decor.getViewTreeObserver().addOnWindowFocusChangeListener(this);
            onGlobalLayout();
        }

        @Override public void onWindowFocusChanged(boolean focused) {
            onGlobalLayout();
        }

        @Override public void onGlobalLayout() {
            if (watch != this) return;
            if (!queued) queued = main.postDelayed(check, 48);
            main.removeCallbacks(settled);
            main.postDelayed(settled, 420);
        }

        private void sync() {
            queued = false;
            if (watch != this) return;
            try {
                // Keep the callback stable while its window is consuming this gesture.
                if (active != null && host == activity) { onGlobalLayout(); return; }
                View root = enabled() ? Reveal.content(host) : null;
                if (root == null) {
                    if (host.hasWindowFocus()) state(Trace.BLOCK);
                    remove();
                    return;
                }
                if (Reveal.chatMarker(root) == null) { state(Trace.WAIT); remove(); return; }
                if (last == 0 || last == Trace.WAIT) state(Trace.CHAT);
                Object d = window(host);
                if (d == null) { state(Trace.NO_CALLBACK); remove(); return; }
                Bundle b = (Bundle) bundle.invoke(d);
                if (!permitted(b) || (relay != null && !allowedRelay(b))) {
                    state(Trace.BLOCK);
                    remove();
                    return;
                }
                Object cb = top.invoke(d);
                if (relay != null) {
                    if (cb != relay) { remove(); state(Trace.CUSTOM); }
                    else state(Trace.ARMED);
                    return;
                }
                if (cb == null) { state(Trace.NO_CALLBACK); return; }
                if (!(cb instanceof OnBackInvokedCallback original) || !cb.getClass().getName().equals("android.app.Activity$2")
                        || !Integer.valueOf(-1).equals(((Map<?, ?>) priorities.get(d)).get(cb))) {
                    state(Trace.CUSTOM);
                    return;
                }
                // The marker, not the ROM's heuristic isOverride flag, identifies the embedded chat.
                if (!allowedRelay(b)) {
                    state(Trace.BLOCK);
                    return;
                }
                relay = new ChatRelay(this, original);
                host.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_DEFAULT, relay);
                if (top.invoke(d) != relay) { remove(); state(Trace.NO_CALLBACK); }
                else state(Trace.ARMED);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                stopWatch();
                owner.warn(e);
            }
        }

        void remove() {
            if (relay == null) return;
            host.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(relay);
            relay = null;
        }

        void stop() {
            main.removeCallbacks(check);
            main.removeCallbacks(settled);
            try {
                remove();
                ViewTreeObserver tree = decor.getViewTreeObserver();
                if (tree.isAlive()) {
                    tree.removeOnGlobalLayoutListener(this);
                    tree.removeOnWindowFocusChangeListener(this);
                }
            } catch (RuntimeException | LinkageError e) { owner.warn(e); }
        }
    }
}
