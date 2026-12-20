package app.ghztuner.radio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.widget.RemoteViews;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * Keeps the radio playing while the app is in the background (a media foreground service, so Android
 * doesn't stop or freeze the app), shows the mini radio notification, and takes headphone/Bluetooth buttons.
 */
public class RadioService extends Service {

    static final String CHANNEL = "radio";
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
    static void refresh(Context c) {
        RadioState s = RadioState.load(c);
        if (s.power) { if (instance != null) instance.show(); else startOn(c); }
        else { if (instance != null) instance.off(); else post(c); }
        RadioWidget.updateAll(c);
    }

    static void post(Context c) {
        try { c.getSystemService(NotificationManager.class).notify(NOTE_ID, build(c, RadioState.load(c))); } catch (Exception e) { /* no permission */ }
    }

    @Override
    public void onCreate() {
        super.onCreate();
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
        try { if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_DETACH); else stopForeground(false); } catch (Exception e) { /* gone */ }
        post(this);   // stays in the shade (now swipeable) so the radio can be turned back on from it
        if (wake != null && wake.isHeld()) wake.release();
        stopSelf();
    }

    private void playback(RadioState s) {
        if (session == null) return;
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
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Radio", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("The radio controls while Ghz Tuner plays");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    static Notification build(Context c, RadioState s) {
        channel(c);
        RemoteViews small = views(c, s, R.layout.notif_small, false);
        RemoteViews big = views(c, s, R.layout.notif_big, true);
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_radio)
            .setContentTitle(s.freqLine())
            .setContentText(s.nameLine())
            .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(small)
            .setCustomBigContentView(big)
            .setContentIntent(pi)
            .setOngoing(s.power)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build();
    }

    static RemoteViews views(Context c, RadioState s, int layout, boolean dial) {
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        v.setTextViewText(R.id.r_freq, s.freqLine());
        v.setTextViewText(R.id.r_name, s.nameLine());
        int ink = s.color("cur", "ink", "#F3B247"), key = s.color("cur", "key", "#F3B247");
        v.setTextColor(R.id.r_freq, s.power ? ink : RadioState.dim(ink));
        v.setImageViewResource(R.id.r_power, s.power ? R.drawable.ic_power_on : R.drawable.ic_power_off);
        RadioWidget.tint(v, s.power ? key : RadioState.dim(key), s.power ? key : RadioState.dim(key));
        if (dial) v.setImageViewBitmap(R.id.r_dial, RadioDial.draw(s, 720, 110, ink, ink, s.color("classic", "needle", "#E0452C")));
        RadioActionReceiver.wire(c, v);
        return v;
    }
}
