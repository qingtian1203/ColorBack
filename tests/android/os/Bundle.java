package android.os;
import java.util.HashMap;
import java.util.Map;

/** Small test double for the Android classes that are stubs on a JVM. */
public final class Bundle {
    private final Map<String, Object> fields = new HashMap<>();
    public Bundle() {}
    public Bundle(Bundle b) { fields.putAll(b.fields); }
    public void putInt(String k, int v) { fields.put(k, v); }
    public void putFloat(String k, float v) { fields.put(k, v); }
    public void putBoolean(String k, boolean v) { fields.put(k, v); }
    public void putString(String k, String v) { fields.put(k, v); }
    public void putBundle(String k, Bundle v) { fields.put(k, v); }
    public void putParcelableArrayList(String k, java.util.ArrayList<Bundle> v) { fields.put(k, v); }
    @SuppressWarnings("unchecked") public <T> java.util.ArrayList<T> getParcelableArrayList(String k, Class<T> type) {
        return fields.get(k) instanceof java.util.ArrayList<?> a ? (java.util.ArrayList<T>)a : null;
    }
    public int getInt(String k, int def) { return fields.get(k) instanceof Integer v ? v : def; }
    public float getFloat(String k, float def) { return fields.get(k) instanceof Float v ? v : def; }
    public boolean getBoolean(String k, boolean def) { return fields.get(k) instanceof Boolean v ? v : def; }
    public String getString(String k) { return (String)fields.get(k); }
    public Bundle getBundle(String k) { return fields.get(k) instanceof Bundle v ? v : null; }
    public boolean containsKey(String k) { return fields.containsKey(k); }
}
