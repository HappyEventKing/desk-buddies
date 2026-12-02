package local.deskbuddies;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Small vector character. No WebView, bitmap assets, or continuous animation loop. */
public final class FaceView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String emotion = "neutral";
    private int accent = 0xff88dfc5;
    public FaceView(Context context) { super(context); setContentDescription("桌面机器人伙伴"); }
    public void show(String value, int color) {
        emotion = value; accent = color;
        setContentDescription("伙伴表情：" + value);
        invalidate();
    }
    private void line(Canvas canvas, float x1, float y1, float x2, float y2, float width) {
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(width); paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawLine(x1, y1, x2, y2, paint); paint.setStyle(Paint.Style.FILL);
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float scale = Math.min(getWidth() / 220f, getHeight() / 210f);
        canvas.save(); canvas.translate((getWidth() - 220 * scale) / 2, (getHeight() - 210 * scale) / 2); canvas.scale(scale, scale);
        paint.setColor(0xff1a3037); canvas.drawCircle(110, 106, 93, paint);
        paint.setColor(accent); line(canvas, 110, 26, 110, 45, 4); canvas.drawCircle(110, 22, 7, paint);
        paint.setColor(0xff1e333c); canvas.drawRoundRect(new RectF(28, 45, 192, 161), 32, 32, paint);
        paint.setColor(accent); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3);
        canvas.drawRoundRect(new RectF(28, 45, 192, 161), 32, 32, paint); paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(new RectF(17, 87, 26, 119), 4, 4, paint);
        canvas.drawRoundRect(new RectF(194, 87, 203, 119), 4, 4, paint);
        boolean closed = emotion.equals("sleepy") || System.currentTimeMillis() % 6000 < 180;
        float eyeHeight = closed ? 3 : emotion.equals("focused") ? 11 : 29;
        canvas.drawRoundRect(new RectF(66, 89, 80, 89 + eyeHeight), 6, 6, paint);
        float secondHeight = emotion.equals("curious") && !closed ? 17 : eyeHeight;
        canvas.drawRoundRect(new RectF(140, 89, 154, 89 + secondHeight), 6, 6, paint);
        if (emotion.equals("happy") || emotion.equals("neutral")) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4); paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawArc(new RectF(96, 116, 124, 140), 15, 150, false, paint); paint.setStyle(Paint.Style.FILL);
        } else if (emotion.equals("confused")) {
            line(canvas, 98, 136, 123, 130, 4);
            line(canvas, 64, 80, 82, 75, 3); line(canvas, 137, 75, 156, 81, 3);
        } else line(canvas, 101, 133, 119, 133, 4);
        canvas.drawRoundRect(new RectF(60, 174, 91, 181), 4, 4, paint);
        canvas.drawRoundRect(new RectF(129, 174, 160, 181), 4, 4, paint);
        canvas.restore();
    }
}
