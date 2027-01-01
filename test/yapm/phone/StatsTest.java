package yapm.phone;

import android.view.KeyEvent;
import android.view.View;
import java.time.LocalDate;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The listening stats, with the keypad and with a finger */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StatsTest extends TouchTest {
    private static int rows;

    private static String day(int ago) {
        return LocalDate.now().minusDays(ago).toString();
    }

    private static void listened(int ago, String podcast, int seconds, int speed, int silence) {
        db("INSERT INTO listening SELECT 'test-row-" + rows++ + "', '" + day(ago) + "', episode_id, '" + podcast + "', " + seconds + ", " + speed + ", " + silence
            + " FROM episodes ORDER BY episode_id LIMIT 1 OFFSET " + rows);
    }

    private static void fill() {
        db("DELETE FROM listening");
        listened(0, "Fake Show", 3600, 600, 120);
        listened(0, "Other Show", 1800, 0, 0);
        listened(1, "Other Show", 5400, 0, 0);
        listened(3, "A podcast with a name that is much too long to fit next to its numbers", 2400, 0, 0);
        listened(20, "Fake Show", 7200, 0, 0);
        for (int i = 0; i < 9; i++) listened(25, "Small " + i, 9000 + i * 60, 0, 0);
    }

    private StatsBars chart() {
        return (StatsBars) find(root(), (view) -> view instanceof StatsBars);
    }

    // The ones of TouchTest run there
    @Override
    public void choosing() {
    }

    @Override
    public void everything() {
    }

    @Test
    @Config(sdk = 33, qualifiers = "w320dp-h427dp-port-hdpi-notouch-12key-dpad")
    public void keypad() throws Exception {
        db("DELETE FROM listening");
        start();
        logIn();
        press(KeyEvent.KEYCODE_POUND);
        choose("Stats");
        check("nothing yet", until(() -> text().contains("Nothing here yet")), text());
        picture("s1-empty");
        fill();
        press(KeyEvent.KEYCODE_POUND);
        check("# loads it again", until(() -> text().contains("3 h 40 min")) && text().contains("10 min") && text().contains("2 min"), text());
        check("today is chosen", text().contains(": 1 h 30 min") && chart().chosen == 6, text());
        check("shares", text().contains("2 h 0 min · 55%") && text().contains("40 min · 18%"), text());
        picture("s2-keypad");
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        check("down goes to the chart", chart().isFocused());
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        check("nothing after today", chart().chosen == 6);
        press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT);
        check("a day without anything", chart().chosen == 4 && text().contains(": 0 min"), text());
        picture("s3-keypad-chart");
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN);
        picture("s4-keypad-end");
        View scroll = find(root(), (view) -> view instanceof android.widget.ScrollView);
        check("down reaches the end", !scroll.canScrollVertically(1));
        for (int i = 0; i < 8; i++) press(KeyEvent.KEYCODE_DPAD_UP);
        check("and up the top", !scroll.canScrollVertically(-1) && !chart().isFocused());
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        check("30 days", until(() -> chart() != null && text().contains("h") && !text().contains("3 h 40 min")), text());
        picture("s5-keypad-month");
        press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT);
        check("left goes around to everything", until(() -> text().contains("Each month")), text());
        // One by one in a hurry
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT);
        wait(2);
        check("only the last one counts", until(() -> text().contains("3 h 40 min") && text().contains("Each day")), text());
        press(KeyEvent.KEYCODE_BACK);
        check("back home", text().contains("Latest"), text());
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }

    @Test
    @Config(sdk = 33, qualifiers = "w393dp-h830dp-port-xhdpi-finger-nokeys")
    public void finger() throws Exception {
        fill();
        start();
        logIn();
        check("the button", until(() -> words("Stats") != null && words("New group") != null && words("New group").isShown()), text());
        wait(1);
        picture("s6-home");
        // Not sent yet, like right after pausing
        app.library.addListening(app.library.episodes.get(0).id, 600, 0, 0);
        tap("Stats");
        check("with what was played here just now", until(() -> text().contains("3 h 50 min")), text());
        picture("s7-touch");
        StatsBars chart = chart();
        int[] at = new int[2];
        chart.getLocationInWindow(at);
        drag(at[0] + chart.getWidth() * 5.5f / 7, at[1] + chart.getHeight() / 2f, 0);
        check("tapping a bar shows it", chart.chosen == 5 && text().contains(": 1 h 30 min"), text());
        tap("30 days");
        check("30 days, with the small ones together", until(() -> text().contains("Small 8") && chart() != null), text());
        check("more podcasts than colors", app.library.loadStats(30).getJSONArray("podcasts").length() == 12);
        picture("s8-touch-month");
        drag(200, 300, 300);
        check("pulling loads it again", until(() -> chart() != null), text());
        tap("12 months");
        check("months", until(() -> text().contains("Each month")), text());
        picture("s9-touch-months");
        String server = app.library.api.address;
        app.library.api.address = "http://127.0.0.1:9";
        tap("7 days");
        check("offline says so, without old numbers", until(() -> text().contains("Can't reach YAPM")) && !text().contains("Each month"), text());
        picture("s10-offline");
        app.library.api.address = server;
        tap("Try again");
        check("trying again works", until(() -> text().contains("3 h 50 min") && !text().contains("Can't reach")), text());
        press(KeyEvent.KEYCODE_BACK);
        check("back home", text().contains("Your podcasts"), text());
    }
}
