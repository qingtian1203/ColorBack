package com.android.launcher3;

/** Only the predictive-back path enters this controller, not swipe-up-to-home. */
public final class QuickstepTransitionManager {
    private final Controller controller = new Controller();
    public Controller getBackAnimationController() { return controller; }

    public interface Visibility { void apply(boolean visible) throws Throwable; }
    public static final class Controller {
        public android.view.View L;
        public int R = -1;
        public Visibility action;
        public final void v(boolean visible) throws Throwable { action.apply(visible); }
    }
}
