package yapm.phone;

import android.view.View;
import android.widget.FrameLayout;

/** The bars around the open screen */
abstract class Frame {
    final MainActivity window;
    final App app;
    final Look look;
    final FrameLayout middle;
    View view;

    Frame(MainActivity window) {
        this.window = window;
        app = window.app;
        look = window.look;
        middle = new FrameLayout(window);
    }

    abstract void update(Screen screen, int tab, int what);

    void resized() {
    }

    String status() {
        return app.refreshing ? "Refreshing" : app.library.offline ? "Offline" : "";
    }
}
