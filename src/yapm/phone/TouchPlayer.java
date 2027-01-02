package yapm.phone;

import android.content.res.Configuration;
import android.graphics.drawable.ColorDrawable;
import android.text.Html;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** The episode that is playing, above the bar with the buttons */
class TouchPlayer extends Screen {
    private ScrollView scroll;
    private ImageView cover;
    private TextView meta, name, speed, ownSpeed, silence, sleep, support, queueTitle, noChapters, about;
    private LinearLayout next, queue, chapters;
    private TouchRow nextRow;
    private final List<TextView> chapterRows = new ArrayList<>();
    private long shown;
    private JSONObject details;
    private boolean asked;

    TouchPlayer(MainActivity window) {
        super(window);
    }

    @Override
    String title() {
        return "Now playing";
    }

    @Override
    boolean needsTitle() {
        return false;
    }

    @Override
    void resized() {
        forgetView();
    }

    @Override
    View make() {
        shown = 0;
        asked = false;
        Configuration phone = window.getResources().getConfiguration();
        // Smaller on its side, or only the cover would fit
        int size = Math.min(Math.min(phone.screenWidthDp - 32, 400), Math.max(phone.screenHeightDp - 240, 150));
        TextView close = look.text("Close", 16, Look.YELLOW, true);
        close.setGravity(Gravity.CENTER_VERTICAL);
        close.setPadding(look.dp(8), 0, look.dp(8), 0);
        close.setOnClickListener((view) -> window.close(this));
        cover = look.cover(size, 12);
        meta = look.text("", 16, Look.QUIET, false);
        name = look.text("", 28, Look.TEXT, true);
        speed = look.button("", false, window::chooseSpeed);
        ownSpeed = look.button("", false, window::switchOwnSpeed);
        silence = look.button("", false, window::switchSilence);
        sleep = look.button("", false, window::chooseSleep);
        support = look.button("Support this podcast", true, () -> window.browse(details.optString("support_link")));
        ImageView more = look.icon(R.drawable.more, "More", () -> window.episodeMenu(app.player.current));
        WrapBox buttons = new WrapBox(window, look.dp(10));
        for (View button : new View[] {speed, ownSpeed, silence, sleep, look.sized(more, 44, 44, 0), support}) buttons.addView(button);

        TextView upNext = look.text("Up next", 14, Look.QUIET, true);
        upNext.setPadding(look.dp(10), look.dp(10), 0, 0);
        nextRow = new TouchRow(window, (episode) -> app.player.playNext(true));
        next = look.box(true, upNext, nextRow.view);
        next.setBackground(look.shape(Look.PANEL, 0, 0, 10));
        queueTitle = heading("Queue");
        queue = look.box(true);
        chapters = look.box(true);
        noChapters = look.text("This episode has no chapters.", 16, Look.QUIET, false);
        about = look.text("", 16, Look.TEXT, false);
        about.setLinkTextColor(Look.ORANGE);
        about.setMovementMethod(LinkMovementMethod.getInstance());
        about.setFocusable(false);
        LinearLayout all = look.box(true, look.sized(close, Look.FIT, 44, 0), look.sized(cover, size, size, 0, 0, 6, 0, 24),
            meta, look.sized(name, Look.FILL, Look.FIT, 0, 0, 2, 0, 16), buttons, look.sized(next, Look.FILL, Look.FIT, 0, 0, 16, 0, 0),
            queueTitle, queue, heading("Chapters"), chapters, noChapters, heading("About this episode"), about);
        all.setPadding(look.dp(16), look.dp(8), look.dp(16), look.dp(24));
        scroll = new ScrollView(window);
        scroll.addView(all);
        return scroll;
    }

    private TextView heading(String words) {
        return look.sized(look.text(words, 22, Look.TEXT, true), Look.FILL, Look.FIT, 0, 0, 24, 0, 8);
    }

    @Override
    void focus() {
        app.player.loadDetails();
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
        Look.set(sleep, "Sleep: " + player.sleepText());
        if (shown != episode.id || !asked || details != player.details) {
            if (shown != 0 && shown != episode.id) scroll.scrollTo(0, 0);
            shown = episode.id;
            asked = true;
            details = player.details;
            showDetails();
        }
        String playing = player.chapter();
        for (TextView row : chapterRows) row.setTextColor(row.getTag().equals(playing) ? Look.ORANGE : Look.TEXT);
        if (what == App.TIME) return;
        if (details == null) Look.set(about, app.library.offline ? "Not available without a connection" : "Loading");
        Look.set(name, episode.title);
        Look.set(meta, episode.podcast + " · " + Look.date(episode.date) + (episode.length > 0 ? " · " + Screens.Row.minutes(episode.length) : ""));
        app.pictures.showBig(cover, episode.image);
        Look.set(silence, "Skip silence: " + (player.skipsSilence() ? "On" : "Off"));
        Look.show(silence, app.library.canSkipSilence);
        Look.set(speed, "Speed: " + Player.speedText(player.speed));
        Look.set(ownSpeed, "Only this podcast: " + (player.hasOwnSpeed() ? "On" : "Off"));
        Look.show(ownSpeed, app.library.canSaveSpeeds());
        List<Episode> queued = new ArrayList<>(app.library.queued());
        queued.removeIf((other) -> other.id == episode.id);
        Episode after = player.next();
        // The queue shows it already
        Look.show(next, after != null && queued.isEmpty());
        if (after != null) nextRow.fill(after, false);
        Look.show(queueTitle, !queued.isEmpty());
        showQueue(queued);
    }

    private void showQueue(List<Episode> episodes) {
        queue.removeAllViews();
        for (int i = 0; i < episodes.size(); i++) {
            long id = episodes.get(i).id;
            TouchRow row = new TouchRow(window, app.player::pickQueued).fill(episodes.get(i), false);
            ImageView up = look.icon(R.drawable.up, "Move up", () -> app.changeQueue("move", Library.only(id), -1));
            ImageView down = look.icon(R.drawable.down, "Move down", () -> app.changeQueue("move", Library.only(id), 1));
            up.setEnabled(i > 0);
            up.setImageAlpha(i > 0 ? 255 : 76);
            down.setEnabled(i < episodes.size() - 1);
            down.setImageAlpha(i < episodes.size() - 1 ? 255 : 76);
            ImageView remove = look.icon(R.drawable.remove, "Remove from queue", () -> app.changeQueue("remove", Library.only(id), 0));
            for (ImageView button : new ImageView[] {up, down, remove}) row.main.addView(look.sized(button, 40, 44, 0));
            queue.addView(row.view);
        }
    }

    private void showDetails() {
        JSONArray list = app.player.chapters();
        chapters.removeAllViews();
        chapterRows.clear();
        for (int i = 0; i < list.length(); i++) {
            JSONObject chapter = list.optJSONObject(i);
            if (chapter == null) continue;
            int start = (int) Math.ceil(chapter.optDouble("startTime", 0));
            TextView time = look.text(Look.clock(start), 16, Look.QUIET, false);
            TextView title = look.text(chapter.optString("title"), 16, Look.TEXT, false);
            title.setTag(chapter.optString("title"));
            LinearLayout row = look.box(false, look.sized(time, 72, Look.FIT, 0), look.sized(title, 0, Look.FIT, 1));
            row.setMinimumHeight(look.dp(44));
            row.setPadding(look.dp(10), look.dp(6), look.dp(10), look.dp(6));
            row.setBackground(look.touchable(0, 0, 8));
            row.setOnClickListener((view) -> app.player.seekTo(start));
            chapters.addView(row);
            chapterRows.add(title);
        }
        Look.show(noChapters, details != null && chapterRows.isEmpty());
        Look.show(support, details != null && !details.optString("support_link").isEmpty());
        CharSequence text = details == null ? "Loading" : Html.fromHtml(details.optString("description"), Html.FROM_HTML_MODE_COMPACT, (source) -> new ColorDrawable(0), null);
        about.setText(TextUtils.getTrimmedLength(text) == 0 ? "This episode has no description." : text);
    }
}
