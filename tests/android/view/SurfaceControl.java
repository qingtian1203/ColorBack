package android.view;
public final class SurfaceControl {
    public boolean valid = true;
    public float x, y;
    public int writes;
    public boolean isValid() { return valid; }
    public static final class Transaction {
        public Transaction setPosition(SurfaceControl layer, float x, float y) {
            if (!layer.valid) throw new AssertionError("invalid surface");
            layer.x = x; layer.y = y; layer.writes++;
            return this;
        }
    }
}
