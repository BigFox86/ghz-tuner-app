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
    boolean opens() { return true; }
    /** Drawn by the power fade (analog and digital looks) rather than straight away. */
    boolean fades() { return false; }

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
        if (w instanceof Current) w = Current.face(s);   // v707: the face in use right now
        RadioArt.loadLogos(c.getResources());
        float d = c.getResources().getDisplayMetrics().density;
        int pw = Math.max(8, Math.round(wd * d)), ph = Math.max(8, Math.round(hd * d));
        android.graphics.RectF f = RadioArt.box(pw, ph, w.range());
        float k = Math.min(1f, (RadioDraw.fast && !fading() ? 480f : 800f) / Math.max(f.width(), f.height()));   // v586: smaller while the dial moves   // keep the picture small enough for the launcher
        RemoteViews v = new RemoteViews(c.getPackageName(), w.layout());
        v.setImageViewBitmap(R.id.r_img, w.draw(s, Math.round(f.width() * k), Math.round(f.height() * k)));
        v.setViewPadding(R.id.r_zones, Math.round(f.left), Math.round(f.top), Math.round(pw - f.right), Math.round(ph - f.bottom));
        RadioActionReceiver.wire(c, v);
        PendingIntent open = openApp(c);
        if (w.opens()) v.setOnClickPendingIntent(R.id.r_open, open);   // v632 (Mike): the small widgets open the app from their screen / logo too
        if (w instanceof Analog) v.setOnClickPendingIntent(R.id.r_open2, open);
        return v;
    }

    static PendingIntent openApp(Context c) {
        Intent open = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 2, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void updateAll(Context c) { RadioDraw.widgets(c); }   // v586: drawn on the drawing thread

    static void updateAllNow(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        RadioState s = RadioState.load(c);
        // v584 (Mike): switching on or off fades the analog and digital widgets like their faces in the app
        android.content.SharedPreferences pr = c.getSharedPreferences("ghz_widget", Context.MODE_PRIVATE);
        boolean was = pr.getBoolean("drawnPower", s.power);
        if (was != s.power) { pr.edit().putBoolean("drawnPower", s.power).apply(); startFade(c, s.power); }
        RadioWidget[] all = { new Analog(), new Digital(), new Desktop(), new AnalogMini(), new DigitalMini(), new DesktopMini(), new Current() };
        for (RadioWidget w : all) {
            if (fading() && w.fades()) continue;   // the fade draws these
            each(c, m, w, s);
        }
    }

    static void each(Context c, AppWidgetManager m, RadioWidget w, RadioState s) {
        try {
            int[] ids = m.getAppWidgetIds(new ComponentName(c, w.getClass()));
            if (ids != null) for (int id : ids) update(c, m, id, w, s);
        } catch (Exception e) { /* launcher gone */ }
    }

    /* ---- the power fade: the face's off and on pictures blended over its warm-up time ---- */

    static final long AN_MS = 2600, DG_MS = 600, DG_SCR_MS = 150, FRAME_MS = 70;   // the faces' --warm, key fade, and near-instant display
    static long fadeT0;
    static boolean fadeOn;
    static android.os.Handler fadeH;
    static Runnable fadeR;
    /** While set, Analog / Digital draw this blend instead of the plain state. */
    static RadioState fadeOff, fadeOnS;
    static float kAn = 1, kScr = 1, kKeys = 1;
    static boolean anFin, dgFin;

    static boolean fading() { return fadeT0 != 0 && android.os.SystemClock.uptimeMillis() - fadeT0 < AN_MS + 500; }

    static void startFade(Context c, boolean on) {
        final Context app = c.getApplicationContext();
        fadeT0 = android.os.SystemClock.uptimeMillis(); fadeOn = on; anFin = false; dgFin = false;
        if (fadeH == null) fadeH = RadioDraw.handler();   // v586: the same thread as every other picture
        if (fadeR != null) fadeH.removeCallbacks(fadeR);
        fadeH.post(fadeR = new Runnable() {
            @Override public void run() {
                AppWidgetManager m = AppWidgetManager.getInstance(app);
                if (m == null) { fadeT0 = 0; return; }
                long t = android.os.SystemClock.uptimeMillis() - fadeT0;
                RadioState s = RadioState.load(app);
                fadeOff = RadioState.load(app); fadeOff.power = false;
                fadeOnS = RadioState.load(app); fadeOnS.power = true;
                float a = ease(t / (float) AN_MS), k = ease(t / (float) DG_MS), sc = ease(t / (float) DG_SCR_MS);
                kAn = fadeOn ? a : 1 - a; kKeys = fadeOn ? k : 1 - k; kScr = fadeOn ? sc : 1 - sc;
                boolean cAn = !"digital".equals(s.face);   // v707: the current-face widget fades with its face
                if (!anFin) { anFin = t >= AN_MS; RadioState keep = fadeOff; if (anFin) fadeOff = null; each(app, m, new Analog(), s); each(app, m, new AnalogMini(), s); if (cAn) each(app, m, new Current(), s); fadeOff = keep; }
                if (!dgFin) { dgFin = t >= DG_MS; if (dgFin) fadeOff = null; each(app, m, new Digital(), s); each(app, m, new DigitalMini(), s); if (!cAn) each(app, m, new Current(), s); }
                fadeOff = null; fadeOnS = null;
                if (anFin && dgFin) { fadeT0 = 0; return; }   // last frames were drawn plain
                fadeH.postDelayed(this, FRAME_MS);
            }
        });
    }

    /** CSS 'ease' (cubic-bezier .25, .1, .25, 1). */
    static float ease(float x) {
        if (x <= 0) return 0; if (x >= 1) return 1;
        float lo = 0, hi = 1, t = x;
        for (int i = 0; i < 20; i++) {
            t = (lo + hi) / 2;
            float bx = 3 * (1 - t) * (1 - t) * t * .25f + 3 * (1 - t) * t * t * .25f + t * t * t;
            if (bx < x) lo = t; else hi = t;
        }
        return 3 * (1 - t) * (1 - t) * t * .1f + 3 * (1 - t) * t * t + t * t * t;
    }

    public static class Analog extends RadioWidget {
        boolean fades() { return true; }
        int layout() { return R.layout.widget_analog; }
        Bitmap draw(RadioState s, int w, int h) { return fadeOff != null ? RadioArt.analogFade(fadeOff, fadeOnS, w, h, kAn) : RadioArt.analog(s, w, h); }
        float[] range() { return RadioArt.AN; }
        int defW() { return 320; }
        int defH() { return 160; }
    }

    public static class Digital extends RadioWidget {
        boolean fades() { return true; }
        int layout() { return R.layout.widget_digital; }
        Bitmap draw(RadioState s, int w, int h) { return fadeOff != null ? RadioArt.digitalFade(fadeOff, fadeOnS, w, h, kScr, kKeys) : RadioArt.digital(s, w, h); }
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

    /* v592 (Mike): smaller widgets with only power and the two seek buttons */

    public static class AnalogMini extends RadioWidget {
        boolean fades() { return true; }
        int layout() { return R.layout.widget_mini_analog; }
        Bitmap draw(RadioState s, int w, int h) { return fadeOff != null ? RadioArt.blend(RadioArt.analogMini(fadeOff, w, h), RadioArt.analogMini(fadeOnS, w, h), null, kAn, kAn) : RadioArt.analogMini(s, w, h); }
        float[] range() { return RadioArt.MN; }
        int defW() { return 250; }
        int defH() { return 80; }
    }

    public static class DigitalMini extends RadioWidget {
        boolean fades() { return true; }
        int layout() { return R.layout.widget_mini_digital; }
        Bitmap draw(RadioState s, int w, int h) { return fadeOff != null ? RadioArt.blend(RadioArt.digitalMini(fadeOff, w, h), RadioArt.digitalMini(fadeOnS, w, h), null, kKeys, kKeys) : RadioArt.digitalMini(s, w, h); }
        float[] range() { return RadioArt.DMN; }
        int defW() { return 250; }
        int defH() { return 66; }
    }

    public static class DesktopMini extends RadioWidget {
        int layout() { return R.layout.widget_mini_desktop; }
        Bitmap draw(RadioState s, int w, int h) { return RadioArt.desktopMini(s, w, h); }
        float[] range() { return RadioArt.MK; }
        int defW() { return 250; }
        int defH() { return 110; }
    }

    /* v707 (Mike: the currently selected radio face on the lock screen): one widget that always shows the face in use
       (Analog, Digital or Desktop) and follows when you switch faces. It can go on the lock screen (Android 16 QPR2 and
       later on Pixel phones; widgetCategory keyguard) as well as the home screen. */
    public static class Current extends RadioWidget {
        static RadioWidget face(RadioState s) { return "digital".equals(s.face) ? new Digital() : "desktop".equals(s.face) ? new Desktop() : new Analog(); }
        boolean fades() { return true; }
        int layout() { return R.layout.widget_analog; }
        Bitmap draw(RadioState s, int w, int h) { return RadioArt.analog(s, w, h); }
        float[] range() { return RadioArt.AN; }
        int defW() { return 320; }
        int defH() { return 160; }
    }
}
