package yapm.phone;

import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** An episode in a list, like on the web page */
class TouchRow {
    interface Pick {
        void episode(Episode episode);
    }

    final LinearLayout view;
    /** For buttons at the end of the row */
    final LinearLayout main;
    private final MainActivity window;
    private final ImageView cover;
    private final TextView title, meta, tag, stream, save;
    private final LinearLayout actions;
    private Episode episode;

    TouchRow(MainActivity window, Pick pick) {
        this.window = window;
        Look look = window.look;
        cover = look.cover(52, 6);
        title = look.text("", 16, Look.TEXT, true);
        title.setMaxLines(4);
        title.setEllipsize(TextUtils.TruncateAt.END);
        meta = look.text("", 14, Look.QUIET, false);
        tag = look.text("", 14, Look.QUIET, true);
        LinearLayout text = look.box(false, cover, look.sized(look.box(true, title, meta), 0, Look.FIT, 1, 14, 0, 6, 0), tag);
        text.setPadding(look.dp(10), look.dp(11), 0, look.dp(11));
        text.setOnClickListener((clicked) -> pick.episode(episode));
        text.setOnLongClickListener((clicked) -> {
            window.episodeMenu(episode);
            return true;
        });
        main = look.box(false, look.sized(text, 0, Look.FIT, 1));
        stream = small("Stream", () -> pick.episode(episode));
        save = small("", () -> {
            if (window.app.downloads.text(episode.id).isEmpty()) window.app.downloads.add(episode);
            else window.app.downloads.stop(episode.id);
        });
        actions = look.box(false, look.sized(stream, Look.FIT, 44, 0, 0, 0, 8, 0), look.sized(save, Look.FIT, 44, 0));
        actions.setPadding(look.dp(76), 0, 0, look.dp(11));
        view = look.box(true, main, actions);
        view.setTag(this);
    }

    private TextView small(String name, Runnable action) {
        TextView button = window.look.button(name, false, action);
        button.setTextSize(14);
        // Or the list would not scroll from here
        button.setFocusable(false);
        button.setGravity(Gravity.CENTER);
        return button;
    }

    /** The three dots */
    TouchRow withMenu() {
        main.addView(window.look.sized(window.look.icon(R.drawable.more, "More", () -> window.episodeMenu(episode)), 44, 44, 0));
        return this;
    }

    TouchRow fill(Episode now, boolean withActions) {
        episode = now;
        App app = window.app;
        boolean playing = app.player.current != null && app.player.current.id == now.id;
        boolean onPhone = app.library.onPhone.contains(now.id);
        Library.Place place = app.library.place(now.id);
        Look.set(title, now.title);
        title.setTextColor(playing ? Look.ORANGE : Look.TEXT);
        List<String> parts = new ArrayList<>();
        parts.add(now.podcast);
        parts.add(Look.date(now.date));
        if (!place.played && place.position > 0 && now.length > place.position) parts.add(Screens.Row.minutes(now.length - place.position) + " left");
        else if (now.length > 0) parts.add(Screens.Row.minutes(now.length));
        if (onPhone) parts.add("On phone");
        String saving = app.downloads.text(now.id);
        // The button shows it otherwise
        if (!saving.isEmpty() && (now.downloaded || !withActions)) parts.add(saving);
        Look.set(meta, String.join(" · ", parts));
        Look.set(tag, place.played ? "Played" : "");
        app.pictures.show(cover, now.image);
        Look.show(actions, withActions && !now.downloaded && !onPhone);
        Look.set(save, saving.isEmpty() ? "Save to phone" : saving);
        view.setBackground(playing ? window.look.shape(Look.RAISED, 0, 0, 10) : null);
        return this;
    }
}
