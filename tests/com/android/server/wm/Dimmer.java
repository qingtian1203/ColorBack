package com.android.server.wm;
public class Dimmer {
    public int calls, lastBlur;
    public void adjustAppearance(WindowState w, float alpha, int blur) { adjustAppearance(w, alpha, blur, 0L); }
    public void adjustAppearance(WindowState w, float alpha, int blur, long color) { calls++; lastBlur = blur; }
}
