package app.ghztuner.radio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.core.content.ContextCompat;

/**
 * Keeps the radio playing while the app is in the background (a media foreground service, so Android
 * doesn't stop or freeze the app), shows Android's media notification, and takes headphone/Bluetooth buttons.
 */
public class RadioService extends Service {

    static final String CHANNEL = "radio_top";   // v599 (Mike): was "radio" (low importance = bottom "Silent" group); a channel's importance can't change after it exists
    static final int NOTE_ID = 7710;
    static RadioService instance;

    private MediaSession session;
    private PowerManager.WakeLock wake;

    /** Start (or refresh) the service while the radio is on. Safe to call often. */
    static void startOn(Context c) {
        try { ContextCompat.startForegroundService(c, new Intent(c, RadioService.class)); }
        catch (Exception e) { post(c); }   // Android refused (e.g. started from the background): still show the notification
    }

    /** Redraw the notification and widgets from the saved state; stop the service when the radio is off. */
    static void refresh(Context c) { RadioDraw.refresh(c); }   // v586: drawn on the drawing thread

    static void refreshNow(Context c) {
        RadioState s = RadioState.load(c);
        if (s.power) { if (instance != null) instance.show(); else startOn(c); }
        else { if (instance != null) instance.off(); else cancel(c); }
        RadioWidget.updateAllNow(c);
    }

    static void post(Context c) {
        try { c.getSystemService(NotificationManager.class).notify(NOTE_ID, build(c, RadioState.load(c))); } catch (Exception e) { /* no permission */ }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        CrashPlugin.install(this);   // v609
        instance = this;
        channel(this);
        session = new MediaSession(this, "GhzTuner");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { RadioActionReceiver.handle(RadioService.this, "on"); }
            @Override public void onPause() { RadioActionReceiver.handle(RadioService.this, "off"); }
            @Override public void onStop() { RadioActionReceiver.handle(RadioService.this, "off"); }
            @Override public void onSkipToNext() { RadioActionReceiver.handle(RadioService.this, "right"); }
            @Override public void onSkipToPrevious() { RadioActionReceiver.handle(RadioService.this, "left"); }
        });
        session.setActive(true);
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm != null) { wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GhzTuner:radio"); wake.setReferenceCounted(false); }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        show();
        if (!RadioState.load(this).power) off();
        return START_NOT_STICKY;
    }

    void show() {
        RadioState s = RadioState.load(this);
        Notification n = build(this, s);
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(NOTE_ID, n);
        } catch (Exception e) { post(this); }
        if (wake != null && s.power && !wake.isHeld()) wake.acquire(12 * 60 * 60 * 1000L);
        playback(s);
    }

    void off() {
        RadioState s = RadioState.load(this);
        playback(s);
        try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception e) { /* gone */ }
        cancel(this);   // v707: nothing left in the shade once the radio is off
        if (wake != null && wake.isHeld()) wake.release();
        stopSelf();
    }

    private void playback(RadioState s) {
        if (session == null) return;
        // v707: what Android's media player (shade and lock screen) shows
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, s.nameLine()).putString(MediaMetadata.METADATA_KEY_ARTIST, s.freqLine()).build());
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP)
            .setState(s.power ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build());
    }

    @Override
    public void onDestroy() {
        if (wake != null && wake.isHeld()) wake.release();
        if (session != null) { session.setActive(false); session.release(); }
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // the app was swiped away: its player is gone with it, so show the radio as off
        RadioState.setPower(this, false);
        off();
        RadioWidget.updateAll(this);
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        try { nm.deleteNotificationChannel("radio"); } catch (Exception e) { /* none */ }
        // v599 (Mike: keep the radio notification at the top): default importance sorts it with the regular notifications
        // above the "Silent" group; no sound, no vibration, no pop-up (pop-ups need high importance)
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Radio", NotificationManager.IMPORTANCE_DEFAULT);
        ch.enableVibration(false);
        ch.enableLights(false);
        ch.setDescription("The radio controls while Ghz Tuner plays");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    /** v707 (Mike: "remove the notification radio, it's more trouble than it's worth"): Android must show a notification
     *  while an app plays in the background, so this is now only Android's own plain media player (station, frequency,
     *  seek left / power / seek right) instead of the drawn radio face. It goes away when the radio is switched off. */
    static Notification build(Context c, RadioState s) {
        channel(c);
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_radio)
            .setContentTitle(s.nameLine())
            .setContentText(s.freqLine())
            .setContentIntent(pi)
            .setOngoing(s.power)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC);
        b.addAction(new Notification.Action.Builder(Icon.createWithResource(c, android.R.drawable.ic_media_previous), "Seek left", RadioActionReceiver.pi(c, "left", 12)).build());
        b.addAction(new Notification.Action.Builder(Icon.createWithResource(c, s.power ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play), "Power", RadioActionReceiver.powerTap(c)).build());
        b.addAction(new Notification.Action.Builder(Icon.createWithResource(c, android.R.drawable.ic_media_next), "Seek right", RadioActionReceiver.pi(c, "right", 13)).build());
        Notification.MediaStyle st = new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2);
        RadioService me = instance;
        if (me != null && me.session != null) st.setMediaSession(me.session.getSessionToken());
        b.setStyle(st);
        return b.build();
    }

    static void cancel(Context c) {
        try { c.getSystemService(NotificationManager.class).cancel(NOTE_ID); } catch (Exception e) { /* none */ }
    }
}
