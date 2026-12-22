package android.view;
public class WindowInsets {
    public boolean keyboard;
    public boolean isVisible(int mask) { return keyboard; }
    public static final class Type { public static int ime() { return 8; } }
}
