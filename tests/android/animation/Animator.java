package android.animation;

import java.util.ArrayList;
import java.util.List;

public class Animator {
    public interface AnimatorListener { void onAnimationEnd(Animator animation); }
    private final List<AnimatorListener> listeners = new ArrayList<>();
    private boolean started;
    public void addListener(AnimatorListener listener) { listeners.add(listener); }
    public void removeListener(AnimatorListener listener) { listeners.remove(listener); }
    public boolean isStarted() { return started; }
    public void start() { started = true; }
    public void end() {
        started = false;
        for (var listener : List.copyOf(listeners)) listener.onAnimationEnd(this);
    }
    public void cancel() { end(); }
}
