package com.android.wm.shell.back;
import android.util.SparseArray;

/** Test double mirroring the five-argument constructor and public registration API. */
public final class ShellBackAnimationRegistry {
    public final SparseArray<Object> mAnimationDefinition = new SparseArray<>();
    private final ShellBackAnimation mCrossTaskAnimation;

    public ShellBackAnimationRegistry(ShellBackAnimation crossActivity, ShellBackAnimation crossTask,
                                      ShellBackAnimation dialog, ShellBackAnimation customize,
                                      ShellBackAnimation returnToHome) {
        mCrossTaskAnimation = crossTask;
        if (crossTask != null) mAnimationDefinition.set(3, crossTask.getRunner());
        if (returnToHome != null) mAnimationDefinition.set(1, returnToHome.getRunner());
    }

    public void registerAnimation(int type, BackAnimationRunner runner) {
        mAnimationDefinition.set(type, runner);
    }

    public void unregisterAnimation(int type) {
        mAnimationDefinition.remove(type);
    }
}
