package com.trydent.snip;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Magnifier;

/**
 * The frozen screen, dimmed, with a rectangle the user drags out and then adjusts: corners and edges resize, the
 * inside moves it, a drag outside starts a new one.
 */
final class SnipView extends View {
    interface Listener {
        /** Selection settled (finger up) or cleared (null). */
        void onSelection(RectF sel);
        void onDragStart();
        void onDoubleTapInside();
    }

    private static final int NONE = 0, NEW = 1, MOVE = 2;
    // Edge bits for resizing.
    private static final int EL = 4, ET = 8, ER = 16, EB = 32;

    private final float dp;
    private final Paint dim = new Paint();
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Magnifier magnifier;

    private Bitmap shot;
    private float scale = 1f, offX, offY; // bitmap px -> view px: v = b * scale + off
    private RectF sel; // view coordinates
    private int mode = NONE;
    private float downX, downY;
    private RectF startSel;
    private long lastUp;
    private float lastUpX, lastUpY;
    private Listener listener;

    SnipView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        dim.setColor(0x8C000000);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(2 * dp);
        border.setColor(0xFFFFFFFF);
        handle.setColor(0xFFFFFFFF);
        handleRing.setColor(0x55000000);
        handleRing.setStyle(Paint.Style.STROKE);
        handleRing.setStrokeWidth(1 * dp);
        hint.setColor(0xFFFFFFFF);
        hint.setTextSize(16 * dp);
        hint.setTextAlign(Paint.Align.CENTER);
        hintBg.setColor(0xCC202124);
        magnifier = new Magnifier.Builder(this)
                .setSize((int) (120 * dp), (int) (80 * dp))
                .setInitialZoom(2.5f)
                .setCornerRadius(16 * dp)
                .setDefaultSourceToMagnifierOffset(0, (int) (-90 * dp))
                .build();
        setHapticFeedbackEnabled(true);
    }

    void setListener(Listener l) { listener = l; }

    void setShot(Bitmap b) {
        shot = b;
        requestLayout();
        invalidate();
    }

    boolean hasShot() { return shot != null; }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (shot == null) return;
        // The capture is the whole display; line it up with the screen whatever our window's position.
        int[] loc = new int[2];
        getLocationOnScreen(loc);
        android.graphics.Rect bounds = getContext().getSystemService(android.view.WindowManager.class)
                .getMaximumWindowMetrics().getBounds();
        scale = bounds.width() > 0 ? (float) bounds.width() / shot.getWidth() : 1f;
        offX = -loc[0];
        offY = -loc[1];
    }

    /** Selection in bitmap pixels, clamped to the bitmap. */
    Rect selectionInShot() {
        RectF s = sel != null ? sel : new RectF(offX, offY, offX + shot.getWidth() * scale, offY + shot.getHeight() * scale);
        Rect r = new Rect(Math.round((s.left - offX) / scale), Math.round((s.top - offY) / scale),
                Math.round((s.right - offX) / scale), Math.round((s.bottom - offY) / scale));
        r.intersect(0, 0, shot.getWidth(), shot.getHeight());
        return r;
    }

    Bitmap shot() { return shot; }

    RectF selection() { return sel; }

    void selectAll() {
        sel = new RectF(Math.max(0, offX), Math.max(0, offY),
                Math.min(getWidth(), offX + shot.getWidth() * scale), Math.min(getHeight(), offY + shot.getHeight() * scale));
        invalidate();
        if (listener != null) listener.onSelection(sel);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (shot == null) return;
        c.save();
        c.translate(offX, offY);
        c.scale(scale, scale);
        c.drawBitmap(shot, 0, 0, bmpPaint);
        c.restore();
        int w = getWidth(), h = getHeight();
        if (sel == null || sel.isEmpty()) {
            c.drawRect(0, 0, w, h, dim);
            if (sel == null && mode == NONE) {
                String text = getContext().getString(R.string.hint);
                float tw = hint.measureText(text);
                float cy = h * 0.42f;
                RectF pill = new RectF(w / 2f - tw / 2 - 20 * dp, cy - 30 * dp, w / 2f + tw / 2 + 20 * dp, cy + 14 * dp);
                c.drawRoundRect(pill, 22 * dp, 22 * dp, hintBg);
                c.drawText(text, w / 2f, cy, hint);
            }
            return;
        }
        c.drawRect(0, 0, w, sel.top, dim);
        c.drawRect(0, sel.bottom, w, h, dim);
        c.drawRect(0, sel.top, sel.left, sel.bottom, dim);
        c.drawRect(sel.right, sel.top, w, sel.bottom, dim);
        c.drawRect(sel, border);
        if (mode == NONE) {
            float r = 7 * dp;
            float[][] pts = {{sel.left, sel.top}, {sel.right, sel.top}, {sel.left, sel.bottom}, {sel.right, sel.bottom},
                    {sel.centerX(), sel.top}, {sel.centerX(), sel.bottom}, {sel.left, sel.centerY()}, {sel.right, sel.centerY()}};
            for (int i = 0; i < pts.length; i++) {
                float rr = i < 4 ? r : r * 0.75f;
                c.drawCircle(pts[i][0], pts[i][1], rr, handle);
                c.drawCircle(pts[i][0], pts[i][1], rr, handleRing);
            }
        }
    }

    private int edgesAt(float x, float y) {
        if (sel == null) return 0;
        float slop = 28 * dp;
        RectF grow = new RectF(sel.left - slop, sel.top - slop, sel.right + slop, sel.bottom + slop);
        if (!grow.contains(x, y)) return 0;
        int e = 0;
        // Small selections: favour moving from the middle third over grabbing an edge.
        float sx = Math.min(slop, sel.width() / 3), sy = Math.min(slop, sel.height() / 3);
        if (Math.abs(x - sel.left) < Math.max(sx, x < sel.left ? slop : 0)) e |= EL;
        else if (Math.abs(x - sel.right) < Math.max(sx, x > sel.right ? slop : 0)) e |= ER;
        if (Math.abs(y - sel.top) < Math.max(sy, y < sel.top ? slop : 0)) e |= ET;
        else if (Math.abs(y - sel.bottom) < Math.max(sy, y > sel.bottom ? slop : 0)) e |= EB;
        if (e == 0 && sel.contains(x, y)) return MOVE;
        return e;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (shot == null) return true;
        float x = ev.getX(), y = ev.getY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = x;
                downY = y;
                int e = edgesAt(x, y);
                if (e == 0) {
                    mode = NEW;
                    sel = null;
                } else {
                    mode = e;
                    startSel = new RectF(sel);
                }
                if (listener != null) listener.onDragStart();
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float cx = clamp(x, 0, getWidth()), cy = clamp(y, 0, getHeight());
                if (mode == NEW) {
                    if (sel == null && Math.hypot(x - downX, y - downY) < 6 * dp) return true;
                    sel = new RectF(Math.min(downX, cx), Math.min(downY, cy), Math.max(downX, cx), Math.max(downY, cy));
                    showMagnifier(cx, cy);
                } else if (mode == MOVE) {
                    float dx = clamp(x - downX, -startSel.left, getWidth() - startSel.right);
                    float dy = clamp(y - downY, -startSel.top, getHeight() - startSel.bottom);
                    sel = new RectF(startSel);
                    sel.offset(dx, dy);
                } else if (mode >= EL) {
                    RectF s = new RectF(startSel);
                    float dx = x - downX, dy = y - downY;
                    if ((mode & EL) != 0) s.left = clamp(startSel.left + dx, 0, getWidth());
                    if ((mode & ER) != 0) s.right = clamp(startSel.right + dx, 0, getWidth());
                    if ((mode & ET) != 0) s.top = clamp(startSel.top + dy, 0, getHeight());
                    if ((mode & EB) != 0) s.bottom = clamp(startSel.bottom + dy, 0, getHeight());
                    s.sort();
                    sel = s;
                    showMagnifier((mode & EL) != 0 ? s.left : (mode & ER) != 0 ? s.right : x,
                            (mode & ET) != 0 ? s.top : (mode & EB) != 0 ? s.bottom : y);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                magnifier.dismiss();
                boolean tap = Math.hypot(x - downX, y - downY) < 6 * dp;
                int was = mode;
                mode = NONE;
                if (sel != null && (sel.width() < 12 * dp || sel.height() < 12 * dp)) sel = null;
                if (tap && was == MOVE && ev.getActionMasked() == MotionEvent.ACTION_UP) {
                    long now = ev.getEventTime();
                    if (now - lastUp < 350 && Math.hypot(x - lastUpX, y - lastUpY) < 40 * dp && listener != null) {
                        lastUp = 0;
                        listener.onDoubleTapInside();
                        return true;
                    }
                    lastUp = now;
                    lastUpX = x;
                    lastUpY = y;
                }
                if (was == NEW && sel != null) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                invalidate();
                if (listener != null) listener.onSelection(sel);
                return true;
            }
        }
        return true;
    }

    private void showMagnifier(float x, float y) {
        magnifier.show(x, y);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
