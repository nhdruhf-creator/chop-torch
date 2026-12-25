package cn.chop.torch;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Concept-render phone image; the flash glows when the torch is on.
 */
public class PhoneView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private Bitmap bitmap;
    private boolean torchOn;

    public PhoneView(Context context) {
        super(context);
        try {
            bitmap = BitmapFactory.decodeResource(getResources(), R.drawable.phone_concept);
        } catch (Exception e) {
            bitmap = null;
        }
    }

    public void setTorchOn(boolean on) {
        if (torchOn != on) {
            torchOn = on;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null) return;
        float w = getWidth(), h = getHeight();
        float scale = Math.min(w / bitmap.getWidth(), h / bitmap.getHeight());
        float dw = bitmap.getWidth() * scale;
        float dh = bitmap.getHeight() * scale;
        float left = (w - dw) / 2f;
        float top = (h - dh) / 2f;
        canvas.drawBitmap(bitmap, null, new RectF(left, top, left + dw, top + dh), paint);

        if (torchOn) {
            // Flash position inside the render.
            float fx = left + dw * 0.590f;
            float fy = top + dh * 0.104f;
            float glowR = dw * 0.26f;
            paint.setShader(new RadialGradient(fx, fy, glowR,
                    new int[]{Color.argb(170, 255, 250, 222),
                            Color.argb(70, 255, 233, 165),
                            Color.argb(0, 255, 233, 165)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(fx, fy, glowR, paint);
            paint.setShader(null);
            paint.setColor(Color.rgb(255, 252, 235));
            canvas.drawCircle(fx, fy, dw * 0.028f, paint);
        }
    }
}
