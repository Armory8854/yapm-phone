package yapm.phone;

import android.content.res.ColorStateList;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Makes a group, or changes one */
class EditGroup extends Screen {
    private static final int LONGEST_NAME = 60;
    /** 0 for a new one */
    private final long id;
    private final Group group;
    private final String oldName;
    private final Set<String> chosen = new HashSet<>();
    private final List<Podcast> podcasts;
    private final List<ImageView> covers = new ArrayList<>();
    private EditText field;
    private TextView note;
    private boolean busy;

    EditGroup(MainActivity window, Group group) {
        super(window);
        id = group.id;
        this.group = group;
        oldName = group.title;
        for (Podcast podcast : group.podcasts) chosen.add(podcast.title);
        podcasts = app.library.podcastsByName();
    }

    /** A new one, with this podcast in it, or with none if it is empty */
    EditGroup(MainActivity window, String podcast) {
        super(window);
        id = 0;
        group = null;
        oldName = "";
        if (!podcast.isEmpty()) chosen.add(podcast);
        podcasts = app.library.podcastsByName();
    }

    @Override
    String title() {
        return id == 0 ? "New group" : "Edit " + oldName;
    }

    @Override
    View make() {
        field = Screens.field(look, "Name", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setTextSize(window.touch ? 16 : 15);
        field.setText(oldName);
        field.setSelection(field.length());
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(LONGEST_NAME)});
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        note = look.text("", 14, Look.RED, false);
        Look.show(note, false);
        LinearLayout all = look.box(true, look.sized(field, Look.FILL, window.touch ? 48 : 42, 0), look.sized(note, Look.FILL, Look.FIT, 0, 0, 8, 0, 0),
            look.sized(look.text("Podcasts", 16, Look.TEXT, true), Look.FILL, Look.FIT, 0, 0, 16, 0, 4));
        for (Podcast podcast : podcasts) all.addView(row(podcast));
        WrapBox buttons = new WrapBox(window, look.dp(10));
        buttons.addView(look.button("Save", true, this::save));
        buttons.addView(look.button("Cancel", false, () -> window.close(this)));
        if (id != 0) buttons.addView(look.button("Delete group", false, () -> window.askDeleteGroup(group)));
        all.addView(look.sized(buttons, Look.FILL, Look.FIT, 0, 0, 18, 0, 0));
        all.setPadding(look.dp(16), look.dp(12), look.dp(16), look.dp(20));
        // The field gets the focus when it is touched, not when the page opens
        if (window.touch) all.setFocusableInTouchMode(true);
        ScrollView scroll = new ScrollView(window);
        scroll.addView(all);
        return scroll;
    }

    private View row(Podcast podcast) {
        CheckBox box = new CheckBox(window);
        box.setButtonTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {Look.ORANGE, Look.BORDER}));
        box.setChecked(chosen.contains(podcast.title));
        // The whole row is the button
        box.setClickable(false);
        box.setFocusable(false);
        int size = window.touch ? 44 : 32;
        ImageView cover = look.cover(size, 6);
        covers.add(cover);
        LinearLayout row = look.box(false, box, look.sized(cover, size, size, 0, 6, 0, 0, 0), look.sized(look.text(podcast.title, window.touch ? 16 : 14, Look.TEXT, false), 0, Look.FIT, 1, 14, 0, 0, 0));
        row.setMinimumHeight(look.dp(window.touch ? 60 : 42));
        row.setFocusable(true);
        row.setBackground(look.touchable(0, 0, 8));
        row.setOnClickListener((view) -> {
            box.toggle();
            if (box.isChecked()) chosen.add(podcast.title);
            else chosen.remove(podcast.title);
        });
        return row;
    }

    @Override
    void update(int what) {
        view();
        if (what != App.TIME) for (int i = 0; i < covers.size(); i++) app.pictures.show(covers.get(i), podcasts.get(i).image);
    }

    @Override
    void focus() {
        // Only for the keypad. A finger does not need a place to start
        if (!window.touch && view().findFocus() == null) field.requestFocus();
    }

    /** Saving is at the bottom, which is far away with many podcasts */
    @Override
    void menu() {
        Menu menu = new Menu(window, title()).add("Save", this::save).add("Cancel", () -> window.close(this));
        if (id != 0) menu.add("Delete group", () -> window.askDeleteGroup(group));
        menu.open();
    }

    private void save() {
        String name = field.getText().toString();
        List<String> titles = new ArrayList<>(chosen);
        long[] saved = new long[1];
        send(() -> saved[0] = app.library.saveGroup(id, name, titles), () -> {
            window.close(this);
            if (id == 0) window.openGroup(saved[0]);
        });
    }

    private void send(App.Work work, Runnable done) {
        if (busy) return;
        busy = true;
        app.inBackground(work, (problem) -> {
            busy = false;
            Look.set(note, problem == null ? "" : problem);
            Look.show(note, problem != null);
            // The note is at the top, which may be out of sight
            if (problem != null) window.say(problem);
            else if (window.isOpen(this)) done.run();
        });
    }
}
