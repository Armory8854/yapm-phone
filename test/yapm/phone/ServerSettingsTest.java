package yapm.phone;

import android.view.KeyEvent;
import android.widget.EditText;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Changes YAPM's settings with the keypad */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w320dp-h427dp-port-hdpi-notouch-12key-dpad")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ServerSettingsTest extends Phone {
    @Test
    public void serverSettings() throws Exception {
        start();
        logIn();
        press(KeyEvent.KEYCODE_POUND);
        choose("Settings");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        check("server settings", until(() -> text().contains("Newest episodes to get") && text().contains("95%")) && !text().contains("Days to keep them"), text());
        picture("14-server-settings");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        check("asks first", text().contains("every podcast?"), text());
        choose("Cancel");
        check("cancelled", db("SELECT download_all FROM settings").equals("[[0]]"));
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        choose("Yes");
        check("turned on, and shows the days", until(() -> text().contains("Days to keep them")) && db("SELECT delete_played FROM settings").equals("[[1]]"), text());
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        picture("15-days");
        choose("14");
        check("days", until(() -> db("SELECT delete_played_days FROM settings").equals("[[14]]")), text());
        until(() -> text().contains("For every device"));
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        choose("Other number");
        type((EditText) window.getWindow().getCurrentFocus(), "400");
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        check("too many days", text().contains("From 1 to 365") && window.getWindow().getCurrentFocus() instanceof EditText, text());
        picture("16-number");
        type((EditText) window.getWindow().getCurrentFocus(), "45");
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        check("another number", until(() -> text().contains("45\n") && text().contains("For every device")) && db("SELECT delete_played_days FROM settings").equals("[[45]]"), text());
        press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER);
        check("off without asking", until(() -> db("SELECT delete_played FROM settings").equals("[[0]]") && !text().contains("Days to keep them")), text());
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        check("a podcast's own", text().contains("Default (none)"), text());
        picture("17-limit");
        choose("Newest 3");
        check("saved for one podcast", until(() -> text().contains("Newest 3") && text().contains("For every device")) && db("SELECT download_limit FROM podcasts WHERE podcast_title='Fake Show'").equals("[[3]]"), text());
        String server = app.library.api.address;
        app.library.api.address = "http://127.0.0.1:9";
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        choose("All");
        check("offline says so and keeps it", until(() -> text().contains("Can't reach YAPM")) && text().contains("Newest 3"), text());
        press(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER);
        check("offline from the start", until(() -> text().contains("Try again")) && !text().contains("Newest"), text());
        app.library.api.address = server;
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        check("trying again works", until(() -> text().contains("Newest 3")), text());
        press(KeyEvent.KEYCODE_BACK);
        check("back in this phone's settings", text().contains("Change address"), text());
        System.out.println(LibraryTest.failed + " failed");
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }
}
