package app.ghztuner.radio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.PluginCall;

/**
 * v698: Android only lets an app hear other apps' sound from a screen-sharing foreground service with its own
 * notification. This is that service; it runs only while the visualizer listens to other apps.
 */
public class VisCaptureService extends Service {

    static final String CHANNEL = "vis_sound";
    static final int ID = 4721;
    static PluginCall pending;

    static void begin(Context c, int code, Intent data, PluginCall call) {
        pending = call;
        Intent i = new Intent(c, VisCaptureService.class).putExtra("code", code).putExtra("data", data);
        try { ContextCompat.startForegroundService(c, i); }
        catch (Exception e) { pending = null; call.reject("Listening couldn't start: " + e.getMessage()); }
    }

    static void end(Context c) {
        try { c.stopService(new Intent(c, VisCaptureService.class)); } catch (Exception e) { /* not running */ }
    }

    private static void done(String err) {
        PluginCall p = pending; pending = null;
        if (p == null) return;
        if (err == null) p.resolve(); else p.reject(err);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "Visualizer sound", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("Shows while the visualizer moves with other apps' sound");
                ch.setShowBadge(false); ch.setSound(null, null);
                nm.createNotificationChannel(ch);
            }
        }
        Notification n = new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_radio)
            .setContentTitle("Visualizer is listening to the phone's sound")
            .setContentText("Only to move the visualizer. Nothing is saved or sent.")
            .setOngoing(true).setSilent(true).setShowWhen(false)
            .build();
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            else startForeground(ID, n);
        } catch (Exception e) { done("Listening couldn't start: " + e.getMessage()); stopSelf(); return START_NOT_STICKY; }
        int code = intent == null ? 0 : intent.getIntExtra("code", 0);
        Intent data = intent == null ? null : intent.getParcelableExtra("data");
        MediaProjectionManager m = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        MediaProjection p = null;
        try { if (m != null && data != null) p = m.getMediaProjection(code, data); } catch (Exception e) { /* below */ }
        if (p == null) { done("Android didn't allow listening to the phone's sound"); stopSelf(); return START_NOT_STICKY; }
        String err = VisCapture.startOther(this, p);
        done(err);
        if (err != null) stopSelf();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if ("other".equals(VisCapture.mode())) VisCapture.stop();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
