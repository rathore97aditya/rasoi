package app.rasoi;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

/**
 * The opening: a bowl settles, steam rises, the name and tagline appear, and it fades into the app.
 * About two seconds. The app loads underneath meanwhile, and a tap skips it.
 */
final class Splash extends View {
    private static final String NAME = "Rasoi";
    private static final String TAGLINE = "What\u2019s cooking today?";
    private static final int LENGTH = 2100, FADE = 1850;

    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint steam = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint name = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), part = new Path();
    private final RectF box = new RectF();
    private final ValueAnimator clock = ValueAnimator.ofInt(0, LENGTH);
    private final Runnable after;
    private int now;
    private boolean over;

    /** Covers the window, above whatever is drawn or redrawn in it; {@code after} runs once gone. */
    static void play(Activity activity, Runnable after) {
        ViewGroup window = (ViewGroup) activity.getWindow().getDecorView();
        window.addView(new Splash(activity, after), new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private Splash(Activity activity, Runnable after) {
        super(activity);
        this.after = after;
        dp = getResources().getDisplayMetrics().density;
        fill.setColor(activity.getColor(R.color.logo));
        steam.setColor(activity.getColor(R.color.logo));
        steam.setStyle(Paint.Style.STROKE);
        steam.setStrokeCap(Paint.Cap.ROUND);
        steam.setStrokeWidth(5 * dp);
        float sp = getResources().getDisplayMetrics().scaledDensity;
        name.setColor(Ui.TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setTextAlign(Paint.Align.CENTER);
        name.setTextSize(36 * sp);
        words.setColor(Ui.MUTED);
        words.setTypeface(Ui.MEDIUM);
        words.setTextAlign(Paint.Align.CENTER);
        words.setTextSize(17 * sp);
        setContentDescription(NAME + ". " + TAGLINE);
        setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        clock.setDuration(LENGTH);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                now = (Integer) a.getAnimatedValue();
                setAlpha(1f - part(FADE, LENGTH));
                invalidate();
            }
        });
        clock.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) { finish(); }
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        clock.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        over = true;
        clock.cancel();
        super.onDetachedFromWindow();
    }

    private void finish() {
        if (over) return;
        over = true;
        clock.cancel();
        // Not while the window is still walking its children.
        post(new Runnable() {
            public void run() {
                ViewGroup parent = (ViewGroup) getParent();
                if (parent == null) return;
                parent.removeView(Splash.this);
                after.run();
            }
        });
    }

    /** How far {@link #now} is from {@code from} to {@code to}, between 0 and 1. */
    private float part(int from, int to) {
        return Math.max(0f, Math.min(1f, (now - from) / (float) (to - from)));
    }

    private static float ease(float t) {
        return 1 - (1 - t) * (1 - t);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(Ui.BACKGROUND);
        float cx = getWidth() / 2f, rim = getHeight() * 0.46f;

        float in = ease(part(0, 420));
        canvas.save();
        canvas.scale(0.75f + 0.25f * in, 0.75f + 0.25f * in, cx, rim + 30 * dp);
        fill.setAlpha((int) (255 * in));
        box.set(cx - 66 * dp, rim - 5 * dp, cx + 66 * dp, rim + 5 * dp);
        canvas.drawRoundRect(box, 5 * dp, 5 * dp, fill);
        path.reset();
        path.moveTo(cx - 58 * dp, rim + 9 * dp);
        path.lineTo(cx + 58 * dp, rim + 9 * dp);
        path.cubicTo(cx + 56 * dp, rim + 70 * dp, cx - 56 * dp, rim + 70 * dp, cx - 58 * dp, rim + 9 * dp);
        path.close();
        canvas.drawPath(path, fill);
        box.set(cx - 24 * dp, rim + 52 * dp, cx + 24 * dp, rim + 62 * dp);
        canvas.drawRoundRect(box, 4 * dp, 4 * dp, fill);
        canvas.restore();

        // Three wisps, the middle one first and tallest.
        for (int i = -1; i <= 1; i++) {
            int start = i == 0 ? 300 : 420;
            float up = ease(part(start, start + 800));
            if (up == 0) continue;
            float x = cx + i * 28 * dp, foot = rim - 16 * dp;
            float tall = (i == 0 ? 68 : 54) * dp;
            // It keeps drifting once drawn, so that the wait is not a still picture.
            float sway = (float) Math.sin(now / 190.0 + i) * 4 * dp;
            path.reset();
            path.moveTo(x, foot);
            path.cubicTo(x - 16 * dp + sway, foot - tall * 0.33f, x + 16 * dp - sway, foot - tall * 0.66f,
                    x + sway / 2, foot - tall);
            PathMeasure measure = new PathMeasure(path, false);
            part.reset();
            measure.getSegment(0, measure.getLength() * up, part, true);
            steam.setAlpha((int) (210 * Math.min(1f, up * 2)));
            canvas.drawPath(part, steam);
        }

        float named = ease(part(450, 850));
        name.setAlpha((int) (255 * named));
        float line = rim + 118 * dp;
        canvas.drawText(NAME, cx, line + 10 * dp * (1 - named), name);
        float said = ease(part(700, 1100));
        words.setAlpha((int) (255 * said));
        // Under the name by its own height, so large system fonts do not make the two collide.
        canvas.drawText(TAGLINE, cx, line + words.getTextSize() + 14 * dp + 10 * dp * (1 - said), words);
    }
}
