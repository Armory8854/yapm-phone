package yapm.phone;

import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** A list of choices. Each one also has a number on the keypad */
class Menu {
    private final MainActivity screen;
    private final String title;
    private final List<String> names = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();
    private int chosen = -1;

    Menu(MainActivity screen, String title) {
        this.screen = screen;
        this.title = title;
    }

    Menu add(String name, Runnable action) {
        names.add(name);
        actions.add(action);
        return this;
    }

    Menu choose(String name, boolean isChosen, Runnable action) {
        if (isChosen) chosen = names.size();
        return add(name, action);
    }

    void open() {
        if (names.isEmpty()) return;
        Look look = screen.look;
        Dialog dialog = new Dialog(screen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        TextView top = look.text(title, 15, Look.BRIGHT, true);
        top.setMaxLines(2);
        top.setPadding(look.dp(8), look.dp(2), look.dp(8), look.dp(6));
        LinearLayout list = look.box(true, top);
        List<Runnable> run = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            Runnable action = actions.get(i);
            run.add(() -> {
                dialog.dismiss();
                action.run();
            });
            TextView key = look.text(i < 9 && !screen.touch ? "" + (i + 1) : "", 13, Look.ORANGE, true);
            TextView name = look.text(names.get(i), screen.touch ? 16 : 15, i == chosen ? Look.ORANGE : Look.TEXT, true);
            LinearLayout row = look.box(false, look.sized(key, screen.touch ? 4 : 22, Look.FIT, 0), look.sized(name, 0, Look.FIT, 1));
            row.setMinimumHeight(look.dp(screen.touch ? 48 : 38));
            row.setPadding(look.dp(8), look.dp(4), look.dp(8), look.dp(4));
            row.setBackground(look.touchable(0, 0, 8));
            row.setFocusable(true);
            int number = i;
            row.setOnClickListener((view) -> run.get(number).run());
            list.addView(row);
            if (i == Math.max(chosen, 0)) row.requestFocus();
        }
        ScrollView scroll = new ScrollView(screen);
        scroll.addView(list);
        scroll.setPadding(look.dp(8), look.dp(10), look.dp(8), look.dp(10));
        scroll.setBackground(look.shape(Look.PANEL, Look.LINE, 1, 12));
        dialog.setContentView(scroll);
        dialog.setOnKeyListener((any, code, event) -> {
            int digit = MainActivity.digit(code);
            if (code == KeyEvent.KEYCODE_POUND || code == KeyEvent.KEYCODE_SOFT_RIGHT || code == KeyEvent.KEYCODE_SOFT_LEFT) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) dialog.dismiss();
                return true;
            }
            if (digit < 0) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && digit > 0 && digit <= run.size()) run.get(digit - 1).run();
            return true;
        });
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0));
        window.setGravity(Gravity.BOTTOM);
        window.setDimAmount(0.6f);
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        dialog.show();
    }
}
