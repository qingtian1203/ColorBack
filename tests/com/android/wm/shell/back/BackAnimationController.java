package com.android.wm.shell.back;
import android.content.Context;
import android.util.SparseArray;
import android.window.*;
public final class BackAnimationController {
    public final ShellBackAnimationRegistry mShellBackAnimationRegistry;
    public final SparseArray<Object> mRemoteTransitionDefinition = new SparseArray<>();
    public final BackTouchTracker mCurrentTracker = new BackTouchTracker();
    public BackNavigationInfo mBackNavigationInfo;
    private final Context context = new Context();
    public Context getContext() { return context; }
    public BackAnimationController(ShellBackAnimationRegistry r) { mShellBackAnimationRegistry=r; }
    private void startBackNavigation(BackTouchTracker t) {}
    private void onBackNavigationInfoReceived(BackNavigationInfo nav,BackTouchTracker t) {}
    public void finishBackNavigation(boolean commit) { mBackNavigationInfo=null; }
}
