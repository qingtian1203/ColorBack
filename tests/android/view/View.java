package android.view;
import android.os.*;
public class View {
    public static final int VISIBLE=0;
    public int width=1000, height=2000, visibility, screenX, screenY;
    public boolean attached=true;
    public boolean clipped;
    public boolean getGlobalVisibleRect(android.graphics.Rect out) {
        out.left=screenX; out.top=screenY; out.bottom=screenY+height;
        out.right=screenX+(clipped ? 0 : width);
        return isShown() && !clipped;
    }
    private float x;
    ViewGroup parent;
    public final WindowInsets insets = new WindowInsets();
    private final ViewTreeObserver tree = new ViewTreeObserver();
    private final Handler handler = new Handler(Looper.getMainLooper());
    public boolean isShown() { return visibility == 0 && attached && (parent == null || parent.isShown()); }
    public int getVisibility() { return visibility; }
    public float getAlpha() { return 1; }
    public float getZ() { return 0; }
    public int getTop() { return 0; }
    public int getLeft() { return 0; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public float getScaleX() { return 1; }
    public float getTranslationX() { return x; }
    public void setTranslationX(float now) { x=now; }
    public Object getAnimation() { return null; }
    public Object getParent() { return parent; }
    public boolean isAttachedToWindow() { return attached; }
    public WindowInsets getRootWindowInsets() { return insets; }
    public ViewTreeObserver getViewTreeObserver() { return tree; }
    public void postOnAnimation(Runnable r) { handler.postDelayed(r,16); }
    public boolean postDelayed(Runnable r, long d) { return handler.postDelayed(r,d); }
    public void removeCallbacks(Runnable r) { handler.removeCallbacks(r); }
}
