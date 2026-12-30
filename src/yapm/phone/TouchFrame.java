package yapm.phone;

import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** The top bar and player bar of YAPM's web page on a smartphone */
class TouchFrame extends Frame {
    private final TextView status, heading;
    private final TextView[] links = new TextView[4];
    private final LinearLayout top, name, nav, bar;
    private final SeekBar line;
    private final ImageView cover, play;
    private final TextView title, meta;

    TouchFrame(MainActivity window) {
        super(window);
        ImageView shield = new ImageView(window);
        shield.setImageResource(R.drawable.shield);
        TextView brand = look.text("YAPM", 24, Look.BRIGHT, true);
        status = look.text("", 14, Look.QUIET, false);
        name = look.box(false, look.sized(shield, 30, 30, 0, 0, 0, 10, 0), look.sized(brand, 0, Look.FIT, 1), status);
        name.setOnClickListener((view) -> window.goHome());
        name.setFocusable(false);

        nav = look.box(false);
        link(0, "Home", window::goHome);
        link(1, "Episodes", () -> window.jump(new TouchScreens.Episodes(window, "")));
        // Apps can't add podcasts, so this is YAPM's own page
        link(2, "Add", () -> window.browse(app.library.api.address + "/search"));
        link(3, "Settings", () -> window.jump(new Screens.Settings(window)));
        top = look.box(true, name, nav);
        resized();
        top.setPadding(look.dp(16), look.dp(8), look.dp(16), look.dp(8));
        top.setBackgroundColor(Look.GROUND_DEEP);

        line = look.slider((seconds) -> app.player.seekTo(seconds));
        cover = look.cover(48, 6);
        title = look.text("", 16, Look.TEXT, true);
        meta = look.text("", 14, Look.QUIET, false);
        for (TextView words : new TextView[] {title, meta}) {
            words.setSingleLine();
            words.setEllipsize(TextUtils.TruncateAt.END);
        }
        LinearLayout now = look.box(false, cover, look.sized(look.box(true, title, meta), 0, Look.FIT, 1, 12, 0, 0, 0));
        now.setOnClickListener((view) -> window.openPlayer());
        now.setContentDescription("Show the episode that is playing");
        play = new ImageView(window);
        play.setPadding(look.dp(12), look.dp(12), look.dp(12), look.dp(12));
        play.setImageTintList(ColorStateList.valueOf(Look.GROUND_DEEP));
        play.setBackground(look.touchable(Look.ORANGE, Look.ORANGE, 26));
        play.setOnClickListener((view) -> app.player.toggle());
        LinearLayout controls = look.box(false, look.sized(now, 0, Look.FIT, 1),
            skip("−30", "Back 30 seconds", -Player.SKIP), look.sized(play, 52, 52, 0, 2, 0, 2, 0), skip("+30", "Forward 30 seconds", Player.SKIP));
        controls.setPadding(look.dp(16), 0, look.dp(10), 0);
        bar = look.box(true, look.sized(line, Look.FILL, 28, 0, 4, 0, 4, 0), controls);
        bar.setPadding(0, look.dp(4), 0, look.dp(8));
        bar.setBackgroundColor(Look.GROUND_DEEP);

        heading = look.text("", 30, Look.TEXT, true);
        LinearLayout all = look.box(true, look.sized(top, Look.FILL, Look.FIT, 0), look.sized(heading, Look.FILL, Look.FIT, 0, 14, 16, 14, 0), look.sized(middle, Look.FILL, 0, 1), look.sized(bar, Look.FILL, Look.FIT, 0));
        all.setBackgroundColor(Look.GROUND);
        view = all;
    }

    /** The links are next to the name if there is room, like on the web page */
    @Override
    void resized() {
        boolean wide = window.getResources().getConfiguration().screenWidthDp >= 600;
        top.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        look.sized(name, wide ? 0 : Look.FILL, Look.FIT, wide ? 1 : 0, 0, 0, wide ? 24 : 0, 0);
        look.sized(nav, wide ? 380 : Look.FILL, Look.FIT, 0);
    }

    private void link(int place, String name, Runnable action) {
        TextView link = look.text(name, 16, Look.TEXT, true);
        link.setGravity(Gravity.CENTER);
        link.setPadding(look.dp(10), 0, look.dp(10), 0);
        link.setOnClickListener((view) -> action.run());
        if (place > 0) nav.addView(look.sized(new View(window), 0, 1, 1));
        nav.addView(look.sized(link, Look.FIT, 44, 0));
        links[place] = link;
    }

    private TextView skip(String name, String description, int seconds) {
        TextView button = look.text(name, 16, Look.TEXT, true);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(description);
        button.setBackground(look.touchable(0, 0, 24));
        button.setOnClickListener((view) -> app.player.skip(seconds));
        return look.sized(button, 48, 48, 0);
    }

    @Override
    void update(Screen screen, int tab, int what) {
        boolean login = screen instanceof Screens.Login;
        Look.set(status, status());
        Look.show(nav, !login);
        Look.set(heading, screen.title());
        Look.show(heading, screen.needsTitle());
        for (int i = 0; i < links.length; i++) {
            boolean here = i == tab;
            links[i].setTextColor(here ? Look.BRIGHT : Look.TEXT);
            links[i].setBackground(look.touchable(here ? Look.RAISED : 0, 0, 8));
        }
        Player player = app.player;
        Look.show(bar, player.current != null && !login);
        if (player.current == null) return;
        Look.set(title, player.current.title);
        String chapter = player.chapter();
        Look.set(meta, player.message.isEmpty() ? MainActivity.timeText(player) + (chapter.isEmpty() ? "" : " · " + chapter) : player.message);
        if (!line.isPressed()) {
            line.setMax(Math.max(player.length(), 1));
            line.setProgress(player.position());
        }
        if (what < App.LOOKS) return;
        app.pictures.show(cover, player.current.image);
        play.setImageResource(player.isPlaying() ? R.drawable.pause : R.drawable.play);
        play.setContentDescription(player.isPlaying() ? "Pause" : "Play");
    }
}
