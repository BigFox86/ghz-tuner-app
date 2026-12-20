package app.ghztuner.radio;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.util.ArrayMap;
import android.util.SizeF;
import java.util.ArrayList;
import java.util.Map;
import android.widget.RemoteViews;

/** Home screen widgets: small copies of the radio faces (drawn by RadioArt) with power and tune left/right. */
public abstract class RadioWidget extends AppWidgetProvider {

    abstract int layout();
    abstract Bitmap draw(RadioState s, int w, int h);
    abstract float[] range();
    abstract int defW();   // dp, used until the launcher tells us the real size
    abstract int defH();

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RadioState s = RadioState.load(c);
        for (int id : ids) update(c, m, id, this, s);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
        update(c, m, id, this, RadioState.load(c));
    }

    static void update(Context c, AppWidgetManager m, int id, RadioWidget w, RadioState s) {
        try { m.updateAppWidget(id, build(c, m, id, w, s)); } catch (Exception e) { /* launcher gone */ }
    }

    static RemoteViews build(Context c, AppWidgetManager m, int id, RadioWidget w, RadioState s) {
        Bundle o = null;
        try { o = m.getAppWidgetOptions(id); } catch (Exception e) { /* none */ }
        // Android 12+: the launcher lists the exact sizes the widget can be shown at; draw one picture for each
        if (Build.VERSION.SDK_INT >= 31 && o != null) {
            try {
                ArrayList<SizeF> sizes = o.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
                if (sizes != null && !sizes.isEmpty()) {
                    Map<SizeF, RemoteViews> map = new ArrayMap<>();
                    for (SizeF z : sizes) if (map.size() < 4) map.put(z, buildAt(c, w, s, z.getWidth(), z.getHeight()));
                    return new RemoteViews(map);
                }
            } catch (Exception e) { /* fall back below */ }
        }
        float wd = w.defW(), hd = w.defH();
        if (o != null) {
            int mw = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), xh = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
            if (mw > 0 && xh > 0) { wd = mw; hd = xh; }
        }
        return buildAt(c, w, s, wd, hd);
    }

    /** One widget picture for a size in dp: the face is drawn in its own shape, centred (fitCenter), buttons padded to it. */
    static RemoteViews buildAt(Context c, RadioWidget w, RadioState s, float wd, float hd) {
        RadioArt.loadLogos(c.getResources());
        float d = c.getResources().getDisplayMetrics().density;
        int pw = Math.max(8, Math.round(wd * d)), ph = Math.max(8, Math.round(hd * d));
        android.graphics.RectF f = RadioArt.box(pw, ph, w.range());
        float k = Math.min(1f, 800f / Math.max(f.width(), f.height()));   // keep the picture small enough for the launcher
        RemoteViews v = new RemoteViews(c.getPackageName(), w.layout());
        v.setImageViewBitmap(R.id.r_img, w.draw(s, Math.round(f.width() * k), Math.round(f.height() * k)));
        v.setViewPadding(R.id.r_zones, Math.round(f.left), Math.round(f.top), Math.round(pw - f.right), Math.round(ph - f.bottom));
        RadioActionReceiver.wire(c, v);
        PendingIntent open = openApp(c);
        v.setOnClickPendingIntent(R.id.r_open, open);
        if (w instanceof Analog) v.setOnClickPendingIntent(R.id.r_open2, open);
        return v;
    }

    static PendingIntent openApp(Context c) {
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 2, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        RadioState s = RadioState.load(c);
        RadioWidget[] all = { new Analog(), new Digital(), new Desktop() };
        for (RadioWidget w : all) {
            try {
                int[] ids = m.getAppWidgetIds(new ComponentName(c, w.getClass()));
                if (ids != null) for (int id : ids) update(c, m, id, w, s);
            } catch (Exception e) { /* launcher gone */ }
        }
    }

    public static class Analog extends RadioWidget {
        int layout() { return R.layout.widget_analog; }
        Bitmap draw(RadioState s, int w, int h) { return RadioArt.analog(s, w, h); }
        float[] range() { return RadioArt.AN; }
        int defW() { return 320; }
        int defH() { return 160; }
    }

    public static class Digital extends RadioWidget {
        int layout() { return R.layout.widget_digital; }
        Bitmap draw(RadioState s, int w, int h) { return RadioArt.digital(s, w, h); }
        float[] range() { return RadioArt.DG; }
        int defW() { return 320; }
        int defH() { return 72; }
    }

    public static class Desktop extends RadioWidget {
        int layout() { return R.layout.widget_desktop; }
        Bitmap draw(RadioState s, int w, int h) { return RadioArt.desktop(s, w, h); }
        float[] range() { return RadioArt.DK; }
        int defW() { return 240; }
        int defH() { return 160; }
    }
}
