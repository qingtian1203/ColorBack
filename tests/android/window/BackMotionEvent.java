package android.window;
public record BackMotionEvent(int getSwipeEdge, float getProgress, float getTouchX) {
    public BackMotionEvent(boolean right) { this(right ? 1 : 0, 0f, 0f); }
    public boolean right() { return getSwipeEdge == 1; }
}
