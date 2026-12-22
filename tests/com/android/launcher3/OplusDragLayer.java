package com.android.launcher3;

import android.animation.Animator;

/** On PMA120, both folder transitions start the animator before returning its pair. */
public final class OplusDragLayer {
    public record Pair(Object first) {}
    private Pair mLauncherContentAnimForFolder;
    public interface Prepare { void run() throws Throwable; }
    public Prepare prepare;
    public Animator next;
    public void showGaussianBlurViewForFolder() throws Throwable { transition(true); }
    public void hideGaussianBlurViewForFolder(boolean animate) throws Throwable { transition(animate); }
    private void transition(boolean animate) throws Throwable {
        mLauncherContentAnimForFolder = null;
        prepare.run();
        if (!animate) return;
        next.start();
        mLauncherContentAnimForFolder = new Pair(next);
    }
}
