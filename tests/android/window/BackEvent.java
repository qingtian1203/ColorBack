package android.window;
public record BackEvent(int getSwipeEdge, float getProgress, float getTouchX) {
    public BackEvent(BackMotionEvent e) { this(e.getSwipeEdge(), e.getProgress(), e.getTouchX()); }
}
