package yapm.phone;

import android.app.Activity;
import android.media.AudioManager;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/** The window: a top bar, one of the screens from Screens.java, and what is playing at the bottom */
public class MainActivity extends Activity implements App.Watcher {
    App app;
    Look look;
    private final Deque<Screen> stack = new ArrayDeque<>();
    private FrameLayout middle;
    private TextView title, status;
    private LinearLayout bar;
    private TextView barTitle, barTime;
    private ProgressBar barLine;
    private ImageView barIcon;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        app = (App) getApplication();
        look = new Look(this);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        getWindow().setStatusBarColor(Look.GROUND_DEEP);
        getWindow().setNavigationBarColor(Look.GROUND_DEEP);

        ImageView shield = new ImageView(this);
        shield.setImageResource(R.drawable.shield);
        title = look.text("YAPM", 18, Look.BRIGHT, true);
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status = look.text("", 12, Look.QUIET, false);
        LinearLayout top = look.box(false, look.sized(shield, 22, 22, 0, 0, 0, 8, 0), look.sized(title, 0, Look.FIT, 1), status);
        top.setPadding(look.dp(10), 0, look.dp(10), 0);
        top.setBackgroundColor(Look.GROUND_DEEP);

        middle = new FrameLayout(this);
        makeBar();
        LinearLayout all = look.box(true, look.sized(top, Look.FILL, 36, 0), look.sized(middle, Look.FILL, 0, 1), look.sized(bar, Look.FILL, 46, 0));
        all.setBackgroundColor(Look.GROUND);
        setContentView(all);
        goHome();
    }

    private void makeBar() {
        barLine = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barLine.setProgressDrawable(getDrawable(R.drawable.line));
        barTitle = look.text("", 14, Look.TEXT, true);
        barTitle.setSingleLine();
        barTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        barTime = look.text("", 12, Look.QUIET, false);
        barTime.setSingleLine();
        barTime.setEllipsize(android.text.TextUtils.TruncateAt.END);
        barIcon = new ImageView(this);
        barIcon.setPadding(look.dp(8), look.dp(8), look.dp(8), look.dp(8));
        barIcon.setOnClickListener((view) -> app.player.toggle());
        LinearLayout row = look.box(false, look.sized(look.box(true, barTitle, barTime), 0, Look.FIT, 1), look.sized(barIcon, 42, 42, 0));
        row.setPadding(look.dp(10), 0, look.dp(4), 0);
        bar = look.box(true, look.sized(barLine, Look.FILL, 3, 0), look.sized(row, Look.FILL, 0, 1));
        bar.setBackgroundColor(Look.GROUND_DEEP);
        // Not for the keypad, which has the star key for this
        bar.setOnClickListener((view) -> openPlayer());
        bar.setFocusable(false);
        barIcon.setFocusable(false);
    }

    @Override
    protected void onStart() {
        super.onStart();
        app.watchers.add(this);
        changed(App.LISTS);
        if (app.loaded) app.refresh(null);
    }

    @Override
    protected void onStop() {
        app.watchers.remove(this);
        super.onStop();
    }

    /* Moving between screens */

    void open(Screen screen) {
        stack.push(screen);
        showTop();
    }

    void goHome() {
        stack.clear();
        open(new Screens.Home(this));
    }

    /** From anywhere, with home behind it */
    private void jump(Screen screen) {
        while (stack.size() > 1) stack.pop();
        open(screen);
    }

    void openPlayer() {
        if (app.player.current == null) {
            say("Nothing is playing yet");
            return;
        }
        if (!(stack.peek() instanceof PlayerScreen)) open(new PlayerScreen(this));
    }

    @Override
    public void onBackPressed() {
        if (stack.size() <= 1) {
            // Not closed, so it is still there when the phone opens again
            moveTaskToBack(true);
            return;
        }
        stack.pop();
        showTop();
    }

    /** Goes back, unless the user already left that screen */
    void close(Screen screen) {
        if (stack.peek() == screen) onBackPressed();
        else stack.remove(screen);
    }

    private void showTop() {
        Screen screen = stack.peek();
        View focus = getWindow().getCurrentFocus();
        if (focus instanceof EditText) getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focus.getWindowToken(), 0);
        middle.removeAllViews();
        middle.addView(screen.view());
        changed(App.LISTS);
        if (stack.peek() == screen) screen.focus();
    }

    @Override
    public void changed(int what) {
        // Asks for a new code. What is saved on the phone still plays
        boolean ask = app.loaded && (!app.library.api.isLoggedIn() || app.removed);
        if (ask && !(stack.peek() instanceof Screens.Login) && (!app.library.api.isLoggedIn() || !asked)) {
            asked = true;
            stack.push(new Screens.Login(this));
            showTop();
            return;
        }
        Screen screen = stack.peek();
        Look.set(title, screen.title());
        Look.set(status, app.refreshing ? "Refreshing" : app.library.offline ? "Offline" : "");
        Player player = app.player;
        Look.show(bar, player.current != null && !(screen instanceof PlayerScreen) && !(screen instanceof Screens.Login));
        if (player.current != null) {
            Look.set(barTitle, player.current.title);
            Look.set(barTime, player.message.isEmpty() ? timeText(player) : player.message);
            barLine.setMax(Math.max(player.length(), 1));
            barLine.setProgress(player.position());
            barIcon.setImageResource(player.isPlaying() ? R.drawable.pause : R.drawable.play);
        }
        screen.update(what);
    }

    /** Asks only once for each time it is removed, so back works. Logging in resets it */
    boolean asked;

    static String timeText(Player player) {
        if (player.isLoading()) return "Loading";
        return Look.clock(player.position()) + " / " + (player.length() > 0 ? Look.clock(player.length()) : "?");
    }

    void say(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    /* The keypad */

    /** Some keypads send the codes of a computer's number pad */
    static int digit(int code) {
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return code - KeyEvent.KEYCODE_0;
        if (code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9) return code - KeyEvent.KEYCODE_NUMPAD_0;
        return -1;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        Screen screen = stack.peek();
        if (screen.key(event)) return true;
        int code = event.getKeyCode();
        boolean typing = getWindow().getCurrentFocus() instanceof EditText;
        boolean soft = code == KeyEvent.KEYCODE_SOFT_LEFT || code == KeyEvent.KEYCODE_SOFT_RIGHT || code == KeyEvent.KEYCODE_MENU;
        if (screen instanceof Screens.Login || (typing && !soft) || !isOurs(code)) return super.dispatchKeyEvent(event);
        // Holding a key only repeats skipping
        boolean repeats = digit(code) == 4 || digit(code) == 6;
        if (event.getAction() == KeyEvent.ACTION_DOWN && (event.getRepeatCount() == 0 || repeats && event.getRepeatCount() % 5 == 0)) press(code);
        return true;
    }

    private static boolean isOurs(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_NUMPAD_MULTIPLY:
            case KeyEvent.KEYCODE_POUND:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SOFT_LEFT:
            case KeyEvent.KEYCODE_SOFT_RIGHT:
            case KeyEvent.KEYCODE_DEL:
            case KeyEvent.KEYCODE_CLEAR:
                return true;
            default:
                return digit(code) >= 0;
        }
    }

    /** Also used by the tiles on the home screen */
    void press(int code) {
        Player player = app.player;
        switch (digit(code)) {
            case 1:
                jump(new Screens.Episodes(this, ""));
                return;
            case 2:
                jump(new Screens.Podcasts(this));
                return;
            case 3:
                jump(new Screens.Queue(this));
                return;
            case 4:
                player.skip(-Player.SKIP);
                return;
            case 5:
                if (player.current == null) say("Pick an episode first");
                else player.toggle();
                return;
            case 6:
                player.skip(Player.SKIP);
                return;
            case 7:
            case 9:
                player.changeSpeed(digit(code) == 7 ? -1 : 1);
                say("Speed " + Player.speedText(player.speed));
                return;
            case 8:
                chooseSleep();
                return;
            case 0:
                jump(new Screens.Search(this));
                return;
        }
        if (code == KeyEvent.KEYCODE_STAR || code == KeyEvent.KEYCODE_NUMPAD_MULTIPLY) {
            if (stack.peek() instanceof PlayerScreen) onBackPressed();
            else openPlayer();
        } else if (code == KeyEvent.KEYCODE_POUND || code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SOFT_LEFT) {
            stack.peek().menu();
        } else {
            onBackPressed();
        }
    }

    /* Choices that more than one screen has */

    void chooseSleep() {
        Player player = app.player;
        String now = player.sleepText();
        Menu menu = new Menu(this, now.equals("Off") ? "Sleep timer" : "Sleep timer: " + now);
        for (int minutes : new int[] {15, 30, 45, 60}) menu.add(minutes + " min", () -> sleep(minutes, "Stops in " + minutes + " min"));
        menu.add("End of episode", () -> sleep(Player.SLEEP_AT_END, "Stops at the end of the episode"));
        if (!now.equals("Off")) menu.add("Off", () -> sleep(Player.SLEEP_OFF, "Sleep timer off"));
        menu.open();
    }

    private void sleep(int choice, String text) {
        app.player.setSleep(choice);
        say(text);
    }

    void chooseSpeed() {
        Menu menu = new Menu(this, "Speed");
        for (float speed : Player.SPEEDS) menu.choose(Player.speedText(speed), Math.abs(speed - app.player.speed) < 0.001f, () -> app.player.setSpeed(speed));
        menu.open();
    }

    void play(Episode episode, String podcast, int filter) {
        app.player.pick(episode, podcast, filter);
        openPlayer();
    }

    void episodeMenu(Episode episode) {
        Library library = app.library;
        List<Long> id = Library.only(episode.id);
        boolean playing = app.player.current != null && app.player.current.id == episode.id;
        boolean queued = library.queue.contains(episode.id);
        boolean played = library.place(episode.id).played;
        Menu menu = new Menu(this, episode.title);
        if (!playing && !queued) {
            menu.add("Play next", () -> queue("next", id, "Will play next"));
            menu.add("Add to queue", () -> queue("add", id, "Added to the queue"));
        }
        if (queued && !playing) {
            menu.add("Remove from queue", () -> queue("remove", id, "Removed from the queue"));
            if (library.queue.indexOf(episode.id) > 0) menu.add("Move up", () -> app.changeQueue("move", id, -1));
            if (library.queue.indexOf(episode.id) < library.queue.size() - 1) menu.add("Move down", () -> app.changeQueue("move", id, 1));
        }
        if (library.onPhone.contains(episode.id)) {
            // It may be playing from that file
            if (!playing) menu.add("Delete from phone", () -> app.downloads.delete(episode.id));
        } else if (!app.downloads.text(episode.id).isEmpty()) {
            menu.add("Stop saving", () -> app.downloads.stop(episode.id));
        } else {
            menu.add("Save to phone", () -> app.downloads.add(episode));
        }
        menu.add(played ? "Mark as unplayed" : "Mark as played", () -> app.setPlayed(id, !played));
        menu.add("About this episode", () -> open(new Screens.About(this, episode)));
        List<Long> older = library.older(episode, true);
        if (!older.isEmpty()) menu.add("Mark " + count(older.size()) + " before this as played", () -> markMany(older, true));
        List<Long> olderPlayed = library.older(episode, false);
        if (!olderPlayed.isEmpty()) menu.add("Mark " + count(olderPlayed.size()) + " before this as unplayed", () -> markMany(olderPlayed, false));
        if (!episode.downloaded) menu.add("Download to YAPM", () -> download(episode));
        menu.open();
    }

    private void queue(String action, List<Long> ids, String text) {
        app.changeQueue(action, ids, 0);
        say(text);
    }

    /** Asks first, because it can be hundreds at once */
    private void markMany(List<Long> ids, boolean played) {
        new Menu(this, "Mark " + count(ids.size()) + " as " + (played ? "played" : "unplayed") + "?").add("Yes", () -> app.setPlayed(ids, played)).add("Cancel", () -> { }).open();
    }

    static String count(int count) {
        return count + (count == 1 ? " episode" : " episodes");
    }

    private void download(Episode episode) {
        app.inBackground(() -> app.library.downloadToServer(episode.id), (problem) -> say(problem == null ? "YAPM is downloading it" : problem));
    }
}
