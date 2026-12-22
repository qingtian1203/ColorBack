package android.window;
public class ProxyOnBackInvokedDispatcher implements OnBackInvokedDispatcher {
    public final WindowOnBackInvokedDispatcher mActualDispatcher;
    public ProxyOnBackInvokedDispatcher(WindowOnBackInvokedDispatcher d) { mActualDispatcher = d; }
    public void registerOnBackInvokedCallback(int n, OnBackInvokedCallback cb) {
        mActualDispatcher.registerOnBackInvokedCallback(n, cb);
    }
    public void unregisterOnBackInvokedCallback(OnBackInvokedCallback cb) {
        mActualDispatcher.unregisterOnBackInvokedCallback(cb);
    }
}
