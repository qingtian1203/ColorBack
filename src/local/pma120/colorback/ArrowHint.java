package local.pma120.colorback;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

/** Optional direction hint: one small chevron on the active edge, tilting with the gesture.
 * Never intercepts touch, reads text or persists anything. Attached only while a gesture is owned. */
final class ArrowHint {
    private final ViewGroup parent;
    private final ArrowView view;
    private final int edge;
    private final float size;
    private float progress;
    private long cancelStart;
    private float cancelFrom;
    private boolean releasing;
    private final Runnable tick = this::tick;

    static float tilt(int edge, float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        return (edge == 0 ? -1f : 1f) * 42f * p;
    }

    static ArrowHint show(Activity host, int edge, Float touchY) {
        try {
            View decor = host.getWindow() == null ? null : host.getWindow().getDecorView();
            if (!(decor instanceof ViewGroup parent) || decor.getWidth() <= 0 || decor.getHeight() <= 0)
                return null;
            float size = Math.max(28f, Math.min(64f, decor.getWidth() * .045f));
            ArrowView view = new ArrowView(host, edge == 1);
            view.setLayoutParams(new ViewGroup.LayoutParams((int) size, (int) size));
            parent.addView(view);
            ArrowHint hint = new ArrowHint(parent, view, edge, size);
            hint.position(touchY);
            view.update(0f);
            return hint;
        } catch (RuntimeException | LinkageError e) { return null; }
    }

    private ArrowHint(ViewGroup parent, ArrowView view, int edge, float size) {
        this.parent = parent; this.view = view; this.edge = edge; this.size = size;
    }

    private void position(Float touchY) {
        float margin = size * .18f;
        float width = parent.getWidth(), height = parent.getHeight();
        float x = edge == 0 ? margin : width - size - margin;
        float y = touchY != null && touchY > 0 ? touchY - size / 2 : (height - size) / 2;
        view.setTranslationX(Math.max(0f, Math.min(x, width - size)));
        view.setTranslationY(Math.max(0f, Math.min(y, height - size)));
    }

    void update(float progress) {
        if (releasing) return;
        this.progress = Math.max(0f, Math.min(1f, progress));
        view.update(this.progress);
    }

    void cancel() {
        if (releasing || view.getParent() != parent) { remove(); return; }
        releasing = true;
        cancelFrom = progress;
        cancelStart = SystemClock.uptimeMillis();
        view.postOnAnimation(tick);
    }

    private void tick() {
        if (view.getParent() != parent) return;
        float t = 1f - (SystemClock.uptimeMillis() - cancelStart) / 150f;
        if (t <= 0) { remove(); return; }
        float p = cancelFrom * t * t * t;
        progress = p;
        view.update(p);
        view.postOnAnimation(tick);
    }

    void remove() {
        try {
            view.removeCallbacks(tick);
            if (view.getParent() == parent) parent.removeView(view);
        } catch (RuntimeException | LinkageError ignored) { /* tearing down */ }
    }

    static final class ArrowView extends View {
        private final boolean right;
        private Paint paint;
        private Path path;
        private float progress;
        ArrowView(Context context, boolean right) { super(context); this.right = right; }
        void update(float progress) {
            this.progress = progress;
            setRotation(ArrowHint.tilt(right ? 1 : 0, progress));
            setAlpha(Math.min(1f, progress / .15f));
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            if (paint == null) {
                paint = new Paint();
                paint.setAntiAlias(true);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(0xE6FFFFFF);
            }
            if (path == null) path = new Path();
            float w = getWidth(), h = getHeight(), s = Math.min(w, h);
            paint.setStrokeWidth(Math.max(3f, s * .12f));
            paint.setAlpha(Math.round(255 * Math.min(1f, progress / .15f)));
            path.reset();
            if (right) { path.moveTo(w * .30f, h * .22f); path.lineTo(w * .68f, h * .5f); path.lineTo(w * .30f, h * .78f); }
            else { path.moveTo(w * .70f, h * .22f); path.lineTo(w * .32f, h * .5f); path.lineTo(w * .70f, h * .78f); }
            canvas.drawPath(path, paint);
        }
    }
}
