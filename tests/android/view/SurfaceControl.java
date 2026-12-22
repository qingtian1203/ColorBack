package android.view;
public final class SurfaceControl {
    public boolean valid = true;
    public boolean visible = true;
    public int blur = 48;
    public float x, y;
    public int writes;
    public boolean isValid() { return valid; }
    public static final class Transaction {
        public int visibilityChanges, blurChanges;
        public Transaction setVisibility(SurfaceControl layer, boolean show) {
            if (!layer.valid) throw new AssertionError("invalid surface");
            visibilityChanges++; layer.visible=show; return this;
        }
        public Transaction setBackgroundBlurRadius(SurfaceControl layer, int radius) {
            if (!layer.valid) throw new AssertionError("invalid surface");
            blurChanges++; layer.blur=radius; return this;
        }
        public Transaction setPosition(SurfaceControl layer, float x, float y) {
            if (!layer.valid) throw new AssertionError("invalid surface");
            layer.x = x; layer.y = y; layer.writes++;
            return this;
        }
    }
}
