package yapm.phone;

import android.content.Context;
import android.content.res.Configuration;
import android.util.DisplayMetrics;
import android.view.WindowManager;

/** Chooses between the keypad and the smartphone layout */
class Layout {
    static final String[] NAMES = {"Automatic", "Keypad", "Touch"};

    static int chosen(Context context) {
        return context.getSharedPreferences("layout", 0).getInt("chosen", 0);
    }

    static void choose(Context context, int choice) {
        context.getSharedPreferences("layout", 0).edit().putInt("chosen", choice).apply();
    }

    static boolean isTouch(Context context) {
        int chosen = chosen(context);
        if (chosen != 0) return chosen == 2;
        Configuration phone = context.getResources().getConfiguration();
        if (phone.keyboard == Configuration.KEYBOARD_12KEY || phone.touchscreen == Configuration.TOUCHSCREEN_NOTOUCH) return false;
        // The whole screen, because the app can be in only a part of it. Not every phone tells that it has a
        // keypad, or how dense its screen is, so both the real size and the number of pixels count
        DisplayMetrics screen = new DisplayMetrics();
        ((WindowManager) context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(screen);
        int longest = Math.max(screen.widthPixels, screen.heightPixels);
        return longest >= 800 && longest / screen.density >= 560;
    }
}
