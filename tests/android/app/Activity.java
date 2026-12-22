package android.app;
import android.view.Window;
import android.window.*;
public class Activity extends android.content.Context {
    public boolean focus=true, multi;
    public int commits;
    public final WindowOnBackInvokedDispatcher d = new WindowOnBackInvokedDispatcher(this);
    private final ProxyOnBackInvokedDispatcher proxy = new ProxyOnBackInvokedDispatcher(d);
    private final Window window = new Window();
    public final OnBackInvokedCallback system = new Activity$2(this);
    public Activity() { d.registerOnBackInvokedCallback(-1, system); }
    public String getPackageName() { return "example.app"; }
    public boolean isFinishing() { return false; }
    public boolean isDestroyed() { return false; }
    public boolean hasWindowFocus() { return focus; }
    public boolean isInMultiWindowMode() { return multi; }
    public boolean isInPictureInPictureMode() { return false; }
    public Window getWindow() { return window; }
    public OnBackInvokedDispatcher getOnBackInvokedDispatcher() { return proxy; }
    protected void onPostResume() {}
    protected void onPause() {}
}
final class Activity$2 implements OnBackInvokedCallback {
    private final Activity a;
    Activity$2(Activity a) { this.a = a; }
    public void onBackInvoked() { a.commits++; }
}
