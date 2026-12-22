package local.pma120.colorback;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

/** Optional diagnostic window. Fixed state codes only; no window identifiers, text or gesture data. */
final class Trace {
    static final String PKG = "local.pma120.colorback", KEY = "probe_15", EVENT = "event";
    static final long DURATION = 90_000;
    static final int HOME=1, FRAME=2, NATIVE=3, NO_TARGET=4, PAGE=5, TASK=6, APP=7, CANCEL=8,
            NONE=9, OTHER=10, CHAT=11, ARMED=12, CUSTOM=13, START=14, LAYERS=15, LIGHT=16,
            BLOCK=17, HOST=18, WAIT=19, DROPPED=20, NO_CALLBACK=21, SEPARATE=22,
            TIMING=23, HELD=24, PASS=25, DEFERRED_CHAT=26;
    static final String[] LABELS = {"", "桌面已接管", "前景有位移", "原厂桌面", "桌面无动画目标", "跨页面",
            "跨任务", "应用处理", "系统取消", "无返回信息", "其他返回", "识别聊天层", "动画回调就绪", "应用自有回调",
            "收到起手", "双层位移", "单层位移", "窗口或配置不符", "微信主窗口", "未识别聊天层", "未收到进度", "无可用回调",
            "独立聊天窗口", "首滑免等待", "桌面预览被拦截", "桌面检查通过", "保留微信等待"};
    static int route(int type, boolean prepared) {
        return switch(type) {
            case 1 -> prepared ? NATIVE : NO_TARGET;
            case 2 -> PAGE;
            case 3 -> TASK;
            case 4 -> APP;
            case 100 -> CANCEL;
            case -1 -> NONE;
            default -> OTHER;
        };
    }

    static String action(String session) { return PKG + ".TEST." + session; }
    private volatile String session;
    private volatile long until;

    void update(SharedPreferences prefs) {
        try {
            String value = prefs.getString(KEY, "");
            if (value != null && value.matches("[0-9]{13}_[a-f0-9]{32}")) {
                until = Long.parseLong(value.substring(0,13));
                session = value;
                return;
            }
        } catch (RuntimeException ignored) { }
        session = null;
    }
    boolean active() {
        if (session == null) return false;
        long left = until - System.currentTimeMillis();
        return left > 0 && left <= DURATION;
    }
    void emit(Context ctx, int code) {
        String token = session;
        if (ctx == null || token == null || !active() || code <= 0 || code >= LABELS.length) return;
        try {
            Context app = ctx.getApplicationContext();
            if (app == null) return;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (!token.equals(session) || !active()) return;
                try {
                    app.sendBroadcast(new Intent(action(token)).setPackage(PKG)
                            .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY).putExtra(EVENT, code));
                } catch (RuntimeException | LinkageError ignored) { }
            });
        } catch (RuntimeException | LinkageError ignored) { }
    }
}
