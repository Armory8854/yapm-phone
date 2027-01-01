package yapm.phone;

import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.function.Predicate;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

/** The layout for a normal smartphone, and when it is used */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w393dp-h830dp-port-xhdpi-finger-nokeys")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TouchTest extends Phone {
    @After
    public void result() {
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }

    static View find(View view, Predicate<View> right) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (right.test(view)) return view;
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                View found = find(((ViewGroup) view).getChildAt(i), right);
                if (found != null) return found;
            }
        }
        return null;
    }

    View root() {
        android.app.Dialog dialog = ShadowDialog.getLatestDialog();
        return (dialog != null && dialog.isShowing() ? dialog.getWindow() : window.getWindow()).getDecorView();
    }

    View words(String words) {
        return find(root(), (view) -> view instanceof TextView && ((TextView) view).getText().toString().equals(words) || words.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription()));
    }

    /** With a finger, in the middle of it, so it only works for what is really there */
    void tap(String words) {
        View view = words(words);
        check("there is a " + words, view != null && view.isShown(), text());
        int[] at = new int[2];
        view.getLocationInWindow(at);
        drag(at[0] + view.getWidth() / 2f, at[1] + view.getHeight() / 2f, 0);
    }

    void drag(float x, float y, float down) {
        long start = SystemClock.uptimeMillis();
        int steps = down == 0 ? 0 : 10;
        touch(start, MotionEvent.ACTION_DOWN, x, y);
        for (int i = 1; i <= steps; i++) touch(start, MotionEvent.ACTION_MOVE, x, y + down * i / steps);
        touch(start, MotionEvent.ACTION_UP, x, y + down);
        wait(1);
    }

    void touch(long start, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        root().dispatchTouchEvent(event);
        event.recycle();
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16));
    }

    static boolean touchOn(String phone) {
        RuntimeEnvironment.setQualifiers(phone);
        return Layout.isTouch(RuntimeEnvironment.getApplication());
    }

    @Test
    public void choosing() {
        LibraryTest.failed = 0;
        check("a smartphone", touchOn("w393dp-h830dp-port-xhdpi-finger-nokeys"));
        check("turned on its side", touchOn("w830dp-h393dp-land-xhdpi-finger-nokeys"));
        check("an older, smaller one", touchOn("w360dp-h640dp-port-xhdpi-finger-nokeys"));
        check("a tablet", touchOn("w800dp-h1280dp-port-mdpi-finger-nokeys"));
        check("the Callback, if it says it has a keypad", !touchOn("w320dp-h427dp-port-hdpi-finger-12key"));
        check("the Callback, if it does not", !touchOn("w320dp-h427dp-port-hdpi-finger-nokeys"));
        check("the Callback, if it seems less dense", !touchOn("w480dp-h640dp-port-mdpi-finger-nokeys"));
        check("a phone without touch", !touchOn("w393dp-h830dp-port-xhdpi-notouch-nokeys"));
        Layout.choose(RuntimeEnvironment.getApplication(), 2);
        check("chosen: touch", touchOn("w320dp-h427dp-port-hdpi-finger-12key"));
        Layout.choose(RuntimeEnvironment.getApplication(), 1);
        check("chosen: keypad", !touchOn("w393dp-h830dp-port-xhdpi-finger-nokeys"));
        Layout.choose(RuntimeEnvironment.getApplication(), 0);
    }

    @Test
    public void everything() throws Exception {
        start();
        picture("t01-login");
        logIn();
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        wait(1);
        check("home like the web page", window.touch && text().contains("Your podcasts") && text().contains("130 unplayed") && text().contains("Latest episodes") && !text().contains("Slower"), text());
        until(() -> !app.refreshing);
        wait(3);
        picture("t02-home");
        tap("Add podcast");
        Intent page = shadowOf(window).getNextStartedActivity();
        check("adding opens the web page", page != null && page.getDataString().equals("http://127.0.0.1:8000/search"), page);

        tap("Other Show");
        check("a podcast opens its episodes", text().contains("Search episodes") || text().contains("Hide played"), text());
        ListView list = (ListView) find(root(), (view) -> view instanceof ListView);
        check("only its own", list.getAdapter().getCount() == 131, list.getAdapter().getCount());
        wait(1);
        picture("t03-podcast");
        tap("Show: Other Show  ▾");
        check("the list of lists", text().contains("All podcasts") && text().contains("Fake Show"), text());
        tap("All podcasts");
        check("all of them again", list.getAdapter().getCount() == 261, list.getAdapter().getCount());

        // Groups
        db("INSERT INTO groups(group_id, name) VALUES(7, 'Mix')");
        db("INSERT INTO group_podcasts VALUES(7, 'Other Show')");
        app.refresh(null);
        tap("Home");
        check("a folder on the home page", until(() -> text().contains("Mix") && !text().contains("Other Show\n130")), text());
        wait(3);
        picture("t12-groups");
        tap("Mix");
        check("opens like the home page", text().contains("Mix") && text().contains("All episodes") && !text().contains("Your podcasts") && !text().contains("Fake Show\n130"), text());
        wait(2);
        picture("t13-group");
        tap("All episodes");
        list = (ListView) find(root(), (view) -> view instanceof ListView);
        check("the episodes of the group", text().contains("Show: Mix") && list.getAdapter().getCount() == 131, text());
        tap("Show: Mix  ▾");
        check("groups are in the list", text().contains("Mix (group)"), text());
        picture("t14-lists");
        press(android.view.KeyEvent.KEYCODE_BACK);
        press(android.view.KeyEvent.KEYCODE_BACK);
        check("back to the group", text().contains("All episodes"), text());
        db("DELETE FROM groups");
        db("DELETE FROM group_podcasts");
        app.refresh(null);
        check("deleted while it is open", until(() -> app.library.groups.isEmpty() && !app.refreshing) && text().contains("Your podcasts"), text());

        // Making and changing them here
        tap("Home");
        tap("New group");
        check("the form", text().contains("New group") && text().contains("Podcasts") && words("Delete group") == null, text());
        tap("Save");
        check("needs a name", until(() -> text().contains("A group needs a name.")), text());
        EditText name = (EditText) find(root(), (view) -> view instanceof EditText);
        type(name, "Evening");
        tap("Fake Show");
        picture("t15-new-group");
        tap("Save");
        check("opens what was made", until(() -> text().contains("Evening") && text().contains("Edit group") && text().contains("Fake Show")), text());
        check("YAPM has it", db("SELECT name, podcast_title FROM groups JOIN group_podcasts USING(group_id)").equals("[[\"Evening\", \"Fake Show\"]]"));
        tap("Episodes");
        check("only for one podcast", words("Add to group") == null || !words("Add to group").isShown());
        tap("Show: All podcasts  ▾");
        tap("Other Show");
        picture("t16-add-to-group");
        tap("Add to group");
        tap("Add to Evening");
        check("added", until(() -> app.library.groups.get(0).podcasts.size() == 2), text());
        tap("Add to group");
        picture("t17-group-menu");
        tap("Remove from Evening");
        check("taken out", until(() -> app.library.groups.get(0).podcasts.size() == 1), text());
        tap("Home");
        tap("Evening");
        tap("Edit group");
        check("filled in", text().contains("Edit Evening") && ((EditText) find(root(), (view) -> view instanceof EditText)).getText().toString().equals("Evening"), text());
        tap("Cancel");
        check("cancel goes back", text().contains("Edit group"), text());
        tap("Edit group");
        tap("Delete group");
        tap("Yes");
        check("deleted here", until(() -> app.library.groups.isEmpty() && text().contains("Your podcasts") && text().contains("New group")), text());
        tap("Episodes");
        list = (ListView) find(root(), (view) -> view instanceof ListView);
        check("all of them", list.getAdapter().getCount() == 261, list.getAdapter().getCount());
        check("the search field waits", !(window.getWindow().getCurrentFocus() instanceof EditText));

        // Playing from a row
        long playing = app.library.episodes.get(0).id;
        // The list changes while the finger is on it, which must not lose the tap
        int[] under = new int[2];
        words("Stream").getLocationInWindow(under);
        long down = SystemClock.uptimeMillis();
        touch(down, MotionEvent.ACTION_DOWN, under[0] + 20, under[1] + 20);
        app.changed();
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60));
        touch(down, MotionEvent.ACTION_UP, under[0] + 20, under[1] + 20);
        wait(1);
        check("a tap while the list changes", app.player.current != null, text());
        check("plays", until(() -> app.player.isPlaying() && !app.player.isLoading()), app.player.message);
        check("the list stays open", text().contains("Mark all played") && words("Pause") != null, text());
        check("the bar shows the chapter", until(() -> text().contains("Intro")), text());
        wait(2);
        picture("t04-playing");
        tap("+30");
        check("+30", app.player.position() >= 30, app.player.position());
        SeekBar line = (SeekBar) find(root(), (view) -> view instanceof SeekBar);
        int[] at = new int[2];
        line.getLocationInWindow(at);
        drag(at[0] + line.getWidth() / 2f, at[1] + line.getHeight() / 2f, 0);
        check("the line", Math.abs(app.player.position() - 150) < 8, app.player.position());
        check("saved", until(() -> !saved(playing).startsWith("[[0,") && !saved(playing).startsWith("[[3")), saved(playing));
        tap("Pause");
        check("pause", !app.player.isPlaying());
        tap("Play");
        check("play", app.player.isPlaying());

        // The menu, saving and the queue
        tap("More");
        check("the menu has no numbers", text().contains("Add to queue") || text().contains("Mark as played"), text());
        press(android.view.KeyEvent.KEYCODE_BACK);
        app.changeQueue("add", java.util.Arrays.asList(app.library.episodes.get(4).id, app.library.episodes.get(6).id), 0);
        wait(1);
        tap("Save to phone");
        check("saved to the phone", until(() -> app.library.onPhone.size() == 1 && !app.downloads.isBusy()), app.downloads.problem);
        picture("t05-saved");

        // The full player
        tap("Show the episode that is playing");
        until(() -> text().contains("This episode has no chapters") || text().contains("Middle"));
        wait(2);
        check("the full player", text().contains("Close") && text().contains("Queue") && text().contains("Notes 130") && text().contains("Support this podcast") && text().contains("Speed: 1x"), text());
        picture("t06-player");
        View scroll = find(root(), (view) -> view instanceof android.widget.ScrollView);
        scroll.scrollTo(0, 100000);
        wait(1);
        picture("t07-player-below");
        tap("Move down");
        check("moved", until(() -> queueOnServer().equals("[" + app.library.episodes.get(6).id + ", " + app.library.episodes.get(4).id + "]")), queueOnServer());
        tap("Remove from queue");
        check("removed", until(() -> queueOnServer().equals("[" + app.library.episodes.get(4).id + "]")), queueOnServer());
        scroll.scrollTo(0, 100000);
        wait(1);
        tap("Middle");
        check("a chapter", app.player.position() >= 100 && app.player.position() < 104, app.player.position());
        tap("Show the episode that is playing");
        check("the bar closes it", !text().contains("Close") && text().contains("Hide played"), text());

        // Searching and filters
        tap("Episodes");
        EditText field = (EditText) find(root(), (view) -> view instanceof EditText);
        list = (ListView) find(root(), (view) -> view instanceof ListView);
        field.getLocationInWindow(at);
        drag(at[0] + 40, at[1] + field.getHeight() / 2f, 0);
        check("touching the field", field.isFocused());
        for (String part : new String[] {"e", "ep", "ep 7", "ep 77"}) {
            type(field, part);
            wait(1);
        }
        check("still there after typing", field.isFocused() && field.isShown() && field.getText().toString().equals("ep 77"));
        check("found", list.getAdapter().getCount() == 3, list.getAdapter().getCount());
        picture("t08-search");
        type(field, "");
        tap("Only on phone");
        check("only on the phone", list.getAdapter().getCount() == 2, list.getAdapter().getCount());
        tap("Hide played");
        app.setPlayed(Library.only(app.library.onPhone.iterator().next()), true);
        wait(1);
        check("both filters together", list.getAdapter().getCount() == 1 && text().contains("No episodes to show"), text());
        tap("Hide played");
        tap("Only on phone");

        // Marking all, which asks first
        tap("Show: All podcasts  ▾");
        tap("Other Show");
        tap("Mark all played");
        check("asks first", text().contains("Yes"), text());
        tap("Yes");
        check("marked", until(() -> db("SELECT COUNT(*) FROM episodes WHERE episode_played=1 AND podcast_title='Other Show'").equals("[[130]]")), db("SELECT COUNT(*) FROM episodes WHERE episode_played=1"));
        check("and can be undone", words("Mark all unplayed") != null, text());

        // Pulling down
        tap("Home");
        until(() -> !app.refreshing);
        db("UPDATE episodes SET episode_played=0");
        drag(window.getWindow().getDecorView().getWidth() / 2f, 500, 400);
        check("pulling down refreshes", until(() -> !app.refreshing && text().contains("130 unplayed\n") && app.library.countUnplayed().get("Other Show") == 130), app.library.countUnplayed());

        // Settings
        tap("Settings");
        check("settings", text().contains("Layout: Automatic") && text().contains("127.0.0.1:8000"), text());
        picture("t09-settings");
        tap("Downloads and playback");
        check("server settings", until(() -> text().contains("Newest episodes to get")), text());
        tap("Mark as played at");
        picture("t12-percent");
        tap("90%");
        check("saved", until(() -> db("SELECT played_percent FROM settings").equals("[[90]]") && app.library.playedPercent == 90), text());
        tap("Delete played episodes");
        tap("Yes");
        check("shows the days", until(() -> text().contains("Days to keep them")), text());
        picture("t13-server-settings");
        press(android.view.KeyEvent.KEYCODE_BACK);
        press(android.view.KeyEvent.KEYCODE_BACK);
        check("nothing to test keys for", !text().contains("Test the keys"), text());
        check("back goes home", text().contains("Latest episodes"), text());

        // On its side
        RuntimeEnvironment.setQualifiers("w830dp-h393dp-land-xhdpi-finger-nokeys");
        controller.configurationChange();
        wait(1);
        check("still plays on its side", app.player.isPlaying() && text().contains("Your podcasts"), text());
        picture("t10-side");
        tap("Show the episode that is playing");
        wait(1);
        picture("t11-side-player");
        RuntimeEnvironment.setQualifiers("w393dp-h830dp-port-xhdpi-finger-nokeys");
        controller.configurationChange();
        wait(1);
        check("still the player after turning back", text().contains("About this episode"), text());

        // Another layout, without stopping what plays
        tap("Settings");
        tap("Layout: Automatic");
        tap("Keypad");
        wait(1);
        // The simulated phone does not always start the new window by itself
        if (controller.get() == window && window.touch) controller.recreate();
        window = controller.get();
        wait(1);
        check("the keypad layout", !window.touch && text().contains("Latest") && text().contains("Slower"), text());
        check("still plays", app.player.isPlaying());
        check("only one window listens", app.watchers.size() == 1, app.watchers.size());
        app.library.logOut();
    }

    String queueOnServer() {
        return db("SELECT play_queue FROM settings").replace("[[\"", "").replace("\"]]", "");
    }
}
