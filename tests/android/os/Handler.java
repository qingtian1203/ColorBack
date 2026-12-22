package android.os;
import java.util.*;
public class Handler {
    record Scheduled(long due, Runnable job) {}
    private static final List<Scheduled> queue = new ArrayList<>();
    private final Looper loop;
    public Handler(Looper loop) { this.loop = loop; }
    public Looper getLooper() { return loop; }
    public boolean post(Runnable action) { return postDelayed(action, 0); }
    public boolean postDelayed(Runnable action, long delay) {
        return queue.add(new Scheduled(SystemClock.clock + delay, action));
    }
    public void removeCallbacks(Runnable r) { queue.removeIf(s -> s.job == r); }
    public static void advance(long interval) {
        long end = SystemClock.clock + interval;
        while (!queue.isEmpty()) {
            Scheduled next = Collections.min(queue, Comparator.comparingLong(Scheduled::due));
            if (next.due > end) break;
            SystemClock.clock = next.due;
            queue.remove(next);
            next.job.run();
        }
        SystemClock.clock = end;
    }
}
