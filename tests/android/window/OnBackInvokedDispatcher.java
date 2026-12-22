package android.window;
public interface OnBackInvokedDispatcher {
    int PRIORITY_DEFAULT = 0;
    void registerOnBackInvokedCallback(int n, OnBackInvokedCallback cb);
    void unregisterOnBackInvokedCallback(OnBackInvokedCallback cb);
}
