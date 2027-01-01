package yapm.phone;

import android.view.KeyEvent;
import android.widget.ListView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

/** Changes the order of the lists, with the keypad and with a finger */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OrderTest extends TouchTest {
    private static final String ORDER = "SELECT (SELECT oldest_first FROM settings), (SELECT GROUP_CONCAT(podcast_title) FROM podcasts WHERE oldest_first=1)";

    // The ones of TouchTest run there
    @Override
    public void choosing() {
    }

    @Override
    public void everything() {
    }

    private String firstTitle() {
        ListView list = (ListView) find(window.getWindow().getDecorView(), (view) -> view instanceof ListView);
        return ((Episode) list.getItemAtPosition(list.getHeaderViewsCount())).title;
    }

    private int top() {
        return ((ListView) find(window.getWindow().getDecorView(), (view) -> view instanceof ListView)).getFirstVisiblePosition();
    }

    private void reset() {
        db("UPDATE podcasts SET oldest_first=0");
        db("UPDATE settings SET oldest_first=0");
    }

    @Test
    @Config(sdk = 33, qualifiers = "w320dp-h427dp-port-hdpi-notouch-12key-dpad")
    public void keypad() throws Exception {
        reset();
        start();
        logIn();
        press(KeyEvent.KEYCODE_2);
        until(() -> text().contains("unplayed"));
        press(KeyEvent.KEYCODE_POUND);
        picture("o1-podcast-menu");
        choose("Show oldest first");
        check("changed in the list of podcasts", until(() -> !db(ORDER).equals("[[0, null]]")), db(ORDER));
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        check("the oldest is on top", firstTitle().equals("Ep 1") && text().contains("↑"), firstTitle());
        wait(1);
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_POUND);
        picture("o2-episode-menu");
        choose("Show newest first");
        check("changed back in the list itself", until(() -> firstTitle().equals("Ep 130")) && text().contains("↓") && db(ORDER).equals("[[0, null]]"), db(ORDER));
        picture("o3-list");
        press(KeyEvent.KEYCODE_1);
        wait(1);
        press(KeyEvent.KEYCODE_POUND);
        choose("Show oldest first");
        check("the list of all too", until(() -> firstTitle().equals("Ep 1")) && db(ORDER).equals("[[1, null]]"), db(ORDER));
        wait(1);
        check("and starts at the top", top() == 0 && ((ListView) window.getWindow().getCurrentFocus()).getSelectedItemPosition() == 0, top());
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        until(() -> app.player.current != null);
        long next = app.library.list("", 0, "").get(1).id;
        check("plays in that order", app.player.next() != null && app.player.next().id == next, app.player.current, next);
        app.player.close();
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }

    @Test
    @Config(sdk = 33, qualifiers = "w393dp-h830dp-port-xhdpi-finger-nokeys")
    public void finger() throws Exception {
        reset();
        start();
        logIn();
        tap("Episodes");
        check("newest first", firstTitle().equals("Ep 130"));
        tap("↓ Newest first");
        check("oldest first", until(() -> words("↑ Oldest first") != null) && firstTitle().equals("Ep 1") && db(ORDER).equals("[[1, null]]"), db(ORDER));
        wait(1);
        check("still at the top", top() == 0, top());
        picture("o4-touch");
        tap("Show: All podcasts  ▾");
        tap("Other Show");
        check("each list has its own", words("↓ Newest first") != null && firstTitle().equals("Ep 130"), text());
        picture("o5-touch-podcast");
        // Changed on the web page
        db("UPDATE podcasts SET oldest_first=1 WHERE podcast_title='Other Show'");
        app.refresh(null);
        check("follows the web page", until(() -> words("↑ Oldest first") != null) && firstTitle().equals("Ep 1"), text());
        String server = app.library.api.address;
        app.library.api.address = "http://127.0.0.1:9";
        tap("↑ Oldest first");
        wait(1);
        check("offline it stays as it was", words("↑ Oldest first") != null && org.robolectric.shadows.ShadowToast.getTextOfLatestToast().contains("not saved"), org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        app.library.api.address = server;
        // An older YAPM does not tell
        ReflectionHelpers.setField(app.library, "oldestFirst", null);
        app.changed();
        check("no button for an older YAPM", words("↑ Oldest first") == null && firstTitle().equals("Ep 1"), text());
        reset();
    }
}
