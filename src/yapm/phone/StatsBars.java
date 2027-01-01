package yapm.phone;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import java.util.function.IntConsumer;

/** A bar for each day or month, with a part for each podcast. One of them is chosen */
class StatsBars extends View {
    private final Look look;
    private final String[] names;
    private final double[][] amounts;
    private final int[][] colors;
    private final IntConsumer action;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private double most = 1;
    int chosen = -1;

    StatsBars(Look look, String[] names, double[][] amounts, int[][] colors, IntConsumer action) {
        super(look.context);
        this.look = look;
        this.names = names;
        this.amounts = amounts;
        this.colors = colors;
        this.action = action;
        for (double[] bar : amounts) most = Math.max(most, sum(bar));
        setBackground(look.touchable(0, 0, 8));
        setContentDescription("Chart. The chosen bar is described below it");
    }

    private static double sum(double[] bar) {
        double sum = 0;
        for (double part : bar) sum += part;
        return sum;
    }

    void choose(int place) {
        if (place < 0 || place >= names.length || place == chosen) return;
        chosen = place;
        invalidate();
        action.accept(place);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // When the finger is gone, because it may be scrolling the page
        if (event.getActionMasked() == MotionEvent.ACTION_UP) choose(Math.max(0, Math.min(names.length - 1, (int) ((event.getX() - side()) / slot()))));
        return true;
    }

    private float side() {
        return look.dp(6);
    }

    private float slot() {
        return (getWidth() - 2 * side()) / names.length;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float slot = slot(), bottom = getHeight() - look.dp(26), high = bottom - look.dp(8);
        float gap = look.dp(names.length > 12 ? 2 : 8), wide = Math.min(slot - gap, look.dp(64));
        paint.setTypeface(look.bold);
        paint.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
        paint.setTextAlign(Paint.Align.CENTER);
        float widest = 0;
        for (String name : names) widest = Math.max(widest, paint.measureText(name));
        // A month has no room for every number
        int step = widest + look.dp(3) <= slot ? 1 : 5;
        for (int i = 0; i < names.length; i++) {
            float middle = side() + slot * (i + 0.5f), left = middle - wide / 2;
            if (i == chosen) {
                // The whole chart is lighter when the keypad is in it
                paint.setColor(isFocused() ? Look.LINE : Look.RAISED);
                float half = Math.min(slot, wide + look.dp(8)) / 2;
                canvas.drawRoundRect(middle - half, look.dp(3), middle + half, bottom, look.dp(4), look.dp(4), paint);
            }
            drawBar(canvas, i, left, wide, bottom, high);
            // The chosen one always has its name, and its neighbors make room for it
            boolean named = i == chosen || (names.length - 1 - i) % step == 0 && (step == 1 || Math.abs(i - chosen) > 2);
            if (!named) continue;
            paint.setColor(i == chosen ? Look.BRIGHT : Look.QUIET);
            canvas.drawText(names[i], middle, getHeight() - look.dp(9), paint);
        }
        paint.setColor(Look.LINE);
        canvas.drawRect(side(), bottom, getWidth() - side(), bottom + look.dp(1), paint);
    }

    private void drawBar(Canvas canvas, int place, float left, float wide, float bottom, float high) {
        double total = sum(amounts[place]);
        if (total <= 0) return;
        float tall = Math.max((float) (total / most) * high, look.dp(2)), corner = Math.min(look.dp(4), tall);
        shape.rewind();
        shape.addRoundRect(left, bottom - tall, left + wide, bottom, new float[] {corner, corner, corner, corner, 0, 0, 0, 0}, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(shape);
        float y = bottom;
        for (int i = 0; i < amounts[place].length; i++) {
            float part = (float) (amounts[place][i] / total) * tall;
            // A small gap between two podcasts, unless there is no room for it
            float space = i < amounts[place].length - 1 && part > look.dp(3) ? look.dp(2) : 0;
            paint.setColor(colors[place][i]);
            canvas.drawRect(left, y - part + space, left + wide, y, paint);
            y -= part;
        }
        canvas.restore();
    }
}
