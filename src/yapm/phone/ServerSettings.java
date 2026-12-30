package yapm.phone;

import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONObject;

/** The settings of YAPM itself, for every device. Each one is saved as soon as it is chosen */
class ServerSettings extends Screen {
    private static final int MOST = 9999;

    private TextView note;
    private View again;
    private LinearLayout rows;
    /** The row that was pressed last, to come back to it */
    private View newest, days, last;
    private final List<Runnable> values = new ArrayList<>();
    private boolean busy;

    ServerSettings(MainActivity window) {
        super(window);
    }

    @Override
    String title() {
        return "Downloads and playback";
    }

    @Override
    int tab() {
        return 3;
    }

    @Override
    View make() {
        note = look.text("", 13, Look.QUIET, false);
        rows = look.box(true);
        again = look.sized(look.button("Try again", false, this::refresh), Look.FILL, Look.FIT, 0, 0, 10, 0, 0);
        LinearLayout all = look.box(true, look.sized(note, Look.FILL, Look.FIT, 0, 6, 0, 6, 6), again, rows);
        all.setPadding(look.dp(8), look.dp(10), look.dp(8), look.dp(12));
        ScrollView scroll = new ScrollView(window);
        scroll.addView(all);
        refresh();
        return scroll;
    }

    @Override
    void focus() {
        // Only for the keypad. A finger does not need a place to start
        if (window.touch || view().findFocus() != null) return;
        (again.getVisibility() == View.VISIBLE ? again : last != null ? last : rows).requestFocus();
    }

    /** Always from YAPM, because the web page can change them too */
    @Override
    void refresh() {
        send("Loading", () -> app.library.loadSettings(), true);
    }

    private void send(String doing, App.Work work, boolean fresh) {
        if (busy) {
            window.say("Still busy with the last change");
            return;
        }
        busy = true;
        say(doing, Look.QUIET);
        Look.show(again, false);
        app.aside(work, (problem) -> {
            busy = false;
            if (problem == null) {
                if (fresh) fill();
                show();
            }
            say(problem == null ? "For every device that uses your YAPM." : problem, problem == null ? Look.QUIET : Look.RED);
            Look.show(again, rows.getChildCount() == 0);
            // The note is at the top, which may be out of sight
            if (problem != null && !fresh) window.say(problem);
            focus();
        });
    }

    private void say(String text, int color) {
        Look.set(note, text);
        note.setTextColor(color);
    }

    private void save(String name, Object value) {
        send("Saving", () -> app.library.changeSetting(name, value), false);
    }

    /* The rows */

    private void fill() {
        rows.removeAllViews();
        last = null;
        values.clear();
        heading("Downloads to YAPM");
        row("Download every episode", "The whole back catalog. This can use a lot of space.", () -> onOff("download_all"), () -> {
            if (isOn("download_all")) save("download_all", false);
            else ask("Download every episode of every podcast?", "download_all");
        });
        newest = row("Newest episodes to get", "For each podcast.", () -> number("max_downloads") == 0 ? "None" : "" + number("max_downloads"),
            () -> choose("Newest episodes to get", new int[] {0, 1, 2, 3, 5, 10, 20}, number("max_downloads"), 0, MOST, "", (count) -> save("max_downloads", count)));
        row("Delete played episodes", "Only YAPM's downloads. You can still stream them.", () -> onOff("delete_played"), () -> {
            if (isOn("delete_played")) save("delete_played", false);
            else ask("Delete downloads " + dayText(number("delete_played_days")) + " after they were played?", "delete_played");
        });
        days = row("Days to keep them", "Ones in the queue are kept.", () -> "" + number("delete_played_days"),
            () -> choose("Days to keep them", new int[] {1, 3, 7, 14, 30, 90}, number("delete_played_days"), 1, 365, "", (count) -> save("delete_played_days", count)));
        heading("Playback");
        row("Mark as played at", "How far into an episode it counts as played.", () -> number("played_percent") + "%",
            () -> choose("Mark as played at", new int[] {80, 85, 90, 95, 98, 100}, number("played_percent"), 50, 100, "%", (percent) -> save("played_percent", percent)));
        JSONArray podcasts = podcasts();
        if (podcasts.length() == 0) return;
        heading("Episodes to get of each podcast");
        for (int i = 0; i < podcasts.length(); i++) {
            JSONObject podcast = podcasts.optJSONObject(i);
            String id = podcast.optString("id"), title = podcast.optString("title");
            row(title, "", () -> limitText(limit(id)), () -> chooseLimit(id, title));
        }
    }

    private void show() {
        for (Runnable value : values) value.run();
        Look.show(newest, !isOn("download_all"));
        Look.show(days, isOn("delete_played"));
    }

    private void heading(String words) {
        rows.addView(look.sized(look.text(words, 13, Look.ORANGE, true), Look.FILL, Look.FIT, 0, 6, 12, 6, 2));
    }

    private View row(String name, String about, Supplier<String> value, Runnable action) {
        TextView title = look.text(name, 15, Look.TEXT, true), small = look.text(about, 12, Look.QUIET, false), end = look.text("", 15, Look.YELLOW, true);
        Look.show(small, !about.isEmpty());
        LinearLayout row = look.box(false, look.sized(look.box(true, title, small), 0, Look.FIT, 1, 0, 0, 10, 0), end);
        row.setMinimumHeight(look.dp(window.touch ? 52 : 42));
        row.setPadding(look.dp(6), look.dp(4), look.dp(6), look.dp(4));
        row.setBackground(look.touchable(0, 0, 8));
        row.setFocusable(true);
        row.setOnClickListener((view) -> {
            last = view;
            action.run();
        });
        values.add(() -> Look.set(end, value.get()));
        rows.addView(row);
        return row;
    }

    /* What YAPM said last */

    private boolean isOn(String name) {
        return app.library.settings.optBoolean(name);
    }

    private String onOff(String name) {
        return isOn(name) ? "On" : "Off";
    }

    private int number(String name) {
        return app.library.settings.optInt(name);
    }

    private JSONArray podcasts() {
        JSONArray list = app.library.settings.optJSONArray("podcasts");
        return list == null ? new JSONArray() : list;
    }

    /** default, all, none or a number */
    private String limit(String id) {
        JSONArray list = podcasts();
        for (int i = 0; i < list.length(); i++) {
            if (list.optJSONObject(i).optString("id").equals(id)) return list.optJSONObject(i).optString("download_limit");
        }
        return "default";
    }

    private String limitText(String limit) {
        if (limit.equals("default")) return "Default";
        if (limit.equals("all")) return "All";
        return limit.equals("none") ? "None" : "Newest " + limit;
    }

    private static String dayText(int days) {
        return days + (days == 1 ? " day" : " days");
    }

    /* Choosing */

    /** Turning these on can fill the disk or delete files, so a slip of the thumb is not enough */
    private void ask(String question, String name) {
        new Menu(window, question).add("Yes", () -> save(name, true)).add("Cancel", () -> { }).open();
    }

    private void choose(String title, int[] usual, int now, int lowest, int highest, String unit, IntConsumer action) {
        Menu menu = new Menu(window, title);
        boolean known = false;
        for (int number : usual) {
            known |= number == now;
            menu.choose(number == 0 ? "None" : number + unit, number == now, () -> action.accept(number));
        }
        other(menu, title, known ? "" : now + unit, now, lowest, highest, action);
        menu.open();
    }

    private void chooseLimit(String id, String title) {
        String now = limit(id);
        Menu menu = new Menu(window, title);
        String usual = isOn("download_all") ? "all" : number("max_downloads") == 0 ? "none" : "newest " + number("max_downloads");
        menu.choose("Default (" + usual + ")", now.equals("default"), () -> saveLimit(id, "default"));
        menu.choose("All", now.equals("all"), () -> saveLimit(id, "all"));
        menu.choose("None, only list", now.equals("none"), () -> saveLimit(id, "none"));
        boolean known = "default all none".contains(now);
        for (int number : new int[] {1, 3, 5, 10}) {
            known |= now.equals("" + number);
            menu.choose("Newest " + number, now.equals("" + number), () -> saveLimit(id, number));
        }
        int start = now.matches("\\d+") ? Integer.parseInt(now) : 1;
        other(menu, title, known ? "" : now, start, 1, MOST, (number) -> saveLimit(id, number));
        menu.open();
    }

    private void saveLimit(String id, Object limit) {
        send("Saving", () -> app.library.changeLimit(id, limit), false);
    }

    private void other(Menu menu, String title, String now, int start, int lowest, int highest, IntConsumer action) {
        menu.choose("Other number" + (now.isEmpty() ? "" : " (" + now + ")"), !now.isEmpty(), () -> window.open(new Number(window, title, start, lowest, highest, action)));
    }

    /** For a number that is not in the menu */
    static class Number extends Screen {
        private final String title;
        private final int start, lowest, highest;
        private final IntConsumer action;
        private EditText field;
        private TextView note;

        Number(MainActivity window, String title, int start, int lowest, int highest, IntConsumer action) {
            super(window);
            this.title = title;
            this.start = start;
            this.lowest = lowest;
            this.highest = highest;
            this.action = action;
        }

        @Override
        String title() {
            return title;
        }

        @Override
        View make() {
            field = Screens.field(look, "", InputType.TYPE_CLASS_NUMBER);
            field.setText("" + start);
            field.setSelectAllOnFocus(true);
            field.setImeOptions(EditorInfo.IME_ACTION_DONE);
            note = look.text("From " + lowest + " to " + highest, 13, Look.QUIET, false);
            LinearLayout all = look.box(true, look.sized(field, Look.FILL, 42, 0, 0, 0, 0, 6), note,
                look.sized(look.button("Save", true, this::save), Look.FILL, Look.FIT, 0, 0, 12, 0, 0));
            all.setPadding(look.dp(14), look.dp(12), look.dp(14), look.dp(12));
            return all;
        }

        @Override
        void focus() {
            view();
            field.requestFocus();
        }

        private void save() {
            int number;
            try {
                number = Integer.parseInt(field.getText().toString());
            } catch (NumberFormatException e) {
                number = -1;
            }
            if (number < lowest || number > highest) {
                note.setTextColor(Look.RED);
                field.requestFocus();
                return;
            }
            window.close(this);
            action.accept(number);
        }

        @Override
        void menu() {
        }
    }
}
