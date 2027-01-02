package yapm.phone;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Everything YAPM knows, with a copy on the phone so it works offline. What happens here is
 * kept until YAPM has it. Nothing in this file needs Android, so it is tested on a computer.
 */
class Library {
    /** Can be added together */
    static final int ALL = 0, UNPLAYED = 1, ON_PHONE = 2;

    static class Place {
        final int position;
        final boolean played;

        Place(int position, boolean played) {
            this.position = position;
            this.played = played;
        }
    }

    static class Taken {
        final int position;
        /** Another device had it, so its position is the newest */
        final boolean other;

        Taken(int position, boolean other) {
            this.position = position;
            this.other = other;
        }
    }

    private static final Place START = new Place(0, false);

    final Api api;
    private final File folder;
    final File audioFolder;

    // Replaced as a whole, so the screen can read them at any moment
    volatile List<Episode> episodes = Collections.emptyList();
    volatile List<Podcast> podcasts = Collections.emptyList();
    volatile List<Group> groups = Collections.emptyList();
    /** The groups, and then the podcasts that are in none of them */
    volatile List<Podcast> folders = Collections.emptyList();
    private String groupsText = "[]";
    volatile List<Long> queue = Collections.emptyList();
    private volatile Map<Long, Episode> byId = Collections.emptyMap();
    volatile Set<Long> onPhone = Collections.emptySet();
    volatile int playedPercent = 95;
    /** Not in an older YAPM, or one without ffmpeg */
    volatile boolean canSkipSilence;
    volatile boolean canEditGroups;
    /** The lists that are oldest first, or null if YAPM is too old to change that here */
    private volatile Set<String> oldestFirst;
    /** The podcasts that have a speed of their own, or null if YAPM is too old for that */
    private volatile Map<String, Float> speeds;
    volatile boolean offline;
    /** Of YAPM itself, from the last time they were opened. Not kept on the phone */
    volatile JSONObject settings = new JSONObject();
    private final Map<Long, Place> places = new ConcurrentHashMap<>();

    private String episodesTag = "", podcastsTag = "", groupsTag = "";
    // What YAPM has not heard yet
    private JSONObject unsaved = new JSONObject();
    private JSONArray queueChanges = new JSONArray();
    private JSONObject speedChanges = new JSONObject();
    /** How much was listened to, by the id of each row. A row is the total of one episode on one day */
    private JSONObject listening = new JSONObject();
    private JSONObject listeningNow;

    Library(File folder, Api api) {
        this.folder = folder;
        this.api = api;
        audioFolder = new File(folder, "audio");
        audioFolder.mkdirs();
    }

    /* The copy on the phone */

    void load() {
        try {
            JSONObject login = new JSONObject(read("login", "{}"));
            api.address = login.optString("address");
            api.key = login.optString("key");
            synchronized (this) {
                unsaved = new JSONObject(read("unsaved", "{}"));
                queueChanges = new JSONArray(read("queue-changes", "[]"));
                speedChanges = new JSONObject(read("speed-changes", "{}"));
                listening = new JSONObject(read("listening", "{}"));
            }
            useEpisodes(read("episodes", "[]"));
            groupsText = read("groups", "[]");
            usePodcasts(read("podcasts", "[]"));
            useProgress(read("progress", "[]"));
            useQueue(read("queue", "[]"));
            playedPercent = Integer.parseInt(read("played-percent", "95"));
            canSkipSilence = read("can-skip-silence", "false").equals("true");
            canEditGroups = read("can-edit-groups", "false").equals("true");
            useOrder(new JSONObject(read("order", "{}")));
            useSpeeds(new JSONObject(read("speeds", "{}")));
            // Last, so the lists are never skipped if one of the files above was broken
            JSONObject tags = new JSONObject(read("tags", "{}"));
            episodesTag = tags.optString("episodes");
            podcastsTag = tags.optString("podcasts");
            groupsTag = tags.optString("groups");
        } catch (JSONException | NumberFormatException e) {
            // A new copy comes with the next refresh
        }
        findFiles();
    }

    private String read(String name, String otherwise) {
        try (InputStream in = new FileInputStream(new File(folder, name + ".json"))) {
            return Api.readText(in);
        } catch (IOException e) {
            return otherwise;
        }
    }

    /** Written next to the old one first, because a phone can turn off halfway */
    private void write(String name, String text) {
        File file = new File(folder, name + ".json");
        File fresh = new File(folder, name + ".new");
        try (FileOutputStream out = new FileOutputStream(fresh)) {
            out.write(text.getBytes("UTF-8"));
            out.getFD().sync();
        } catch (IOException e) {
            fresh.delete();
            return;
        }
        fresh.renameTo(file);
    }

    private void useEpisodes(String text) throws JSONException {
        JSONArray list = new JSONArray(text);
        List<Episode> all = new ArrayList<>(list.length());
        Map<Long, Episode> ids = new HashMap<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            Episode episode = new Episode();
            episode.id = row.getLong("id");
            episode.title = text(row, "title");
            episode.podcast = text(row, "podcast");
            episode.date = text(row, "date");
            episode.length = (int) row.optDouble("length", 0);
            episode.image = text(row, "image");
            episode.downloaded = row.optBoolean("downloaded");
            episode.audio = text(row, "audio");
            all.add(episode);
            ids.put(episode.id, episode);
        }
        byId = ids;
        episodes = Collections.unmodifiableList(all);
    }

    private void usePodcasts(String text) throws JSONException {
        JSONArray list = new JSONArray(text);
        List<Podcast> all = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            Podcast podcast = new Podcast();
            podcast.title = text(row, "title");
            podcast.image = text(row, "image");
            podcast.oldestFirst = row.optBoolean("oldest_first");
            all.add(podcast);
        }
        podcasts = Collections.unmodifiableList(all);
        useGroups(groupsText);
    }

    /** After the podcasts, because it only has their titles */
    private void useGroups(String text) throws JSONException {
        groupsText = text;
        JSONArray list = new JSONArray(text);
        List<Group> all = new ArrayList<>();
        Set<Podcast> grouped = new HashSet<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            Group group = new Group();
            group.id = row.getLong("id");
            group.title = text(row, "name");
            group.oldestFirst = row.optBoolean("oldest_first");
            group.podcasts = new ArrayList<>();
            JSONArray titles = row.getJSONArray("podcasts");
            for (int j = 0; j < titles.length(); j++) {
                Podcast podcast = podcast(titles.getString(j));
                if (podcast != null) group.podcasts.add(podcast);
            }
            group.image = group.podcasts.isEmpty() ? "" : group.podcasts.get(0).image;
            grouped.addAll(group.podcasts);
            all.add(group);
        }
        List<Podcast> shown = new ArrayList<>(all);
        for (Podcast podcast : podcasts) if (!grouped.contains(podcast)) shown.add(podcast);
        groups = Collections.unmodifiableList(all);
        folders = Collections.unmodifiableList(shown);
    }

    private void refreshGroups() throws IOException, JSONException {
        String text, tag;
        try {
            text = api.getIfChanged("/api/v1/groups", groupsTag);
            tag = api.etag;
        } catch (Api.Refused e) {
            // An older YAPM has none
            if (e.status != 404) throw e;
            if (groups.isEmpty()) return;
            text = "[]";
            tag = "";
        }
        if (text == null) return;
        useGroups(text);
        groupsTag = tag;
        write("groups", text);
    }

    /** Makes one if the id is 0. Returns its id */
    long saveGroup(long id, String name, List<String> titles) throws IOException, JSONException {
        JSONObject body = new JSONObject().put("name", name).put("podcasts", new JSONArray(titles));
        return changeGroups(() -> api.post("/api/v1/groups" + (id == 0 ? "" : "/" + id), body)).getLong("id");
    }

    void deleteGroup(long id) throws IOException, JSONException {
        changeGroups(() -> api.delete("/api/v1/groups/" + id));
    }

    private interface Request {
        String send() throws IOException;
    }

    /** YAPM answers with all groups */
    private JSONObject changeGroups(Request request) throws IOException, JSONException {
        JSONObject answer;
        try {
            answer = new JSONObject(request.send());
        } catch (Api.Refused e) {
            throw e;
        } catch (IOException e) {
            throw new IOException("Can't reach YAPM, so this was not saved");
        }
        String text = answer.getJSONArray("groups").toString();
        useGroups(text);
        groupsTag = "";
        write("groups", text);
        return answer;
    }

    /* The order of each list, which is the same on the web page */

    private void useOrder(JSONObject answer) throws JSONException {
        JSONArray list = answer.optJSONArray("oldest_first");
        Set<String> names = list == null ? null : new HashSet<>();
        for (int i = 0; list != null && i < list.length(); i++) names.add(list.getString(i));
        oldestFirst = names;
        write("order", list == null ? "{}" : new JSONObject().put("oldest_first", list).toString());
    }

    boolean canChangeOrder() {
        return oldestFirst != null;
    }

    boolean isOldestFirst(String list) {
        Set<String> names = oldestFirst;
        if (names != null) return names.contains(isEverything(list) ? "" : list);
        Podcast from = group(list) == null ? podcast(list) : group(list);
        return from != null && from.oldestFirst;
    }

    void changeOrder(String list, boolean oldest) throws IOException, JSONException {
        JSONObject body = new JSONObject().put("list", isEverything(list) ? "" : list).put("oldest_first", oldest);
        try {
            useOrder(new JSONObject(api.post("/api/v1/order", body)));
        } catch (Api.Refused e) {
            throw e;
        } catch (IOException e) {
            throw new IOException("Can't reach YAPM, so this was not saved");
        }
    }

    /* The speed of each podcast, which is the same on the web page */

    private synchronized void useSpeeds(JSONObject answer) throws JSONException {
        JSONObject list = answer.optJSONObject("speeds");
        write("speeds", list == null ? "{}" : new JSONObject().put("speeds", list).toString());
        Map<String, Float> fresh = list == null ? null : new HashMap<>();
        if (list != null) {
            for (String podcast : keys(list)) fresh.put(podcast, (float) list.getDouble(podcast));
            // YAPM does not know about these yet
            for (String podcast : keys(speedChanges)) {
                if (speedChanges.isNull(podcast)) fresh.remove(podcast);
                else fresh.put(podcast, (float) speedChanges.getDouble(podcast));
            }
        }
        speeds = fresh;
    }

    boolean canSaveSpeeds() {
        return speeds != null;
    }

    /** Null if it has none */
    Float ownSpeed(String podcast) {
        Map<String, Float> all = speeds;
        return all == null ? null : all.get(podcast);
    }

    /** Also the same on the web page, as soon as sendChanges reaches YAPM. Null removes it */
    synchronized void setOwnSpeed(String podcast, Float speed) {
        if (speeds == null) return;
        Map<String, Float> fresh = new HashMap<>(speeds);
        if (speed == null) fresh.remove(podcast);
        else fresh.put(podcast, speed);
        speeds = fresh;
        try {
            // Through text, because 1.1 would become 1.10000002
            speedChanges.put(podcast, speed == null ? JSONObject.NULL : (Object) Double.valueOf(speed.toString()));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        write("speed-changes", speedChanges.toString());
    }

    private void sendSpeeds() throws IOException, JSONException {
        List<String> podcasts;
        synchronized (this) {
            podcasts = keys(speedChanges);
        }
        for (String podcast : podcasts) {
            Object speed;
            synchronized (this) {
                speed = speedChanges.opt(podcast);
            }
            // Logging out can empty it in the meantime
            if (speed == null) continue;
            String answer = null;
            try {
                answer = api.post("/api/v1/speed", new JSONObject().put("podcast", podcast).put("speed", speed));
            } catch (Api.Refused e) {
                // The podcast was removed
                if (e.status != 400 && e.status != 404) throw e;
            }
            synchronized (this) {
                // It may have changed again in the meantime
                if (speed.equals(speedChanges.opt(podcast))) speedChanges.remove(podcast);
                write("speed-changes", speedChanges.toString());
                if (answer != null) useSpeeds(new JSONObject(answer));
            }
        }
    }

    /** Also if the group was deleted while it played */
    private boolean isEverything(String list) {
        return list.isEmpty() || (group(list) == null && list.matches(Group.PREFIX + "[0-9]+"));
    }

    List<Podcast> podcastsByName() {
        List<Podcast> all = new ArrayList<>(podcasts);
        all.sort((one, other) -> one.title.compareToIgnoreCase(other.title));
        return all;
    }

    /** Null if the list is not a group, or one that was deleted */
    Group group(String list) {
        for (Group group : groups) if (group.list().equals(list)) return group;
        return null;
    }

    static int unplayed(Podcast podcast, Map<String, Integer> counts) {
        if (!(podcast instanceof Group)) return counts.getOrDefault(podcast.title, 0);
        int sum = 0;
        for (Podcast one : ((Group) podcast).podcasts) sum += counts.getOrDefault(one.title, 0);
        return sum;
    }

    private synchronized void useProgress(String text) throws JSONException {
        JSONArray list = new JSONArray(text);
        Map<Long, Place> fresh = new HashMap<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            fresh.put(row.getLong("id"), new Place(row.optInt("position"), row.optBoolean("played")));
        }
        // What is not sent yet is newer
        for (String key : keys(unsaved)) {
            long id = Long.parseLong(key);
            JSONObject change = unsaved.getJSONObject(key);
            Place place = fresh.containsKey(id) ? fresh.get(id) : START;
            fresh.put(id, new Place(change.optInt("position", place.position), change.optBoolean("played", place.played)));
        }
        places.keySet().retainAll(fresh.keySet());
        places.putAll(fresh);
    }

    private synchronized void useQueue(String text) throws JSONException {
        List<Long> ids = numbers(new JSONArray(text));
        for (int i = 0; i < queueChanges.length(); i++) {
            JSONObject change = queueChanges.getJSONObject(i);
            ids = changed(ids, change.getString("action"), numbers(change.getJSONArray("episodes")), change.optInt("step"));
        }
        queue = Collections.unmodifiableList(ids);
    }

    /** JSON's null would become the word null */
    private static String text(JSONObject row, String name) {
        return row.isNull(name) ? "" : row.optString(name);
    }

    private static List<String> keys(JSONObject object) {
        List<String> names = new ArrayList<>();
        for (java.util.Iterator<String> all = object.keys(); all.hasNext(); ) names.add(all.next());
        return names;
    }

    private static List<Long> numbers(JSONArray list) throws JSONException {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) ids.add(list.getLong(i));
        return ids;
    }

    /* Talking to YAPM. Everything here waits for the network, so never call it from the screen */

    void pair(String address, String code, String name) throws IOException, JSONException {
        String clean = Api.cleanAddress(address);
        if (clean.isEmpty()) throw new IOException("Type YAPM's address first");
        String oldAddress = api.address, oldKey = api.key;
        try {
            api.address = clean;
            api.key = "";
            JSONObject body = new JSONObject().put("code", code.replaceAll("\\D", "")).put("name", name);
            JSONObject answer = new JSONObject(api.post("/api/v1/pair", body));
            api.key = answer.getString("key");
        } catch (IOException | JSONException e) {
            api.address = oldAddress;
            api.key = oldKey;
            throw e;
        }
        // Another YAPM has other episodes behind the same numbers
        if (!clean.equals(oldAddress) && !oldAddress.isEmpty()) forget();
        // Links to the audio belong to the key
        episodesTag = podcastsTag = groupsTag = "";
        write("login", new JSONObject().put("address", api.address).put("key", api.key).toString());
    }

    /** The same YAPM at another address. Only switches if it answers there and knows this phone */
    void changeAddress(String typed) throws IOException, JSONException {
        Api fresh = new Api();
        fresh.address = Api.cleanAddress(typed);
        fresh.key = api.key;
        if (fresh.address.isEmpty()) throw new Api.Refused(0, "Type YAPM's address first");
        try {
            if (!new JSONObject(fresh.get("/api/v1/")).optString("name").equals("YAPM")) throw new JSONException("Not YAPM");
        } catch (Api.Refused e) {
            // Not passed on as it is, because this says nothing about the address in use
            throw new Api.Refused(0, e.status == 401 ? "This is another YAPM. Log out first to use it" : "That is not YAPM");
        } catch (JSONException e) {
            throw new Api.Refused(0, "That is not YAPM");
        } catch (IOException e) {
            throw new Api.Refused(0, "Can't reach YAPM at this address. The old one is kept");
        }
        write("login", new JSONObject().put("address", fresh.address).put("key", api.key).toString());
        api.address = fresh.address;
    }

    void logOut() {
        try {
            api.post("/api/v1/unpair", new JSONObject());
        } catch (IOException e) {
            // Can still be removed in YAPM's settings
        }
        String address = api.address;
        forget();
        api.key = "";
        try {
            write("login", new JSONObject().put("address", address).toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private synchronized void forget() {
        for (String name : new String[] {"episodes", "podcasts", "groups", "progress", "queue", "queue-changes", "unsaved", "listening", "order", "speeds", "speed-changes", "tags"}) new File(folder, name + ".json").delete();
        File[] files = audioFolder.listFiles();
        if (files != null) for (File file : files) file.delete();
        unsaved = new JSONObject();
        queueChanges = new JSONArray();
        speedChanges = new JSONObject();
        listening = new JSONObject();
        listeningNow = null;
        episodes = Collections.emptyList();
        byId = Collections.emptyMap();
        podcasts = Collections.emptyList();
        groups = Collections.emptyList();
        folders = Collections.emptyList();
        groupsText = "[]";
        queue = Collections.emptyList();
        onPhone = Collections.emptySet();
        places.clear();
        episodesTag = podcastsTag = groupsTag = "";
        settings = new JSONObject();
        oldestFirst = null;
        speeds = null;
    }

    void refresh() throws IOException, JSONException {
        try {
            sendChanges();
            JSONObject status = new JSONObject(api.get("/api/v1/"));
            playedPercent = status.optInt("played_percent", 95);
            write("played-percent", "" + playedPercent);
            canSkipSilence = status.optBoolean("can_skip_silence");
            write("can-skip-silence", "" + canSkipSilence);
            canEditGroups = status.optBoolean("can_edit_groups");
            write("can-edit-groups", "" + canEditGroups);
            useOrder(status);
            useSpeeds(status);
            String text = api.getIfChanged("/api/v1/podcasts", podcastsTag);
            if (text != null) {
                usePodcasts(text);
                podcastsTag = api.etag;
                write("podcasts", text);
            }
            refreshGroups();
            text = api.getIfChanged("/api/v1/episodes", episodesTag);
            if (text != null) {
                useEpisodes(text);
                episodesTag = api.etag;
                write("episodes", text);
            }
            write("tags", new JSONObject().put("episodes", episodesTag).put("podcasts", podcastsTag).put("groups", groupsTag).toString());
            text = api.get("/api/v1/progress");
            useProgress(text);
            write("progress", text);
            text = api.get("/api/v1/queue");
            useQueue(text);
            write("queue", text);
            offline = false;
        } catch (IOException e) {
            offline = !(e instanceof Api.Refused);
            throw e;
        }
    }

    /** Sends what YAPM has not heard yet. Returns the episodes that another device plays now */
    Set<Long> sendChanges() throws IOException, JSONException {
        Set<Long> taken = new HashSet<>();
        synchronized (this) {
            if (listening.length() > 0) write("listening", listening.toString());
        }
        try {
            Map<String, String> sent = new HashMap<>();
            JSONArray list = new JSONArray();
            synchronized (this) {
                for (String key : keys(unsaved)) {
                    JSONObject change = unsaved.getJSONObject(key);
                    sent.put(key, change.toString());
                    JSONObject row = new JSONObject().put("id", Long.parseLong(key));
                    if (change.has("position")) {
                        row.put("position", change.getInt("position"));
                        row.put("age", Math.max(0, System.currentTimeMillis() - change.getLong("time")) / 1000.0);
                        row.put("claim", change.optBoolean("claim"));
                    }
                    if (change.has("played")) row.put("played", change.getBoolean("played"));
                    list.put(row);
                }
            }
            if (list.length() > 0) {
                JSONArray results = new JSONObject(api.post("/api/v1/progress", new JSONObject().put("episodes", list))).getJSONArray("episodes");
                for (int i = 0; i < results.length(); i++) {
                    if (results.getJSONObject(i).optBoolean("taken")) taken.add(results.getJSONObject(i).getLong("id"));
                }
                synchronized (this) {
                    // Something newer may have been added in the meantime
                    for (Map.Entry<String, String> entry : sent.entrySet()) {
                        JSONObject now = unsaved.optJSONObject(entry.getKey());
                        if (now != null && now.toString().equals(entry.getValue())) unsaved.remove(entry.getKey());
                    }
                    write("unsaved", unsaved.toString());
                }
            }
            sendQueue();
            sendSpeeds();
            sendListening();
            offline = false;
        } catch (IOException e) {
            offline = !(e instanceof Api.Refused);
            throw e;
        }
        return taken;
    }

    /** YAPM keeps the highest total of each row, so it does no harm if one is sent twice */
    private void sendListening() throws IOException, JSONException {
        Map<String, String> sent = new HashMap<>();
        JSONArray list = new JSONArray();
        synchronized (this) {
            for (String id : keys(listening)) {
                if (list.length() == 200) break;
                sent.put(id, listening.getJSONObject(id).toString());
                list.put(new JSONObject(sent.get(id)));
            }
        }
        if (list.length() == 0) return;
        try {
            api.post("/api/v1/listening", new JSONObject().put("listening", list));
        } catch (Api.Refused e) {
            // An older YAPM does not know it. They stay here until it is updated
            if (e.status == 404 || e.status == 405) return;
            // Rows that YAPM does not understand would be in the way forever
            if (e.status != 400) throw e;
        }
        synchronized (this) {
            for (Map.Entry<String, String> entry : sent.entrySet()) {
                JSONObject now = listening.optJSONObject(entry.getKey());
                if (now != null && now.toString().equals(entry.getValue())) listening.remove(entry.getKey());
            }
            write("listening", listening.toString());
        }
    }

    private void sendQueue() throws IOException, JSONException {
        while (true) {
            JSONObject change;
            synchronized (this) {
                if (queueChanges.length() == 0) return;
                change = queueChanges.getJSONObject(0);
            }
            String answer = null;
            try {
                answer = api.post("/api/v1/queue", change);
            } catch (Api.Refused e) {
                // A change that YAPM does not understand would be in the way forever
                if (e.status != 400) throw e;
            }
            synchronized (this) {
                // Logging out can empty it in the meantime
                if (queueChanges.length() > 0) queueChanges.remove(0);
                write("queue-changes", queueChanges.toString());
                if (answer != null) {
                    useQueue(answer);
                    write("queue", answer);
                }
            }
        }
    }

    /** Tells YAPM that the episode plays here now */
    Taken takeOver(long id) throws IOException, JSONException {
        sendChanges();
        JSONObject answer = new JSONObject(api.post("/api/v1/episodes/" + id + "/play", new JSONObject()));
        return new Taken(answer.optInt("position"), answer.optBoolean("other"));
    }

    void downloadToServer(long id) throws IOException {
        api.post("/api/v1/episodes/" + id + "/download", new JSONObject());
    }

    /** For the last days, or everything if days is 0 */
    JSONObject loadStats(int days) throws IOException, JSONException {
        try {
            // What was played here a moment ago counts too
            sendListening();
            return new JSONObject(api.get("/api/v1/listening?days=" + days));
        } catch (Api.Refused e) {
            if (e.status == 404 || e.status == 405) throw new Api.Refused(e.status, "This YAPM is too old for that. Update it first");
            throw e;
        } catch (IOException e) {
            throw new IOException("Can't reach YAPM");
        }
    }

    void loadSettings() throws IOException, JSONException {
        useSettings(null, null);
    }

    void changeSetting(String name, Object value) throws IOException, JSONException {
        useSettings("/api/v1/settings", new JSONObject().put(name, value));
    }

    /** default, all, none or a number */
    void changeLimit(String podcast, Object limit) throws IOException, JSONException {
        useSettings("/api/v1/podcasts/" + podcast + "/download-limit", new JSONObject().put("limit", limit));
    }

    /** YAPM answers every change with all of its settings */
    private void useSettings(String path, JSONObject change) throws IOException, JSONException {
        try {
            JSONObject fresh = new JSONObject(change == null ? api.get("/api/v1/settings") : api.post(path, change));
            playedPercent = fresh.getInt("played_percent");
            settings = fresh;
        } catch (Api.Refused e) {
            if (e.status == 404) throw new Api.Refused(404, change == null ? "This YAPM is too old for that. Update it first" : "YAPM can't find it anymore");
            throw e;
        } catch (IOException e) {
            throw new IOException("Can't reach YAPM");
        }
        write("played-percent", "" + playedPercent);
    }

    /* What happens on the phone. These only save it here, sendChanges does the rest */

    synchronized void setPosition(long id, int position, boolean claim) {
        places.put(id, new Place(position, place(id).played));
        try {
            JSONObject change = change(id);
            // Stays claimed until it is sent
            change.put("position", position).put("time", System.currentTimeMillis()).put("claim", claim || change.optBoolean("claim"));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        write("unsaved", unsaved.toString());
    }

    /** In seconds: how long it really played, and what the speed and skipping silence saved. Only written to the phone when it is sent */
    synchronized void addListening(long id, double seconds, double speedSaved, double silenceSaved) {
        try {
            String day = LocalDate.now().toString();
            if (listeningNow == null || listeningNow.getLong("episode") != id || !listeningNow.getString("day").equals(day)) {
                listeningNow = new JSONObject().put("id", UUID.randomUUID().toString()).put("day", day).put("episode", id);
            }
            listeningNow.put("seconds", listeningNow.optDouble("seconds", 0) + seconds)
                .put("speed_saved", listeningNow.optDouble("speed_saved", 0) + Math.max(speedSaved, 0))
                .put("silence_saved", listeningNow.optDouble("silence_saved", 0) + silenceSaved);
            // Back in, if it was sent in the meantime
            listening.put(listeningNow.getString("id"), listeningNow);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** From YAPM, so there is nothing to send */
    synchronized void usePosition(long id, int position) {
        places.put(id, new Place(position, place(id).played));
    }

    synchronized void setPlayed(Collection<Long> ids, boolean played) {
        try {
            for (long id : ids) {
                places.put(id, new Place(place(id).position, played));
                change(id).put("played", played);
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        write("unsaved", unsaved.toString());
    }

    private JSONObject change(long id) throws JSONException {
        JSONObject change = unsaved.optJSONObject("" + id);
        if (change == null) unsaved.put("" + id, change = new JSONObject());
        return change;
    }

    synchronized void changeQueue(String action, List<Long> ids, int step) {
        try {
            queueChanges.put(new JSONObject().put("action", action).put("episodes", new JSONArray(ids)).put("step", step));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        queue = Collections.unmodifiableList(changed(queue, action, ids, step));
        write("queue-changes", queueChanges.toString());
    }

    /** The same rules as YAPM has */
    static List<Long> changed(List<Long> old, String action, List<Long> ids, int step) {
        List<Long> fresh = new ArrayList<>(old);
        if (action.equals("move")) {
            for (Long id : ids) {
                int place = fresh.indexOf(id);
                if (place < 0) continue;
                fresh.remove(place);
                fresh.add(Math.min(Math.max(place + step, 0), fresh.size()), id);
            }
            return fresh;
        }
        fresh.removeAll(ids);
        if (action.equals("add")) fresh.addAll(ids);
        if (action.equals("next")) fresh.addAll(0, ids);
        return fresh;
    }

    /* Files on the phone */

    File file(long id) {
        return new File(audioFolder, id + ".audio");
    }

    void findFiles() {
        Set<Long> found = new HashSet<>();
        String[] names = audioFolder.list();
        if (names != null) for (String name : names) {
            if (name.endsWith(".audio")) found.add(Long.parseLong(name.substring(0, name.length() - 6)));
        }
        onPhone = found;
    }

    void download(Episode episode, Api.Progress progress) throws IOException {
        api.download(episode.audio, file(episode.id), progress);
    }

    void deleteFile(long id) {
        file(id).delete();
        detailsFile(id).delete();
        findFiles();
    }

    private File detailsFile(long id) {
        return new File(audioFolder, id + ".json");
    }

    /** Description and chapters. Kept on the phone if the episode is */
    JSONObject details(long id) throws IOException, JSONException {
        File file = detailsFile(id);
        try {
            String text = api.get("/api/v1/episodes/" + id);
            JSONObject details = new JSONObject(text);
            if (file(id).exists()) {
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(text.getBytes("UTF-8"));
                }
            }
            return details;
        } catch (IOException e) {
            if (!file.exists()) throw e;
            try (InputStream in = new FileInputStream(file)) {
                return new JSONObject(Api.readText(in));
            }
        }
    }

    /** Makes YAPM look for the pauses if it did not yet. Returns null if it is still looking, and otherwise
     *  silence, which is null if there is nothing to use. stream is the code of a stream, or empty */
    JSONObject askForSilence(long id, String stream) throws IOException, JSONException {
        JSONObject answer = new JSONObject(api.post("/api/v1/episodes/" + id + "/silence", new JSONObject().put("stream", stream)));
        if (answer.getBoolean("pending")) return null;
        // Also keeps it on the phone if the episode is
        if (stream.isEmpty()) details(id);
        return answer;
    }

    /* Looking things up */

    Episode episode(long id) {
        return byId.get(id);
    }

    Place place(long id) {
        Place place = places.get(id);
        return place == null ? START : place;
    }

    Podcast podcast(String title) {
        for (Podcast podcast : podcasts) if (podcast.title.equals(title)) return podcast;
        return null;
    }

    /** For the home page, so always the newest first */
    List<Episode> newest(Group group, int count) {
        List<Episode> list = new ArrayList<>();
        for (Episode episode : episodes) {
            if (list.size() == count) break;
            if (group.has(episode.podcast)) list.add(episode);
        }
        return list;
    }

    Map<String, Integer> countUnplayed() {
        Map<String, Integer> counts = new HashMap<>();
        for (Episode episode : episodes) {
            if (!place(episode.id).played) counts.put(episode.podcast, (counts.containsKey(episode.podcast) ? counts.get(episode.podcast) : 0) + 1);
        }
        return counts;
    }

    List<Episode> queued() {
        List<Episode> list = new ArrayList<>();
        for (long id : queue) if (byId.get(id) != null) list.add(byId.get(id));
        return list;
    }

    /** In the order they are shown and played. An empty podcast means all of them */
    List<Episode> list(String podcast, int filter, String search) {
        String[] words = searchable(search).trim().split("\\s+");
        List<Episode> list = new ArrayList<>();
        Group group = group(podcast);
        boolean all = isEverything(podcast);
        for (Episode episode : episodes) {
            if (!all && !(group == null ? episode.podcast.equals(podcast) : group.has(episode.podcast))) continue;
            if ((filter & UNPLAYED) != 0 && place(episode.id).played) continue;
            if ((filter & ON_PHONE) != 0 && !onPhone.contains(episode.id)) continue;
            if (!search.isEmpty() && !hasAll(wordsOf(episode), words)) continue;
            list.add(episode);
        }
        if (isOldestFirst(podcast)) Collections.reverse(list);
        return list;
    }

    private static String wordsOf(Episode episode) {
        if (episode.words == null) episode.words = searchable(episode.title + " " + episode.podcast);
        return episode.words;
    }

    private static boolean hasAll(String text, String[] words) {
        for (String word : words) if (!text.contains(word)) return false;
        return true;
    }

    /** Without accents and apostrophes, which are hard to type on a keypad */
    static String searchable(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("[\\u0300-\\u036f'‘’]", "").toLowerCase();
    }

    /**
     * The queue goes first, even streams. Then the list goes on after the episode from before the
     * queue. Something saved on the phone is never followed by a stream, because of mobile data.
     */
    Episode next(Episode current, long before, Set<Long> done, String podcast, int filter) {
        for (Episode episode : queued()) if (episode.id != current.id && canPlay(episode)) return episode;
        boolean onlySaved = (filter & ON_PHONE) != 0 || onPhone.contains(before);
        boolean past = false;
        for (Episode episode : list(podcast, ALL, "")) {
            boolean fits = !((filter & UNPLAYED) != 0 && place(episode.id).played) && !(onlySaved && !onPhone.contains(episode.id));
            if (past && fits && episode.id != current.id && !done.contains(episode.id) && canPlay(episode)) return episode;
            if (episode.id == before) past = true;
        }
        return null;
    }

    boolean canPlay(Episode episode) {
        return !offline || onPhone.contains(episode.id);
    }

    /** Episodes of the same podcast that came out before this one, and would change */
    List<Long> older(Episode episode, boolean played) {
        List<Long> ids = new ArrayList<>();
        boolean past = false;
        for (Episode other : episodes) {
            if (past && other.podcast.equals(episode.podcast) && place(other.id).played != played) ids.add(other.id);
            if (other.id == episode.id) past = true;
        }
        return ids;
    }

    static List<Long> only(long id) {
        return Arrays.asList(id);
    }
}
