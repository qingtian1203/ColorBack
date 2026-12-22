package com.android.wm.shell.back;
import android.view.RemoteAnimationTarget;
import android.view.SurfaceControl;
public final class CrossTaskBackAnimation {
    public final BackAnimationRunner mBackAnimationRunner;
    public final BackAnimationBackground mBackground = new BackAnimationBackground();
    public final SurfaceControl.Transaction mTransaction = new SurfaceControl.Transaction();
    public RemoteAnimationTarget mClosingTarget = new RemoteAnimationTarget(), mEnteringTarget = new RemoteAnimationTarget();
    public SurfaceControl mScrimLayer;
    public CrossTaskBackAnimation(BackAnimationRunner runner) { mBackAnimationRunner = runner; }
    public void startBackAnimation() {
        if (mEnteringTarget == null || mClosingTarget == null) return;
        mScrimLayer = new SurfaceControl();
        mBackground.mBackgroundSurface = new SurfaceControl();
    }
    public final class Runner { public void onAnimationStart() { startBackAnimation(); } }
}
