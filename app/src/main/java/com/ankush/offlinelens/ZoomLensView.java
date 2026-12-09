package com.ankush.offlinelens;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import androidx.appcompat.widget.AppCompatImageView;

public class ZoomLensView extends AppCompatImageView {

    private final Matrix matrix = new Matrix();
    private final float[] m = new float[9];
    private ScaleGestureDetector scaleDetector;
    private final PointF last = new PointF();
    private final PointF start = new PointF();
    private float saveScale = 1f;
    private static final float MIN_SCALE = 1f;
    private static final float MAX_SCALE = 5f;
    private int mode = 0; // 0=NONE, 1=DRAG, 2=ZOOM

    public ZoomLensView(Context context) {
        super(context);
        init(context);
    }

    public ZoomLensView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        super.setClickable(true);
        scaleDetector = new ScaleGestureDetector(context, new ScaleListener());
        setScaleType(ScaleType.MATRIX);
        setImageMatrix(matrix);
    }

    @Override
    public void setImageBitmap(Bitmap bm) {
        super.setImageBitmap(bm);
        post(this::fitToScreen);
    }

    public void fitToScreen() {
        if (getDrawable() == null || getWidth() == 0 || getHeight() == 0) return;
        float vw = getWidth();
        float vh = getHeight();
        float bw = getDrawable().getIntrinsicWidth();
        float bh = getDrawable().getIntrinsicHeight();
        if (bw <= 0 || bh <= 0) return;

        float scale = Math.min(vw / bw, vh / bh);
        matrix.reset();
        matrix.postScale(scale, scale);
        float dx = (vw - bw * scale) / 2f;
        float dy = (vh - bh * scale) / 2f;
        matrix.postTranslate(dx, dy);
        saveScale = 1f;
        setImageMatrix(matrix);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        scaleDetector.onTouchEvent(event);
        PointF curr = new PointF(event.getX(), event.getY());

        switch (event.getAction() & MotionEvent.ACTION_MASK) {
            case MotionEvent.ACTION_DOWN:
                last.set(curr);
                start.set(last);
                mode = 1;
                break;
            case MotionEvent.ACTION_MOVE:
                if (mode == 1 && saveScale > 1f) {
                    float dx = curr.x - last.x;
                    float dy = curr.y - last.y;
                    matrix.postTranslate(dx, dy);
                    setImageMatrix(matrix);
                    last.set(curr.x, curr.y);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                mode = 0;
                break;
        }
        return true;
    }

    private class ScaleListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
        @Override
        public boolean onScaleBegin(ScaleGestureDetector detector) {
            mode = 2;
            return true;
        }

        @Override
        public boolean onScale(ScaleGestureDetector detector) {
            float scaleFactor = detector.getScaleFactor();
            float origScale = saveScale;
            saveScale *= scaleFactor;
            if (saveScale > MAX_SCALE) {
                saveScale = MAX_SCALE;
                scaleFactor = MAX_SCALE / origScale;
            } else if (saveScale < MIN_SCALE) {
                saveScale = MIN_SCALE;
                scaleFactor = MIN_SCALE / origScale;
            }
            matrix.postScale(scaleFactor, scaleFactor, detector.getFocusX(), detector.getFocusY());
            setImageMatrix(matrix);
            if (saveScale == 1f) fitToScreen();
            return true;
        }
    }
}
