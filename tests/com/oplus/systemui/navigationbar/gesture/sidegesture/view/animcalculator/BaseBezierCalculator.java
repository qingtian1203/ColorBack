package com.oplus.systemui.navigationbar.gesture.sidegesture.view.animcalculator;
public class BaseBezierCalculator {
    public final int position;
    public int layoutDirection, rotation;
    public android.view.MotionEvent event;
    public BaseBezierCalculator(int position) { this.position = position; }
    public final void onDownEvent(android.view.MotionEvent event, int layoutDirection, int rotation) {
        this.event = event; this.layoutDirection = layoutDirection; this.rotation = rotation;
    }
}
