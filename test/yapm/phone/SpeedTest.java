package yapm.phone;

import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.view.KeyEvent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowMediaPlayer;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

/** Gives a podcast its own speed, with the keypad and with a finger */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SpeedTest extends TouchTest {
    private static final String SPEEDS = "SELECT podcast_title, speed FROM podcasts WHERE speed IS NOT NULL ORDER BY podcast_title";

    // The ones of TouchTest run there
    @Override
    public void choosing() {
    }

    @Override
    public void everything() {
    }

    /** The simulated player forgets its speed */
    @Implements(MediaPlayer.class)
    public static class SpeedPlayer extends ShadowMediaPlayer {
        static float used;

        @Implementation
        protected void setPlaybackParams(PlaybackParams params) {
            used = params.getSpeed();
        }
    }

    /** What the player really uses, not only what the screen says */
    private static float real() {
        return SpeedPlayer.used;
    }

    private void pick(String podcast, int place) {
        app.player.pick(app.library.list(podcast, 0, "").get(place), podcast, 0);
        check(podcast + " plays", until(() -> app.player.isPlaying() && !app.player.isLoading()), app.player.message);
    }

    @Test
    @Config(sdk = 33, qualifiers = "w320dp-h427dp-port-hdpi-notouch-12key-dpad", shadows = SpeedTest.SpeedPlayer.class)
    public void keypad() throws Exception {
        db("UPDATE podcasts SET speed=NULL");
        start();
        logIn();
        pick("Fake Show", 0);
        window.openPlayer();
        press(KeyEvent.KEYCODE_9);
        check("the usual speed", app.player.speed == 1.1f && !app.player.hasOwnSpeed() && db(SPEEDS).equals("[]"), app.player.speed);
        window.chooseSpeed();
        picture("v1-speeds");
        choose("Only this podcast: Off");
        check("its own speed", app.player.hasOwnSpeed() && until(() -> db(SPEEDS).equals("[[\"Fake Show\", 1.1]]")), db(SPEEDS));
        press(KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_9);
        check("9 changes that one", app.player.speed == 1.3f && ShadowToast.getTextOfLatestToast().equals("Speed 1.3x for Fake Show"), ShadowToast.getTextOfLatestToast());
        check("YAPM has the last one", until(() -> db(SPEEDS).equals("[[\"Fake Show\", 1.3]]")), db(SPEEDS));
        picture("v2-player");
        pick("Other Show", 0);
        check("another podcast has the usual one", app.player.speed == 1.1f && Math.abs(real() - 1.1f) < 0.001f && text().contains("Speed 1.1x"), app.player.speed);
        press(KeyEvent.KEYCODE_7);
        pick("Fake Show", 1);
        check("and the first its own", app.player.speed == 1.3f && Math.abs(real() - 1.3f) < 0.001f, app.player.speed);
        window.chooseSpeed();
        picture("v3-own");
        choose("Only this podcast: On");
        check("back to the usual one", app.player.speed == 1 && Math.abs(real() - 1) < 0.001f && until(() -> db(SPEEDS).equals("[]")), app.player.speed, db(SPEEDS));
        app.player.close();
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }

    @Test
    @Config(sdk = 33, qualifiers = "w393dp-h830dp-port-xhdpi-finger-nokeys", shadows = SpeedTest.SpeedPlayer.class)
    public void finger() throws Exception {
        db("UPDATE podcasts SET speed=NULL");
        start();
        logIn();
        pick("Fake Show", 0);
        window.openPlayer();
        wait(1);
        picture("v4-touch");
        tap("Only this podcast: Off");
        check("on", words("Only this podcast: On") != null && until(() -> db(SPEEDS).equals("[[\"Fake Show\", 1.0]]")), db(SPEEDS));
        app.player.setSpeed(1.5f);
        check("shown", until(() -> words("Speed: 1.5x") != null) && until(() -> db(SPEEDS).equals("[[\"Fake Show\", 1.5]]")), db(SPEEDS));
        wait(1);
        picture("v5-touch-own");
        // Changed on the web page while it plays
        db("UPDATE podcasts SET speed=2 WHERE podcast_title='Fake Show'");
        app.refresh(null);
        check("follows the web page", until(() -> app.player.speed == 2) && Math.abs(real() - 2) < 0.001f && app.player.isPlaying() && words("Speed: 2x") != null, app.player.speed);
        db("UPDATE podcasts SET speed=1.5 WHERE podcast_title='Other Show'");
        app.refresh(null);
        check("knows the other one", until(() -> app.library.ownSpeed("Other Show") != null));
        // On by itself
        app.player.changeSpeed(1);
        check("to the next podcast", app.player.speed == 2.25f);
        pick("Other Show", 0);
        check("with the speed from the web page", app.player.speed == 1.5f && Math.abs(real() - 1.5f) < 0.001f, app.player.speed);
        // An older YAPM does not tell
        ReflectionHelpers.setField(app.library, "speeds", null);
        app.player.findSpeed();
        app.changed();
        check("no button for an older YAPM", (words("Only this podcast: On") == null || !words("Only this podcast: On").isShown()) && (words("Only this podcast: Off") == null || !words("Only this podcast: Off").isShown()) && app.player.speed == 1, app.player.speed, text());
        db("UPDATE podcasts SET speed=NULL");
        app.player.close();
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }
}
