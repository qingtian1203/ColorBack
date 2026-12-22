package android.view;
import java.util.*;
public class ViewGroup extends View {
    private final List<View> children = new ArrayList<>();
    public void addView(View v) { children.add(v); v.parent=this; }
    public int getChildCount() { return children.size(); }
    public View getChildAt(int i) { return children.get(i); }
    public int indexOfChild(View child) { return children.indexOf(child); }
    public int getScrollX() { return 0; }
}
