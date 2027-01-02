package yapm.phone;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
import org.json.JSONArray;

/** Tries the syncing against a real YAPM, without Android */
public class LibraryTest {
    static int failed;

    static void check(String name, boolean right, Object... extra) {
        if (!right) failed++;
        System.out.println((right ? "PASS " : "FAIL ") + name + (right ? "" : " " + Arrays.toString(extra)));
    }

    static String control(String what, String query) throws IOException {
        return Api.readText(new URL("http://127.0.0.1:9100/" + what + "?" + URLEncoder.encode(query, "UTF-8").replace("+", "%20")).openStream());
    }

    static String db(String query) throws IOException {
        return control("db", query);
    }

    static String at(Library library, long id) {
        Library.Place place = library.place(id);
        return place.position + (place.played ? " played" : "");
    }

    static Library open(File folder) {
        Library library = new Library(folder, new Api());
        library.load();
        return library;
    }

    public static void main(String[] args) throws Exception {
        File folder = Files.createTempDirectory("yapm").toFile(), other = Files.createTempDirectory("yapm").toFile();
        db("UPDATE episodes SET current_progress=0, progress_time=0, episode_played=0, progress_device=NULL");
        db("UPDATE settings SET play_queue='[]'");
        Library a = open(folder), b = open(other);
        try {
            a.pair("127.0.0.1:8000/", "0000 0000", "A");
            check("a wrong code is refused", false);
        } catch (Api.Refused e) {
            check("a wrong code is refused", e.status == 403 && !a.api.isLoggedIn(), e);
        }
        a.pair(" 127.0.0.1:8000/", control("code", ""), "Phone A");
        b.pair("http://127.0.0.1:8000", control("code", ""), "Phone B");
        a.refresh();
        b.refresh();
        check("episodes", a.episodes.size() == 260 && a.podcasts.size() == 2, a.episodes.size(), a.podcasts.size());
        check("unplayed", a.countUnplayed().values().stream().allMatch((count) -> count == 130), a.countUnplayed());
        check("list of one podcast", a.list("Fake Show", 0, "").size() == 130 && a.list("Fake Show", 0, "").get(0).title.equals("Ep 130"));
        check("search ignores accents and quotes", Library.searchable("Gerry's Café").equals("gerrys cafe") && a.list("", 0, "fake EP 12").size() == 12, a.list("", 0, "fake EP 12").size());
        List<Episode> list = a.list("Fake Show", 0, "");
        long one = list.get(3).id, two = list.get(4).id, three = list.get(5).id;

        check("starts at the beginning", a.takeOver(one).position == 0);
        a.setPosition(one, 50, false);
        check("saved", a.sendChanges().isEmpty() && db("SELECT current_progress FROM episodes WHERE episode_id=" + one).equals("[[50]]"));
        Library.Taken taken = b.takeOver(one);
        check("another phone goes on from there", taken.other && taken.position == 50);
        b.setPosition(one, 70, false);
        b.sendChanges();
        a.setPosition(one, 55, false);
        check("the first one is told", a.sendChanges().equals(Collections.singleton(one)));
        a.refresh();
        check("and gets the newer position", at(a, one).equals("70"), at(a, one));

        a.loadSettings();
        check("settings", a.settings.getInt("played_percent") == 95 && a.settings.getJSONArray("podcasts").length() == 2, a.settings);
        a.changeSetting("played_percent", 90);
        check("changed on YAPM and here", db("SELECT played_percent, delete_played_days FROM settings").equals("[[90, 7]]") && a.playedPercent == 90 && open(folder).playedPercent == 90, a.playedPercent);
        try {
            a.changeSetting("played_percent", 7);
            check("a wrong value is refused", false);
        } catch (Api.Refused e) {
            check("a wrong value is refused", e.status == 400 && a.playedPercent == 90, e);
        }
        a.changeSetting("played_percent", 95);
        String podcast = a.settings.getJSONArray("podcasts").getJSONObject(1).getString("id");
        a.changeLimit(podcast, "none");
        check("limit of one podcast", db("SELECT download_limit FROM podcasts").equals("[[null], [-1]]"), db("SELECT download_limit FROM podcasts"));
        a.changeLimit(podcast, "default");
        check("and back", a.settings.getJSONArray("podcasts").getJSONObject(1).getString("download_limit").equals("default"));

        // Offline, and the app is closed in between
        String address = a.api.address;
        a.api.address = "http://127.0.0.1:9";
        try {
            a.refresh();
        } catch (IOException e) {
            // Expected
        }
        check("knows it is offline", a.offline);
        a.setPosition(two, 120, true);
        a.setPlayed(Arrays.asList(three, one), true);
        a.changeQueue("add", Arrays.asList(two, three), 0);
        a.changeQueue("next", Library.only(one), 0);
        a.changeQueue("move", Library.only(three), -1);
        check("queue changes right away", a.queue.equals(Arrays.asList(one, three, two)), a.queue);
        a = open(folder);
        check("still there after opening again", at(a, two).equals("120") && at(a, three).equals("0 played") && at(a, one).equals("70 played") && a.queue.equals(Arrays.asList(one, three, two)) && a.episodes.size() == 260, a.queue, at(a, two), at(a, one));
        check("YAPM has not heard yet", db("SELECT current_progress FROM episodes WHERE episode_id=" + two).equals("[[0]]"));
        b.changeQueue("add", Library.only(list.get(9).id), 0);
        b.sendChanges();
        a.refresh();
        check("sent when it is back", db("SELECT current_progress, episode_played FROM episodes WHERE episode_id IN (" + one + "," + two + "," + three + ") ORDER BY episode_id").contains("120") && at(b, two).equals("0"));
        check("both queues are kept", a.queue.size() == 4 && new JSONArray(control("db", "SELECT play_queue FROM settings")).getJSONArray(0).getString(0).equals(a.queue.toString()), a.queue);
        b.refresh();
        check("the other phone sees it", at(b, two).equals("120") && at(b, three).equals("0 played") && b.queue.equals(a.queue));
        a = open(folder);
        a.refresh();
        check("nothing is sent twice", a.sendChanges().isEmpty() && a.episodes.size() == 260);

        // An hour ago against now
        db("UPDATE episodes SET current_progress=200, progress_time=" + (System.currentTimeMillis() / 1000 + 5) + " WHERE episode_id=" + two);
        a.setPosition(two, 10, true);
        a.refresh();
        check("a newer position on YAPM wins", at(a, two).equals("200"), at(a, two));

        // What plays next
        a.changeQueue("remove", a.queue, 0);
        Episode first = a.episode(list.get(10).id);
        check("the next one in the list", a.next(first, first.id, Collections.emptySet(), "Fake Show", 0).title.equals("Ep 119"));
        a.changeQueue("add", Library.only(two), 0);
        check("the queue goes first", a.next(first, first.id, Collections.emptySet(), "Fake Show", 0).id == two);
        Episode queued = a.episode(two);
        a.changeQueue("remove", Library.only(two), 0);
        check("then back to the list", a.next(queued, first.id, Collections.singleton(first.id), "Fake Show", 0).title.equals("Ep 119"));
        a.setPlayed(Library.only(list.get(11).id), true);
        check("skips played ones", a.next(first, first.id, Collections.emptySet(), "Fake Show", Library.UNPLAYED).title.equals("Ep 118"));
        a.changeOrder("Fake Show", true);
        check("oldest first", a.next(first, first.id, Collections.emptySet(), "Fake Show", 0).title.equals("Ep 121") && a.list("Fake Show", 0, "").get(0).title.equals("Ep 1"));
        check("YAPM has the order, and the phone keeps it", db("SELECT podcast_title FROM podcasts WHERE oldest_first=1").equals("[[\"Fake Show\"]]") && open(folder).isOldestFirst("Fake Show"));
        check("only that list", a.list("", 0, "").get(0).title.equals("Ep 130") && a.list("Other Show", 0, "").get(0).title.equals("Ep 130"));
        a.changeOrder("", true);
        a.refresh();
        check("all podcasts have their own", a.list("", 0, "").get(0).title.equals("Ep 1") && db("SELECT oldest_first FROM settings").equals("[[1]]"));
        a.changeOrder("", false);
        a.changeOrder("Fake Show", false);
        check("newest first again", a.list("", 0, "").get(0).title.equals("Ep 130") && a.list("Fake Show", 0, "").get(0).title.equals("Ep 130"));
        check("before this one", a.older(first, true).size() == 119 - 1, a.older(first, true).size());

        // Files on the phone
        a.download(first, null);
        a.findFiles();
        check("saved to the phone", a.onPhone.equals(Collections.singleton(first.id)) && a.file(first.id).length() == 2400044, a.file(first.id).length());
        check("a saved one is not followed by a stream", a.next(first, first.id, Collections.emptySet(), "Fake Show", 0) == null);
        check("chapters", a.details(first.id).getJSONArray("chapters").length() == 2);
        a.api.address = "http://127.0.0.1:9";
        check("chapters offline", a.details(first.id).getJSONArray("chapters").length() == 2);
        a.api.address = address;
        Library stopped = a;
        try {
            a.download(list.get(12), (done, total) -> false);
            check("can be stopped", false);
        } catch (IOException e) {
            check("can be stopped", stopped.audioFolder.list().length == 2, Arrays.toString(stopped.audioFolder.list()));
        }
        try {
            a.download(a.list("Fake Show", 0, "Ep 126").get(0), null);
            check("a dead link is an error", false);
        } catch (Api.Refused e) {
            check("a dead link is an error", e.status == 404 && a.audioFolder.list().length == 2, e);
        }
        a.deleteFile(first.id);
        check("deleted", a.onPhone.isEmpty() && a.audioFolder.list().length == 0);

        // Another address
        for (String wrong : new String[] {"", "127.0.0.1:9", "127.0.0.1:9000", "not an address"}) {
            try {
                a.changeAddress(wrong);
                check("refuses the address " + wrong, false);
            } catch (Api.Refused e) {
                check("refuses the address " + wrong, e.status == 0 && a.api.address.equals(address) && open(folder).api.address.equals(address), e);
            }
        }
        a.setPosition(three, 33, true);
        a.changeAddress(" localhost:8000/");
        a = open(folder);
        check("the new address is kept", a.api.address.equals("http://localhost:8000") && a.episodes.size() == 260);
        a.refresh();
        check("and gets what was waiting", db("SELECT current_progress FROM episodes WHERE episode_id=" + three).equals("[[33]]"));

        // Groups
        check("no groups at first", a.groups.isEmpty() && a.folders.size() == 2);
        db("INSERT INTO groups(group_id, name) VALUES(7, 'Mix')");
        db("INSERT INTO group_podcasts VALUES(7, 'Other Show')");
        a.refresh();
        check("a group is a folder", a.folders.size() == 2 && a.folders.get(0).title.equals("Mix") && a.folders.get(1).title.equals("Fake Show"), a.folders.size());
        List<Episode> mixed = a.list("group:7", Library.ALL, "");
        check("its episodes", mixed.size() == 130 && mixed.get(0).podcast.equals("Other Show") && Library.unplayed(a.groups.get(0), a.countUnplayed()) == a.countUnplayed().get("Other Show"), mixed.size());
        Episode after = a.next(mixed.get(3), mixed.get(3).id, new HashSet<>(), "group:7", Library.ALL);
        check("goes on inside it", after != null && after.podcast.equals("Other Show"), after);
        check("can change groups", a.canEditGroups);
        long made = a.saveGroup(0, "Made here", Arrays.asList("Fake Show", "Other Show"));
        check("made in the app", a.groups.size() == 2 && a.group("group:" + made).podcasts.size() == 2 && a.folders.size() == 2 && db("SELECT COUNT(*) FROM group_podcasts WHERE group_id=" + made).equals("[[2]]"), a.groups.size());
        a.saveGroup(made, "Renamed", Arrays.asList("Fake Show"));
        check("changed in the app", a.group("group:" + made).title.equals("Renamed") && a.group("group:" + made).podcasts.size() == 1);
        for (String[] bad : new String[][] {{"mix", "already"}, {" ", "needs a name"}}) {
            String why = "";
            try {
                a.saveGroup(made, bad[0], Arrays.asList("Fake Show"));
            } catch (Api.Refused e) {
                why = e.getMessage();
            }
            check("refused: " + bad[1], why.contains(bad[1]) && a.group("group:" + made).title.equals("Renamed"), why);
        }
        String where = a.api.address, why = "";
        a.api.address = "http://127.0.0.1:9";
        try {
            a.deleteGroup(made);
        } catch (java.io.IOException e) {
            why = e.getMessage();
        }
        a.api.address = where;
        check("offline says so", why.contains("not saved") && a.groups.size() == 2, why);
        a.refresh();
        a.deleteGroup(made);
        a.deleteGroup(made);
        check("deleted in the app", a.groups.size() == 1 && open(folder).groups.size() == 1 && db("SELECT COUNT(*) FROM podcasts").equals("[[2]]"), a.groups.size());
        a.refresh();
        check("the same after refreshing", a.groups.size() == 1);
        db("UPDATE groups SET oldest_first=1");
        a.refresh();
        check("its own order", a.list("group:7", Library.ALL, "").get(0).id == mixed.get(129).id && a.newest(a.groups.get(0), 3).get(0).id == mixed.get(0).id);
        check("kept on the phone", open(folder).folders.get(0).title.equals("Mix"));
        db("INSERT INTO group_podcasts VALUES(7, 'Fake Show')");
        a.refresh();
        check("both in it", a.folders.size() == 1 && a.list("group:7", Library.ALL, "").size() == 260, a.folders.size());
        db("DELETE FROM groups");
        db("DELETE FROM group_podcasts");
        a.refresh();
        check("deleted, so everything", a.groups.isEmpty() && a.folders.size() == 2 && a.list("group:7", Library.ALL, "").size() == 260);

        // Listening stats
        String total = "SELECT COUNT(*), SUM(seconds), SUM(speed_saved), SUM(silence_saved) FROM listening";
        a.addListening(three, 10, 5, 0);
        a.addListening(three, 10, 5, 2);
        a.addListening(three, 4, -1, 0);
        a.sendChanges();
        check("listening is sent as one row", db(total).equals("[[1, 24.0, 10.0, 2.0]]"), db(total));
        a.addListening(three, 6, 0, 0);
        a.sendChanges();
        a.sendChanges();
        check("and goes on in it", db(total).equals("[[1, 30.0, 10.0, 2.0]]"), db(total));
        String here = a.api.address;
        a.api.address = "http://127.0.0.1:1";
        a.addListening(three, 5, 0, 0);
        a.addListening(three - 1, 7, 0, 0);
        try {
            a.sendChanges();
            check("offline", false);
        } catch (IOException e) {
            check("offline", a.offline);
        }
        a = open(folder);
        a.api.address = here;
        a.addListening(three, 1, 0, 0);
        a.sendChanges();
        check("also from offline, after a restart", db(total).equals("[[3, 43.0, 10.0, 2.0]]"), db(total));

        // A speed for one podcast
        String speeds = "SELECT podcast_title, speed FROM podcasts WHERE speed IS NOT NULL ORDER BY podcast_title";
        b.refresh();
        check("no podcast has its own speed", a.canSaveSpeeds() && a.ownSpeed("Fake Show") == null);
        a.setOwnSpeed("Fake Show", 1.1f);
        check("right away on this phone", a.ownSpeed("Fake Show") == 1.1f && a.ownSpeed("Other Show") == null);
        a.sendChanges();
        b.refresh();
        check("on YAPM and the other phone", db(speeds).equals("[[\"Fake Show\", 1.1]]") && b.ownSpeed("Fake Show") == 1.1f, db(speeds));
        a.api.address = "127.0.0.1:9";
        a.setOwnSpeed("Fake Show", null);
        a.setOwnSpeed("Other Show", 2f);
        try {
            a.sendChanges();
            check("no connection for the speed", false);
        } catch (IOException e) {
            check("no connection for the speed", a.ownSpeed("Fake Show") == null && a.ownSpeed("Other Show") == 2);
        }
        a = open(folder);
        check("kept after a restart", a.ownSpeed("Fake Show") == null && a.ownSpeed("Other Show") == 2f, a.ownSpeed("Fake Show"), a.ownSpeed("Other Show"));
        a.api.address = here;
        a.refresh();
        check("sent later", db(speeds).equals("[[\"Other Show\", 2.0]]"), db(speeds));
        a.setOwnSpeed("Removed Show", 1.5f);
        a.refresh();
        check("a podcast that was removed is not in the way", a.ownSpeed("Removed Show") == null && a.ownSpeed("Other Show") == 2f);
        db("UPDATE podcasts SET speed=NULL");
        a.refresh();
        check("removed on the web page", a.ownSpeed("Other Show") == null);

        // Logging out
        String key = a.api.key;
        a.logOut();
        check("logged out", !a.api.isLoggedIn() && a.episodes.isEmpty() && !open(folder).api.isLoggedIn());
        a.api.key = key;
        try {
            a.refresh();
            check("the old key is refused", false);
        } catch (Api.Refused e) {
            check("the old key is refused", e.status == 401 && !a.offline);
        }
        b.logOut();
        b.api.key = "wrong";
        try {
            b.changeAddress("127.0.0.1:8000");
            check("another YAPM is refused", false);
        } catch (Api.Refused e) {
            check("another YAPM is refused", e.status == 0 && e.getMessage().contains("another"), e);
        }
        System.out.println(failed + " failed");
        System.exit(failed);
    }
}
