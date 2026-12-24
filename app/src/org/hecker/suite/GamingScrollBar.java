// SPDX-License-Identifier: Apache-2.0
package org.hecker.suite;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ScrollView;

/** Slim, draggable scroll bar for the Game Space panel; it hides itself when the page already fits. */
final class GamingScrollBar extends View {
    private final ScrollView target;
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float grab;
    private boolean dragging;

    GamingScrollBar(Context c, ScrollView target) {
        super(c);
        this.target = target;
        trackPaint.setColor(0x2effffff);
        thumbPaint.setColor(0xccf2f8f8);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        target.setOnScrollChangeListener((v, x, y, oldX, oldY) -> invalidate());
        target.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> post(this::sync));
    }

    private float dp(float value) { return value * getResources().getDisplayMetrics().density; }

    /** Pixels the page can scroll; zero when everything already fits. */
    private int range() {
        View child = target.getChildAt(0);
        if (child == null) return 0;
        int viewport = target.getHeight() - target.getPaddingTop() - target.getPaddingBottom();
        return Math.max(0, child.getHeight() - viewport);
    }

    private float thumbHeight(float trackHeight, int range) {
        float content = target.getChildAt(0).getHeight();
        float viewport = content - range;
        return Math.min(trackHeight, Math.max(dp(36), trackHeight * viewport / content));
    }

    private void sync() {
        int wanted = range() > 0 ? VISIBLE : GONE;
        if (getVisibility() != wanted) setVisibility(wanted);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        int range = range();
        if (range <= 0) return;
        float h = getHeight(), line = dp(dragging ? 6 : 4), x = (getWidth() - line) / 2f;
        rect.set(x, 0, x + line, h);
        canvas.drawRoundRect(rect, line / 2, line / 2, trackPaint);
        float thumb = thumbHeight(h, range), top = (h - thumb) * target.getScrollY() / range;
        rect.set(x, top, x + line, top + thumb);
        canvas.drawRoundRect(rect, line / 2, line / 2, thumbPaint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int range = range();
        if (range <= 0) return false;
        float h = getHeight(), thumb = thumbHeight(h, range);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float top = (h - thumb) * target.getScrollY() / range;
                // Grab the thumb where it was touched; a touch on the track centres the thumb on the finger.
                grab = event.getY() >= top && event.getY() <= top + thumb ? event.getY() - top : thumb / 2;
                dragging = true;
                dragTo(event.getY(), h, thumb, range);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                dragTo(event.getY(), h, thumb, range);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                return true;
            default:
                return false;
        }
    }

    private void dragTo(float y, float trackHeight, float thumb, int range) {
        float fraction = Math.max(0f, Math.min(1f, (y - grab) / Math.max(1f, trackHeight - thumb)));
        target.scrollTo(0, Math.round(fraction * range));
    }
}
