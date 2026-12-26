// SPDX-License-Identifier: Apache-2.0
package org.hecker.suite;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Terminal-style look and motion for Hecker pages: typed lines, a blinking cursor and lines that print in. */
final class SuiteTerminal {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Runnable> steps = new ArrayList<>();
    private final List<ObjectAnimator> blinkers = new ArrayList<>();
    private final List<View> cursors = new ArrayList<>();
    private final List<Object[]> finals = new ArrayList<>();
    private boolean cancelled;

    /** Motion follows the system animation scale, so removing animations also removes the typing. */
    static boolean animated() { return ValueAnimator.areAnimatorsEnabled(); }

    /** "$ command" with the prompt character in the Hecker prompt color. */
    static CharSequence prompt(Activity activity, CharSequence command) {
        SpannableString line = new SpannableString("$ " + command);
        line.setSpan(new ForegroundColorSpan(activity.getColor(R.color.hecker_prompt)), 0, 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return line;
    }

    /** A bordered terminal window: traffic-light dots and a path in the title bar, then a hairline. */
    static LinearLayout window(Activity activity, CharSequence path) {
        LinearLayout window = Ui.card(activity);
        window.setPadding(0, 0, 0, 0);
        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 11), Ui.dp(activity, 16), Ui.dp(activity, 11));
        for (int color : new int[] {0xffff5f57, 0xffffbd2e, 0xff28c840}) {
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            shape.setColor(color);
            View dot = new View(activity);
            dot.setBackground(shape);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(Ui.dp(activity, 9), Ui.dp(activity, 9));
            size.setMarginEnd(Ui.dp(activity, 6));
            bar.addView(dot, size);
        }
        TextView title = new TextView(activity);
        title.setText(path);
        title.setTypeface(Typeface.MONOSPACE);
        title.setTextSize(12);
        title.setTextColor(activity.getColor(R.color.hecker_secondary));
        title.setPadding(Ui.dp(activity, 6), 0, 0, 0);
        bar.addView(title);
        window.addView(bar);
        View line = new View(activity);
        line.setBackgroundColor(activity.getColor(R.color.hecker_border));
        window.addView(line, new LinearLayout.LayoutParams(-1, Ui.dp(activity, 1)));
        return window;
    }

    /** Types text into the view one character at a time; fills it at once when animations are off. */
    void type(TextView view, CharSequence text, long perCharMs, Runnable done) {
        if (cancelled || !animated() || text.length() == 0) {
            view.setText(text);
            if (done != null) done.run();
            return;
        }
        finals.add(new Object[] {view, text});
        view.setText("");
        int[] shown = {0};
        Runnable step = new Runnable() {
            @Override public void run() {
                steps.remove(this);
                if (cancelled) return;
                shown[0]++;
                view.setText(text.subSequence(0, shown[0]));
                if (shown[0] >= text.length()) {
                    finals.removeIf(entry -> entry[0] == view);
                    if (done != null) done.run();
                } else {
                    steps.add(this);
                    handler.postDelayed(this, perCharMs);
                }
            }
        };
        steps.add(step);
        handler.postDelayed(step, perCharMs);
    }

    /** A terminal block cursor that blinks until the page is destroyed. */
    TextView cursor(Context context, int color) {
        TextView block = new TextView(context);
        block.setText("\u2588");
        block.setTextColor(color);
        block.setTypeface(Typeface.MONOSPACE);
        block.setTextSize(15);
        block.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cursors.add(block);
        if (animated()) {
            ObjectAnimator blink = ObjectAnimator.ofFloat(block, View.ALPHA, 1f, 1f, 0f, 0f);
            blink.setDuration(1100);
            blink.setRepeatCount(ValueAnimator.INFINITE);
            blink.setInterpolator(new LinearInterpolator());
            blink.start();
            blinkers.add(blink);
        }
        return block;
    }

    /** Prints views in one after another, each fading in while rising a few pixels. */
    void reveal(List<View> views, long gapMs) {
        if (!animated() || views.isEmpty()) return;
        float lift = 10 * views.get(0).getResources().getDisplayMetrics().density;
        long delay = 0;
        for (View view : views) {
            view.setAlpha(0f);
            view.setTranslationY(lift);
            view.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(260)
                    .setInterpolator(new DecelerateInterpolator()).start();
            delay = Math.min(delay + gapMs, 900);
        }
    }

    void pause() { for (ObjectAnimator blink : blinkers) blink.pause(); }

    void resume() { for (ObjectAnimator blink : blinkers) blink.resume(); }

    /** Stops all motion and leaves every line fully typed. */
    void cancel() {
        cancelled = true;
        handler.removeCallbacksAndMessages(null);
        steps.clear();
        for (ObjectAnimator blink : blinkers) blink.cancel();
        blinkers.clear();
        for (View cursor : cursors) cursor.setAlpha(1f);
        for (Object[] entry : finals) ((TextView) entry[0]).setText((CharSequence) entry[1]);
        finals.clear();
    }
}
