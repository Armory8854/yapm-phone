package yapm.phone;

import android.text.TextUtils;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Small bars, for a small screen */
class KeypadFrame extends Frame {
    private final TextView title, status;
    private final LinearLayout bar;
    private final TextView barTitle, barTime;
    private final ProgressBar barLine;
    private final ImageView barIcon;

    KeypadFrame(MainActivity window) {
        super(window);
        ImageView shield = new ImageView(window);
        shield.setImageResource(R.drawable.shield);
        title = look.text("YAPM", 18, Look.BRIGHT, true);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        status = look.text("", 12, Look.QUIET, false);
        LinearLayout top = look.box(false, look.sized(shield, 22, 22, 0, 0, 0, 8, 0), look.sized(title, 0, Look.FIT, 1), status);
        top.setPadding(look.dp(10), 0, look.dp(10), 0);
        top.setBackgroundColor(Look.GROUND_DEEP);

        barLine = new ProgressBar(window, null, android.R.attr.progressBarStyleHorizontal);
        barLine.setProgressDrawable(window.getDrawable(R.drawable.line));
        barTitle = look.text("", 14, Look.TEXT, true);
        barTitle.setSingleLine();
        barTitle.setEllipsize(TextUtils.TruncateAt.END);
        barTime = look.text("", 12, Look.QUIET, false);
        barTime.setSingleLine();
        barTime.setEllipsize(TextUtils.TruncateAt.END);
        barIcon = new ImageView(window);
        barIcon.setPadding(look.dp(8), look.dp(8), look.dp(8), look.dp(8));
        barIcon.setOnClickListener((view) -> app.player.toggle());
        LinearLayout row = look.box(false, look.sized(look.box(true, barTitle, barTime), 0, Look.FIT, 1), look.sized(barIcon, 42, 42, 0));
        row.setPadding(look.dp(10), 0, look.dp(4), 0);
        bar = look.box(true, look.sized(barLine, Look.FILL, 3, 0), look.sized(row, Look.FILL, 0, 1));
        bar.setBackgroundColor(Look.GROUND_DEEP);
        // Not for the keypad, which has the star key for this
        bar.setOnClickListener((view) -> window.openPlayer());
        bar.setFocusable(false);
        barIcon.setFocusable(false);

        LinearLayout all = look.box(true, look.sized(top, Look.FILL, 36, 0), look.sized(middle, Look.FILL, 0, 1), look.sized(bar, Look.FILL, 46, 0));
        all.setBackgroundColor(Look.GROUND);
        view = all;
    }

    @Override
    void update(Screen screen, int tab, int what) {
        Look.set(title, screen.title());
        Look.set(status, status());
        Player player = app.player;
        Look.show(bar, player.current != null && !(screen instanceof PlayerScreen) && !(screen instanceof Screens.Login));
        if (player.current == null) return;
        Look.set(barTitle, player.current.title);
        Look.set(barTime, player.message.isEmpty() ? MainActivity.timeText(player) : player.message);
        barLine.setMax(Math.max(player.length(), 1));
        barLine.setProgress(player.position());
        barIcon.setImageResource(player.isPlaying() ? R.drawable.pause : R.drawable.play);
    }
}
