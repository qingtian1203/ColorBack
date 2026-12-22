package local.pma120.colorback;

import android.app.Activity;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;

/** One UI-thread gesture. Never unhide, capture, relayout or remove application views. */
final class Reveal {
    private final Activity activity;
    private final View layer, behind;
    private final int sign, width;
    private final float original;
    private float written;
    private long releaseTime;
    private float releaseOffset;
    private boolean done, releasing;
    private final Runnable tick = this::tick;

    static View content(Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed() || activity.isInMultiWindowMode()
                || activity.isInPictureInPictureMode() || !activity.hasWindowFocus()) return null;
        Window window = activity.getWindow();
        if (window == null || (window.getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0)
            return null;
        View root = window.findViewById(android.R.id.content);
        if (root == null || !root.isAttachedToWindow() || !root.isShown() || root.getWidth() <= 0
                || root.getHeight() <= 0 || root.getWidth() > root.getHeight()) return null;
        WindowInsets insets = root.getRootWindowInsets();
        if (insets == null || insets.isVisible(WindowInsets.Type.ime())) return null;
        return root;
    }

    // Inspect only widget types and geometry, not messages, ids, or accessibility text.
    static View chatMarker(View root) {
        return marker(root, root, 0, new int[]{900});
    }

    // A bottom composer is only evidence when it sits between visible side controls in a footer.
    // A top search box, standalone editor or off-screen tab must not match.
    private static boolean composer(View v, View root) {
        int width = root.getWidth(), height = root.getHeight();
        if (v.getWidth() < width * .34f || v.getWidth() > width * .86f || v.getHeight() > height * .21f) return false;
        Rect bounds = new Rect(), screen = new Rect();
        if (!root.getGlobalVisibleRect(screen) || !v.getGlobalVisibleRect(bounds)
                || bounds.top < screen.top + height * .68f || bounds.bottom < screen.bottom - height * .15f
                || bounds.width() < v.getWidth() * .85f || bounds.left <= screen.left || bounds.right >= screen.right) return false;
        View branch = v;
        boolean left = false, right = false;
        Rect box = new Rect();
        for (int i = 0; i < 7 && branch.getParent() instanceof ViewGroup bar && bar != root; i++) {
            if (bar.getHeight() > height * .32f || bar.getChildCount() > 24) return false;
            for (int j = 0; j < bar.getChildCount(); j++) {
                View item = bar.getChildAt(j);
                if (item == branch || !item.isShown() || item.getAlpha() <= 0 || !item.getGlobalVisibleRect(box)
                        || box.width() < width * .045f || box.width() > width * .35f
                        || box.top >= bounds.bottom || box.bottom <= bounds.top) continue;
                if (box.right <= bounds.left + width * .02f) left = true;
                if (box.left >= bounds.right - width * .02f) right = true;
            }
            if (left && right && bar.getWidth() >= width * .84f) return true;
            branch = bar;
        }
        return false;
    }

    private static View marker(View v, View root, int depth, int[] budget) {
        if (--budget[0] < 0 || depth > 52 || v.getVisibility() != View.VISIBLE || v.getAlpha() <= 0
                || v.getWidth() <= 0 || v.getHeight() <= 0) return null;
        String name = v.getClass().getName();
        if (name.equals("com.tencent.mm.pluginsdk.ui.chat.ChatFooter")
                || name.equals("com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom")
                || (name.startsWith("com.tencent.mm.") && (name.endsWith(".ChatFooter")
                    || name.endsWith(".ChattingListView") || name.endsWith(".ChattingScrollLayout")))
                || (name.startsWith("com.tencent.mm.ui.chatting.")
                    && (name.endsWith("ChattingLayout") || name.endsWith("ChattingItemContainer")))) {
            Rect bounds = new Rect();
            if (v.getGlobalVisibleRect(bounds) && bounds.width() > v.getWidth() / 2) return v;
        }
        if ((v instanceof EditText || name.startsWith("com.tencent.mm.") && name.endsWith("EditText"))
                && composer(v, root)) return v;
        if (!(v instanceof ViewGroup group) || name.endsWith("RecyclerView") || name.endsWith("ListView"))
            return null;
        for (int i = group.getChildCount() - 1; i >= 0 && budget[0] > 0; --i) {
            View found = marker(group.getChildAt(i), root, depth + 1, budget);
            if (found != null) return found;
        }
        return null;
    }

    private static boolean full(View v, View root) {
        return v.isShown() && v.getAlpha() >= .98f && v.getAnimation() == null
                && v.getWidth() >= root.getWidth() * .94f && v.getHeight() >= root.getHeight() * .78f
                && Math.abs((v == root ? 0 : v.getLeft()) + v.getTranslationX()) <= 1f && v.getScaleX() == 1f;
    }

    static Reveal create(Activity activity, boolean wechat, int edge) {
        if (edge != 0 && edge != 1) return null; // No hardware key or synthetic button edge.
        View root = content(activity);
        if (root == null || !full(root, root)) return null;
        if (wechat && InApp.LAUNCHER.equals(activity.getClass().getName())) {
            View v = chatMarker(root);
            if (v != null) {
                // Prefer the outermost full-size chat container with a live sibling below it.
                View front = null, back = null;
                while (v != root && v.getParent() instanceof ViewGroup parent) {
                    if (full(v, root) && parent.getScrollX() == 0 && parent.getChildCount() <= 16) {
                        int index = parent.indexOfChild(v);
                        for (int i = index - 1; i >= 0; --i) {
                            View sibling = parent.getChildAt(i);
                            if (sibling instanceof ViewGroup && full(sibling, root)
                                    && sibling.getZ() <= v.getZ() && sibling.getTop() == v.getTop()) {
                                front = v;
                                back = sibling;
                                break;
                            }
                        }
                    }
                    v = parent;
                }
                if (front != null && v == root) return new Reveal(activity, front, back, edge);
            }
        }
        // Do not guess which fragment, list, or tab is the previous page.
        return new Reveal(activity, root, null, edge);
    }

    private Reveal(Activity activity, View layer, View behind, int edge) {
        this.activity = activity;
        this.layer = layer;
        this.behind = behind;
        sign = edge == 0 ? 1 : -1;
        width = layer.getWidth();
        original = written = layer.getTranslationX();
    }

    boolean layered() { return behind != null; }

    boolean move(float progress, float touchX) {
        if (done || releasing) return false;
        if (!Float.isFinite(progress) || !Float.isFinite(touchX) || content(activity) == null
                || layer.getTranslationX() != written || layer.getWidth() != width || !layer.isShown()
                || layer.getAnimation() != null || (behind != null && (!behind.isShown()
                    || behind.getParent() != layer.getParent() || behind.getAlpha() < .98f))) {
            restore();
            return false;
        }
        float p = Math.max(0f, Math.min(1f, progress));
        float x = sign == 1 ? touchX : width - touchX;
        float distance = behind == null ? width * .095f * (1f - (1f - p) * (1f - p))
                : p == 0f ? 0f : Math.min(width * .88f, Math.max(0f, x));
        write(original + sign * distance);
        return true;
    }

    void cancel() {
        if (done || releasing) return;
        if (written == original || !layer.isAttachedToWindow()) { restore(); return; }
        releasing = true;
        releaseTime = SystemClock.uptimeMillis();
        releaseOffset = written - original;
        layer.removeCallbacks(tick);
        layer.postOnAnimation(tick);
    }

    private void tick() {
        if (done) return;
        try {
            long now = SystemClock.uptimeMillis();
            if (!layer.isAttachedToWindow() || layer.getTranslationX() != written) { restore(); return; }
            float t = 1f - (now - releaseTime) / 150f;
            if (t <= 0) { restore(); return; }
            write(original + releaseOffset * t * t * t);
            layer.postOnAnimation(tick);
        } catch (RuntimeException | LinkageError e) { restore(); }
    }

    private void write(float value) {
        if (value == written) return;
        layer.setTranslationX(value);
        written = value;
    }

    void restore() {
        if (done) return;
        done = true;
        try {
            layer.removeCallbacks(tick);
            // Another transition may already have taken ownership of the view.
            if (layer.getTranslationX() == written) write(original);
        } catch (RuntimeException | LinkageError ignored) { /* tearing down */ }
    }
}
