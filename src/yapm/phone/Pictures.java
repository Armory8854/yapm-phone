package yapm.phone;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Covers, kept small. Loads each one once and keeps it on the phone */
class Pictures {
    private static final int SIZE = 240;
    private final App app;
    private final File folder;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Set<String> loading = new HashSet<>();
    private final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override
        protected int sizeOf(String link, Bitmap picture) {
            return picture.getByteCount();
        }
    };

    Pictures(App app) {
        this.app = app;
        folder = new File(app.getCacheDir(), "covers");
        folder.mkdirs();
    }

    void show(ImageView view, String link) {
        view.setTag(link);
        Bitmap picture = memory.get(link);
        view.setImageBitmap(picture);
        // Without a picture yet. Every row that waits for it is found again by redrawing the list
        if (picture != null || link.length() < 2 || !loading.add(link)) return;
        worker.execute(() -> {
            Bitmap loaded = load(link);
            app.main.post(() -> {
                if (loaded == null) {
                    // Tries again a while later, not for every row that scrolls past
                    app.main.postDelayed(() -> loading.remove(link), 60000);
                    return;
                }
                loading.remove(link);
                memory.put(link, loaded);
                if (link.equals(view.getTag())) view.setImageBitmap(loaded);
                app.changed(App.LOOKS);
            });
        });
    }

    private Bitmap load(String link) {
        File file = new File(folder, Integer.toHexString(link.hashCode()) + "-" + link.length());
        try {
            if (!file.exists()) app.library.api.download(link, file, null);
        } catch (IOException e) {
            return null;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        options.inJustDecodeBounds = false;
        options.inSampleSize = Math.max(1, Math.min(options.outWidth, options.outHeight) / SIZE);
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap picture = BitmapFactory.decodeFile(file.getPath(), options);
        if (picture == null) {
            file.delete();
            return null;
        }
        int side = Math.min(picture.getWidth(), picture.getHeight());
        Bitmap square = Bitmap.createBitmap(picture, (picture.getWidth() - side) / 2, (picture.getHeight() - side) / 2, side, side);
        return side > SIZE ? Bitmap.createScaledBitmap(square, SIZE, SIZE, true) : square;
    }
}
