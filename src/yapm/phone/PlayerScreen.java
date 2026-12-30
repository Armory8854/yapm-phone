package yapm.phone;

import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The episode that is playing */
class PlayerScreen extends Screen {
    private ImageView cover, play;
    private TextView meta, name, note, now, total, speed, sleep, next, chapters;
    private SeekBar line;
    private long shown;
    private JSONArray chapterList = new JSONArray();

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
        sleep = look.button("", false, window::chooseSleep);
        next = look.button("", false, () -> app.player.playNext(true));
        next.setGravity(Gravity.CENTER_VERTICAL);
        next.setMaxLines(2);
        next.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chapters = look.button("Chapters", false, this::chooseChapter);
        TextView about = look.button("About", false, () -> window.open(new Screens.About(window, app.player.current)));
        LinearLayout all = look.box(true, top,
            look.sized(note, Look.FILL, Look.FIT, 0, 0, 6, 0, 0),
            look.sized(line, Look.FILL, Look.FIT, 0, 0, 4, 0, 0), times,
            look.sized(buttons, Look.FILL, Look.FIT, 0, 0, 4, 0, 10),
            look.box(false, look.sized(speed, 0, Look.FIT, 1, 0, 0, 4, 0), look.sized(sleep, 0, Look.FIT, 1, 4, 0, 0, 0)),
            look.sized(look.box(false, look.sized(chapters, 0, Look.FIT, 1, 0, 0, 4, 0), look.sized(about, 0, Look.FIT, 1, 4, 0, 0, 0)), Look.FILL, Look.FIT, 0, 0, 8, 0, 0),
            look.sized(next, Look.FILL, Look.FIT, 0, 0, 8, 0, 0));
        all.setPadding(look.dp(12), look.dp(10), look.dp(12), look.dp(10));
        ScrollView scroll = new ScrollView(window);
        scroll.addView(all);
        return scroll;
    }

    @Override
    void focus() {
        view();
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
        if (shown != episode.id) {
            shown = episode.id;
            loadDetails(episode);
        }
        int position = player.position();
        if (!line.isPressed()) {
            line.setMax(Math.max(player.length(), 1));
            line.setProgress(position);
            Look.set(now, player.isLoading() ? "Loading" : Look.clock(position));
        }
        Look.set(total, player.length() > 0 ? Look.clock(player.length()) : "");
        String text = player.message.isEmpty() ? chapterAt(position) : player.message;
        Look.set(note, text);
        Look.show(note, !text.isEmpty());
        Look.set(sleep, "Sleep " + player.sleepText());
        if (what < App.LOOKS) return;
        Look.set(name, episode.title);
        Look.set(meta, episode.podcast);
        app.pictures.show(cover, episode.image);
        play.setImageResource(player.isPlaying() ? R.drawable.pause : R.drawable.play);
        play.setContentDescription(player.isPlaying() ? "Pause" : "Play");
        Look.set(speed, "Speed " + Player.speedText(player.speed));
        if (what < App.LISTS) return;
        Episode after = player.next();
        Look.show(next, after != null);
        if (after != null) Look.set(next, "Up next: " + after.title);
    }

    private void loadDetails(Episode episode) {
        chapterList = new JSONArray();
        Look.show(chapters, false);
        JSONObject[] details = new JSONObject[1];
        app.aside(() -> details[0] = app.library.details(episode.id), (problem) -> {
            if (shown != episode.id || details[0] == null) return;
            chapterList = details[0].optJSONArray("chapters");
            if (chapterList == null) chapterList = new JSONArray();
            Look.show(chapters, chapterList.length() > 0);
        });
    }

    private String chapterAt(int position) {
        String title = "";
        for (int i = 0; i < chapterList.length(); i++) {
            JSONObject chapter = chapterList.optJSONObject(i);
            if (chapter != null && chapter.optDouble("startTime", 0) <= position) title = chapter.optString("title");
        }
        return title;
    }

    private void chooseChapter() {
        Menu menu = new Menu(window, "Chapters");
        String playing = chapterAt(app.player.position());
        for (int i = 0; i < chapterList.length(); i++) {
            JSONObject chapter = chapterList.optJSONObject(i);
            if (chapter == null) continue;
            int start = (int) Math.ceil(chapter.optDouble("startTime", 0));
            String title = chapter.optString("title");
            menu.choose(Look.clock(start) + "  " + title, title.equals(playing), () -> app.player.seekTo(start));
        }
        menu.open();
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
