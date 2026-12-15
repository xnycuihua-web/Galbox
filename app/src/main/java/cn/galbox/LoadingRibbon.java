package cn.galbox;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Animatable;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** The runner faces left, so the ribbon fills from right to left. */
final class LoadingRibbon extends FrameLayout {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final Path stripe = new Path();
    private final RectF rail = new RectF();
    private final ImageView runner;
    private final TextView caption;
    private float position, from, target;
    private long changed;
    private boolean complete;

    LoadingRibbon(Context context) {
        super(context);
        setWillNotDraw(false);
        setBackgroundColor(0xfffcf7fa);
        setClickable(true);
        runner = new ImageView(context);
        runner.setImageResource(R.drawable.hoshino_run);
        runner.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(runner, new LayoutParams(dp(96), dp(108)));
        caption = new TextView(context);
        caption.setGravity(Gravity.CENTER);
        caption.setTextSize(15);
        caption.setTextColor(0xff76435d);
        caption.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(caption, new LayoutParams(-1, -2));
        stage(0.12f, "正在准备引擎…");
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    void stage(float next, String label) {
        from = position;
        target = next;
        changed = SystemClock.uptimeMillis();
        caption.setText(label);
        invalidate();
    }

    void finishLoading() {
        complete = true;
        stage(1, "游戏已就绪");
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (runner.getDrawable() instanceof Animatable) ((Animatable) runner.getDrawable()).start();
    }

    @Override protected void onDetachedFromWindow() {
        if (runner.getDrawable() instanceof Animatable) ((Animatable) runner.getDrawable()).stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        float width = Math.min(dp(440), getWidth() * .70f);
        float left = (getWidth() - width) / 2;
        float top = getHeight() * .56f;
        rail.set(left, top, left + width, top + dp(14));
        caption.setTranslationY(rail.bottom + dp(12));
        runner.setTranslationY(top - runner.getHeight());
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        long now = SystemClock.uptimeMillis();
        float t = Math.min(1f, (now - changed) / 440f);
        position = from + (target - from) * t * t * (3 - 2 * t);
        float x = rail.right - rail.width() * position;
        runner.setTranslationX(x - runner.getWidth() / 2f);
        float h = rail.height();
        paint.setColor(0xffebdbe3);
        c.drawRoundRect(rail, h / 2, h / 2, paint);
        clip.reset();
        clip.addRoundRect(rail, h / 2, h / 2, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        c.clipRect(x, rail.top, rail.right, rail.bottom);
        c.drawColor(0xffec99b8);
        float period = dp(22);
        float shift = (now % 1000) * period / 1000f;
        paint.setColor(0xfffff4f8);
        for (float i = rail.left - period * 2 - shift; i < rail.right; i += period) {
            stripe.reset();
            stripe.moveTo(i, rail.bottom);
            stripe.lineTo(i + h, rail.top);
            stripe.lineTo(i + h + period / 2, rail.top);
            stripe.lineTo(i + period / 2, rail.bottom);
            stripe.close();
            c.drawPath(stripe, paint);
        }
        c.restore();
        if (complete && t == 1) {
            complete = false;
            animate().alpha(0).setDuration(180).withEndAction(() -> {
                if (getParent() instanceof FrameLayout) ((FrameLayout) getParent()).removeView(this);
            }).start();
        }
        postInvalidateOnAnimation();
    }
}
