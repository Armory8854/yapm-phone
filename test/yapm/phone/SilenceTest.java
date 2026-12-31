package yapm.phone;

import android.view.KeyEvent;
import android.view.View;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Turns on skipping silence, and checks where the player goes. It can't check the sound */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w320dp-h427dp-port-hdpi-notouch-12key-dpad")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SilenceTest extends Phone {
    private long id;

    /** The simulated player says that every file is 300 seconds long */
    private void play(String silence) {
        app.player.close();
        // The app hears about it when it refreshes, which takes too long here
        app.library.episode(id).downloaded = true;
        db("UPDATE episodes SET downloaded=1, file_path='x', silence='" + silence + "', current_progress=0, progress_time=0, progress_device=NULL WHERE episode_id=" + id);
        app.library.setPosition(id, 0, true);
        app.player.pick(app.library.episode(id), "", 0);
        until(() -> app.player.isPlaying() && !app.player.isLoading() && app.player.details != null);
    }

    private View find(String words) {
        ArrayList<View> found = new ArrayList<>();
        window.getWindow().getDecorView().findViewsWithText(found, words, View.FIND_VIEWS_WITH_TEXT);
        check("has a button " + words, found.size() == 1, text());
        return found.get(0);
    }

    @Test
    public void silence() throws Exception {
        start();
        logIn();
        id = app.library.list("Fake Show", 0, "").get(0).id;
        String pauses = "\"pauses\":[[4,14],[16,16.2],[20,50]]}";
        String fits = "{\"length\":300,\"table\":false," + pauses;
        play(fits);
        wait(8);
        check("off at first", app.player.position() >= 7 && app.player.position() <= 11, app.player.position());

        press(KeyEvent.KEYCODE_STAR);
        until(() -> text().contains("Skip silence Off"));
        picture("18-silence");
        find("Skip silence Off").performClick();
        check("turned on", text().contains("Skip silence On") && app.player.skipsSilence(), text());
        find("Skip silence On").performClick();
        check("turned off", text().contains("Skip silence Off") && !app.player.skipsSilence(), text());
        find("Skip silence Off").performClick();

        play(fits);
        wait(7);
        // 4 seconds, a jump to 14, and 3 more. The short one at 16 is not worth a jump
        check("jumps over the pause", app.player.position() >= 15 && app.player.position() <= 19, app.player.position());
        wait(6);
        check("and the next one", app.player.position() >= 51 && app.player.position() <= 56, app.player.position());
        check("still playing", app.player.isPlaying() && app.player.message.isEmpty(), app.player.message);
        app.player.seekTo(30);
        wait(2);
        check("also after going back into it", app.player.position() >= 50 && app.player.position() <= 53, app.player.position());
        app.player.pause();
        app.player.seekTo(5);
        wait(3);
        check("not while paused", app.player.position() == 5, app.player.position());
        app.player.play();
        wait(2);
        check("but when it goes on", app.player.position() >= 14 && app.player.position() <= 18, app.player.position());

        // The file does not exist, so YAPM finds nothing in it
        app.player.close();
        db("UPDATE episodes SET silence=NULL, current_progress=0, progress_time=0, progress_device=NULL WHERE episode_id=" + id);
        app.library.setPosition(id, 0, true);
        app.player.pick(app.library.episode(id), "", 0);
        check("YAPM looks when it is played", until(() -> !db("SELECT silence FROM episodes WHERE episode_id=" + id).equals("[[null]]")));
        db("UPDATE episodes SET silence='" + fits + "' WHERE episode_id=" + id);
        wait(17);
        check("gets the pauses while it plays", app.player.details.optJSONObject("silence") != null, app.player.details);
        app.player.seekTo(21);
        wait(2);
        check("and uses them", app.player.position() >= 50, app.player.position());

        play("{\"length\":330,\"table\":false," + pauses);
        wait(8);
        check("not with other ads in the file", app.player.position() >= 7 && app.player.position() <= 11, app.player.position());
        play("{\"length\":300,\"table\":true," + pauses);
        wait(8);
        check("not with a table in the file", app.player.position() >= 7 && app.player.position() <= 11, app.player.position());
        app.player.close();
        System.out.println(LibraryTest.failed + " failed");
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }
}
