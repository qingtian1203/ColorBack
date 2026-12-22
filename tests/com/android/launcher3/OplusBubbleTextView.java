package com.android.launcher3;
public class OplusBubbleTextView extends android.view.View {
    public int hideCalls, showCalls;
    public void setIconVisibleForFIView(boolean visible) { if (visible) showCalls++; else hideCalls++; }
}
