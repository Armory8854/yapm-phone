package yapm.phone;

import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** How much was listened to, on all devices. YAPM adds it up, so this needs a connection */
class Stats extends Screen {
    private static final int[] DAYS = {7, 30, 365, 0};
    /** The same as on the web page, where they were checked for people who see fewer colors. 0 is for all other podcasts */
    private static final int[] COLORS = {Look.BORDER, 0xffe76624, 0xff00a888, 0xffd28e05, 0xff338ced, 0xffe24d8b, 0xff0aac23, 0xff9887ef, 0xffeb6263};

    private int period;
    private final TextView[] chips = new TextView[DAYS.length];
    private View periods, again;
    private TextView note;
    private LinearLayout page, details;
    private StatsBars chart;
    /** The last answer, and if it still has to be shown */
    private JSONObject stats;
    private boolean fresh;
    /** Only the answer to the last question counts, when the period is changed quickly */
    private int question;

    Stats(MainActivity window) {
        super(window);
    }

    @Override
    String title() {
        return "Listening stats";
    }

    @Override
    View make() {
        String[] names = window.touch ? new String[] {"7 days", "30 days", "12 months", "All"} : new String[] {"7 d", "30 d", "12 mo", "All"};
        LinearLayout row = look.box(false);
        for (int i = 0; i < DAYS.length; i++) {
            int choice = i;
            chips[i] = look.text(names[i], window.touch ? 15 : 13, Look.TEXT, true);
            chips[i].setGravity(Gravity.CENTER);
            chips[i].setSingleLine();
            chips[i].setOnClickListener((view) -> choose(choice));
            // Left and right do this on the keypad
            chips[i].setFocusable(false);
            row.addView(look.sized(chips[i], Look.FIT, window.touch ? 44 : 30, names[i].length(), 3, 3, 3, 3));
        }
        periods = row;
        periods.setFocusable(!window.touch);
        periods.setBackground(look.touchable(0, 0, 20));
        note = look.text("", 14, Look.QUIET, false);
        again = look.sized(look.button("Try again", false, this::refresh), Look.FILL, Look.FIT, 0, 0, 10, 0, 0);
        page = look.box(true);
        LinearLayout all = look.box(true, periods, look.sized(note, Look.FILL, Look.FIT, 0, 4, 8, 4, 0), again, page);
        int side = look.dp(window.touch ? 13 : 7);
        all.setPadding(side, look.dp(window.touch ? 12 : 6), side, look.dp(20));
        ScrollView scroll = new ScrollView(window);
        scroll.addView(all);
        showPeriod();
        refresh();
        return window.touch ? new PullBox(window, scroll, look.dp(56), this::refresh) : scroll;
    }

    @Override
    void focus() {
        // Only for the keypad. A finger does not need a place to start
        if (!window.touch && view().findFocus() == null) periods.requestFocus();
    }

    @Override
    boolean key(KeyEvent event) {
        int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        int step = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
        // In the chart they go to another day
        if (chart != null && chart.isFocused()) chart.choose(chart.chosen + step);
        else if (event.getRepeatCount() == 0) choose((period + step + DAYS.length) % DAYS.length);
        return true;
    }

    private void choose(int choice) {
        period = choice;
        showPeriod();
        refresh();
    }

    private void showPeriod() {
        for (int i = 0; i < chips.length; i++) {
            boolean on = i == period;
            chips[i].setBackground(look.shape(on ? Look.TEXT : 0, on ? Look.TEXT : Look.BORDER, 1, 22));
            chips[i].setTextColor(on ? Look.GROUND_DEEP : Look.TEXT);
        }
    }

    @Override
    void refresh() {
        int mine = ++question;
        int days = DAYS[period];
        JSONObject[] answer = new JSONObject[1];
        say(stats == null ? "Loading" : "", Look.QUIET);
        Look.show(again, false);
        app.aside(() -> answer[0] = app.library.loadStats(days), (problem) -> {
            if (mine != question) return;
            // Numbers of another period would be wrong here. update() shows it, right after this
            stats = answer[0];
            fresh = true;
            say(problem == null ? "" : problem, Look.RED);
            Look.show(again, problem != null);
        });
    }

    private void say(String text, int color) {
        Look.set(note, text);
        note.setTextColor(color);
        Look.show(note, !text.isEmpty());
    }

    @Override
    void update(int what) {
        view();
        if (what == App.TIME || !fresh) return;
        fresh = false;
        boolean inChart = chart != null && chart.isFocused();
        page.removeAllViews();
        chart = null;
        if (stats != null) fill();
        if (inChart && chart != null) chart.requestFocus();
        else if (window.isOpen(this)) focus();
    }

    /* What is on the page */

    private void fill() {
        if (stats.isNull("since")) {
            page.addView(quiet("Nothing here yet. YAPM counts from now on, so play something and come back."));
            return;
        }
        double seconds = stats.optDouble("seconds", 0);
        page.addView(numbers("Listened", lengthText(seconds), "Episodes", "" + stats.optInt("episodes")));
        page.addView(numbers("Saved by speed", lengthText(stats.optDouble("speed_saved", 0)), "Saved by skipping silence", lengthText(stats.optDouble("silence_saved", 0))));

        List<JSONObject> bars = list(stats, "bars");
        if (!bars.isEmpty()) {
            page.addView(heading(isDay(bars.get(0)) ? "Each day" : "Each month"));
            details = look.box(true);
            details.setPadding(look.dp(12), look.dp(10), look.dp(12), look.dp(10));
            details.setBackground(look.shape(Look.PANEL, 0, 0, 10));
            String[] names = new String[bars.size()];
            double[][] amounts = new double[bars.size()][];
            int[][] colors = new int[bars.size()][];
            int last = bars.size() - 1, most = 0;
            for (int i = 0; i < bars.size(); i++) {
                JSONObject bar = bars.get(i);
                names[i] = date(bar, isDay(bar) ? DAYS[period] == 7 ? "EEE" : "d" : "MMM");
                List<JSONObject> parts = list(bar, "parts");
                amounts[i] = new double[parts.size()];
                colors[i] = new int[parts.size()];
                for (int j = 0; j < parts.size(); j++) {
                    amounts[i][j] = parts.get(j).optDouble("seconds", 0);
                    colors[i][j] = color(parts.get(j));
                }
                if (bar.optDouble("seconds", 0) > bars.get(most).optDouble("seconds", 0)) most = i;
            }
            // The newest one with something in it
            int start = last;
            while (start > 0 && amounts[start].length == 0) start--;
            if (amounts[start].length == 0) start = last;
            chart = new StatsBars(look, names, amounts, colors, (place) -> showBar(bars.get(place)));
            chart.setFocusable(!window.touch);
            page.addView(look.sized(chart, Look.FILL, window.touch ? 190 : 130, 0));
            page.addView(look.sized(details, Look.FILL, Look.FIT, 0, 3, 8, 3, 0));
            chart.choose(start);
            JSONObject top = bars.get(most);
            if (top.optDouble("seconds", 0) > 0) page.addView(quiet("The most was " + lengthText(top.optDouble("seconds")) + ", " + (isDay(top) ? "on " : "in ") + fullDate(top) + "."));
        }

        List<JSONObject> podcasts = list(stats, "podcasts");
        if (!podcasts.isEmpty()) page.addView(heading("Podcasts"));
        for (JSONObject podcast : podcasts) page.addView(share(podcast, seconds, podcasts.get(0).optDouble("seconds", 0)));
        page.addView(quiet("Counted since " + Look.date(stats.optString("since")) + ". Only the time that something really played."));
    }

    private TextView heading(String words) {
        return look.sized(look.text(words, window.touch ? 22 : 16, Look.TEXT, true), Look.FILL, Look.FIT, 0, 3, window.touch ? 24 : 14, 3, 8);
    }

    private TextView quiet(String words) {
        return look.sized(look.text(words, window.touch ? 15 : 13, Look.QUIET, false), Look.FILL, Look.FIT, 0, 3, 10, 3, 0);
    }

    private View numbers(String... words) {
        LinearLayout row = look.box(false);
        for (int i = 0; i < words.length; i += 2) {
            // The numbers are next to each other, also if one of the names needs two lines
            LinearLayout tile = look.box(true, look.sized(look.text(words[i], window.touch ? 14 : 12, Look.QUIET, false), Look.FILL, 0, 1), look.text(words[i + 1], window.touch ? 23 : 17, Look.BRIGHT, true));
            tile.setPadding(look.dp(12), look.dp(9), look.dp(12), look.dp(9));
            tile.setBackground(look.shape(Look.PANEL, 0, 0, 10));
            row.addView(look.sized(tile, 0, Look.FILL, 1, 3, 0, 3, 0));
        }
        return look.sized(row, Look.FILL, window.touch ? 88 : 78, 0, 0, 8, 0, 0);
    }

    private View dot(JSONObject podcast) {
        View dot = new View(window);
        dot.setBackground(look.shape(color(podcast), 0, 0, 6));
        return look.sized(dot, 12, 12, 0, 0, 0, 8, 0);
    }

    private void showBar(JSONObject bar) {
        details.removeAllViews();
        details.addView(look.text(fullDate(bar) + ": " + lengthText(bar.optDouble("seconds", 0)), window.touch ? 16 : 14, Look.BRIGHT, true));
        List<JSONObject> parts = list(bar, "parts");
        parts.sort((one, other) -> Double.compare(other.optDouble("seconds", 0), one.optDouble("seconds", 0)));
        for (JSONObject part : parts) details.addView(look.sized(line(part, lengthText(part.optDouble("seconds", 0))), Look.FILL, Look.FIT, 0, 0, 4, 0, 0));
    }

    private LinearLayout line(JSONObject podcast, String amount) {
        int size = window.touch ? 15 : 13;
        return look.box(false, dot(podcast), look.sized(look.text(podcast.optString("title"), size, Look.TEXT, true), 0, Look.FIT, 1, 0, 0, 10, 0), look.text(amount, size, Look.QUIET, false));
    }

    private View share(JSONObject podcast, double all, double most) {
        double seconds = podcast.optDouble("seconds", 0), percent = all > 0 ? seconds / all * 100 : 0;
        View full = new View(window);
        full.setBackground(look.shape(color(podcast), 0, 0, 4));
        float part = (float) (most > 0 ? seconds / most : 0);
        LinearLayout bar = look.box(false, look.sized(full, 0, 8, part), look.sized(new View(window), 0, 8, 1 - part));
        bar.setBackground(look.shape(Look.RAISED, 0, 0, 4));
        LinearLayout row = look.box(true, line(podcast, lengthText(seconds) + " · " + (percent < 1 ? "under 1" : "" + (int) Math.rint(percent)) + "%"), look.sized(bar, Look.FILL, 8, 0, 0, 6, 0, 0));
        return look.sized(row, Look.FILL, Look.FIT, 0, 3, 0, 3, 14);
    }

    /* Reading the answer */

    private static List<JSONObject> list(JSONObject from, String name) {
        List<JSONObject> found = new ArrayList<>();
        JSONArray list = from.optJSONArray(name);
        for (int i = 0; list != null && i < list.length(); i++) if (list.optJSONObject(i) != null) found.add(list.optJSONObject(i));
        return found;
    }

    private static int color(JSONObject podcast) {
        int color = podcast.optInt("color");
        return COLORS[color > 0 && color < COLORS.length ? color : 0];
    }

    private static boolean isDay(JSONObject bar) {
        return bar.optString("kind").equals("day");
    }

    private static String fullDate(JSONObject bar) {
        return date(bar, isDay(bar) ? "EEE, MMM d" : "MMMM yyyy");
    }

    private static String date(JSONObject bar, String pattern) {
        try {
            return LocalDate.parse(bar.optString("start")).format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH));
        } catch (java.time.DateTimeException e) {
            return bar.optString("start");
        }
    }

    /** Like 2 h 5 min, the same as on the web page */
    static String lengthText(double seconds) {
        int minutes = (int) Math.rint(seconds / 60);
        if (minutes < 1) return seconds < 1 ? "0 min" : "under 1 min";
        return minutes >= 60 ? minutes / 60 + " h " + minutes % 60 + " min" : minutes + " min";
    }
}
