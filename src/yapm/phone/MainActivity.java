package yapm.phone;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.Toast;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;

/** The window: a frame with the bars, and one of the screens in it. Decides which layout to use */
public class MainActivity extends Activity implements App.Watcher {
    App app;
    Look look;
    private final Deque<Screen> stack = new ArrayDeque<>();
    /** For a normal smartphone. Otherwise it is for a small screen with a keypad */
    boolean touch;
    private Frame frame;
    private int width;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        app = (App) getApplication();
        look = new Look(this);
        touch = Layout.isTouch(this);
        width = getResources().getConfiguration().screenWidthDp;
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        getWindow().setStatusBarColor(Look.GROUND_DEEP);
        getWindow().setNavigationBarColor(Look.GROUND_DEEP);
        frame = touch ? new TouchFrame(this) : new KeypadFrame(this);
        setContentView(frame.view);
        goHome();
    }

    /** Turning a smartphone changes how much fits next to each other */
    @Override
    public void onConfigurationChanged(Configuration now) {
        super.onConfigurationChanged(now);
        if (!touch || now.screenWidthDp == width) return;
        width = now.screenWidthDp;
        frame.resized();
        for (Screen screen : stack) screen.resized();
        showTop();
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
        touching = false;
        super.onStop();
    }

    /* Moving between screens */

    void open(Screen screen) {
        stack.push(screen);
        showTop();
    }

    void goHome() {
        stack.clear();
        open(touch ? new TouchScreens.Home(this) : new Screens.Home(this));
    }

    /** From anywhere, with home behind it */
    void jump(Screen screen) {
        while (stack.size() > 1) stack.pop();
        open(screen);
    }

    void openPlayer() {
        if (app.player.current == null) {
            say("Nothing is playing yet");
            return;
        }
        if (touch) {
            // The bar opens and closes it, like on the web page
            if (stack.peek() instanceof TouchPlayer) onBackPressed();
            else open(new TouchPlayer(this));
        } else if (!(stack.peek() instanceof PlayerScreen)) {
            open(new PlayerScreen(this));
        }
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

    boolean isOpen(Screen screen) {
        return stack.peek() == screen;
    }

    void openGroup(long id) {
        if (touch) jump(new TouchScreens.Home(this, Group.PREFIX + id));
        else {
            jump(new Screens.Podcasts(this));
            open(new Screens.Podcasts(this, Group.PREFIX + id));
        }
    }

    /** Puts a podcast in a group, or takes it out */
    void groupMenu(String podcast) {
        if (app.library.groups.isEmpty()) {
            open(new EditGroup(this, podcast));
            return;
        }
        Menu menu = new Menu(this, podcast);
        for (Group group : app.library.groups) {
            boolean in = group.has(podcast);
            menu.add((in ? "Remove from " : "Add to ") + group.title, () -> moveTo(group, podcast, !in));
        }
        menu.add("New group", () -> open(new EditGroup(this, podcast)));
        menu.open();
    }

    private void moveTo(Group group, String podcast, boolean in) {
        List<String> titles = new ArrayList<>();
        for (Podcast one : group.podcasts) if (!one.title.equals(podcast)) titles.add(one.title);
        if (in) titles.add(podcast);
        app.inBackground(() -> app.library.saveGroup(group.id, group.title, titles),
            (problem) -> say(problem != null ? problem : (in ? "Added to " : "Removed from ") + group.title));
    }

    void askDeleteGroup(Group group) {
        new Menu(this, "Delete " + group.title + "? Its podcasts stay.").add("Yes", () -> app.inBackground(() -> app.library.deleteGroup(group.id), (problem) -> {
            if (problem != null) say(problem);
            else if (touch) goHome();
            else jump(new Screens.Podcasts(this));
        })).add("Cancel", () -> { }).open();
    }

    private void showTop() {
        Screen screen = stack.peek();
        View focus = getWindow().getCurrentFocus();
        if (focus instanceof EditText) getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focus.getWindowToken(), 0);
        frame.middle.removeAllViews();
        frame.middle.addView(screen.view());
        touching = false;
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
        if (touching && what != App.TIME) {
            waiting = Math.max(waiting, what);
            return;
        }
        Screen screen = stack.peek();
        frame.update(screen, tab(), what);
        screen.update(what);
    }

    /** A button that is drawn again under a finger loses the tap, so that waits until the finger is gone */
    private boolean touching;
    private int waiting;

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) touching = true;
        boolean used = super.dispatchTouchEvent(event);
        // After the click, which Android also puts in this line
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) app.main.post(this::letGo);
        return used;
    }

    private void letGo() {
        touching = false;
        int what = waiting;
        waiting = App.TIME;
        if (what != App.TIME) changed(what);
    }

    /** The part of the app that the open screen belongs to */
    private int tab() {
        for (Screen screen : stack) if (screen.tab() >= 0) return screen.tab();
        return 0;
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
        // Whoever connects a keyboard to a smartphone expects the usual keys
        if (touch) return super.dispatchKeyEvent(event);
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
                say("Speed " + Player.speedText(player.speed) + (player.hasOwnSpeed() ? " for " + player.current.podcast : ""));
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
        // A button of its own on a smartphone
        if (!touch && app.library.canSaveSpeeds()) menu.add("Only this podcast: " + (app.player.hasOwnSpeed() ? "On" : "Off"), this::switchOwnSpeed);
        for (float speed : Player.SPEEDS) menu.choose(Player.speedText(speed), Math.abs(speed - app.player.speed) < 0.001f, () -> app.player.setSpeed(speed));
        menu.open();
    }

    void switchOwnSpeed() {
        say(app.player.switchOwnSpeed());
    }

    void switchSilence() {
        say(app.player.setSkipSilence(!app.player.skipsSilence()));
    }

    void play(Episode episode, String podcast, int filter) {
        // Pressing it again pauses, like on the web page
        if (touch && app.player.isPlaying() && app.player.current.id == episode.id) app.player.pause();
        else app.player.pick(episode, podcast, filter);
        // The bar already shows it on a smartphone
        if (!touch) openPlayer();
    }

    void chooseChapter() {
        Menu menu = new Menu(this, "Chapters");
        String playing = app.player.chapter();
        JSONArray chapters = app.player.chapters();
        for (int i = 0; i < chapters.length(); i++) {
            JSONObject chapter = chapters.optJSONObject(i);
            if (chapter == null) continue;
            int start = (int) Math.ceil(chapter.optDouble("startTime", 0));
            String title = chapter.optString("title");
            menu.choose(Look.clock(start) + "  " + title, title.equals(playing), () -> app.player.seekTo(start));
        }
        menu.open();
    }

    void chooseLayout() {
        int now = Layout.chosen(this);
        Menu menu = new Menu(this, "Layout");
        for (int i = 0; i < Layout.NAMES.length; i++) {
            int choice = i;
            menu.choose(Layout.NAMES[i], i == now, () -> {
                Layout.choose(this, choice);
                if (Layout.isTouch(this) != touch) recreate();
                else changed(App.LISTS);
            });
        }
        menu.open();
    }

    /** Outside the app, in the browser */
    void browse(String link) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (ActivityNotFoundException | SecurityException e) {
            say("This phone has no browser");
        }
    }

    /** In the menu of a list, or of something in it. Done is null if nothing else has to happen */
    void addOrder(Menu menu, String list, Runnable done) {
        if (!app.library.canChangeOrder()) return;
        boolean oldest = !app.library.isOldestFirst(list);
        menu.add(oldest ? "Show oldest first" : "Show newest first", () -> changeOrder(list, done));
    }

    void changeOrder(String list, Runnable done) {
        boolean oldest = !app.library.isOldestFirst(list);
        app.inBackground(() -> app.library.changeOrder(list, oldest), (problem) -> {
            say(problem != null ? problem : oldest ? "Oldest first" : "Newest first");
            if (problem == null && done != null) done.run();
        });
    }

    void episodeMenu(Episode episode) {
        episodeMenu(episode, (menu) -> { });
    }

    /** More is for what only some lists have */
    void episodeMenu(Episode episode, Consumer<Menu> more) {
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
        more.accept(menu);
        menu.open();
    }

    private void queue(String action, List<Long> ids, String text) {
        app.changeQueue(action, ids, 0);
        say(text);
    }

    /** Asks first, because it can be hundreds at once */
    void markMany(List<Long> ids, boolean played) {
        new Menu(this, "Mark " + count(ids.size()) + " as " + (played ? "played" : "unplayed") + "?").add("Yes", () -> app.setPlayed(ids, played)).add("Cancel", () -> { }).open();
    }

    static String count(int count) {
        return count + (count == 1 ? " episode" : " episodes");
    }

    private void download(Episode episode) {
        app.inBackground(() -> app.library.downloadToServer(episode.id), (problem) -> say(problem == null ? "YAPM is downloading it" : problem));
    }
}
