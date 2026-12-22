package android.util;
import java.util.HashMap;

/** Test double for the Android container used by the shell registry. */
public class SparseArray<E> {
    private final HashMap<Integer, E> map = new HashMap<>();
    public E get(int key) { return map.get(key); }
    public void set(int key, E value) { map.put(key, value); }
    public void remove(int key) { map.remove(key); }
    public boolean contains(int key) { return map.containsKey(key); }
}
