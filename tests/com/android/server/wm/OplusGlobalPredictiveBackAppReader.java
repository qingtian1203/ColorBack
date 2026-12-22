package com.android.server.wm;
import android.os.Bundle;
import android.content.ComponentName;

/** Simulated signature only. No phone implementation code is packaged. */
public final class OplusGlobalPredictiveBackAppReader {
    private static final OplusGlobalPredictiveBackAppReader INSTANCE = new OplusGlobalPredictiveBackAppReader();
    public static OplusGlobalPredictiveBackAppReader getInstance() { return INSTANCE; }
    private boolean mPredictBackFeatureEnabled = true;
    private boolean mSettingsPredictBackEnabled = true;
    public void setSetting(boolean b) { mSettingsPredictBackEnabled = b; }
    public void setFeature(boolean b) { mPredictBackFeatureEnabled = b; }
    public void getGlobalPredictiveBackConfig(String name, ComponentName component, Bundle result) {}
    public boolean isBackAnimTypeUnsupported(String name, int type) { return true; }
}
