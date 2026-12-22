package com.android.launcher3.uioverrides.states;
public class OplusDepthController {
    public int blurCalls, instantCalls;
    public int iconInstantCalls;
    public float blur = 0.4f, iconBlur = 0.3f;
    public boolean setBlur(float value, boolean mirror) { blurCalls++; return true; }
    public void setBlurWithoutAnim(float value, boolean mirror) { instantCalls++; }
    public void setIconBlurWithoutAnim(float value, boolean mirror) { iconInstantCalls++; }
    public float getCurrentBlur() { return blur; }
    public float getCurrentIconBlur() { return iconBlur; }
}
