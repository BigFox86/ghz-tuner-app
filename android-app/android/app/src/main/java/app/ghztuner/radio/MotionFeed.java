package app.ghztuner.radio;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import com.getcapacitor.JSObject;

/**
 * v595 (Mike): movement static while the app is in the background. The page's devicemotion events stop once the app
 * leaves the screen, so the phone's gyroscope and accelerometer are read here instead (allowed while the radio's media
 * service is running) and sent to the page as 'motion' events in the same units devicemotion uses.
 */
final class MotionFeed implements SensorEventListener {

    private static MotionFeed on;
    private final SensorManager sm;
    private float rx, ry, rz, ax, ay, az;
    private boolean hasLinear;
    private float[] prevG;
    private long sentAt;

    private MotionFeed(SensorManager sm) { this.sm = sm; }

    static synchronized void start(Context c) {
        if (on != null) return;
        SensorManager sm = (SensorManager) c.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        MotionFeed f = new MotionFeed(sm);
        Sensor gy = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE), la = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        if (gy != null) sm.registerListener(f, gy, SensorManager.SENSOR_DELAY_GAME);
        if (la != null) { f.hasLinear = true; sm.registerListener(f, la, SensorManager.SENSOR_DELAY_GAME); }
        else { Sensor ac = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER); if (ac != null) sm.registerListener(f, ac, SensorManager.SENSOR_DELAY_GAME); }
        on = f;
    }

    static synchronized void stop() {
        if (on == null) return;
        try { on.sm.unregisterListener(on); } catch (Exception e) { /* gone */ }
        on = null;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        int t = e.sensor.getType();
        if (t == Sensor.TYPE_GYROSCOPE) {   // rad/s -> deg/s, keep the strongest reading until it is sent
            float k = 57.29578f;
            if (Math.abs(e.values[0] * k) > Math.abs(rx)) rx = e.values[0] * k;
            if (Math.abs(e.values[1] * k) > Math.abs(ry)) ry = e.values[1] * k;
            if (Math.abs(e.values[2] * k) > Math.abs(rz)) rz = e.values[2] * k;
        } else if (t == Sensor.TYPE_LINEAR_ACCELERATION) {
            if (Math.hypot(e.values[0], Math.hypot(e.values[1], e.values[2])) > Math.hypot(ax, Math.hypot(ay, az))) { ax = e.values[0]; ay = e.values[1]; az = e.values[2]; }
        } else if (t == Sensor.TYPE_ACCELEROMETER && !hasLinear) {   // no gravity-free sensor: change between samples, as the page does
            if (prevG != null) {
                float dx = (e.values[0] - prevG[0]) * 2, dy = (e.values[1] - prevG[1]) * 2, dz = (e.values[2] - prevG[2]) * 2;
                if (Math.hypot(dx, Math.hypot(dy, dz)) > Math.hypot(ax, Math.hypot(ay, az))) { ax = dx; ay = dy; az = dz; }
            }
            prevG = e.values.clone();
        }
        long now = SystemClock.uptimeMillis();
        if (now - sentAt < 33) return;   // ~30 a second is plenty for the fuzz
        sentAt = now;
        RadioPlugin p = RadioPlugin.instance;
        if (p != null) {
            JSObject o = new JSObject();
            o.put("ra", rz); o.put("rb", rx); o.put("rg", ry);
            o.put("ax", ax); o.put("ay", ay); o.put("az", az);
            p.notifyListeners("motion", o);
        }
        rx = ry = rz = ax = ay = az = 0;
    }

    @Override
    public void onAccuracyChanged(Sensor s, int a) { }
}
