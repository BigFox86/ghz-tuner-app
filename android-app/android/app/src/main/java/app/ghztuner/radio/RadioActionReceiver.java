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
        if ("power".equals(a)) what = s.power && RadioPlugin.alive() ? "off" : "on";   // app not running = nothing is playing
        if (RadioPlugin.alive()) {
            if ("on".equals(what)) { RadioState.setPower(c, true); RadioService.startOn(c); }   // started here, inside the tap
            RadioPlugin.fire(what);
            return;
        }
        // the app isn't running: start it behind the home screen (no intros, v582) and it does the rest once it has started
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

    /** Hook the three buttons (and the display, which opens the app) in a notification or widget layout. */
    static void wire(Context c, RemoteViews v) {
        v.setOnClickPendingIntent(R.id.r_power, pi(c, "power", 11));
        v.setOnClickPendingIntent(R.id.r_left, pi(c, "left", 12));
        v.setOnClickPendingIntent(R.id.r_right, pi(c, "right", 13));
    }
}
