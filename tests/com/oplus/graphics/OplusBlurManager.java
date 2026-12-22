package com.oplus.graphics;
public final class OplusBlurManager {
    public static int calls, viewCalls;
    public static void setBackgroundBlurRadius(android.view.SurfaceControl.Transaction t, android.view.SurfaceControl s, int radius) { calls++; }
    public static void setBackgroundBlurRadius(android.view.SurfaceControl.Transaction t, android.view.SurfaceControl s, int radius, OplusBlurParam p) { calls++; }
    public static void setBackgroundBlurRadius(android.view.View v, int radius, OplusBlurParam p) { viewCalls++; }
}
