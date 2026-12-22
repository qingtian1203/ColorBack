package local.pma120.colorback;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

/** No gesture code, custom transitions, or simulated preview. */
public final class Probe extends Page {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int depth = Math.max(1, Math.min(8, getIntent().getIntExtra("depth", 1)));
        String prior = depth == 1 ? "模块首页" : "第 " + (depth - 1) + " 层";
        startPage((depth & 1) != 0);
        text(column, "COLORBACK   /   多层返回测试", 13, accent, true, 0);
        text(column, "第 " + depth + " 层", 36, ink, true, 20);
        text(column, "这一层的上一页是「" + prior + "」。慢慢滑入，先别松手。", 17, muted, false, 14);
        LinearLayout box = panel();
        text(box, "左边缘  →  向右滑", 18, ink, true, 2);
        text(box, "上一页从左侧露出。退回左边缘再松手，应该留在本层。", 15, muted, false, 7);
        text(box, "右边缘  ←  向左滑", 18, ink, true, 22);
        text(box, "上一页从右侧露出。滑过阈值松手，应该只返回一层。", 15, muted, false, 7);
        if (depth < 8) button(column, "打开第 " + (depth + 1) + " 层", true,
                v -> startActivity(new Intent(this, Probe.class).putExtra("depth", depth + 1)));
        button(column, "直接返回" + prior, false, v -> finish());
        text(column, "这是独立系统页面，不模拟动画。可以连续打开几层，再左右交替返回。回到首页后再侧滑，桌面也应从滑入一侧露出，并随手指移动。", 14, muted, false, 17);
    }
}
