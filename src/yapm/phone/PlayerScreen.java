package yapm.phone;

import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/** The episode that is playing */
class PlayerScreen extends Screen {
    private ImageView cover, play;
    private TextView meta, name, note, now, total, speed, silence, sleep, next, chapters;
    private SeekBar line;

    PlayerScreen(MainActivity window) {
        super(window);
    }

    @Override
    String title() {
        return "Now playing";
    }

    @Override
    View make() {
        cover = look.cover(84, 8);
        meta = look.text("", 12, Look.QUIET, false);
        meta.setSingleLine();
        meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name = look.text("", 17, Look.BRIGHT, true);
        name.setMaxLines(3);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout top = look.box(false, cover, look.sized(look.box(true, meta, name), 0, Look.FIT, 1, 12, 0, 0, 0));

        note = look.text("", 13, Look.YELLOW, false);
        note.setMaxLines(2);
        line = new SeekBar(window);
        line.setProgressDrawable(window.getDrawable(R.drawable.line));
        line.setThumb(window.getDrawable(R.drawable.thumb));
        line.setSplitTrack(false);
        line.setPadding(look.dp(8), look.dp(7), look.dp(8), look.dp(7));
        line.setMaxHeight(look.dp(4));
        line.setBackground(look.touchable(0, 0, 8));
        line.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) now.setText(Look.clock(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                app.player.seekTo(bar.getProgress());
            }
        });
        now = look.text("", 12, Look.QUIET, false);
        total = look.text("", 12, Look.QUIET, false);
        LinearLayout times = look.box(false, look.sized(now, 0, Look.FIT, 1), total);
        times.setPadding(look.dp(8), 0, look.dp(8), 0);

        play = new ImageView(window);
        play.setPadding(look.dp(11), look.dp(11), look.dp(11), look.dp(11));
        play.setImageTintList(android.content.res.ColorStateList.valueOf(Look.GROUND_DEEP));
        play.setBackground(look.touchable(Look.ORANGE, Look.ORANGE, 26));
        play.setFocusable(true);
        play.setOnClickListener((view) -> app.player.toggle());
        TextView back = look.button("−30", false, () -> app.player.skip(-Player.SKIP));
        TextView forward = look.button("+30", false, () -> app.player.skip(Player.SKIP));
        LinearLayout buttons = look.box(false, look.sized(back, 68, 44, 0), look.sized(play, 52, 52, 0, 16, 0, 16, 0), look.sized(forward, 68, 44, 0));
        buttons.setGravity(Gravity.CENTER);

        speed = look.button("", false, window::chooseSpeed);
        silence = look.button("", false, window::switchSilence);
        sleep = look.button("", false, window::chooseSleep);
        next = look.button("", false, () -> app.player.playNext(true));
        next.setGravity(Gravity.CENTER_VERTICAL);
        next.setMaxLines(2);
        next.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chapters = look.button("Chapters", false, window::chooseChapter);
        TextView about = look.button("About", false, () -> window.open(new Screens.About(window, app.player.current)));
        LinearLayout all = look.box(true, top,
            look.sized(note, Look.FILL, Look.FIT, 0, 0, 6, 0, 0),
            look.sized(line, Look.FILL, Look.FIT, 0, 0, 4, 0, 0), times,
            look.sized(buttons, Look.FILL, Look.FIT, 0, 0, 4, 0, 10),
            look.box(false, look.sized(speed, 0, Look.FIT, 1, 0, 0, 4, 0), look.sized(sleep, 0, Look.FIT, 1, 4, 0, 0, 0)),
            look.sized(look.box(false, look.sized(silence, 0, Look.FIT, 1, 0, 0, 4, 0), look.sized(chapters, 0, Look.FIT, 1, 4, 0, 0, 0)), Look.FILL, Look.FIT, 0, 0, 8, 0, 0),
            look.sized(look.box(false, look.sized(about, Look.FIT, Look.FIT, 0, 0, 0, 8, 0), look.sized(next, 0, Look.FIT, 1)), Look.FILL, Look.FIT, 0, 0, 8, 0, 0));
        all.setPadding(look.dp(12), look.dp(10), look.dp(12), look.dp(10));
        ScrollView scroll = new ScrollView(window);
        scroll.addView(all);
        return scroll;
    }

    @Override
    void focus() {
        view();
        app.player.loadDetails();
        play.requestFocus();
    }

    @Override
    void update(int what) {
        view();
        Player player = app.player;
        Episode episode = player.current;
        if (episode == null) {
            window.goHome();
            return;
        }
        int position = player.position();
        if (!line.isPressed()) {
            line.setMax(Math.max(player.length(), 1));
            line.setProgress(position);
            Look.set(now, player.isLoading() ? "Loading" : Look.clock(position));
        }
        Look.set(total, player.length() > 0 ? Look.clock(player.length()) : "");
        String text = player.message.isEmpty() ? player.chapter() : player.message;
        Look.set(note, text);
        Look.show(note, !text.isEmpty());
        Look.set(sleep, "Sleep " + player.sleepText());
        if (what < App.LOOKS) return;
        Look.set(name, episode.title);
        Look.set(meta, episode.podcast);
        app.pictures.show(cover, episode.image);
        play.setImageResource(player.isPlaying() ? R.drawable.pause : R.drawable.play);
        play.setContentDescription(player.isPlaying() ? "Pause" : "Play");
        Look.show(chapters, player.chapters().length() > 0);
        Look.set(silence, "Skip silence " + (player.skipsSilence() ? "On" : "Off"));
        Look.show(silence, app.library.canSkipSilence);
        Look.set(speed, "Speed " + Player.speedText(player.speed));
        if (what < App.LISTS) return;
        Episode after = player.next();
        Look.show(next, after != null);
        if (after != null) Look.set(next, "Up next: " + after.title);
    }

    @Override
    void menu() {
        window.episodeMenu(app.player.current);
    }

    /** Left and right skip while on the line */
    @Override
    boolean key(KeyEvent event) {
        int code = event.getKeyCode();
        if (line == null || !line.hasFocus() || (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT)) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) app.player.skip(code == KeyEvent.KEYCODE_DPAD_LEFT ? -Player.SKIP : Player.SKIP);
        return true;
    }
}
