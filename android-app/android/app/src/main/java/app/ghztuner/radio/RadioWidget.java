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
    abstract String ink();
    abstract String dim();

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
        v.setTextColor(R.id.r_freq, RadioDial.rgb(s.power ? w.ink() : w.dim()));
        v.setImageViewResource(R.id.r_power, s.power ? R.drawable.ic_power_on : R.drawable.ic_power_off);
        if (w.dial()) v.setImageViewBitmap(R.id.r_dial, RadioDial.draw(s, 640, 100, RadioDial.rgb("#F3B247"), RadioDial.rgb("#F3B247"), RadioDial.rgb("#E0452C")));
        RadioActionReceiver.wire(c, v);
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        v.setOnClickPendingIntent(R.id.r_open, PendingIntent.getActivity(c, 2, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return v;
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
        String ink() { return "#F3B247"; }
        String dim() { return "#7A6A55"; }
    }

    public static class Digital extends RadioWidget {
        int layout() { return R.layout.widget_digital; }
        boolean dial() { return false; }
        String ink() { return "#5CF08A"; }
        String dim() { return "#2E5A3A"; }
    }

    public static class Desktop extends RadioWidget {
        int layout() { return R.layout.widget_desktop; }
        boolean dial() { return false; }
        String ink() { return "#2BE35A"; }
        String dim() { return "#1E5A2C"; }
    }
}
