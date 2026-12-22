package com.android.wm.shell.back;
import android.graphics.PointF;
import android.view.SurfaceControl;
import android.window.BackMotionEvent;

/** Minimal fake: expose the same field and method types and queue test coordinates. */
public final class CrossBackAnimationExt {
    private boolean mIsRightEdge;
    public String mClosingPackageName = "example.reader";
    private final SurfaceControl.Transaction mTransaction = new SurfaceControl.Transaction();
    public float mCurrentClosingSpringPos, mCurrentOpenSpringPos;
    public final PointF mTempPoint = new PointF();
    public void onBackStarted(BackMotionEvent e) { mIsRightEdge = e.right(); }
    private void position(SurfaceControl s, float x) {
        if (s != null && s.isValid()) mTransaction.setPosition(s, x, 0);
    }
    private void applyTransformClosingTarget(SurfaceControl s) { position(s, mCurrentClosingSpringPos); }
    private void applyTransformForOpeningTarget(SurfaceControl s) { position(s, mCurrentOpenSpringPos); }
    private void applyTransformForCommitClosingTarget(SurfaceControl s) { position(s, mTempPoint.x); }
    private void applyTransformForCommitOpeningTarget(SurfaceControl s) { position(s, mCurrentOpenSpringPos); }
    private void initSpringAnimationOnProgress() {}
}
