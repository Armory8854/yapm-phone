package yapm.phone;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Colors, letters and shapes, the same as on the web page */
class Look {
    static final int GROUND_DEEP = 0xff1d2021, GROUND = 0xff282828, PANEL = 0xff32302f, RAISED = 0xff3c3836, LINE = 0xff504945, BORDER = 0xff7c6f64;
    static final int TEXT = 0xffebdbb2, BRIGHT = 0xfffbf1c7, QUIET = 0xffbdae93, ORANGE = 0xfffe8019, YELLOW = 0xfffabd2f, RED = 0xfffb4934;

    final Context context;
    final Typeface regular, bold;
    private final float density;

    Look(Context context) {
        this.context = context;
        density = context.getResources().getDisplayMetrics().density;
        regular = context.getResources().getFont(R.font.regular);
        bold = context.getResources().getFont(R.font.bold);
    }

    int dp(float size) {
        return Math.round(size * density);
    }

    GradientDrawable shape(int color, int line, float width, float corner) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        if (width > 0) shape.setStroke(dp(width), line);
        shape.setCornerRadius(dp(corner));
        return shape;
    }

    /** Clear about where you are, because the keypad has no pointer */
    Drawable touchable(int color, int line, float corner) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] {android.R.attr.state_focused}, shape(color == ORANGE ? ORANGE : RAISED, YELLOW, 2, corner));
        states.addState(new int[] {android.R.attr.state_pressed}, shape(color == ORANGE ? YELLOW : RAISED, line, 1, corner));
        states.addState(new int[] {}, shape(color, line, line == 0 ? 0 : 1, corner));
        return states;
    }

    TextView text(String words, float size, int color, boolean heavy) {
        TextView view = new TextView(context);
        view.setText(words);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(heavy ? bold : regular);
        return view;
    }

    TextView button(String words, boolean primary, Runnable action) {
        TextView view = text(words, 15, primary ? GROUND_DEEP : TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(42));
        view.setPadding(dp(12), dp(6), dp(12), dp(6));
        view.setBackground(touchable(primary ? ORANGE : 0, primary ? ORANGE : BORDER, 8));
        view.setFocusable(true);
        view.setOnClickListener((clicked) -> action.run());
        return view;
    }

    /** Calls action with the seconds when the user lets go */
    SeekBar slider(IntConsumer action) {
        SeekBar line = new SeekBar(context);
        line.setProgressDrawable(context.getDrawable(R.drawable.line));
        line.setThumb(context.getDrawable(R.drawable.thumb));
        line.setSplitTrack(false);
        line.setBackground(null);
        line.setPadding(dp(12), dp(7), dp(12), dp(7));
        line.setContentDescription("Position");
        line.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                action.accept(bar.getProgress());
            }
        });
        return line;
    }

    /** A round button with only a picture */
    ImageView icon(int picture, String description, Runnable action) {
        ImageView view = new ImageView(context);
        view.setImageResource(picture);
        view.setContentDescription(description);
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setBackground(touchable(0, 0, 22));
        view.setOnClickListener((clicked) -> action.run());
        return view;
    }

    /** Like Sep 21, with the year if it is not this one */
    static String date(String date) {
        try {
            LocalDate day = LocalDate.parse(date);
            return day.format(DateTimeFormatter.ofPattern(day.getYear() == LocalDate.now().getYear() ? "MMM d" : "MMM d, yyyy", Locale.ENGLISH));
        } catch (DateTimeException e) {
            return date;
        }
    }

    ImageView cover(int size, float corner) {
        ImageView view = new ImageView(context);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setBackgroundColor(RAISED);
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View any, Outline outline) {
                outline.setRoundRect(0, 0, any.getWidth(), any.getHeight(), dp(corner));
            }
        });
        view.setClipToOutline(true);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return view;
    }

    LinearLayout box(boolean vertical, View... views) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        if (!vertical) box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBaselineAligned(false);
        for (View view : views) box.addView(view);
        return box;
    }

    /** Sizes in dp, or -1 to fill and -2 to fit */
    <T extends View> T sized(T view, float width, float height, float weight, float... margins) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(width < 0 ? (int) width : dp(width), height < 0 ? (int) height : dp(height), weight);
        if (margins.length == 4) size.setMargins(dp(margins[0]), dp(margins[1]), dp(margins[2]), dp(margins[3]));
        view.setLayoutParams(size);
        return view;
    }

    static void show(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    static void set(TextView view, String words) {
        if (!words.contentEquals(view.getText())) view.setText(words);
    }

    static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT, FIT = ViewGroup.LayoutParams.WRAP_CONTENT;

    static String clock(int seconds) {
        String rest = String.format("%02d:%02d", seconds / 60 % 60, seconds % 60);
        return seconds >= 3600 ? seconds / 3600 + ":" + rest : rest.startsWith("0") ? rest.substring(1) : rest;
    }
}
