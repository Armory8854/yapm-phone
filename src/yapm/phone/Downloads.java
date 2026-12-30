package yapm.phone;

import android.os.SystemClock;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Saves episodes to the phone, one at a time. Only used from the main thread */
class Downloads {
    private final App app;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Set<Long> waiting = new LinkedHashSet<>();
    private volatile long stopped;
    private long busy;
    private volatile int percent = -1;
    String problem = "";

    Downloads(App app) {
        this.app = app;
    }

    boolean isBusy() {
        return !waiting.isEmpty();
    }

    /** Empty if it is not being saved */
    String text(long id) {
        if (!waiting.contains(id)) return "";
        return id == busy && percent >= 0 ? "Saving " + percent + "%" : "Saving";
    }

    String text() {
        Episode episode = app.library.episode(busy);
        return episode == null ? "" : episode.title;
    }

    void add(Episode episode) {
        if (app.library.onPhone.contains(episode.id) || !waiting.add(episode.id)) return;
        problem = "";
        PlayerService.update(app);
        app.changed();
        worker.execute(() -> save(episode));
    }

    void stop(long id) {
        if (!waiting.remove(id)) return;
        if (id == busy) stopped = id;
        PlayerService.update(app);
        app.changed();
    }

    private void save(Episode episode) {
        boolean[] go = new boolean[1];
        java.util.concurrent.CountDownLatch asked = new java.util.concurrent.CountDownLatch(1);
        app.main.post(() -> {
            go[0] = waiting.contains(episode.id);
            if (go[0]) busy = episode.id;
            asked.countDown();
        });
        try {
            asked.await();
        } catch (InterruptedException e) {
            return;
        }
        if (!go[0]) return;
        stopped = 0;
        percent = -1;
        String result = "";
        long[] shown = new long[1];
        try {
            // The newest link, because the list may have changed while this was waiting
            Episode fresh = app.library.episode(episode.id);
            if (fresh == null) throw new IOException("This episode is gone");
            app.library.download(fresh, (done, total) -> {
                long now = SystemClock.elapsedRealtime();
                if (now - shown[0] > 1000) {
                    shown[0] = now;
                    percent = total > 0 ? (int) (done * 100 / total) : -1;
                    app.main.post(() -> app.changed(App.LOOKS));
                }
                return stopped != episode.id;
            });
            // Chapters and the description too, for when there is no connection
            try {
                app.library.details(episode.id);
            } catch (IOException | org.json.JSONException e) {
                // It still plays without them
            }
        } catch (IOException e) {
            if (stopped != episode.id) result = "Could not save " + episode.title;
        }
        String text = result;
        app.main.post(() -> {
            app.library.findFiles();
            // Stopped just as it finished
            if (!waiting.remove(episode.id)) delete(episode.id);
            busy = 0;
            if (!text.isEmpty()) problem = text;
            PlayerService.update(app);
            app.changed();
        });
    }

    void delete(long id) {
        app.library.deleteFile(id);
        app.library.findFiles();
        app.changed();
    }
}
