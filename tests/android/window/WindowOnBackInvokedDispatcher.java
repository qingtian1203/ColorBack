package android.window;
import android.app.Activity;
import android.os.*;
import java.lang.ref.WeakReference;
import java.util.*;

public class WindowOnBackInvokedDispatcher implements OnBackInvokedDispatcher {
    final Activity host;
    public final Bundle config = new Bundle();
    public final Map<OnBackInvokedCallback,Integer> mAllCallbacks = new LinkedHashMap<>();
    public WindowOnBackInvokedDispatcher(Activity a) { host = a; }
    public Activity getPredictiveBackContext() { return host; }
    private Bundle getPredictiveBackBundle() { return config; }
    public OnBackInvokedCallback getTopCallback() {
        OnBackInvokedCallback best = null;
        for (OnBackInvokedCallback cb : mAllCallbacks.keySet())
            if (best == null || mAllCallbacks.get(cb) >= mAllCallbacks.get(best)) best = cb;
        return best;
    }
    public void registerOnBackInvokedCallback(int priority, OnBackInvokedCallback cb) { mAllCallbacks.put(cb, priority); }
    public void unregisterOnBackInvokedCallback(OnBackInvokedCallback cb) { mAllCallbacks.remove(cb); }
    public class OnBackInvokedCallbackWrapper {
        private final WeakReference<OnBackInvokedCallback> mCallback = new WeakReference<>(getTopCallback());
        private final Handler mHandler = new Handler(Looper.getMainLooper());
        public final BackProgressAnimator mProgressAnimator = new BackProgressAnimator();
        public void onBackStarted(BackMotionEvent e) {
            if (mCallback.get() instanceof OnBackAnimationCallback cb) mHandler.post(() -> cb.onBackStarted(new BackEvent(e)));
        }
        public void onBackProgressed(BackMotionEvent e) {
            if (mCallback.get() instanceof OnBackAnimationCallback cb) mHandler.post(() -> cb.onBackProgressed(new BackEvent(e)));
        }
        public void onBackInvoked() { mHandler.post(() -> mCallback.get().onBackInvoked()); }
        public void onBackCancelled() {
            if (mCallback.get() instanceof OnBackAnimationCallback cb) mHandler.post(cb::onBackCancelled);
        }
    }
}
