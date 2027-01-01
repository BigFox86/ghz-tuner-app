package app.ghztuner.radio;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Power / tune-left / tune-right taps from the notification and the widgets. */
public class RadioActionReceiver extends BroadcastReceiver {

    static final String ACT = "app.ghztuner.radio.ACTION";

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getStringExtra("a");
        if (a != null) handle(c, a);
    }

    static void handle(Context c, String a) {
        RadioState s = RadioState.load(c);
        String what = a;
        // v651 (Mike: from the widgets the radio sometimes wouldn't turn on while the app sat in the background): "playing"
        // means the media service is really running - the saved state alone can be stale, which made a power tap send "off"
        boolean playing = s.power && RadioPlugin.alive() && RadioService.instance != null;
        if ("power".equals(a)) what = playing ? "off" : "on";
        if (RadioPlugin.alive() && (playing || !"on".equals(what))) {
            RadioPlugin.fire(what);   // the radio is playing, so the app is awake and listening
            return;
        }
        // v651: turning on while the app is idle in the background - Android may have frozen the page by now, so the tap
        // wakes it the same way as a cold start (behind the home screen, no intros) instead of only sending it a message
        // the app isn't running (or is asleep): start / wake it behind the home screen (no intros, v582); it does the rest
        if ("on".equals(what) && RadioPlugin.alive()) RadioPlugin.fire("on");   // v660: also tell the page straight away, in case Android blocks the wake-up below
        if ("on".equals(what)) { RadioState.setPower(c, true); RadioPlugin.holdOn = System.currentTimeMillis(); RadioService.startOn(c); StaticPlayer.start(); }   // inside the tap, while Android allows it; v585: static until the radio plays
        try {
            Intent open = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra("ghz_action", what).putExtra("ghz_bg", true);
            c.startActivity(open);
        } catch (Exception e) { /* Android didn't allow it; the tap on the display still opens the app */ }
    }

    static PendingIntent pi(Context c, String a, int code) {
        Intent i = new Intent(c, RadioActionReceiver.class).setAction(ACT + "." + a).putExtra("a", a);
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static PendingIntent powerTap(Context c) {
        Intent tap = new Intent(c, PowerTapActivity.class).setAction(ACT + ".power_tap")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
        return PendingIntent.getActivity(c, 11, tap, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Hook the three buttons (and the display, which opens the app) in a notification or widget layout. */
    static void wire(Context c, RemoteViews v) {
        // v660: power opens the invisible PowerTapActivity (an activity tap is always allowed to wake the app)
        v.setOnClickPendingIntent(R.id.r_power, powerTap(c));
        v.setOnClickPendingIntent(R.id.r_left, pi(c, "left", 12));
        v.setOnClickPendingIntent(R.id.r_right, pi(c, "right", 13));
    }
}
