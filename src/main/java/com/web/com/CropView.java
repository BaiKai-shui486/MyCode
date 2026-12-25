package com.web.com;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * 头像裁剪视图：中央方形裁剪框，单指拖动平移、双指缩放调整取图位置。
 * 纯 Framework 自绘，手绘纸感风格。
 */
public class CropView extends View {

    private Bitmap bmp;
    private final Matrix matrix = new Matrix();

    private float scale = 1f;
    private float dx = 0f;
    private float dy = 0f;

    private RectF cropRect;
    private int viewW, viewH;
    private float minScale = 1f;
    private float maxScale = 4f;

    private float lastX, lastY;
    private float lastDist;
    private boolean pinching;

    private final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public CropView(Context context) {
        super(context);
        init();
    }

    public CropView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        maskPaint.setColor(0x66332E28);
        framePaint.setColor(Color.parseColor("#332E28"));
        framePaint.setStyle(Paint.Style.STROKE);
        framePaint.setStrokeWidth(dp(1.6f));
        cornerPaint.setColor(Color.parseColor("#332E28"));
        cornerPaint.setStyle(Paint.Style.STROKE);
        cornerPaint.setStrokeWidth(dp(3f));
    }

    public void setImageBitmap(Bitmap bitmap) {
        this.bmp = bitmap;
        if (viewW > 0) resetMatrix();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        viewW = w;
        viewH = h;
        float margin = dp(28);
        float side = Math.min(viewW, viewH) - margin * 2;
        float left = (viewW - side) / 2f;
        float top = (viewH - side) / 2f;
        cropRect = new RectF(left, top, left + side, top + side);
        resetMatrix();
    }

    private void resetMatrix() {
        if (bmp == null || cropRect == null) return;
        float bw = bmp.getWidth();
        float bh = bmp.getHeight();
        float side = cropRect.width();
        float fit = Math.min(side / bw, side / bh);
        scale = fit;
        minScale = fit;
        maxScale = fit * 4f;
        dx = (viewW - bw * scale) / 2f;
        dy = (viewH - bh * scale) / 2f;
        clampTranslate();
        matrix.reset();
        matrix.postScale(scale, scale);
        matrix.postTranslate(dx, dy);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (bmp == null) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                pinching = false;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                pinching = true;
                lastDist = spacing(event);
                break;
            case MotionEvent.ACTION_MOVE:
                if (pinching && event.getPointerCount() == 2) {
                    float newDist = spacing(event);
                    if (lastDist > 0) {
                        float ratio = newDist / lastDist;
                        float newScale = clamp(scale * ratio, minScale, maxScale);
                        float[] focus = focusPoint(event);
                        float fx = focus[0];
                        float fy = focus[1];
                        dx = fx - (fx - dx) * (newScale / scale);
                        dy = fy - (fy - dy) * (newScale / scale);
                        scale = newScale;
                    }
                    lastDist = newDist;
                } else {
                    dx += event.getX() - lastX;
                    dy += event.getY() - lastY;
                    lastX = event.getX();
                    lastY = event.getY();
                }
                clampTranslate();
                applyMatrix();
                invalidate();
                break;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                pinching = false;
                break;
        }
        return true;
    }

    private void clampTranslate() {
        if (bmp == null || cropRect == null) return;
        float dw = bmp.getWidth() * scale;
        float dh = bmp.getHeight() * scale;
        dx = clamp(dx, cropRect.right - dw, cropRect.left);
        dy = clamp(dy, cropRect.bottom - dh, cropRect.top);
    }

    private void applyMatrix() {
        matrix.reset();
        matrix.postScale(scale, scale);
        matrix.postTranslate(dx, dy);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.parseColor("#F6EFDF"));
        if (bmp == null || cropRect == null) return;

        canvas.drawBitmap(bmp, matrix, null);

        // 框外遮罩
        canvas.drawRect(0, 0, viewW, cropRect.top, maskPaint);
        canvas.drawRect(0, cropRect.bottom, viewW, viewH, maskPaint);
        canvas.drawRect(0, cropRect.top, cropRect.left, cropRect.bottom, maskPaint);
        canvas.drawRect(cropRect.right, cropRect.top, viewW, cropRect.bottom, maskPaint);

        // 方形描边
        canvas.drawRect(cropRect, framePaint);

        // 四角短线
        float l = dp(18);
        float x = cropRect.left, y = cropRect.top, r = cropRect.right, b = cropRect.bottom;
        canvas.drawLine(x, y, x + l, y, cornerPaint);
        canvas.drawLine(x, y, x, y + l, cornerPaint);
        canvas.drawLine(r, y, r - l, y, cornerPaint);
        canvas.drawLine(r, y, r, y + l, cornerPaint);
        canvas.drawLine(x, b, x + l, b, cornerPaint);
        canvas.drawLine(x, b, x, b - l, cornerPaint);
        canvas.drawLine(r, b, r - l, b, cornerPaint);
        canvas.drawLine(r, b, r, b - l, cornerPaint);
    }

    /** 按裁剪框当前位置裁剪出方形头像，缩放到 256。 */
    public Bitmap crop() {
        if (bmp == null || cropRect == null) return null;
        float side = cropRect.width();
        float srcX = (cropRect.left - dx) / scale;
        float srcY = (cropRect.top - dy) / scale;
        float srcSide = side / scale;

        srcX = clamp(srcX, 0, bmp.getWidth() - srcSide);
        srcY = clamp(srcY, 0, bmp.getHeight() - srcSide);
        srcSide = Math.min(srcSide, Math.min(bmp.getWidth() - srcX, bmp.getHeight() - srcY));

        int ix = Math.round(srcX);
        int iy = Math.round(srcY);
        int is = Math.round(srcSide);
        Bitmap out = Bitmap.createBitmap(bmp, ix, iy, is, is);
        return Bitmap.createScaledBitmap(out, 256, 256, true);
    }

    private float spacing(MotionEvent e) {
        float x = e.getX(0) - e.getX(1);
        float y = e.getY(0) - e.getY(1);
        return (float) Math.sqrt(x * x + y * y);
    }

    private float[] focusPoint(MotionEvent e) {
        return new float[]{(e.getX(0) + e.getX(1)) / 2f, (e.getY(0) + e.getY(1)) / 2f};
    }

    private float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
