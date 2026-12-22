package com.android.server.wm;
import android.os.Bundle;
public final class OplusPredictiveBackAnimController {
    private int checkForPredictiveDelayTime(Bundle b, int type, String component) { return 1; }
    public boolean shouldInterceptPredictiveBackAnimation(WindowState w, android.window.OnBackInvokedCallbackInfo cb, int type) { return false; }
}
