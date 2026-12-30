package yapm.phone;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.IBinder;

/** Keeps the app alive with the phone closed, while it plays or downloads. The work happens in Player and Downloads */
public class PlayerService extends Service {
    private static final int ID = 1;
    private static final String CHANNEL = "player";
    private static PlayerService running;

    static void update(App app) {
        boolean needed = app.player.needsPhone() || app.downloads.isBusy();
        if (running != null) {
            running.show(app, needed);
        } else if (needed) {
            try {
                app.startForegroundService(new Intent(app, PlayerService.class));
            } catch (IllegalStateException e) {
                // Android can refuse this while the app is not open. It still plays, but may be stopped
                android.util.Log.w("YAPM", "No service", e);
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL, "Player and downloads", NotificationManager.IMPORTANCE_LOW));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        App app = (App) getApplication();
        String action = intent == null ? null : intent.getAction();
        // Android wants to see the notification first, whatever happens next
        startForeground(ID, notification(app));
        if ("toggle".equals(action)) app.player.toggle();
        else if ("back".equals(action)) app.player.skip(-Player.SKIP);
        else if ("forward".equals(action)) app.player.skip(Player.SKIP);
        show(app, app.player.needsPhone() || app.downloads.isBusy());
        return START_NOT_STICKY;
    }

    private void show(App app, boolean needed) {
        if (needed) {
            try {
                startForeground(ID, notification(app));
            } catch (IllegalStateException e) {
                // The same as in update
                android.util.Log.w("YAPM", "Not in front", e);
            }
        } else if (app.player.current != null) {
            stopForeground(STOP_FOREGROUND_DETACH);
            getSystemService(NotificationManager.class).notify(ID, notification(app));
        } else {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    private Notification notification(App app) {
        Player player = app.player;
        Notification.Builder builder = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.shield_small).setColor(Look.ORANGE)
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
            .setVisibility(Notification.VISIBILITY_PUBLIC).setShowWhen(false).setOnlyAlertOnce(true).setOngoing(player.isPlaying());
        if (player.current == null || (app.downloads.isBusy() && !player.isPlaying())) {
            return builder.setContentTitle(app.downloads.isBusy() ? "Saving episodes to the phone" : "YAPM").setContentText(app.downloads.text()).build();
        }
        return builder.setContentTitle(player.current.title).setContentText(player.current.podcast)
            .addAction(action("back", "Back 30 seconds", R.drawable.back))
            .addAction(player.isPlaying() ? action("toggle", "Pause", R.drawable.pause) : action("toggle", "Play", R.drawable.play))
            .addAction(action("forward", "Forward 30 seconds", R.drawable.forward))
            .setStyle(new Notification.MediaStyle().setMediaSession(player.token()).setShowActionsInCompactView(0, 1, 2)).build();
    }

    private Notification.Action action(String name, String label, int icon) {
        PendingIntent intent = PendingIntent.getForegroundService(this, 0, new Intent(this, PlayerService.class).setAction(name), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), label, intent).build();
    }

    @Override
    public void onDestroy() {
        running = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
