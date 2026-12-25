package com.bi3bju.rattlegram_plus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/** Shows a picture that can be enlarged (two fingers, double tap or zoom()) and moved with a finger. */
final class ZoomImageView extends View {
    private static final float MAX_ZOOM = 6;
    private final Bitmap bitmap;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF target = new RectF();
    private final ScaleGestureDetector pinch;
    private final GestureDetector gestures;
    /** 1 shows the whole picture; x, y is the top left corner. */
    private float zoom = 1, x, y;

    ZoomImageView(Context context, Bitmap bitmap) {
        super(context);
        this.bitmap = bitmap;
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAt(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent from, MotionEvent to, float dx, float dy) {
                x -= dx;
                y -= dy;
                keepInView();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                zoomAt(zoom > 1.5f ? 1 / zoom : 2.5f, e.getX(), e.getY());
                return true;
            }
        });
    }

    /** Enlarges (factor above 1) or shrinks around the middle. */
    void zoom(float factor) {
        zoomAt(factor, getWidth() / 2f, getHeight() / 2f);
    }

    private void zoomAt(float factor, float px, float py) {
        float next = Math.max(1, Math.min(MAX_ZOOM, zoom * factor));
        x = px - (px - x) * next / zoom;
        y = py - (py - y) * next / zoom;
        zoom = next;
        keepInView();
    }

    private float scale() {
        return zoom * Math.min((float) getWidth() / bitmap.getWidth(), (float) getHeight() / bitmap.getHeight());
    }

    private void keepInView() {
        x = keep(x, bitmap.getWidth() * scale(), getWidth());
        y = keep(y, bitmap.getHeight() * scale(), getHeight());
        invalidate();
    }

    private static float keep(float at, float size, float room) {
        return size <= room ? (room - size) / 2 : Math.max(room - size, Math.min(0, at));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        keepInView();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        if (!pinch.isInProgress())
            gestures.onTouchEvent(e);
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        target.set(x, y, x + bitmap.getWidth() * scale(), y + bitmap.getHeight() * scale());
        canvas.drawBitmap(bitmap, null, target, paint);
    }
}
