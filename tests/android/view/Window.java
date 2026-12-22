package android.view;
public class Window {
    public final ViewGroup content = new ViewGroup();
    private final WindowManager.LayoutParams attrs = new WindowManager.LayoutParams();
    public WindowManager.LayoutParams getAttributes() { return attrs; }
    public View findViewById(int id) { return content; }
    public View getDecorView() { return content; }
}
