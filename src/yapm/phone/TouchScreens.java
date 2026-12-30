package yapm.phone;

import android.graphics.drawable.ColorDrawable;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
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

/** The same pages as on the web, for a smartphone. The login and settings are in Screens */
class TouchScreens {
    static class Home extends Screen {
        private static final int LATEST = 6;
        private LinearLayout shows, latest;
        private TextView empty, latestTitle;
        private final List<TouchRow> rows = new ArrayList<>();
        private final List<ImageView> covers = new ArrayList<>();
        private final List<TextView> counts = new ArrayList<>();
        private List<Podcast> made = Collections.emptyList();

        Home(MainActivity window) {
            super(window);
        }

        @Override
        String title() {
            return "YAPM";
        }

        @Override
        int tab() {
            return 0;
        }

        @Override
        boolean needsTitle() {
            return false;
        }

        @Override
        void resized() {
            forgetView();
        }

        @Override
        View make() {
            made = Collections.emptyList();
            rows.clear();
            empty = look.text("", 16, Look.QUIET, false);
            shows = look.box(true);
            latest = look.box(true);
            latestTitle = look.text("Latest episodes", 22, Look.TEXT, true);
            TextView add = look.button("Add podcast", true, () -> window.browse(app.library.api.address + "/search"));
            LinearLayout all = look.box(true, look.text("Your podcasts", 30, Look.TEXT, true),
                look.sized(add, Look.FIT, 44, 0, 0, 10, 0, 14), empty, shows,
                look.sized(latestTitle, Look.FILL, Look.FIT, 0, 0, 26, 0, 8), latest);
            all.setPadding(look.dp(16), look.dp(16), look.dp(16), look.dp(20));
            ScrollView scroll = new ScrollView(window);
            scroll.setClipToPadding(false);
            scroll.addView(all);
            return new PullBox(window, scroll, look.dp(56), this::refresh);
        }

        private void makeShows() {
            made = app.library.podcasts;
            shows.removeAllViews();
            covers.clear();
            counts.clear();
            int width = window.getResources().getConfiguration().screenWidthDp - 32;
            // At least 130 wide, like on the web page
            int columns = Math.max(2, width / 150);
            LinearLayout line = null;
            for (int i = 0; i < made.size(); i++) {
                Podcast podcast = made.get(i);
                if (i % columns == 0) {
                    shows.addView(look.sized(line = look.box(false), Look.FILL, Look.FIT, 0));
                    line.setGravity(android.view.Gravity.TOP);
                }
                ImageView cover = look.cover(width / columns - 20, 8);
                TextView name = look.text(podcast.title, 16, Look.TEXT, true);
                TextView count = look.text("", 14, Look.QUIET, false);
                LinearLayout show = look.box(true, cover, look.sized(name, Look.FILL, Look.FIT, 0, 0, 10, 0, 0), count);
                show.setPadding(look.dp(10), look.dp(10), look.dp(10), look.dp(10));
                show.setBackground(look.touchable(0, 0, 12));
                show.setOnClickListener((view) -> window.jump(new Episodes(window, podcast.title)));
                line.addView(look.sized(show, width / columns, Look.FIT, 0));
                covers.add(cover);
                counts.add(count);
            }
        }

        @Override
        void update(int what) {
            view();
            if (what == App.TIME) return;
            if (made != app.library.podcasts) makeShows();
            for (int i = 0; i < covers.size(); i++) app.pictures.showBig(covers.get(i), made.get(i).image);
            if (what == App.LISTS) {
                Map<String, Integer> unplayed = app.library.countUnplayed();
                for (int i = 0; i < counts.size(); i++) Look.set(counts.get(i), unplayed.getOrDefault(made.get(i).title, 0) + " unplayed");
                Look.set(empty, app.refreshing || !app.loaded ? "Loading" : "Nothing here yet. Press Add podcast to add one on YAPM's web page.");
                Look.show(empty, made.isEmpty());
            }
            List<Episode> episodes = app.library.episodes;
            int count = Math.min(episodes.size(), LATEST);
            while (rows.size() < count) {
                TouchRow row = new TouchRow(window, (episode) -> window.play(episode, "", Library.ALL)).withMenu();
                rows.add(row);
                latest.addView(row.view);
            }
            for (int i = 0; i < rows.size(); i++) {
                Look.show(rows.get(i).view, i < count);
                if (i < count) rows.get(i).fill(episodes.get(i), false);
            }
            Look.show(latestTitle, count > 0);
        }

        @Override
        void focus() {
        }
    }

    static class Episodes extends Screen {
        private String podcast;
        private int filter;
        private String search = "";
        private ListView list;
        private WrapBox chips;
        private EditText field;
        private TextView empty, markAll;
        private List<Podcast> made;
        private List<Episode> shown = Collections.emptyList();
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
                TouchRow row = old == null ? new TouchRow(window, Episodes.this::pick).withMenu() : (TouchRow) old.getTag();
                return row.fill(shown.get(place), true).view;
            }
        };

        Episodes(MainActivity window, String podcast) {
            super(window);
            this.podcast = podcast;
            filter = window.getSharedPreferences("layout", 0).getInt("filter", Library.ALL);
        }

        @Override
        String title() {
            return "Episodes";
        }

        @Override
        int tab() {
            return 1;
        }

        @Override
        boolean needsTitle() {
            return false;
        }

        @Override
        View make() {
            made = null;
            chips = new WrapBox(window, look.dp(8));
            field = Screens.field(look, "Search episodes", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            field.setTextSize(16);
            field.setText(search);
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
                    search = text.toString().trim();
                    showFromTop();
                }
            });
            field.setOnEditorActionListener((view, action, event) -> {
                window.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
                field.clearFocus();
                return true;
            });
            WrapBox checks = new WrapBox(window, look.dp(14));
            checks.addView(check("Hide played", Library.UNPLAYED));
            checks.addView(check("Only on phone", Library.ON_PHONE));
            markAll = look.button("Mark all played", false, this::markAll);
            markAll.setTextSize(14);
            empty = look.text("", 16, Look.QUIET, false);
            LinearLayout head = look.box(true, look.sized(chips, Look.FILL, Look.FIT, 0, 0, 4, 0, 0),
                look.sized(checks, Look.FILL, Look.FIT, 0, 0, 8, 0, 8), look.sized(markAll, Look.FIT, 44, 0, 0, 0, 0, 8), empty);
            head.setPadding(0, 0, 0, look.dp(6));

            list = new ListView(window);
            list.setDivider(new ColorDrawable(0));
            list.setDividerHeight(0);
            list.setSelector(new ColorDrawable(0));
            list.setPadding(look.dp(16), 0, look.dp(16), look.dp(16));
            list.setClipToPadding(false);
            list.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
            list.setItemsCanFocus(true);
            // Selectable, or going to the top skips it when a keyboard is connected
            list.addHeaderView(head, null, true);
            list.setAdapter(rows);
            // Above the list and not in it, because a list takes the focus away from its rows when they change
            LinearLayout page = look.box(true, look.sized(field, Look.FILL, 48, 0, 16, 14, 16, 8),
                look.sized(new PullBox(window, list, look.dp(56), this::refresh), Look.FILL, 0, 1));
            // The field gets the focus when it is touched, not when the page opens
            page.setFocusableInTouchMode(true);
            page.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
            return page;
        }

        /** For when the user asked for another list */
        private void showFromTop() {
            update(App.LISTS);
            list.setSelection(0);
        }

        private CheckBox check(String name, int which) {
            CheckBox box = new CheckBox(window);
            box.setText(name);
            box.setTextSize(16);
            box.setTypeface(look.regular);
            box.setTextColor(Look.TEXT);
            box.setMinHeight(look.dp(44));
            box.setButtonTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {Look.ORANGE, Look.BORDER}));
            box.setChecked((filter & which) != 0);
            box.setOnCheckedChangeListener((view, on) -> {
                filter = on ? filter | which : filter & ~which;
                window.getSharedPreferences("layout", 0).edit().putInt("filter", filter).apply();
                showFromTop();
            });
            return box;
        }

        private void makeChips() {
            made = app.library.podcasts;
            chips.removeAllViews();
            chip("All", "");
            for (Podcast podcast : made) chip(podcast.title, podcast.title);
        }

        private void chip(String name, String value) {
            boolean here = value.equals(podcast);
            TextView chip = look.text(name, 16, here ? Look.GROUND_DEEP : Look.TEXT, true);
            chip.setGravity(android.view.Gravity.CENTER_VERTICAL);
            chip.setMinHeight(look.dp(44));
            chip.setPadding(look.dp(16), 0, look.dp(16), 0);
            chip.setBackground(look.shape(here ? Look.TEXT : 0, here ? Look.TEXT : Look.BORDER, 1, 22));
            chip.setOnClickListener((view) -> {
                podcast = value;
                made = null;
                showFromTop();
            });
            chips.addView(chip);
        }

        private void markAll() {
            List<Long> ids = new ArrayList<>();
            boolean played = !allPlayed();
            for (Episode episode : shown) if (app.library.place(episode.id).played != played) ids.add(episode.id);
            if (!ids.isEmpty()) window.markMany(ids, played);
        }

        private boolean allPlayed() {
            for (Episode episode : shown) if (!app.library.place(episode.id).played) return false;
            return !shown.isEmpty();
        }

        private void pick(Episode episode) {
            window.play(episode, podcast, filter);
        }

        @Override
        void update(int what) {
            view();
            if (what == App.TIME) return;
            if (made != app.library.podcasts) makeChips();
            if (what == App.LISTS) {
                shown = app.library.list(podcast, filter, search);
                Look.show(markAll, !shown.isEmpty());
                Look.set(markAll, allPlayed() ? "Mark all unplayed" : "Mark all played");
                Look.set(empty, app.refreshing && app.library.episodes.isEmpty() || !app.loaded ? "Loading" : "No episodes to show.");
                Look.show(empty, shown.isEmpty());
            }
            rows.notifyDataSetChanged();
        }

        @Override
        void focus() {
        }
    }
}
