package android.view;
import java.util.*;
public class ViewGroup extends View {
    private final List<View> children = new ArrayList<>();
    public static class LayoutParams {
        public final int width, height;
        public LayoutParams(int width, int height) { this.width=width; this.height=height; }
    }
    public void addView(View v) { children.add(v); v.parent=this; }
    public void addView(View v, LayoutParams params) { v.setLayoutParams(params); addView(v); }
    public void removeView(View v) { children.remove(v); if (v.parent==this) v.parent=null; }
    public List<View> children() { return children; }
    public int getChildCount() { return children.size(); }
    public View getChildAt(int i) { return children.get(i); }
    public int indexOfChild(View child) { return children.indexOf(child); }
    public int getScrollX() { return 0; }
}
