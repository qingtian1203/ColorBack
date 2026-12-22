package android.os;
public final class SystemClock {
    static long clock = 100;
    public static long uptimeMillis() { return clock; }
}
