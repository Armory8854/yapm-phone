package yapm.phone;

import static org.robolectric.Shadows.shadowOf;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowMediaPlayer;

/** A simulated phone, and ways to use it */
abstract class Phone {
    MainActivity window;
    App app;
    ActivityController<MainActivity> controller;

    static void check(String name, boolean right, Object... extra) {
        LibraryTest.check(name, right, extra);
        // Everything after it would fail too
        if (LibraryTest.failed > 2) throw new AssertionError("Too much is wrong");
    }

    void wait(int seconds) {
        // In steps, because the network is real while the phone's clock is not
        for (int i = 0; i < seconds * 2; i++) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
            sleep(15);
        }
    }

    static void sleep(int time) {
        try {
            Thread.sleep(time);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    boolean until(BooleanSupplier ready) {
        // A hot Raspberry Pi is slow, so this is patient
        for (long end = System.currentTimeMillis() + 25000; System.currentTimeMillis() < end; sleep(20)) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));
            if (ready.getAsBoolean()) return true;
        }
        return false;
    }

    /** What Android does with an arrow that nothing used */
    static void move(View root, int code) {
        int way = code == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : code == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : code == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : code == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT : 0;
        View focus = root.findFocus();
        View next = way == 0 || focus == null ? null : focus.focusSearch(way);
        if (next == null || next == focus) return;
        android.graphics.Rect from = new android.graphics.Rect();
        focus.getFocusedRect(from);
        ((ViewGroup) root).offsetDescendantRectToMyCoords(focus, from);
        ((ViewGroup) root).offsetRectIntoDescendantCoords(next, from);
        next.requestFocus(way, from);
    }

    void press(int... codes) {
        for (int code : codes) {
            Dialog dialog = ShadowDialog.getLatestDialog();
            for (int action : new int[] {KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
                KeyEvent event = new KeyEvent(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, code, 0);
                View root = (dialog != null && dialog.isShowing() ? dialog.getWindow() : window.getWindow()).getDecorView();
                if (!root.dispatchKeyEvent(event) && action == KeyEvent.ACTION_DOWN) move(root, code);
                shadowOf(Looper.getMainLooper()).idle();
            }
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
    }

    void picture(String name) throws Exception {
        shadowOf(Looper.getMainLooper()).idle();
        View root = window.getWindow().getDecorView();
        Bitmap picture = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(picture);
        root.draw(canvas);
        Dialog dialog = ShadowDialog.getLatestDialog();
        if (dialog != null && dialog.isShowing()) {
            View top = dialog.getWindow().getDecorView();
            canvas.drawColor(0x99000000);
            canvas.translate((root.getWidth() - top.getWidth()) / 2f, root.getHeight() - top.getHeight());
            top.draw(canvas);
        }
        try (FileOutputStream out = new FileOutputStream("/shots/" + name + ".png")) {
            picture.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** With the cursor at the end, like after typing */
    static void type(EditText field, String words) {
        field.setText(words);
        field.setSelection(field.length());
    }

    String text() {
        Dialog dialog = ShadowDialog.getLatestDialog();
        return text((dialog != null && dialog.isShowing() ? dialog.getWindow() : window.getWindow()).getDecorView());
    }

    static String text(View view) {
        if (view.getVisibility() != View.VISIBLE) return "";
        if (view instanceof TextView) return ((TextView) view).getText() + "\n";
        StringBuilder all = new StringBuilder();
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) all.append(text(((ViewGroup) view).getChildAt(i)));
        return all.toString();
    }

    /** The number of a choice in the open menu */
    void choose(String name) {
        String[] lines = text().split("\n");
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].startsWith(name)) {
                press(KeyEvent.KEYCODE_0 + Integer.parseInt(lines[i - 1]));
                return;
            }
        }
        check("menu has " + name, false, text());
    }

    static String db(String query) {
        try {
            return LibraryTest.db(query);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    String saved(long id) {
        return db("SELECT current_progress, episode_played FROM episodes WHERE episode_id=" + id);
    }

    void start() {
        LibraryTest.failed = 0;
        // No touching, so the arrow keys work from the start
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        db("UPDATE episodes SET current_progress=0, progress_time=0, episode_played=0, progress_device=NULL");
        db("UPDATE settings SET play_queue='[]'");
        ShadowMediaPlayer.setMediaInfoProvider((source) -> new ShadowMediaPlayer.MediaInfo(300000, 100));
        controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
        window = controller.get();
        app = (App) window.getApplication();
        check("asks to log in", until(() -> text().contains("Log in")), text());
    }

    void logIn() throws Exception {
        type((EditText) window.getWindow().getCurrentFocus(), "127.0.0.1:8000");
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        type((EditText) window.getWindow().getCurrentFocus(), LibraryTest.control("code", ""));
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER);
        check("logged in", until(() -> app.library.api.isLoggedIn() && !app.refreshing && app.library.episodes.size() == 260), text());
    }
}
