package app.ghztuner.radio;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

/**
 * v586 (Mike: tuning looked laggy on the widgets): every widget and notification picture is drawn on one
 * background thread. Updates that pile up while a picture is drawn collapse into one (the newest state wins),
 * and while the dial is moving the pictures are drawn a little smaller so they can keep up; a full-quality
 * picture follows once it stops.
 */
final class RadioDraw {

    private static HandlerThread thread;
    private static Handler h;
    private static Context app;
    private static long lastReq;
    static volatile boolean fast;

    static synchronized Handler handler() {
        if (h == null) {
            thread = new HandlerThread("GhzDraw");
            thread.start();
            h = new Handler(thread.getLooper());
        }
        return h;
    }

    private static final Runnable JOB = () -> { if (app != null) RadioService.refreshNow(app); };
    private static final Runnable SHARP = () -> { fast = false; if (app != null) RadioService.refreshNow(app); };
    private static final Runnable WIDGETS = () -> { if (app != null) RadioWidget.updateAllNow(app); };

    /** Notification + widgets. */
    static void refresh(Context c) {
        app = c.getApplicationContext();
        long now = SystemClock.uptimeMillis();
        boolean moving = now - lastReq < 600;
        lastReq = now;
        Handler hd = handler();
        hd.removeCallbacks(JOB);
        hd.removeCallbacks(SHARP);
        if (moving) fast = true;
        hd.post(JOB);
        if (moving) hd.postDelayed(SHARP, 450);
    }

    /** Widgets only. */
    static void widgets(Context c) {
        app = c.getApplicationContext();
        Handler hd = handler();
        hd.removeCallbacks(WIDGETS);
        hd.post(WIDGETS);
    }
}
