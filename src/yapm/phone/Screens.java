package yapm.phone;

import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.Html;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/** Every screen except the player */
class Screens {
    /** Looks like the keypad, so it also shows what the keys do everywhere else */
    static class Home extends Screen {
        private TextView play, left;
        private TextView speed, sleep;

        Home(MainActivity window) {
            super(window);
        }

        @Override
        String title() {
            return "YAPM";
        }

        @Override
        View make() {
            LinearLayout all = look.box(true);
            TextView queue = null;
            Object[][] keys = {
                {"1", "Latest", KeyEvent.KEYCODE_1}, {"2", "Podcasts", KeyEvent.KEYCODE_2}, {"3", "Queue", KeyEvent.KEYCODE_3},
                {"4", "−30", KeyEvent.KEYCODE_4}, {"5", "Play", KeyEvent.KEYCODE_5}, {"6", "+30", KeyEvent.KEYCODE_6},
                {"7", "Slower", KeyEvent.KEYCODE_7}, {"8", "Sleep", KeyEvent.KEYCODE_8}, {"9", "Faster", KeyEvent.KEYCODE_9},
                {"*", "Player", KeyEvent.KEYCODE_STAR}, {"0", "Search", KeyEvent.KEYCODE_0}, {"#", "Menu", KeyEvent.KEYCODE_POUND}};
            LinearLayout row = null;
            for (int i = 0; i < keys.length; i++) {
                if (i % 3 == 0) all.addView(look.sized(row = look.box(false), Look.FILL, 0, 1));
                TextView key = look.text((String) keys[i][0], 13, Look.ORANGE, true);
                TextView label = look.text((String) keys[i][1], 15, Look.TEXT, true);
                label.setSingleLine();
                key.setGravity(Gravity.CENTER);
                label.setGravity(Gravity.CENTER);
                LinearLayout tile = look.box(true, key, label);
                tile.setGravity(Gravity.CENTER);
                tile.setMinimumHeight(look.dp(48));
                tile.setBackground(look.touchable(Look.PANEL, 0, 10));
                tile.setFocusable(true);
                int code = (Integer) keys[i][2];
                tile.setOnClickListener((view) -> window.press(code));
                row.addView(look.sized(tile, 0, Look.FILL, 1, 3, 3, 3, 3));
                if (i == 0) first = tile;
                if (i == 2) queue = label;
                if (i == 4) play = label;
                if (i == 7) sleep = label;
            }
            left = queue;
            all.setPadding(look.dp(5), look.dp(5), look.dp(5), look.dp(5));
            return all;
        }

        private View first;

        @Override
        void focus() {
            view();
            if (view().findFocus() == null) first.requestFocus();
        }

        @Override
        void update(int what) {
            view();
            Look.set(play, app.player.isPlaying() ? "Pause" : "Play");
            String timer = app.player.sleepText();
            Look.set(sleep, timer.equals("Off") ? "Sleep" : timer);
            int waiting = app.library.queue.size();
            Look.set(left, waiting == 0 ? "Queue" : "Queue " + waiting);
        }

        @Override
        void menu() {
            new Menu(window, "YAPM")
                .add("Refresh", this::refresh)
                .add("On this phone", () -> window.open(new Episodes(window, "", Library.ON_PHONE)))
                .add("Stats", () -> window.open(new Stats(window)))
                .add("Settings", () -> window.open(new Settings(window))).open();
        }
    }

    /* Lists */

    static abstract class EpisodeList extends Screen {
        ListView list;
        TextView empty;
        List<Episode> shown = Collections.emptyList();
        private final BaseAdapter rows = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int place) {
                return shown.get(place);
            }

            @Override
            public long getItemId(int place) {
                return shown.get(place).id;
            }

            @Override
            public boolean hasStableIds() {
                return true;
            }

            @Override
            public View getView(int place, View old, ViewGroup parent) {
                Row row = old == null ? new Row(look) : (Row) old.getTag();
                row.fill(app, shown.get(place));
                return row.view;
            }
        };

        EpisodeList(MainActivity window) {
            super(window);
        }

        abstract List<Episode> find();

        abstract String emptyText();

        ListView makeList() {
            list = plainList(look);
            list.setAdapter(rows);
            list.setOnItemClickListener((parent, view, place, id) -> pick(shown.get(place)));
            list.setOnItemLongClickListener((parent, view, place, id) -> {
                window.episodeMenu(shown.get(place), this::addChoices);
                return true;
            });
            empty = look.text("", 14, Look.QUIET, false);
            empty.setPadding(look.dp(14), look.dp(14), look.dp(14), look.dp(14));
            Look.show(empty, false);
            return list;
        }

        abstract void pick(Episode episode);

        @Override
        void update(int what) {
            view();
            if (what == App.TIME) return;
            if (what == App.LISTS) {
                shown = find();
                Look.set(empty, emptyText());
                Look.show(empty, shown.isEmpty());
            }
            rows.notifyDataSetChanged();
        }

        @Override
        void focus() {
            view();
            list.requestFocus();
        }

        @Override
        void menu() {
            int place = list.getSelectedItemPosition();
            if (place >= 0 && place < shown.size()) window.episodeMenu(shown.get(place), this::addChoices);
            else refresh();
        }

        /** What this list has at the end of the menu */
        void addChoices(Menu menu) {
        }
    }

    static ListView plainList(Look look) {
        ListView list = new ListView(look.context);
        list.setSelector(look.touchable(0, 0, 8));
        list.setDivider(new ColorDrawable(0));
        list.setDividerHeight(0);
        list.setPadding(look.dp(4), look.dp(2), look.dp(4), look.dp(2));
        list.setClipToPadding(false);
        list.setItemsCanFocus(false);
        return list;
    }

    static class Row {
        final LinearLayout view;
        final ImageView cover;
        final TextView title, meta;

        Row(Look look) {
            cover = look.cover(42, 6);
            title = look.text("", 14, Look.TEXT, true);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            meta = look.text("", 12, Look.QUIET, false);
            meta.setSingleLine();
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            view = look.box(false, cover, look.sized(look.box(true, title, meta), 0, Look.FIT, 1, 10, 0, 0, 0));
            view.setPadding(look.dp(7), look.dp(7), look.dp(7), look.dp(7));
            view.setTag(this);
        }

        void fill(App app, Episode episode) {
            Library library = app.library;
            Library.Place place = library.place(episode.id);
            boolean playing = app.player.current != null && app.player.current.id == episode.id;
            Look.set(title, episode.title);
            title.setTextColor(playing ? Look.ORANGE : place.played ? Look.QUIET : Look.TEXT);
            // What matters first, because the end does not always fit
            List<String> parts = new ArrayList<>();
            String saving = app.downloads.text(episode.id);
            if (!saving.isEmpty()) parts.add(saving);
            if (place.played) parts.add("Played");
            if (library.onPhone.contains(episode.id)) parts.add("On phone");
            if (!place.played && place.position > 0 && episode.length > place.position) parts.add(minutes(episode.length - place.position) + " left");
            else if (episode.length > 0) parts.add(minutes(episode.length));
            parts.add(episode.date);
            parts.add(episode.podcast);
            Look.set(meta, String.join(" · ", parts));
            app.pictures.show(cover, episode.image);
        }

        static String minutes(int seconds) {
            return Math.max(1, Math.round(seconds / 60f)) + " min";
        }
    }

    static class Episodes extends EpisodeList {
        private static final String[] NAMES = {"All", "Unplayed", "On phone"};
        private final String podcast;
        private int filter;
        private final TextView[] chips = new TextView[3];
        private TextView order;

        Episodes(MainActivity window, String podcast) {
            this(window, podcast, Library.ALL);
        }

        Episodes(MainActivity window, String podcast, int filter) {
            super(window);
            this.podcast = podcast;
            this.filter = filter;
        }

        @Override
        String title() {
            Group group = app.library.group(podcast);
            return podcast.isEmpty() ? "Latest" : group == null ? podcast : group.title;
        }

        @Override
        View make() {
            LinearLayout row = look.box(false);
            for (int i = 0; i < 3; i++) {
                int choice = i;
                chips[i] = look.text(NAMES[i], 13, Look.TEXT, true);
                chips[i].setGravity(Gravity.CENTER);
                // Left and right do this on the keypad
                chips[i].setOnClickListener((view) -> choose(choice));
                chips[i].setFocusable(false);
                row.addView(look.sized(chips[i], 0, 30, 1, 3, 0, 3, 0));
            }
            // Shows the order. The keypad changes it in the menu
            order = look.text("", 17, Look.QUIET, true);
            order.setGravity(Gravity.CENTER);
            order.setFocusable(false);
            order.setOnClickListener((view) -> {
                if (app.library.canChangeOrder()) window.changeOrder(podcast, this::showFromTop);
            });
            row.addView(look.sized(order, 30, 30, 0));
            row.setPadding(look.dp(5), look.dp(6), look.dp(5), look.dp(4));
            ListView made = makeList();
            showFilter();
            return look.box(true, row, empty, look.sized(made, Look.FILL, 0, 1));
        }

        @Override
        void update(int what) {
            super.update(what);
            boolean oldest = app.library.isOldestFirst(podcast);
            Look.set(order, oldest ? "↑" : "↓");
            order.setContentDescription(oldest ? "Oldest first" : "Newest first");
        }

        @Override
        void addChoices(Menu menu) {
            window.addOrder(menu, podcast, this::showFromTop);
        }

        private void choose(int choice) {
            filter = choice;
            showFilter();
            showFromTop();
        }

        /** In this order, because a list stays with the episode that was chosen */
        private void showFromTop() {
            update(App.LISTS);
            list.setSelection(0);
        }

        private void showFilter() {
            for (int i = 0; i < 3; i++) {
                chips[i].setBackground(look.shape(i == filter ? Look.TEXT : 0, i == filter ? Look.TEXT : Look.BORDER, 1, 15));
                chips[i].setTextColor(i == filter ? Look.GROUND_DEEP : Look.TEXT);
            }
        }

        @Override
        boolean key(KeyEvent event) {
            int code = event.getKeyCode();
            if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) choose((filter + (code == KeyEvent.KEYCODE_DPAD_LEFT ? 2 : 1)) % 3);
            return true;
        }

        @Override
        List<Episode> find() {
            return app.library.list(podcast, filter, "");
        }

        @Override
        String emptyText() {
            if (filter == Library.ON_PHONE) return "Nothing saved on this phone. Press # on an episode to save it.";
            if (app.refreshing || !app.loaded) return "Loading";
            return filter == Library.UNPLAYED ? "Everything is played." : "No episodes to show.";
        }

        @Override
        void pick(Episode episode) {
            window.play(episode, podcast, filter);
        }
    }

    static class Queue extends EpisodeList {
        Queue(MainActivity window) {
            super(window);
        }

        @Override
        String title() {
            return "Queue";
        }

        @Override
        View make() {
            ListView made = makeList();
            return look.box(true, empty, look.sized(made, Look.FILL, 0, 1));
        }

        @Override
        List<Episode> find() {
            return app.library.queued();
        }

        @Override
        String emptyText() {
            return "The queue is empty. Press # on an episode to add it.";
        }

        @Override
        void pick(Episode episode) {
            app.player.pickQueued(episode);
            window.openPlayer();
        }
    }

    static class Search extends EpisodeList {
        private EditText field;

        Search(MainActivity window) {
            super(window);
        }

        @Override
        String title() {
            return "Search";
        }

        @Override
        View make() {
            field = field(look, "Search episodes", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            field.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence text, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable text) {
                    update(App.LISTS);
                    list.setSelection(0);
                }
            });
            field.setOnEditorActionListener((view, action, event) -> {
                window.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
                if (!shown.isEmpty()) list.requestFocus();
                return true;
            });
            ListView made = makeList();
            return look.box(true, look.sized(field, Look.FILL, 42, 0, 8, 8, 8, 4), empty, look.sized(made, Look.FILL, 0, 1));
        }

        @Override
        void focus() {
            view();
            if (field.getText().length() > 0 && !shown.isEmpty()) {
                list.requestFocus();
                return;
            }
            field.requestFocus();
            field.post(() -> window.getSystemService(InputMethodManager.class).showSoftInput(field, 0));
        }

        private String typed() {
            return field.getText().toString().trim();
        }

        @Override
        List<Episode> find() {
            return typed().isEmpty() ? Collections.emptyList() : app.library.list("", Library.ALL, typed());
        }

        @Override
        String emptyText() {
            return typed().isEmpty() ? "Type words from the title or the podcast." : "No episodes found.";
        }

        @Override
        void pick(Episode episode) {
            window.play(episode, "", Library.ALL);
        }
    }

    /** Groups and podcasts, or what is in one group */
    static class Podcasts extends Screen {
        /** Empty for all of them */
        private final String inside;
        private ListView list;
        private TextView empty;
        private List<Podcast> shown = Collections.emptyList();
        private Map<String, Integer> unplayed = Collections.emptyMap();
        private final BaseAdapter rows = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int place) {
                return shown.get(place);
            }

            @Override
            public long getItemId(int place) {
                return place;
            }

            @Override
            public View getView(int place, View old, ViewGroup parent) {
                Row row = old == null ? new Row(look) : (Row) old.getTag();
                Podcast podcast = shown.get(place);
                boolean all = podcast.list().equals(inside);
                int size = podcast instanceof Group ? ((Group) podcast).podcasts.size() : 0;
                Look.set(row.title, all ? "All episodes" : podcast.title);
                Look.set(row.meta, (podcast instanceof Group && !all ? size + (size == 1 ? " podcast · " : " podcasts · ") : "") + Library.unplayed(podcast, unplayed) + " unplayed");
                app.pictures.show(row.cover, podcast.image);
                return row.view;
            }
        };

        Podcasts(MainActivity window) {
            this(window, "");
        }

        Podcasts(MainActivity window, String inside) {
            super(window);
            this.inside = inside;
        }

        private void pick(Podcast podcast) {
            boolean folder = podcast instanceof Group && !podcast.list().equals(inside);
            window.open(folder ? new Podcasts(window, podcast.list()) : new Episodes(window, podcast.list()));
        }

        @Override
        String title() {
            Group group = app.library.group(inside);
            return group == null ? "Your podcasts" : group.title;
        }

        @Override
        View make() {
            list = plainList(look);
            list.setAdapter(rows);
            list.setOnItemClickListener((parent, view, place, id) -> pick(shown.get(place)));
            empty = look.text("Nothing here yet. Add podcasts on YAPM's web page.", 14, Look.QUIET, false);
            empty.setPadding(look.dp(14), look.dp(14), look.dp(14), look.dp(14));
            return look.box(true, empty, look.sized(list, Look.FILL, 0, 1));
        }

        @Override
        void focus() {
            view();
            list.requestFocus();
        }

        /** For the row that is chosen. An older YAPM can only change groups on its web page */
        @Override
        void menu() {
            if (!app.library.canEditGroups || app.library.podcasts.isEmpty()) {
                refresh();
                return;
            }
            int place = list.getSelectedItemPosition();
            Podcast podcast = place >= 0 && place < shown.size() ? shown.get(place) : null;
            Menu menu = new Menu(window, podcast == null ? title() : podcast.title);
            if (podcast instanceof Group) {
                window.addOrder(menu, podcast.list(), null);
                menu.add("Edit group", () -> window.open(new EditGroup(window, (Group) podcast)));
                menu.add("Delete group", () -> window.askDeleteGroup((Group) podcast));
            } else if (podcast != null) {
                window.addOrder(menu, podcast.list(), null);
                menu.add("Add to group", () -> window.groupMenu(podcast.title));
            }
            menu.add("New group", () -> window.open(new EditGroup(window, "")));
            menu.add("Refresh", this::refresh).open();
        }

        @Override
        void update(int what) {
            view();
            if (what == App.TIME) return;
            if (what == App.LISTS) {
                Group group = app.library.group(inside);
                shown = app.library.folders;
                if (group != null) {
                    // The group itself is all of its episodes
                    shown = new ArrayList<>(group.podcasts);
                    shown.add(0, group);
                }
                unplayed = app.library.countUnplayed();
                Look.show(empty, shown.isEmpty());
            }
            rows.notifyDataSetChanged();
        }
    }

    /* The rest */

    static EditText field(Look look, String hint, int type) {
        EditText field = new EditText(look.context);
        field.setHint(hint);
        field.setInputType(type);
        field.setSingleLine();
        field.setTextSize(15);
        field.setTypeface(look.regular);
        field.setTextColor(Look.TEXT);
        field.setHintTextColor(Look.BORDER);
        field.setBackground(look.touchable(Look.GROUND_DEEP, Look.BORDER, 8));
        field.setPadding(look.dp(12), 0, look.dp(12), 0);
        return field;
    }

    static class About extends Screen {
        private final Episode episode;
        private TextView words;

        About(MainActivity window, Episode episode) {
            super(window);
            this.episode = episode;
        }

        @Override
        String title() {
            return "About this episode";
        }

        @Override
        View make() {
            words = look.text("Loading", 14, Look.TEXT, false);
            LinearLayout all = look.box(true, look.text(episode.title, 17, Look.BRIGHT, true),
                look.sized(look.text(episode.podcast + " · " + episode.date, 12, Look.QUIET, false), Look.FILL, Look.FIT, 0, 0, 4, 0, 10), words);
            all.setPadding(look.dp(12), look.dp(10), look.dp(12), look.dp(14));
            ScrollView scroll = new ScrollView(window);
            scroll.addView(all);
            JSONObject[] details = new JSONObject[1];
            app.aside(() -> details[0] = app.library.details(episode.id), (problem) -> {
                CharSequence text = details[0] == null ? problem : Html.fromHtml(details[0].optString("description"), Html.FROM_HTML_MODE_COMPACT, (source) -> new ColorDrawable(0), null);
                words.setText(text == null || text.toString().trim().isEmpty() ? "This episode has no description." : text);
            });
            return scroll;
        }

        @Override
        void menu() {
            window.episodeMenu(episode);
        }
    }

    static class Login extends Screen {
        private EditText address, code;
        private TextView note;
        private boolean busy;

        Login(MainActivity window) {
            super(window);
        }

        @Override
        String title() {
            return "YAPM";
        }

        @Override
        boolean needsTitle() {
            return false;
        }

        @Override
        View make() {
            address = field(look, "192.168.1.20:8000", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            address.setText(app.library.api.address.replaceFirst("^http://", ""));
            address.setImeOptions(EditorInfo.IME_ACTION_NEXT);
            code = field(look, "8 numbers", InputType.TYPE_CLASS_PHONE);
            code.setImeOptions(EditorInfo.IME_ACTION_DONE);
            note = look.text(app.removed ? "This phone was removed from YAPM. Log in again with a new code." : "In YAPM's settings, press Add an app to get a code.", 13, Look.QUIET, false);
            TextView button = look.button("Log in", true, this::logIn);
            LinearLayout all = look.box(true, look.text("Log in", 22, Look.BRIGHT, true),
                look.sized(note, Look.FILL, Look.FIT, 0, 0, 2, 0, 10),
                look.text("YAPM's address", 13, Look.TEXT, true), look.sized(address, Look.FILL, 42, 0, 0, 3, 0, 10),
                look.text("Code", 13, Look.TEXT, true), look.sized(code, Look.FILL, 42, 0, 0, 3, 0, 14),
                look.sized(button, Look.FILL, Look.FIT, 0));
            all.setPadding(look.dp(14), look.dp(12), look.dp(14), look.dp(12));
            ScrollView scroll = new ScrollView(window);
            scroll.addView(all);
            return scroll;
        }

        @Override
        void focus() {
            view();
            (address.getText().length() == 0 ? address : code).requestFocus();
        }

        private void logIn() {
            // Not turned off meanwhile, because that would move the focus away
            if (busy) return;
            busy = true;
            Look.set(note, "Logging in");
            note.setTextColor(Look.QUIET);
            String where = address.getText().toString(), typed = code.getText().toString();
            app.inBackground(() -> app.library.pair(where, typed, android.os.Build.MODEL), (problem) -> {
                busy = false;
                if (problem != null) {
                    Look.set(note, problem);
                    note.setTextColor(Look.RED);
                    code.requestFocus();
                    code.selectAll();
                    return;
                }
                app.removed = false;
                window.asked = false;
                app.library.findFiles();
                window.goHome();
                app.refresh(null);
            });
        }

        @Override
        void menu() {
        }
    }

    static class Address extends Screen {
        private EditText field;
        private TextView note;
        private boolean busy;

        Address(MainActivity window) {
            super(window);
        }

        @Override
        String title() {
            return "Change address";
        }

        @Override
        View make() {
            field = field(look, "192.168.1.20:8000", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            field.setText(app.library.api.address.replaceFirst("^http://", ""));
            field.setSelection(field.length());
            field.setImeOptions(EditorInfo.IME_ACTION_DONE);
            note = look.text("Your login and saved episodes stay.", 13, Look.QUIET, false);
            LinearLayout all = look.box(true, look.text("YAPM's address", 13, Look.TEXT, true),
                look.sized(field, Look.FILL, 42, 0, 0, 3, 0, 6), note,
                look.sized(look.button("Change address", true, this::change), Look.FILL, Look.FIT, 0, 0, 12, 0, 0));
            all.setPadding(look.dp(14), look.dp(12), look.dp(14), look.dp(12));
            ScrollView scroll = new ScrollView(window);
            scroll.addView(all);
            return scroll;
        }

        @Override
        void focus() {
            view();
            field.requestFocus();
        }

        private void change() {
            if (busy) return;
            busy = true;
            Look.set(note, "Looking for YAPM");
            note.setTextColor(Look.QUIET);
            String typed = field.getText().toString();
            app.inBackground(() -> app.library.changeAddress(typed), (problem) -> {
                busy = false;
                if (problem != null) {
                    Look.set(note, problem);
                    note.setTextColor(Look.RED);
                    field.requestFocus();
                    return;
                }
                window.say("Address changed");
                window.close(this);
                app.refresh(null);
            });
        }

        @Override
        void menu() {
        }
    }

    static class Settings extends Screen {
        private TextView address, first, layout;

        Settings(MainActivity window) {
            super(window);
        }

        @Override
        String title() {
            return "Settings";
        }

        @Override
        int tab() {
            return 3;
        }

        @Override
        View make() {
            TextView keys;
            long size = 0;
            java.io.File[] files = app.library.audioFolder.listFiles();
            if (files != null) for (java.io.File file : files) size += file.length();
            LinearLayout all = look.box(true,
                look.text("Logged in at", 13, Look.QUIET, false), address = look.text("", 15, Look.TEXT, true),
                look.sized(look.text("Saved on this phone", 13, Look.QUIET, false), Look.FILL, Look.FIT, 0, 0, 10, 0, 0),
                look.text(MainActivity.count(app.library.onPhone.size()) + ", " + size / 1000000 + " MB", 15, Look.TEXT, true),
                look.sized(first = look.button("Downloads and playback", false, () -> window.open(new ServerSettings(window))), Look.FILL, Look.FIT, 0, 0, 16, 0, 8),
                look.sized(look.button("Change address", false, () -> window.open(new Address(window))), Look.FILL, Look.FIT, 0, 0, 0, 0, 8),
                look.sized(layout = look.button("", false, window::chooseLayout), Look.FILL, Look.FIT, 0, 0, 0, 0, 8),
                look.sized(keys = look.button("Test the keys", false, () -> window.open(new Keys(window))), Look.FILL, Look.FIT, 0, 0, 0, 0, 8),
                look.sized(look.button("Log out", false, this::logOut), Look.FILL, Look.FIT, 0));
            Look.show(keys, !window.touch);
            all.setPadding(look.dp(14), look.dp(12), look.dp(14), look.dp(12));
            ScrollView scroll = new ScrollView(window);
            scroll.addView(all);
            return scroll;
        }

        @Override
        void update(int what) {
            view();
            Look.set(address, app.library.api.address);
            Look.set(layout, "Layout: " + Layout.NAMES[Layout.chosen(window)]);
        }

        @Override
        void focus() {
            // Only for the keypad. A finger does not need a place to start
            if (!window.touch && view().findFocus() == null) first.requestFocus();
        }

        private void logOut() {
            new Menu(window, "Log out? Episodes saved on this phone are deleted.").add("Log out", () -> {
                app.player.close();
                app.inBackground(app.library::logOut, (problem) -> window.goHome());
            }).add("Cancel", () -> { }).open();
        }
    }

    /** Shows which keys the phone passes on to apps */
    static class Keys extends Screen {
        private TextView last;

        Keys(MainActivity window) {
            super(window);
        }

        @Override
        String title() {
            return "Test the keys";
        }

        @Override
        View make() {
            last = look.text("Press any key.\nBack leaves this screen.", 16, Look.TEXT, true);
            last.setPadding(look.dp(14), look.dp(14), look.dp(14), look.dp(14));
            last.setFocusable(true);
            return last;
        }

        @Override
        boolean key(KeyEvent event) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                String[] lines = last.getText().toString().split("\n");
                String name = KeyEvent.keyCodeToString(event.getKeyCode()).replace("KEYCODE_", "") + " (" + event.getKeyCode() + ")";
                StringBuilder text = new StringBuilder(name);
                if (lines[0].endsWith(")")) for (int i = 0; i < Math.min(lines.length, 9); i++) text.append("\n").append(lines[i]);
                last.setText(text);
            }
            return true;
        }
    }
}
