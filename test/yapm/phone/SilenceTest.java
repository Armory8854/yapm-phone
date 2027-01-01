package yapm.phone;

import static org.robolectric.Shadows.shadowOf;
import android.media.MediaPlayer;
import android.view.KeyEvent;
import android.view.View;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashSet;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowMediaPlayer;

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
        // It already played while it waited for the details
        if (app.player.position() > 1) app.player.seekTo(0);
    }

    private MediaPlayer player() {
        return org.robolectric.util.ReflectionHelpers.getField(app.player, "media");
    }

    /** Where the player gets its sound */
    private String source() {
        return player() == null ? "" : address(shadowOf(player()).getDataSource());
    }

    private static String address(Object source) {
        return "" + org.robolectric.util.ReflectionHelpers.getField(source, "dataSource");
    }

    /** Gets the whole file, like a real player. The simulated one does not open it */
    private static boolean fetch(String link) {
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(link.substring(link.indexOf("http"))).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setReadTimeout(20000);
            int size = 0;
            byte[] part = new byte[65536];
            try (InputStream in = connection.getInputStream()) {
                for (int n; (n = in.read(part)) > 0; ) size += n;
            }
            return connection.getResponseCode() == 200 && size == 2400044;
        } catch (IOException e) {
            return false;
        }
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

        // Listening stats
        String total = "SELECT ROUND(SUM(seconds)), ROUND(SUM(silence_saved)) FROM listening";
        app.player.seekTo(200);
        wait(5);
        app.player.pause();
        wait(5);
        check("counts what played, not where it is", until(() -> db(total).matches("\\[\\[1[1-5]\\.0, 0\\.0]]")), db(total));
        app.player.play();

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
        app.player.pause();
        check("counts the 10 and 30 seconds that were skipped", until(() -> db(total).matches("\\[\\[[0-9]+\\.0, (39|40)\\.0]]")), db(total));
        app.player.play();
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

        // An episode that is not downloaded. The fake one is 300 seconds of silence
        HashSet<String> fetched = new HashSet<>();
        ShadowMediaPlayer.setMediaInfoProvider((source) -> {
            String link = address(source);
            if (link.contains("&skip=") && fetch(link)) fetched.add(link);
            return new ShadowMediaPlayer.MediaInfo(300000, 100);
        });
        long other = app.library.list("Fake Show", 0, "").get(1).id;
        app.player.pick(app.library.episode(other), "", 0);
        check("streams through YAPM", until(() -> source().contains("&skip=")), source());
        check("YAPM passes it on", fetched.contains(source()), source());
        // At most 60 seconds of it, so it can't get to the end without skipping
        for (int i = 0; i < 12 && app.player.current.id == other; i++) {
            wait(5);
            sleep(1000);
        }
        check("skips the pause in the stream, which is all of it", app.player.current.id != other && app.player.message.isEmpty(), app.player.position(), app.player.message);
        check("the next one also plays through YAPM", until(() -> app.player.isPlaying() && !app.player.isLoading() && source().contains("&skip=")), source());
        String first = source();
        shadowOf(player()).invokeErrorListener(1, 0);
        check("loads it again if it breaks off", until(() -> app.player.isPlaying() && !app.player.isLoading() && !source().equals(first)), source());
        wait(61);
        app.player.pick(app.library.list("Fake Show", 0, "").get(60), "", 0);
        until(() -> app.player.isPlaying() && !app.player.isLoading());
        long broken = app.player.current.id;
        app.player.seekTo(100);
        String second = source();
        shadowOf(player()).invokeCompletionListener();
        check("also if that looks like the end", until(() -> app.player.isPlaying() && !app.player.isLoading() && !source().equals(second)) && app.player.current.id == broken && app.player.position() >= 99, app.player.current.id, app.player.position());
        check("which is not played", !saved(broken).endsWith("1]]"), saved(broken));

        press(KeyEvent.KEYCODE_STAR);
        until(() -> text().contains("Skip silence On"));
        find("Skip silence On").performClick();
        app.player.pick(app.library.list("Fake Show", 0, "").get(70), "", 0);
        until(() -> app.player.isPlaying() && !app.player.isLoading());
        check("goes to the podcast itself without skipping", !source().contains("&skip="), source());
        find("Skip silence Off").performClick();
        check("changes over while it plays", until(() -> app.player.isPlaying() && !app.player.isLoading() && source().contains("&skip=")), source());
        app.player.close();
        System.out.println(LibraryTest.failed + " failed");
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }
}
