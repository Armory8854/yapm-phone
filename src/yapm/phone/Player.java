package yapm.phone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The player. It works the same way as the one on the web page. Only used from the main thread */
class Player {
    static final int SKIP = 30;
    static final float[] SPEEDS = {0.75f, 1, 1.1f, 1.2f, 1.25f, 1.3f, 1.4f, 1.5f, 1.6f, 1.7f, 1.75f, 1.8f, 1.9f, 2, 2.25f, 2.5f, 2.75f, 3};
    static final int SLEEP_OFF = 0, SLEEP_AT_END = -1;
    private static final int SAVE_INTERVAL = 10000;
    /** How long after pressing play a newer position from YAPM is still used */
    private static final int TAKE_OVER_TIME = 60000;
    private static final int SLEEP_FADE = 10000;
    /** Milliseconds. Jumping over less of a pause than this saves nothing */
    private static final int SHORTEST_JUMP = 300;
    private static final int SLOW_JUMP = 1500;
    private static final int ASK_INTERVAL = 15000;

    private final App app;
    private final SharedPreferences memory;
    private final AudioManager sound;
    private final MediaSession session;
    private final PowerManager.WakeLock awake;
    private final WifiManager.WifiLock wifi;
    private final AudioFocusRequest focus;

    Episode current;
    /** For the player's screen, empty if there is nothing to say */
    String message = "";
    float speed;
    /** For podcasts without a speed of their own */
    private float usualSpeed;
    /** Chapters, description and support link of the current episode. Null until YAPM sent them */
    JSONObject details;
    private long detailsFor;
    private MediaPlayer media;
    private boolean ready;
    /** The user wants it to play, though it may still be loading */
    private boolean wanted;
    private boolean pausedForCall;
    private boolean hasFocus;

    // The list that the episode was picked from, and where it was before the queue
    private String podcast = "";
    private int filter;
    private long before;
    private final Set<Long> done = new HashSet<>();

    // Which device has the episode. See API.md
    private boolean holding, takingOver, picked;
    private long pressedAt, lastTry;
    private int turn;
    private int lastSaved = -1;
    private boolean pastMark;

    /** Start and end of each pause in milliseconds, if silence is skipped in this episode */
    private int[][] pauses = {};
    /** When a jump over a pause started, 0 if there is none */
    private long jumpedAt;
    private int slowJumps;
    private long lastAsked;
    /** YAPM has not said that there is nothing to wait for */
    private boolean canAsk;
    private boolean skipSilence;
    /** Made up for each time that an episode is streamed through YAPM, which it needs to look for the pauses. Otherwise empty */
    private String stream = "";
    private long loadedAgain;
    /** The last place that really played. A stream that breaks off can look like the end of the episode */
    private int heard;
    /** Where the listening stats counted to in milliseconds, -1 if they start again. And when, and how fast */
    private int countedTo = -1;
    private long countedAt;
    private float countedSpeed;

    private int sleepMinutes;
    private long sleepAt;

    Player(App app) {
        this.app = app;
        memory = app.getSharedPreferences("player", 0);
        speed = usualSpeed = memory.getFloat("speed", 1);
        skipSilence = memory.getBoolean("skip-silence", false);
        sound = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        awake = ((PowerManager) app.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yapm:player");
        awake.setReferenceCounted(false);
        wifi = ((WifiManager) app.getSystemService(Context.WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "yapm:player");
        wifi.setReferenceCounted(false);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes()).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(this::focusChanged, app.main).build();
        session = new MediaSession(app, "YAPM");
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                play();
            }

            @Override
            public void onPause() {
                pause();
            }

            @Override
            public void onStop() {
                pause();
            }

            @Override
            public void onSkipToNext() {
                skip(SKIP);
            }

            @Override
            public void onSkipToPrevious() {
                skip(-SKIP);
            }

            @Override
            public void onFastForward() {
                skip(SKIP);
            }

            @Override
            public void onRewind() {
                skip(-SKIP);
            }

            @Override
            public void onSeekTo(long position) {
                seekTo((int) (position / 1000));
            }
        }, app.main);
        // Unplugging headphones should not play it out loud
        app.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                pause();
            }
        }, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }

    private static AudioAttributes attributes() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    }

    MediaSession.Token token() {
        return session.getSessionToken();
    }

    /** Shows the last episode again, without loading it */
    void restore() {
        if (current != null) return;
        current = app.library.episode(memory.getLong("episode", 0));
        podcast = memory.getString("podcast", "");
        filter = memory.getInt("filter", 0);
        before = memory.getLong("before", 0);
        if (current != null && before == 0) before = current.id;
        findSpeed();
        loadDetails();
    }

    /** Does nothing if they are there, so it can be asked again after a failure */
    void loadDetails() {
        if (current == null || (detailsFor == current.id && details != null) || !app.library.api.isLoggedIn()) return;
        long id = detailsFor = current.id;
        details = null;
        JSONObject[] answer = new JSONObject[1];
        app.aside(() -> answer[0] = app.library.details(id), (problem) -> {
            if (detailsFor != id || answer[0] == null) return;
            details = answer[0];
            findPauses();
        });
    }

    JSONArray chapters() {
        JSONArray list = details == null ? null : details.optJSONArray("chapters");
        return list == null ? new JSONArray() : list;
    }

    /** The name of the chapter that is playing, or empty */
    String chapter() {
        String title = "";
        JSONArray list = chapters();
        for (int i = 0; i < list.length(); i++) {
            JSONObject chapter = list.optJSONObject(i);
            if (chapter != null && chapter.optDouble("startTime", 0) <= position()) title = chapter.optString("title");
        }
        return title;
    }

    /* What the user does */

    boolean isPlaying() {
        return wanted;
    }

    /** Also during a call, because it goes on after it */
    boolean needsPhone() {
        return wanted || pausedForCall;
    }

    boolean isLoading() {
        return wanted && !ready;
    }

    /** The user picked an episode. After it, the player goes on with the same list */
    void pick(Episode episode, String fromPodcast, int fromFilter) {
        podcast = fromPodcast;
        filter = fromFilter;
        before = episode.id;
        done.clear();
        if (current != null && current.id == episode.id) play();
        else load(episode, true);
    }

    /** Afterwards it goes on from the episode before the queue */
    void pickQueued(Episode episode) {
        if (current != null) {
            if (before == 0) before = current.id;
            done.add(current.id);
        }
        load(episode, true);
    }

    void toggle() {
        if (wanted) pause();
        else play();
    }

    void play() {
        if (current == null) return;
        if (media == null) {
            load(current, true);
            return;
        }
        wanted = true;
        if (!ready) return;
        if (!start()) return;
        pressed();
    }

    void pause() {
        pausedForCall = false;
        pauseFor("");
    }

    private void pauseFor(String reason) {
        boolean was = wanted;
        wanted = false;
        message = reason;
        if (media != null && ready && media.isPlaying()) {
            countListening();
            media.pause();
        }
        if (was) savePosition(false);
        if (hasFocus && !pausedForCall) {
            sound.abandonAudioFocusRequest(focus);
            hasFocus = false;
        }
        show();
    }

    void skip(int seconds) {
        seekTo(position() + seconds);
    }

    void seekTo(int seconds) {
        if (current == null) return;
        int length = length();
        int to = Math.max(0, length > 0 ? Math.min(seconds, length) : seconds);
        picked = true;
        if (ready) {
            if (wanted) countListening();
            jumpedAt = 0;
            media.seekTo(to * 1000L, MediaPlayer.SEEK_CLOSEST_SYNC);
            seekingTo = heard = to;
            save(to);
            if (!wanted) pressed();
        } else {
            // Used when it is loaded
            app.library.setPosition(current.id, to, true);
        }
        show();
    }

    /** What the player says is behind while it is still jumping */
    private int seekingTo = -1;

    int position() {
        if (current == null) return 0;
        if (seekingTo >= 0) return seekingTo;
        return ready ? media.getCurrentPosition() / 1000 : app.library.place(current.id).position;
    }

    int length() {
        if (ready && media.getDuration() > 0) return media.getDuration() / 1000;
        return current == null ? 0 : current.length;
    }

    boolean hasOwnSpeed() {
        return current != null && app.library.ownSpeed(current.podcast) != null;
    }

    /** Gives the podcast its own speed, or goes back to the usual one. Returns what to tell the user */
    String switchOwnSpeed() {
        if (current == null) return "Pick an episode first";
        boolean own = !hasOwnSpeed();
        app.library.setOwnSpeed(current.podcast, own ? speed : null);
        findSpeed();
        app.send();
        show();
        return "Speed " + speedText(speed) + (own ? " for " + current.podcast : "");
    }

    /** For this podcast if it has its own, or else for all the others */
    void setSpeed(float value) {
        if (hasOwnSpeed()) {
            app.library.setOwnSpeed(current.podcast, value);
            app.send();
        } else {
            usualSpeed = value;
            memory.edit().putFloat("speed", value).apply();
        }
        findSpeed();
    }

    /** After another episode, or when the speed was changed somewhere else */
    void findSpeed() {
        Float own = current == null ? null : app.library.ownSpeed(current.podcast);
        float value = own == null ? usualSpeed : own;
        if (value == speed) return;
        if (wanted) countListening();
        speed = value;
        // Setting it on a paused player would start it
        if (ready && media.isPlaying()) useSpeed();
        checkPauses.run();
        show();
    }

    void changeSpeed(int step) {
        int place = 0;
        for (int i = 0; i < SPEEDS.length; i++) if (SPEEDS[i] <= speed + 0.001f) place = i;
        setSpeed(SPEEDS[Math.min(Math.max(place + step, 0), SPEEDS.length - 1)]);
    }

    private void useSpeed() {
        try {
            media.setPlaybackParams(new PlaybackParams().setSpeed(speed).setPitch(1));
        } catch (IllegalArgumentException | IllegalStateException e) {
            message = "This phone can't play at " + speedText(speed);
        }
    }

    static String speedText(float speed) {
        return (speed == (int) speed ? "" + (int) speed : "" + speed) + "x";
    }

    void setSleep(int choice) {
        sleepMinutes = choice;
        sleepAt = choice > 0 ? SystemClock.elapsedRealtime() + choice * 60000L : 0;
        if (media != null) media.setVolume(1, 1);
        show();
    }

    String sleepText() {
        if (sleepMinutes == SLEEP_AT_END) return "End";
        if (sleepMinutes == SLEEP_OFF) return "Off";
        return Math.max(1, (sleepAt - SystemClock.elapsedRealtime() + 59999) / 60000) + " min";
    }

    void playNext(boolean autoplay) {
        Episode next = next();
        if (next == null) return;
        if (app.library.queue.contains(next.id)) done.add(current.id);
        else {
            before = next.id;
            done.clear();
        }
        load(next, autoplay);
    }

    Episode next() {
        return current == null ? null : app.library.next(current, before == 0 ? current.id : before, done, podcast, filter);
    }

    /* Loading and playing */

    private void load(Episode episode, boolean autoplay) {
        if (ready) savePosition(true);
        release();
        current = episode;
        message = "";
        wanted = autoplay;
        holding = takingOver = picked = false;
        pressedAt = 0;
        lastSaved = -1;
        canAsk = true;
        lastAsked = 0;
        pastMark = app.library.place(episode.id).played;
        details = null;
        loadDetails();
        memory.edit().putLong("episode", episode.id).putString("podcast", podcast).putInt("filter", filter).putLong("before", before).apply();
        findSpeed();
        if (!autoplay) {
            // Loaded when play is pressed
            sound.abandonAudioFocusRequest(focus);
            hasFocus = false;
            show();
            return;
        }
        awake.acquire(60000);
        show();
        int thisTurn = ++turn;
        // Its place first, because another device may have gone on with it. Stays short without a connection
        Library.Taken[] taken = new Library.Taken[1];
        Runnable open = () -> {
            if (thisTurn != turn || media != null) return;
            if (taken[0] != null) {
                holding = true;
                if (!picked) app.library.usePosition(episode.id, taken[0].position);
            }
            pressedAt = lastTry = SystemClock.elapsedRealtime();
            open(episode);
        };
        app.inBackground(() -> taken[0] = app.library.takeOver(episode.id), (problem) -> open.run());
        app.main.postDelayed(open, 5000);
    }

    private void open(Episode episode) {
        MediaPlayer fresh = new MediaPlayer();
        media = fresh;
        fresh.setAudioAttributes(attributes());
        fresh.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK);
        fresh.setOnPreparedListener((player) -> {
            if (media == fresh) prepared();
        });
        fresh.setOnSeekCompleteListener((player) -> {
            if (media != fresh) return;
            seekingTo = -1;
            countedTo = -1;
            if (wanted) countListening();
            if (jumpedAt > 0) jumped();
            else show();
            checkPauses.run();
        });
        fresh.setOnCompletionListener((player) -> {
            if (media != fresh || !ready) return;
            countListening();
            // If the pauses are known, YAPM had all of it, so this is the real end
            if (silence() == null && heard < length() - 10 && mayLoadAgain()) failed(heard);
            else ended();
        });
        fresh.setOnErrorListener((player, what, extra) -> {
            if (media == fresh) failed(position());
            return true;
        });
        try {
            stream = needsYapm(episode) ? Long.toString(System.currentTimeMillis(), 36) : "";
            if (app.library.onPhone.contains(episode.id)) fresh.setDataSource(app.library.file(episode.id).getPath());
            // YAPM sends the phone on to the podcast's own server if skipping does not work
            else fresh.setDataSource(app, Uri.parse(app.library.api.address + episode.audio + (stream.isEmpty() ? "" : "&skip=" + stream)));
            fresh.prepareAsync();
        } catch (IOException | RuntimeException e) {
            failed(position());
        }
    }

    private void prepared() {
        ready = true;
        int from = app.library.place(current.id).position;
        // Starts over if that is already at the end
        if (length() > 0 && from >= length() - 2) from = 0;
        lastSaved = heard = from;
        if (from > 0) {
            seekingTo = from;
            media.seekTo(from * 1000L, MediaPlayer.SEEK_CLOSEST_SYNC);
        }
        findPauses();
        if (wanted) start();
        awake.release();
        show();
    }

    /** YAPM only keeps a stream for an hour, and it can break off. Not again and again if that does not help */
    private boolean mayLoadAgain() {
        return wanted && !stream.isEmpty() && (loadedAgain == 0 || SystemClock.elapsedRealtime() - loadedAgain > 60000);
    }

    private void failed(int place) {
        boolean wasPlaying = ready, again = mayLoadAgain();
        if (wasPlaying && place != lastSaved) save(place);
        release();
        if (again) {
            loadedAgain = SystemClock.elapsedRealtime();
            load(current, true);
            return;
        }
        wanted = false;
        message = wasPlaying ? "Connection lost. Press play to go on" : app.library.onPhone.contains(current.id) ? "Could not load this episode" : "Could not stream this episode";
        show();
    }

    private void release() {
        if (wanted) countListening();
        countedTo = -1;
        turn++;
        ready = false;
        seekingTo = -1;
        stream = "";
        pauses = new int[0][];
        jumpedAt = 0;
        app.main.removeCallbacks(tick);
        app.main.removeCallbacks(checkPauses);
        if (media != null) media.release();
        media = null;
        if (awake.isHeld()) awake.release();
    }

    /** For when its file is deleted, or the user logs out */
    void close() {
        if (wanted) pause();
        release();
        current = null;
        message = "";
        findSpeed();
        show();
    }

    private boolean start() {
        if (!hasFocus && sound.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            wanted = false;
            message = "Something else is using the sound";
            show();
            return false;
        }
        hasFocus = true;
        pausedForCall = false;
        message = "";
        media.start();
        useSpeed();
        countedTo = -1;
        countListening();
        if (app.library.queue.contains(current.id)) app.changeQueue("remove", Library.only(current.id), 0);
        app.main.removeCallbacks(tick);
        app.main.postDelayed(tick, 1000);
        checkPauses.run();
        show();
        return true;
    }

    private void focusChanged(int change) {
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (pausedForCall && !wanted) play();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
            pause();
        } else if (wanted) {
            // A call or a notification. Goes on after it
            pausedForCall = true;
            pauseFor("");
        }
    }

    private void ended() {
        wanted = false;
        // A finished episode starts from the beginning if it is ever played again
        save(0);
        finish();
        boolean stop = sleepMinutes == SLEEP_AT_END;
        if (stop) setSleep(SLEEP_OFF);
        if (next() == null) {
            Episode last = current;
            release();
            current = last;
            sound.abandonAudioFocusRequest(focus);
            hasFocus = false;
            show();
        } else {
            // The next one is ready for when play is pressed again
            ready = false;
            playNext(!stop);
        }
    }

    private void finish() {
        app.setPlayed(Library.only(current.id), true);
    }

    /** Adds what played since the last time. Every second, and before the place or the speed changes */
    private void countListening() {
        if (!ready || seekingTo >= 0) {
            countedTo = -1;
            return;
        }
        int now = media.getCurrentPosition();
        long time = SystemClock.elapsedRealtime();
        if (countedTo >= 0) {
            double played = now - countedTo, listened = played / countedSpeed;
            // More than the clock says was a jump
            if (played > 0 && listened < time - countedAt + 1000) app.library.addListening(current.id, listened / 1000, (played - listened) / 1000, 0);
        }
        countedTo = now;
        countedAt = time;
        countedSpeed = speed;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!ready || !wanted) return;
            app.main.postDelayed(this, 1000);
            countListening();
            int now = heard = position();
            // Many episodes end with credits or ads that people skip. Marks only once, so that
            // marking it as unplayed again during those still works
            boolean past = length() > 0 && now >= length() * (long) app.library.playedPercent / 100;
            if (past && !pastMark && !app.library.place(current.id).played) finish();
            pastMark = past;
            if (seekingTo < 0 && (now < lastSaved || (now - lastSaved) * 1000f >= SAVE_INTERVAL * Math.max(speed, 1))) savePosition(false);
            checkSleep();
            checkPauses.run();
            askForPauses();
            app.changed(App.TIME);
        }
    };

    /* Skipping silence. Playing the pauses faster would cut off words, because sound is prepared ahead of time */

    /** Needs both the details from YAPM and the length of the file, which can come in any order */
    private void findPauses() {
        pauses = new int[0][];
        slowJumps = 0;
        JSONObject silence = silence();
        if (!skipsSilence() || !ready || silence == null || !fits(silence)) return;
        JSONArray list = silence.optJSONArray("pauses");
        int[][] found = new int[list == null ? 0 : list.length()][];
        for (int i = 0; i < found.length; i++) {
            JSONArray pause = list.optJSONArray(i);
            if (pause == null) return;
            found[i] = new int[] {(int) (pause.optDouble(0, 0) * 1000), (int) (pause.optDouble(1, 0) * 1000)};
        }
        pauses = found;
        checkPauses.run();
    }

    /** YAPM looks for the pauses when this is asked for the first time, which takes a minute or so */
    private void askForPauses() {
        if (!isLooking() || !ready || !wanted || app.library.offline || SystemClock.elapsedRealtime() - lastAsked < ASK_INTERVAL) return;
        lastAsked = SystemClock.elapsedRealtime();
        long id = current.id;
        String code = stream;
        JSONObject[] answer = new JSONObject[1];
        app.aside(() -> answer[0] = app.library.askForSilence(id, code), (problem) -> {
            if (current == null || current.id != id || answer[0] == null || details == null || !code.equals(stream)) return;
            canAsk = false;
            try {
                details.put("silence", answer[0].opt("silence"));
            } catch (JSONException e) {
                return;
            }
            findPauses();
            app.changed(App.LOOKS);
        });
    }

    boolean skipsSilence() {
        return skipSilence && app.library.canSkipSilence;
    }

    private boolean needsYapm(Episode episode) {
        return skipsSilence() && !episode.downloaded && !app.library.onPhone.contains(episode.id);
    }

    /** Null until YAPM found the pauses */
    private JSONObject silence() {
        return details == null ? null : details.optJSONObject("silence");
    }

    private boolean isLooking() {
        return skipsSilence() && canAsk && current != null && (current.downloaded || !stream.isEmpty()) && details != null && silence() == null;
    }

    /** Returns what to tell the user about it */
    String setSkipSilence(boolean on) {
        skipSilence = on;
        memory.edit().putBoolean("skip-silence", on).apply();
        lastAsked = 0;
        if (current != null && media != null && stream.isEmpty() && needsYapm(current)) {
            // It plays from the podcast's own server
            if (wanted) load(current, true);
            else {
                savePosition(true);
                release();
            }
        } else {
            findPauses();
            askForPauses();
        }
        show();
        if (!on) return "Plays pauses normally";
        if (isLooking() || (current != null && needsYapm(current))) return "Starts when YAPM has found the pauses";
        return ready && silence() != null && !fits(silence()) ? "Skips pauses, but this file does not allow it" : "Skips pauses";
    }

    /** Another length means other ads, so the pauses would be in the wrong places. Android also can't jump
     *  to an exact place in MP3s that have a table for it */
    private boolean fits(JSONObject silence) {
        return !silence.optBoolean("table") && Math.abs(silence.optDouble("length", 0) * 1000 - media.getDuration()) < 5000;
    }

    /** Jumps if it is in a pause, or comes back when the next one starts */
    private final Runnable checkPauses = new Runnable() {
        @Override
        public void run() {
            app.main.removeCallbacks(this);
            if (!ready || !wanted || seekingTo >= 0 || pauses.length == 0) return;
            int now = media.getCurrentPosition();
            for (int[] pause : pauses) {
                if (pause[1] <= now + SHORTEST_JUMP) continue;
                if (now < pause[0]) app.main.postDelayed(this, (long) ((pause[0] - now) / speed) + 1);
                else {
                    countListening();
                    app.library.addListening(current.id, 0, 0, (pause[1] - now) / speed / 1000);
                    jumpedAt = SystemClock.elapsedRealtime();
                    seekingTo = pause[1] / 1000;
                    media.seekTo(pause[1], MediaPlayer.SEEK_CLOSEST_SYNC);
                }
                return;
            }
        }
    };

    private void jumped() {
        // Over a bad connection, waiting can take longer than the pause
        if (SystemClock.elapsedRealtime() - jumpedAt > SLOW_JUMP && ++slowJumps == 3) pauses = new int[0][];
        jumpedAt = 0;
        // Only the place, because this happens every few seconds
        showState();
    }

    private void checkSleep() {
        if (sleepMinutes <= 0) return;
        long left = sleepAt - SystemClock.elapsedRealtime();
        if (left <= 0) {
            pause();
            setSleep(SLEEP_OFF);
        } else if (left < SLEEP_FADE) {
            float volume = left / (float) SLEEP_FADE;
            media.setVolume(volume, volume);
        }
    }

    /* Saving the position, and sharing the episode with other devices */

    private void pressed() {
        pressedAt = SystemClock.elapsedRealtime();
        takeOver();
    }

    private boolean isEarly() {
        return SystemClock.elapsedRealtime() - pressedAt < TAKE_OVER_TIME;
    }

    private void savePosition(boolean leaving) {
        if (!ready || (!holding && takingOver && !leaving)) return;
        int now = position();
        if (now != lastSaved) save(now);
    }

    private void save(int seconds) {
        lastSaved = seconds;
        // Without a connection, this only counts if no other device has taken the episode since.
        // A place the user picked always counts, and so does playing here for a while
        app.library.setPosition(current.id, seconds, !holding && (picked || !isEarly()));
        if (holding) picked = false;
        app.send();
        // There may still be a newer position on the server
        if (!holding && !takingOver && wanted && isEarly() && SystemClock.elapsedRealtime() - lastTry > SAVE_INTERVAL) takeOver();
    }

    private void takeOver() {
        long id = current.id;
        int thisTurn = ++turn;
        Library.Taken[] taken = new Library.Taken[1];
        holding = false;
        takingOver = true;
        lastTry = SystemClock.elapsedRealtime();
        app.inBackground(() -> taken[0] = app.library.takeOver(id), (problem) -> {
            if (thisTurn != turn || current == null) return;
            takingOver = false;
            if (taken[0] == null) return;
            holding = true;
            // Jumping would be confusing if it has been playing here for a while
            if (ready && taken[0].other && isEarly() && !picked && Math.abs(taken[0].position - position()) > 2) {
                int to = taken[0].position < length() - 2 ? taken[0].position : 0;
                lastSaved = to;
                seekingTo = to;
                media.seekTo(to * 1000L, MediaPlayer.SEEK_CLOSEST_SYNC);
                app.library.usePosition(id, to);
                show();
            } else savePosition(false);
        });
    }

    /** After sending. Stops if another device plays this episode now */
    void saved(boolean worked, Set<Long> taken) {
        if (!worked || current == null || !taken.contains(current.id) || takingOver || !holding) return;
        holding = false;
        picked = false;
        if (wanted) {
            pausedForCall = false;
            pauseFor("Playing somewhere else. Press play to go on here");
        }
    }

    /** While paused, follows where another device is */
    void catchUp() {
        if (current == null) return;
        Episode fresh = app.library.episode(current.id);
        if (fresh != null) current = fresh;
        if (!ready || wanted || takingOver) return;
        int place = app.library.place(current.id).position;
        if (Math.abs(place - position()) <= 2 || (length() > 0 && place >= length() - 2)) return;
        lastSaved = seekingTo = place;
        media.seekTo(place * 1000L, MediaPlayer.SEEK_CLOSEST_SYNC);
    }

    /* Telling the phone */

    private void show() {
        if (wanted) wifi.acquire();
        else if (wifi.isHeld()) wifi.release();
        if (current != null) {
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, current.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, current.podcast).putLong(MediaMetadata.METADATA_KEY_DURATION, length() * 1000L).build());
        }
        showState();
        session.setActive(current != null);
        PlayerService.update(app);
        app.changed();
    }

    private void showState() {
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SEEK_TO
                | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(isLoading() ? PlaybackState.STATE_BUFFERING : wanted ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position() * 1000L, speed).build());
    }
}
