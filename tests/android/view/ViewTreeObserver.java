package android.view;
public final class ViewTreeObserver {
    public interface OnGlobalLayoutListener { void onGlobalLayout(); }
    public interface OnWindowFocusChangeListener { void onWindowFocusChanged(boolean focused); }
    public OnGlobalLayoutListener listener;
    public OnWindowFocusChangeListener focus;
    public void addOnWindowFocusChangeListener(OnWindowFocusChangeListener l) { focus=l; }
    public void removeOnWindowFocusChangeListener(OnWindowFocusChangeListener l) { if(focus==l) focus=null; }
    public boolean isAlive() { return true; }
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener l) { listener=l; }
    public void removeOnGlobalLayoutListener(OnGlobalLayoutListener l) { if(listener==l) listener=null; }
}
