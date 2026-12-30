package yapm.phone;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Puts buttons next to each other, and goes on below when a line is full */
class WrapBox extends ViewGroup {
    private final int gap;

    WrapBox(Context context, int gap) {
        super(context);
        this.gap = gap;
    }

    @Override
    protected void onMeasure(int width, int height) {
        int wide = MeasureSpec.getSize(width);
        measureChildren(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        setMeasuredDimension(wide, place(wide, false));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        place(right - left, true);
    }

    private int place(int wide, boolean move) {
        int x = 0, y = 0, tallest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            if (x > 0 && x + child.getMeasuredWidth() > wide) {
                x = 0;
                y += tallest + gap;
                tallest = 0;
            }
            if (move) child.layout(x, y, x + child.getMeasuredWidth(), y + child.getMeasuredHeight());
            x += child.getMeasuredWidth() + gap;
            tallest = Math.max(tallest, child.getMeasuredHeight());
        }
        return y + tallest;
    }
}
