package local.pma120.colorback;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** Management app only. No Android service or background monitoring. */
public final class Bridge extends Application implements XposedServiceHelper.OnServiceListener {
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    XposedService service;
    Runnable refresh;
    Runnable redraw;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String session, lastShell = "", lastApp = "", lastTiming = "";
    private final Runnable timeout = this::stop;
    private final BroadcastReceiver report = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (session == null || !Trace.action(session).equals(intent.getAction())) return;
            int code;
            try { code = intent.getIntExtra(Trace.EVENT, 0); } catch (RuntimeException malformed) { return; }
            if (code <= 0 || code >= Trace.LABELS.length) return;
            if (code >= Trace.TIMING) lastTiming = append(lastTiming, Trace.LABELS[code]);
            else if (code < Trace.CHAT) lastShell = append(lastShell, Trace.LABELS[code]);
            else lastApp = append(lastApp, Trace.LABELS[code]);
            if (redraw != null) redraw.run();
        }
    };

    private static String append(String line, String label) {
        if (line.isEmpty()) return label;
        String[] parts = line.split(" → ");
        return (parts.length >= 6 ? line.substring(parts[0].length() + 3) : line) + " → " + label;
    }

    boolean probing() { return session != null; }
    String result() {
        if (session == null && lastShell.isEmpty() && lastApp.isEmpty() && lastTiming.isEmpty()) return "仅手动开启，90 秒自动停止。只接收系统和微信的状态码，结果只留在本页内存中。";
        return (probing() ? "自检中，试完后回到这里查看。" : "自检已结束。")
                + "\n首滑：" + (lastTiming.isEmpty() ? "暂无信号" : lastTiming)
                + "\n系统：" + (lastShell.isEmpty() ? "暂无信号" : lastShell)
                + "\n微信：" + (lastApp.isEmpty() ? "暂无信号" : lastApp);
    }
    void start(SharedPreferences prefs) {
        if (session != null || prefs == null) return;
        String token = (System.currentTimeMillis() + Trace.DURATION) + "_" + UUID.randomUUID().toString().replace("-", "");
        try {
            registerReceiver(report, new IntentFilter(Trace.action(token)), Context.RECEIVER_EXPORTED);
            session = token;
            lastTiming = lastApp = lastShell = "";
            main.postDelayed(timeout, Trace.DURATION);
            worker.execute(() -> {
                try { if (prefs.edit().putString(Trace.KEY, token).commit()) return; }
                catch (RuntimeException ignored) { }
                main.post(() -> { if (token.equals(session)) fail(); });
            });
        } catch (RuntimeException error) { fail(); }
        if (redraw != null) redraw.run();
    }
    private void fail() { lastShell = "自检启动失败"; stop(); }
    void stop() {
        if (session == null) return;
        main.removeCallbacks(timeout);
        session = null;
        try { unregisterReceiver(report); } catch (RuntimeException ignored) { }
        XposedService connection = service;
        if (connection != null) worker.execute(() -> {
            try { connection.getRemotePreferences(Policy.GROUP).edit().remove(Trace.KEY).commit(); }
            catch (RuntimeException ignored) { /* sender checks deadline even on service death */ }
        });
        if (redraw != null) redraw.run();
    }

    @Override public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(this);
    }

    @Override public void onServiceBind(XposedService next) {
        getMainExecutor().execute(() -> {
            service = next;
            if (refresh != null) refresh.run();
        });
    }

    @Override public void onServiceDied(XposedService lost) {
        getMainExecutor().execute(() -> {
            if (service != lost) return;
            service = null;
            if (refresh != null) refresh.run();
        });
    }
}
