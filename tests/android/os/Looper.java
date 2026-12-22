package android.os;
public final class Looper {
    private static final Looper UI = new Looper();
    public static Looper myLooper() { return UI; }
    public static Looper getMainLooper() { return UI; }
}
