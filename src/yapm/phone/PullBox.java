package yapm.phone;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/** Refreshes when a list is pulled down from its top. The top bar shows that it is refreshing */
class PullBox extends FrameLayout {
    private final View list;
    private final Runnable refresh;
    private final int slop, enough;
    private float startX, startY;

    PullBox(Context context, View list, int enough, Runnable refresh) {
        super(context);
        this.list = list;
        this.enough = enough;
        this.refresh = refresh;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        addView(list);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            startX = event.getX();
            startY = event.getY();
        }
        float down = event.getY() - startY;
        // Before the list itself starts to scroll
        return event.getActionMasked() == MotionEvent.ACTION_MOVE && down > slop / 2f && down > Math.abs(event.getX() - startX) && !list.canScrollVertically(-1);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Half as far as the finger, so it feels like pulling
        float pulled = Math.max(0, (event.getY() - startY) / 2);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                list.setTranslationY(Math.min(pulled, enough * 1.5f));
                break;
            case MotionEvent.ACTION_UP:
                if (pulled >= enough) refresh.run();
                // And back up
            case MotionEvent.ACTION_CANCEL:
                list.animate().translationY(0).setDuration(150);
                break;
        }
        return true;
    }
}
