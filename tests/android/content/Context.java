package android.content;
import java.util.ArrayList;
public class Context {
    public final ArrayList<Intent> events = new ArrayList<>();
    public Context getApplicationContext() { return this; }
    public void sendBroadcast(Intent i) { events.add(i); }
}
