package yapm.phone;

import android.view.KeyEvent;
import android.widget.EditText;
import android.widget.ListView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Opens the app like the phone does, presses its keys, and takes pictures. Needs a YAPM like LibraryTest */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w320dp-h427dp-port-hdpi-notouch-12key-dpad")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreensTest extends Phone {
    @Test
    public void longNames() throws Exception {
        db("UPDATE episodes SET podcast_title='CreepCast', episode_title='CreepCast - They Paid Me To Go Through Hell And All I Got Was This Very Long Title | CreepCast' WHERE episode_title='Ep 130' AND podcast_title='Other Show'");
        try {
            start();
            type((EditText) window.getWindow().getCurrentFocus(), "127.0.0.1:8000");
            press(KeyEvent.KEYCODE_DPAD_DOWN);
            type((EditText) window.getWindow().getCurrentFocus(), LibraryTest.control("code", ""));
            press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
            check("home", until(() -> text().contains("Latest") && app.library.episodes.size() == 260), text());
            press(KeyEvent.KEYCODE_1);
            until(() -> window.getWindow().getCurrentFocus() instanceof ListView);
            for (int i = 0; i < app.library.episodes.size() && !app.library.episodes.get(i).podcast.equals("CreepCast"); i++) press(KeyEvent.KEYCODE_DPAD_DOWN);
            press(KeyEvent.KEYCODE_DPAD_CENTER);
            check("plays", until(() -> app.player.isPlaying() && !app.player.isLoading()), app.player.message);
            wait(2);
            picture("20-long-player");
            press(KeyEvent.KEYCODE_BACK);
            wait(1);
            picture("21-long-list");
            press(KeyEvent.KEYCODE_POUND);
            choose("About this episode");
            check("about", until(() -> text().contains("Notes 130")), text());
            picture("22-about");
            app.library.logOut();
        } finally {
            db("UPDATE episodes SET episode_title='Ep 130', podcast_title='Other Show' WHERE episode_title LIKE 'CreepCast%'");
        }
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }

    @Test
    public void everything() throws Exception {
        start();
        picture("01-login");
        EditText address = (EditText) window.getWindow().getCurrentFocus();
        check("starts at the address", address != null && address.getHint().toString().startsWith("192"), address);
        type(address, "127.0.0.1:8000");
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        EditText code = (EditText) window.getWindow().getCurrentFocus();
        check("down goes to the code", code != address);
        type(code, "00000000");
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        check("wrong code", until(() -> text().contains("Wrong code")), text());
        check("back at the code", code.isFocused());
        type(code, LibraryTest.control("code", ""));
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        check("home", until(() -> text().contains("Latest") && !app.refreshing && app.library.episodes.size() == 260), text());
        picture("02-home");

        press(KeyEvent.KEYCODE_1);
        check("1 is the latest", text().contains("Latest") && text().contains("Ep 130"), text());
        wait(1);
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN);
        wait(1);
        picture("03-latest");
        ListView list = (ListView) window.getWindow().getCurrentFocus();
        check("down moves through the list", list.getSelectedItemPosition() == 2, list.getSelectedItemPosition());
        press(KeyEvent.KEYCODE_POUND);
        check("# opens the menu of that episode", text().contains("Play next") && text().contains("Save to phone"), text());
        picture("04-menu");
        long queued = app.library.list("", 0, "").get(2).id;
        choose("Add to queue");
        check("queued", until(() -> db("SELECT play_queue FROM settings").contains("[" + queued + "]")), db("SELECT play_queue FROM settings"));

        long playing = app.library.list("", 0, "").get(1).id;
        db("UPDATE episodes SET current_progress=40, progress_time=1, progress_device='web' WHERE episode_id=" + playing);
        press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER);
        check("OK plays", until(() -> app.player.isPlaying() && !app.player.isLoading()), app.player.message);
        check("from where the web page was", app.player.position() >= 40 && app.player.position() < 43, app.player.position());
        until(() -> text().contains("Intro"));
        wait(3);
        picture("05-player");
        check("the player is open", text().contains("Now playing") && text().contains("Up next") && text().contains("Intro"), text());
        wait(12);
        check("the position is saved", until(() -> !saved(playing).contains("[40,")), saved(playing));
        int before = app.player.position();
        press(KeyEvent.KEYCODE_6);
        check("6 skips", app.player.position() - before >= 29, before, app.player.position());
        press(KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_9);
        check("9 is faster", app.player.speed == 1.2f, app.player.speed);
        press(KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_7);
        press(KeyEvent.KEYCODE_5);
        check("5 pauses", !app.player.isPlaying());
        press(KeyEvent.KEYCODE_5);
        check("and plays", app.player.isPlaying());
        wait(1);
        // The web page takes over, after everything from the phone has arrived
        boolean[] sent = new boolean[1];
        app.inBackground(() -> { }, (problem) -> sent[0] = true);
        until(() -> sent[0]);
        db("UPDATE episodes SET progress_device='web', current_progress=100, progress_time=" + (System.currentTimeMillis() / 1000 + 1) + " WHERE episode_id=" + playing);
        for (int i = 0; i < 12 && app.player.isPlaying(); i++) wait(1);
        until(() -> !app.player.isPlaying());
        check("stops when the web page plays", !app.player.isPlaying() && text().contains("Playing somewhere else"), text());
        picture("06-somewhere-else");
        press(KeyEvent.KEYCODE_5);
        check("goes on from there", until(() -> app.player.isPlaying() && app.player.position() >= 99), app.player.position());

        press(KeyEvent.KEYCODE_8);
        picture("07-sleep");
        choose("15 min");
        check("sleep timer", app.player.sleepText().equals("15 min"));
        press(KeyEvent.KEYCODE_8);
        choose("Off");
        press(KeyEvent.KEYCODE_STAR);
        check("* closes the player", !text().contains("Now playing"));
        press(KeyEvent.KEYCODE_STAR);
        check("and opens it", text().contains("Now playing"));

        // To the end, and on to the queue
        app.player.seekTo(290);
        wait(3);
        check("marked at 95%", until(() -> app.library.place(playing).played && saved(playing).contains(", 1]")), saved(playing));
        wait(12);
        check("goes on with the queue", until(() -> app.player.current.id == queued && app.player.isPlaying() && !app.player.isLoading()), app.player.current.title);
        check("a finished one starts over", until(() -> saved(playing).equals("[[0, 1]]")), saved(playing));
        check("it left the queue", until(() -> db("SELECT play_queue FROM settings").equals("[[\"[]\"]]")), db("SELECT play_queue FROM settings"));
        check("then back to the list", app.player.next() != null && app.player.next().id == app.library.list("", 0, "").get(3).id, app.player.next().title);

        // Saving to the phone
        press(KeyEvent.KEYCODE_1);
        wait(1);
        long keep = app.library.list("", 0, "").get(0).id;
        press(KeyEvent.KEYCODE_POUND);
        choose("Save to phone");
        check("saving", app.downloads.isBusy() && text().contains("Saving"), text());
        check("saved", until(() -> app.library.onPhone.contains(keep) && !app.downloads.isBusy()), app.downloads.problem);
        press(KeyEvent.KEYCODE_DPAD_LEFT);
        check("left shows what is on the phone", text().contains("On phone ·") && ((ListView) window.getWindow().getCurrentFocus()).getCount() == 1, text());
        picture("08-on-phone");
        press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT);

        press(KeyEvent.KEYCODE_2);
        check("2 is podcasts", text().contains("Fake Show") && text().contains("unplayed"), text());
        until(() -> false == app.refreshing);
        wait(1);
        picture("09-podcasts");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        check("a podcast", text().contains("Ep 1"), text());
        press(KeyEvent.KEYCODE_BACK);
        check("back", text().contains("Your podcasts"));

        // Groups
        db("INSERT INTO groups(group_id, name) VALUES(7, 'Mix')");
        db("INSERT INTO group_podcasts VALUES(7, 'Other Show')");
        app.refresh(null);
        check("a group is first", until(() -> text().contains("Mix") && text().contains("1 podcast · 129 unplayed") && !text().contains("Other Show")), text());
        wait(1);
        picture("23-groups");
        press(KeyEvent.KEYCODE_BACK);
        press(KeyEvent.KEYCODE_2);
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        check("what is in it", text().contains("Mix") && text().contains("All episodes") && text().contains("Other Show") && !text().contains("Fake Show"), text());
        picture("24-group");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        check("all of its episodes", text().contains("Mix") && text().contains("Other Show") && text().contains("Unplayed"), text());
        press(KeyEvent.KEYCODE_BACK);
        press(KeyEvent.KEYCODE_BACK);
        db("DELETE FROM groups");
        db("DELETE FROM group_podcasts");
        app.refresh(null);
        check("deleted", until(() -> text().contains("Other Show") && !text().contains("Mix")), text());

        // Making and changing them with the keys
        press(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_2);
        press(KeyEvent.KEYCODE_POUND);
        picture("25-podcast-menu");
        choose("Add to group");
        check("the form, in the field", text().contains("New group") && window.getWindow().getCurrentFocus() instanceof EditText, text());
        type((EditText) window.getWindow().getCurrentFocus(), "Evening");
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        picture("26-new-group");
        press(KeyEvent.KEYCODE_POUND);
        choose("Save");
        // One was ticked already, so OK took it out and put the other one in
        check("made with the keys", until(() -> text().contains("Evening") && text().contains("All episodes")) && app.library.groups.get(0).podcasts.size() == 1, text());
        String in = app.library.groups.get(0).podcasts.get(0).title;
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_POUND);
        choose("Add to group");
        choose("Remove from Evening");
        check("taken out", until(() -> app.library.groups.get(0).podcasts.isEmpty()), in);
        press(KeyEvent.KEYCODE_BACK);
        check("back to the podcasts", text().contains("Your podcasts") && text().contains("0 podcasts"), text());
        press(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_POUND);
        picture("27-group-menu");
        choose("Edit group");
        check("filled in", text().contains("Edit Evening") && ((EditText) window.getWindow().getCurrentFocus()).getText().toString().equals("Evening"), text());
        press(KeyEvent.KEYCODE_SOFT_LEFT);
        choose("Cancel");
        press(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_POUND);
        choose("Delete group");
        choose("Yes");
        check("deleted with the keys", until(() -> app.library.groups.isEmpty() && text().contains("Your podcasts") && !text().contains("Evening")), text());
        press(KeyEvent.KEYCODE_3);
        check("3 is the queue", text().contains("The queue is empty"), text());

        press(KeyEvent.KEYCODE_0);
        check("0 is search", window.getWindow().getCurrentFocus() instanceof EditText);
        type((EditText) window.getWindow().getCurrentFocus(), "ep 77");
        boolean was = app.player.isPlaying();
        press(KeyEvent.KEYCODE_5);
        check("numbers type while searching", app.player.isPlaying() == was);
        type((EditText) window.getWindow().getCurrentFocus(), "ep 77");
        wait(1);
        check("found", text().contains("Ep 77"), text());
        picture("10-search");

        // Offline: a saved one plays, others say why not
        String real = app.library.api.address;
        app.library.api.address = "http://127.0.0.1:9";
        app.refresh(null);
        check("says it is offline", until(() -> text().contains("Offline")), text());
        app.player.pick(app.library.episode(keep), "", 0);
        check("plays from the phone", until(() -> app.player.isPlaying() && !app.player.isLoading()), app.player.message);
        wait(12);
        check("not sent yet", saved(keep).equals("[[0, 0]]"), saved(keep));
        app.library.api.address = real;
        wait(12);
        check("sent when it is back", until(() -> !saved(keep).startsWith("[[0,")), saved(keep));
        press(KeyEvent.KEYCODE_5);
        while (window.getWindow().getCurrentFocus() instanceof EditText) press(KeyEvent.KEYCODE_BACK);

        for (int i = 0; i < 4; i++) press(KeyEvent.KEYCODE_BACK);
        check("back ends at home", text().contains("Latest") && text().contains("Slower"), text());
        press(KeyEvent.KEYCODE_POUND);
        choose("Settings");
        check("settings", text().contains("127.0.0.1:8000") && text().contains("1 episode,"), text());
        picture("11-settings");
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        check("change address", text().contains("Your login and saved episodes stay"), text());
        EditText place = (EditText) window.getWindow().getCurrentFocus();
        type(place, "127.0.0.1:9");
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        check("a wrong one is refused", until(() -> text().contains("The old one is kept")) && place.isFocused() && !app.removed, text());
        picture("13-address");
        type(place, "localhost:8000");
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        check("a right one is used", until(() -> text().contains("http://localhost:8000") && text().contains("Log out")), text());
        check("what was saved is still there", app.library.onPhone.contains(keep) && app.library.api.isLoggedIn());
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SOFT_LEFT, KeyEvent.KEYCODE_7);
        check("the key test shows the keys", text().contains("(14)") && text().contains("(1)"), text());
        picture("12-keys");
        press(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BACK);

        // Removed in YAPM's settings
        String id = new org.json.JSONObject(app.library.api.get("/api/v1/")).getString("device");
        java.util.regex.Matcher match = java.util.regex.Pattern.compile("device=(app-[0-9a-f]+)").matcher(app.library.episodes.get(0).audio);
        match.find();
        LibraryTest.control("post", "/remove-app|{\"app\":\"" + match.group(1) + "\"}");
        app.refresh(null);
        check("removed in settings asks for a new code", until(() -> text().contains("was removed")), id, text());
        press(KeyEvent.KEYCODE_BACK);
        check("what is saved can still be played", !text().contains("was removed") && app.library.onPhone.contains(keep), text());
        System.out.println(LibraryTest.failed + " failed");
        org.junit.Assert.assertEquals(0, LibraryTest.failed);
    }
}
