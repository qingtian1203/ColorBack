package com.android.systemui.navigationbar.gestural;

public final class BackPanel {
    public boolean isLeftPanel, arrowsPointLeft, pointsRight;
    public void onDraw(android.graphics.Canvas canvas) {
        // Project the tip and tail of the ROM's path through the two X mirrors.
        float tip = 0, tail = 10;
        if (arrowsPointLeft == isLeftPanel) { tip = 10-tip; tail = 10-tail; }
        if (!isLeftPanel) { tip = 100-tip; tail = 100-tail; }
        pointsRight = tip > tail;
    }
}
