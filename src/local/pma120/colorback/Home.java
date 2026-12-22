package local.pma120.colorback;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import io.github.libxposed.service.HookedTarget;
import io.github.libxposed.service.XposedService;

public final class Home extends Page {
    private Bridge bridge;
    private TextView status, system, exclusions;
    private TextView diagnostic, toggle;
    private final Runnable redraw = this::showDiagnostic;
    private Switch enabled, home, arrow;
    private SharedPreferences prefs;
    private Policy current = Policy.OFF;
    private int request;
    private final Runnable refresh = this::refresh;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        bridge = (Bridge) getApplication();
        startPage(false);
        text(column, "COLORBACK  1.6.9    /    " + Build.MODEL + "    ·    Android " + Build.VERSION.RELEASE,
                12, accent, true, 0);
        text(column, "侧滑跟手", 34, ink, true, 9);
        text(column, "左右边缘都能滑。滑回边缘松手可取消。", 15, muted, false, 6);
        LinearLayout box = panel();
        status = text(box, "正在检查框架…", 16, ink, true, 0);
        system = text(box, "", 14, muted, false, 9);
        button(box, "打开系统设置", false, v -> openSettings());
        LinearLayout report = panel();
        diagnostic = text(report, "", 14, ink, false, 0);
        toggle = button(report, "开始 90 秒自检", false, v -> {
            if (bridge.probing()) bridge.stop();
            else if (prefs != null) bridge.start(prefs);
            else toast("请等框架连接后再试");
        });
        showDiagnostic();
        LinearLayout options = panel();
        enabled = option(options, "双向跟手返回");
        enabled.setOnClickListener(v -> save(new Policy(enabled.isChecked(), current.excluded, current.home, current.arrow)));
        text(options, "左侧内滑，当前页向右移；右侧内滑，当前页向左移。滑回边缘可取消。", 14, muted, false, 3);
        home = option(options, "返回桌面也跟手 · 首滑触发");
        home.setOnClickListener(v -> save(new Policy(current.enabled, current.excluded, home.isChecked(), current.arrow)));
        text(options, "回桌面时保留平移，去掉预览遮罩和模糊闪帧，壁纸缩放保留原厂动画（需另勾选系统桌面作用域）。排除名单非空时保留原厂桌面动画。", 14, muted, false, 3);
        arrow = option(options, "方向提示");
        arrow.setOnClickListener(v -> save(new Policy(current.enabled, current.excluded, current.home, arrow.isChecked())));
        text(options, "从左边往右滑，箭头朝右 ›；从右边往左滑，箭头朝左 ‹。关闭后恢复系统箭头原方向，并隐藏应用内提示。", 14, muted, false, 3);
        exclusions = button(options, "排除应用", false, v -> choose());
        controls(false);
        button(column, "测试左右侧滑与逐层返回", true, v -> startActivity(new Intent(this, Probe.class)));
        text(column, "基础作用域为系统框架和系统界面。返回桌面瞬间有壁纸模糊时，另勾选「系统桌面」；应用侧滑会跳过上一页的，单独勾选该应用。不要全选，升级或调整作用域后请重启手机。", 13, muted, false, 20);
    }

    private Switch option(LinearLayout box, String label) {
        Switch control = new Switch(this);
        control.setText(label);
        control.setTextColor(ink);
        control.setTextSize(17);
        control.setMinHeight(dp(48));
        control.setSwitchPadding(dp(10));
        control.setEnabled(false);
        add(box, control, 0);
        return control;
    }

    private void showDiagnostic() {
        toggle.setText(bridge.probing() ? "停止自检" : "开始 90 秒自检");
        diagnostic.setText(bridge.result());
    }

    @Override protected void onResume() {
        super.onResume();
        bridge.redraw = redraw;
        showDiagnostic();
        bridge.refresh = refresh;
        refresh();
    }

    @Override protected void onPause() {
        if (bridge.redraw == redraw) bridge.redraw = null;
        if (bridge.refresh == refresh) bridge.refresh = null;
        request++;
        super.onPause();
    }

    private void controls(boolean ready) {
        enabled.setEnabled(ready);
        home.setEnabled(ready && enabled.isChecked());
        arrow.setEnabled(ready && enabled.isChecked());
        exclusions.setEnabled(ready);
        exclusions.setAlpha(ready ? 1f : 0.45f);
    }

    private String nativeState() {
        String value = null;
        try {
            value = Settings.Secure.getString(getContentResolver(), "oplus_third_part_apps_predictive_back");
        } catch (RuntimeException ignored) { /* OEM setting may be private. */ }
        if ("1".equals(value)) return "系统侧滑跟手开关已开启。请使用全面屏手势。";
        return ("0".equals(value) ? "系统开关已关闭。" : "请确认系统开关。")
                + "在设置里搜索「侧滑跟手动画」，开启体验版和三方应用选项（如有）。";
    }

    private static String checkFramework(XposedService service, Policy policy) {
        try {
            List<String> scope = service.getScope();
            if (!scope.contains("system")) return "请勾选「系统框架」并重启手机";
            if (!scope.contains(Policy.UI)) return "还需勾选「系统界面」并重启手机";
            boolean server = false, ui = false, chat = false;
            for (HookedTarget t : service.getRunningTargets()) {
                String n = t.getProcessName();
                if (InApp.WECHAT.equals(n)) chat |= t.getState() == HookedTarget.State.UP_TO_DATE;
                boolean isServer = "system_server".equals(n) || "system".equals(n);
                if (!isServer && !Policy.UI.equals(n)) continue;
                if (t.getState() != HookedTarget.State.UP_TO_DATE) return "模块已更新，请重启手机";
                server |= isServer;
                ui |= Policy.UI.equals(n);
            }
            if (!server) return "未检测到系统框架加载，请重启核对";
            if (!ui) return "未检测到系统界面加载，右滑方向可能不生效";
            return "基础作用域已加载\n微信：" + (!policy.enabled ? "应用内跟手已关闭"
                    : policy.excluded.contains(InApp.WECHAT) ? "已排除"
                    : !scope.contains(InApp.WECHAT) ? "未勾选应用内适配"
                    : chat ? "主进程已加载，请实测" : "已勾选，请彻底退出微信再打开");
        } catch (RuntimeException ignored) {
            return "已连接框架，加载状态需实测";
        }
    }

    private void refresh() {
        int id = ++request;
        prefs = null;
        controls(false);
        enabled.setChecked(false);
        home.setChecked(false);
        arrow.setChecked(false);
        system.setText(nativeState());
        if (!Policy.matchesDevice()) {
            status.setText("仅适配 OPPO PMA120 · Android 17");
            return;
        }
        XposedService service = bridge.service;
        if (service == null) {
            status.setText("未连接 LSPosed，请检查模块是否启用");
            return;
        }
        bridge.worker.execute(() -> {
            try {
                SharedPreferences p = service.getRemotePreferences(Policy.GROUP);
                Policy state = Policy.from(p);
                String message = checkFramework(service, state);
                runOnUiThread(() -> {
                    if (request != id) return;
                    status.setText(message);
                    prefs = p;
                    current = state;
                    renderOptions();
                });
            } catch (RuntimeException e) {
                runOnUiThread(() -> {
                    if (request == id) status.setText("无法读取配置，请检查框架服务");
                });
            }
        });
    }

    private void renderOptions() {
        enabled.setChecked(current.enabled);
        home.setChecked(current.home);
        arrow.setChecked(current.arrow);
        exclusions.setText("排除应用   ·   " + current.excluded.size() + " 个");
        controls(prefs != null);
    }

    private void save(Policy next) {
        SharedPreferences p = prefs;
        if (p == null) return;
        int id = ++request;
        controls(false);
        bridge.worker.execute(() -> {
            boolean ok;
            try {
                ok = p.edit().putBoolean(Policy.ON, next.enabled)
                        .putBoolean(Policy.HOME, next.home).putBoolean(Policy.HINT, next.arrow)
                        .putStringSet(Policy.EXCLUDE, new HashSet<>(next.excluded)).commit();
            } catch (RuntimeException e) { ok = false; }
            final boolean saved = ok;
            runOnUiThread(() -> {
                if (request != id) return;
                if (saved) {
                    current = next;
                    toast("已保存，请重启目标应用");
                    refresh();
                    return;
                } else {
                    prefs = null;
                    status.setText("保存失败，请重启模块应用并检查配置");
                }
                renderOptions();
            });
        });
    }

    private void choose() {
        int id = ++request;
        controls(false);
        Set<String> selected = new HashSet<>(current.excluded);
        bridge.worker.execute(() -> {
            try {
                Map<String, String> labels = new HashMap<>();
                PackageManager pm = getPackageManager();
                Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                for (ResolveInfo r : pm.queryIntentActivities(launcher, 0)) {
                    String name = r.activityInfo.packageName;
                    if (getPackageName().equals(name)) continue;
                    labels.putIfAbsent(name, r.loadLabel(pm).toString());
                }
                for (String pkg : selected) labels.putIfAbsent(pkg, pkg);
                List<String> apps = new ArrayList<>(labels.keySet());
                Collator sort = Collator.getInstance(Locale.getDefault());
                apps.sort((a, b) -> {
                    int group = Boolean.compare(selected.contains(b), selected.contains(a));
                    return group != 0 ? group : sort.compare(labels.get(a), labels.get(b));
                });
                String[] names = new String[apps.size()];
                boolean[] checks = new boolean[apps.size()];
                for (int i = 0; i < apps.size(); i++) {
                    String pkg = apps.get(i);
                    names[i] = labels.get(pkg) + "\n" + pkg;
                    checks[i] = selected.contains(pkg);
                }
                runOnUiThread(() -> {
                    if (request != id) return;
                    controls(true);
                    if (apps.isEmpty()) { toast("没有可选择的应用"); return; }
                    new AlertDialog.Builder(this).setTitle("勾选后使用原厂默认配置")
                            .setMultiChoiceItems(names, checks, (dialog, i, checked) -> {
                                if (checked) selected.add(apps.get(i)); else selected.remove(apps.get(i));
                            }).setNegativeButton("取消", null)
                            .setPositiveButton("保存", (d, b) -> save(new Policy(current.enabled, selected, current.home, current.arrow)))
                            .show();
                });
            } catch (RuntimeException e) {
                runOnUiThread(() -> {
                    if (request == id) { controls(true); toast("系统未提供应用列表"); }
                });
            }
        });
    }

    private void openSettings() {
        try { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        catch (RuntimeException e) { toast("请手动打开设置，搜索「侧滑跟手动画」"); }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
