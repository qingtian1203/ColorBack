package com.android.launcher3.anim.iconsurfacemanager.api;
public final class IconSurfaceVisibilityCoordinator {
    public int hideCalls;
    public void hideIcon(int id, com.android.launcher3.Launcher launcher, boolean animate) { hideCalls++; }
}
