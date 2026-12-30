package yapm.phone;

import android.view.KeyEvent;
import android.view.View;

/** One screen, without the bars around it */
abstract class Screen {
    final MainActivity window;
    final App app;
    final Look look;
    private View view;

    Screen(MainActivity window) {
        this.window = window;
        app = window.app;
        look = window.look;
    }

    /** Kept, so going back shows it as it was */
    View view() {
        if (view == null) view = make();
        return view;
    }

    void forgetView() {
        view = null;
    }

    /** The width changed, because a smartphone was turned */
    void resized() {
    }

    abstract String title();

    /** If a smartphone shows the title above it */
    boolean needsTitle() {
        return true;
    }

    /** Which link in the smartphone's top bar this belongs to, or -1 for the one of the screen before it */
    int tab() {
        return -1;
    }

    abstract View make();

    void update(int what) {
    }

    /** Puts the keypad somewhere useful */
    void focus() {
        view().requestFocus();
    }

    /** The # key */
    void menu() {
        refresh();
    }

    void refresh() {
        app.refresh((problem) -> {
            if (problem != null) window.say(problem);
        });
    }

    /** True if this screen has its own use for the key */
    boolean key(KeyEvent event) {
        return false;
    }
}
