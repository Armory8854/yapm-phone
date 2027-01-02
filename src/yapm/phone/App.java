package yapm.phone;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;

/** What the screen, the player and the downloads share */
public class App extends Application {
    interface Work {
        void run() throws IOException, JSONException;
    }

    interface Watcher {
        /** TIME, LOOKS or LISTS, where each one includes those before it */
        void changed(int what);
    }

    static final int TIME = 0, LOOKS = 1, LISTS = 2;

    final Handler main = new Handler(Looper.getMainLooper());
    /** One at a time, so YAPM hears everything in the right order */
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    /** For what YAPM may need a while for, so positions don't wait for it */
    private final ExecutorService aside = Executors.newSingleThreadExecutor();
    final List<Watcher> watchers = new ArrayList<>();
    Library library;
    Player player;
    Downloads downloads;
    Pictures pictures;
    boolean loaded;
    boolean refreshing;
    /** Set when YAPM does not accept the key anymore */
    boolean removed;

    @Override
    public void onCreate() {
        super.onCreate();
        library = new Library(getFilesDir(), new Api());
        player = new Player(this);
        downloads = new Downloads(this);
        pictures = new Pictures(this);
        inBackground(() -> {
            library.load();
            main.post(() -> {
                loaded = true;
                player.restore();
                changed();
                refresh(null);
            });
        }, null);
    }

    /** Runs where waiting is allowed, and then done on the screen's side, with null if it worked */
    void inBackground(Work work, Done done) {
        run(network, work, done);
    }

    void aside(Work work, Done done) {
        run(aside, work, done);
    }

    private void run(ExecutorService where, Work work, Done done) {
        where.execute(() -> {
            String problem = null;
            try {
                work.run();
            } catch (Api.Refused e) {
                problem = e.getMessage();
                if (e.status == 401) main.post(() -> removed = true);
            } catch (JSONException e) {
                problem = "That does not look like YAPM";
            } catch (IOException e) {
                problem = library.offline || e.getMessage() == null ? "Can't reach YAPM" : e.getMessage();
            } catch (RuntimeException e) {
                android.util.Log.e("YAPM", "Unexpected", e);
                problem = "Something went wrong";
            }
            String result = problem;
            main.post(() -> {
                if (done != null) done.done(result);
                changed();
            });
        });
    }

    interface Done {
        void done(String problem);
    }

    void refresh(Done done) {
        if (!library.api.isLoggedIn() || refreshing) return;
        refreshing = true;
        changed();
        inBackground(library::refresh, (problem) -> {
            refreshing = false;
            player.findSpeed();
            player.catchUp();
            if (done != null) done.done(problem);
        });
    }

    /** Sends what changed here. Without a connection it is sent later */
    void send() {
        if (!library.api.isLoggedIn()) return;
        Set<Long>[] taken = new Set[] {Collections.emptySet()};
        inBackground(() -> taken[0] = library.sendChanges(), (problem) -> player.saved(problem == null, taken[0]));
    }

    void setPlayed(List<Long> ids, boolean played) {
        library.setPlayed(ids, played);
        changed();
        send();
    }

    void changeQueue(String action, List<Long> ids, int step) {
        library.changeQueue(action, ids, step);
        changed();
        send();
    }

    void changed() {
        changed(LISTS);
    }

    void changed(int what) {
        for (Watcher watcher : new ArrayList<>(watchers)) watcher.changed(what);
    }
}
