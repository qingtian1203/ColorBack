package local.pma120.colorback;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

abstract class Page extends Activity {
    int ink, muted, accent, card, wash, bg;
    LinearLayout column;

    int dp(int units) {
        return Math.round(getResources().getDisplayMetrics().density * units);
    }

    void startPage(boolean test) {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        ink = dark ? 0xffedf4f1 : 0xff172321;
        muted = dark ? 0xffafc0ba : 0xff52645e;
        accent = dark ? 0xff75e4bd : 0xff076852;
        card = dark ? 0xff1c2926 : 0xffffffff;
        wash = dark ? 0xff183e35 : 0xffd4f4e7;
        bg = test ? wash : (dark ? 0xff101815 : 0xfff1f5f3);
        ScrollView view = new ScrollView(this);
        view.setFillViewport(true);
        view.setBackgroundColor(bg);
        getWindow().setDecorFitsSystemWindows(false);
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return insets;
        });
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(22), dp(26), dp(22), dp(28));
        view.addView(column, -1, -2);
        setContentView(view);
        WindowInsetsController c = getWindow().getInsetsController();
        int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        if (c != null) c.setSystemBarsAppearance(dark ? 0 : light, light);
    }

    GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    void add(LinearLayout parent, View child, int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(gap);
        parent.addView(child, p);
    }

    LinearLayout panel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(16), dp(18), dp(16));
        box.setBackground(shape(card, 23));
        add(column, box, 16);
        return box;
    }

    TextView text(LinearLayout parent, String copy, int sp, int color, boolean bold, int gap) {
        TextView t = new TextView(this);
        t.setText(copy);
        t.setTextSize(sp);
        t.setIncludeFontPadding(false);
        t.setTextColor(color);
        t.setLineSpacing(dp(3), 1f);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        add(parent, t, gap);
        return t;
    }

    TextView button(LinearLayout parent, String label, boolean primary, View.OnClickListener action) {
        Button t = new Button(this);
        t.setText(label);
        t.setTextSize(16);
        t.setTextColor(primary ? 0xffffffff : accent);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setBackgroundTintList(null);
        t.setStateListAnimator(null);
        add(parent, t, 14);
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x284fa98f),
                shape(primary ? 0xff086b54 : wash, 25), null));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(50));
        t.setPadding(dp(14), dp(11), dp(14), dp(11));
        t.setFocusable(true);
        t.setOnClickListener(action);
        return t;
    }
}
