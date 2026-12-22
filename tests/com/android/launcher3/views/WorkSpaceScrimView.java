package com.android.launcher3.views;
public final class WorkSpaceScrimView {
    public int iconBlurCalls;
    public void setIconBlur(float value, boolean animate) { iconBlurCalls++; }
}
