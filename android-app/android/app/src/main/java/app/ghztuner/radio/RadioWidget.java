package app.ghztuner.radio;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home screen widgets drawn after the radio faces: power, tune left/right, frequency and station. */
public abstract class RadioWidget extends AppWidgetProvider {

    abstract int layout();
    abstract boolean dial();
    abstract String face();

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RemoteViews v = build(c, this);
        for (int id : ids) m.updateAppWidget(id, v);
    }

    static RemoteViews build(Context c, RadioWidget w) {
        RadioState s = RadioState.load(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), w.layout());
        v.setTextViewText(R.id.r_freq, s.freqTxt.isEmpty() ? "--" : s.freqTxt);
        v.setTextViewText(R.id.r_unit, s.band.toUpperCase() + " " + s.unit);
        v.setTextViewText(R.id.r_name, s.nameLine());
        String f = w.face();
        int ink = s.color(f, "ink", "classic".equals(f) ? "#F3B247" : "#5CF08A"), key = s.color(f, "key", "#F3B247");
        int inkNow = s.power ? ink : RadioState.dim(ink);
        v.setTextColor(R.id.r_freq, inkNow);
        v.setTextColor(R.id.r_unit, (inkNow & 0x00FFFFFF) | 0xB0000000);
        v.setTextColor(R.id.r_name, (inkNow & 0x00FFFFFF) | 0xC8000000);
        v.setImageViewResource(R.id.r_power, s.power ? R.drawable.ic_power_on : R.drawable.ic_power_off);
        if ("desktop".equals(f)) tint(v, s.power ? ink : 0xFF606060, 0xFF000000);   // grey keys with black arrows; power glows the display colour
        else tint(v, s.power ? key : RadioState.dim(key), s.power ? key : RadioState.dim(key));
        if (w.dial()) v.setImageViewBitmap(R.id.r_dial, RadioDial.draw(s, 640, 100, ink, ink, s.color("classic", "needle", "#E0452C")));
        RadioActionReceiver.wire(c, v);
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        v.setOnClickPendingIntent(R.id.r_open, PendingIntent.getActivity(c, 2, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return v;
    }

    /** Colour the button icons: power, and the two tune arrows. */
    static void tint(RemoteViews v, int power, int arrows) {
        v.setInt(R.id.r_power, "setColorFilter", power);
        v.setInt(R.id.r_left, "setColorFilter", arrows);
        v.setInt(R.id.r_right, "setColorFilter", arrows);
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        RadioWidget[] all = { new Analog(), new Digital(), new Desktop() };
        for (RadioWidget w : all) {
            try {
                int[] ids = m.getAppWidgetIds(new ComponentName(c, w.getClass()));
                if (ids != null && ids.length > 0) { RemoteViews v = build(c, w); for (int id : ids) m.updateAppWidget(id, v); }
            } catch (Exception e) { /* launcher gone */ }
        }
    }

    public static class Analog extends RadioWidget {
        int layout() { return R.layout.widget_analog; }
        boolean dial() { return true; }
        String face() { return "classic"; }
    }

    public static class Digital extends RadioWidget {
        int layout() { return R.layout.widget_digital; }
        boolean dial() { return false; }
        String face() { return "digital"; }
    }

    public static class Desktop extends RadioWidget {
        int layout() { return R.layout.widget_desktop; }
        boolean dial() { return false; }
        String face() { return "desktop"; }
    }
}
