package com.android.launcher3.anim.iconsurfacemanager.loader;
public class IconDrawableLoader {
    public boolean hideOriginal;
    public int hideCalls;
    public boolean isHideOriginal() { return hideOriginal; }
    public void hideOriginalIcon(com.android.launcher3.Launcher launcher, boolean opening) { hideCalls++; }
}
