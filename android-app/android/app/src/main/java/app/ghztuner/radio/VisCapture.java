package app.ghztuner.radio;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Base64;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSObject;

/**
 * v697 (Mike): Visualizer sound - very optional, off unless the person picks it. Reads either the phone's microphone
 * or the sound other apps play (Android 10+, through the screen-sharing permission Android asks for each time) and
 * passes it to the page in small pieces, only so the visualizer can move with it. Nothing is saved or sent anywhere.
 * The app's own radio is left out of the "other sound" capture (the page adds it itself).
 */
final class VisCapture {

    static final int RATE = 24000;           // plenty for a picture; keeps the bridge traffic small
    private static final int CHUNK = 960;    // 40 ms
    private static AudioRecord rec;
    private static MediaProjection proj;
    private static Thread th;
    private static volatile boolean run;
    private static String mode = "";

    static synchronized boolean running() { return run; }
    static synchronized String mode() { return run ? mode : ""; }

    private static boolean micOk(Context c) {
        return ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    /** Returns null when listening started, else what went wrong (shown to the person). */
    @SuppressLint("MissingPermission")
    static synchronized String startMic(Context c) {
        stop();
        if (!micOk(c)) return "The microphone permission is off for Ghz Tuner";
        int src = MediaRecorder.AudioSource.MIC;
        try {   // the raw microphone if the phone has one (no noise removal or level evening-out)
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null && "true".equals(am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED))) src = MediaRecorder.AudioSource.UNPROCESSED;
        } catch (Exception e) { /* MIC */ }
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord r = null;
        try {
            r = new AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, CHUNK * 8));
            if (r.getState() != AudioRecord.STATE_INITIALIZED && src != MediaRecorder.AudioSource.MIC) {
                r.release();
                r = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, CHUNK * 8));
            }
            if (r.getState() != AudioRecord.STATE_INITIALIZED) { r.release(); return "The microphone couldn't be opened"; }
        } catch (Exception e) { if (r != null) r.release(); return "The microphone couldn't be opened: " + e.getMessage(); }
        return begin(r, 1, "mic", null);
    }

    @SuppressLint("MissingPermission")
    static synchronized String startOther(Context c, MediaProjection p) {
        stop();
        if (Build.VERSION.SDK_INT < 29) { p.stop(); return "Listening to other apps needs Android 10 or newer"; }
        if (!micOk(c)) { p.stop(); return "The microphone permission is off for Ghz Tuner (Android needs it to hear other apps)"; }
        AudioRecord r = null;
        try {
            AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(p)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .excludeUid(Process.myUid())   // the radio itself is added by the page
                .build();
            AudioFormat f = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build();
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            r = new AudioRecord.Builder().setAudioFormat(f).setBufferSizeInBytes(Math.max(min, CHUNK * 16))
                .setAudioPlaybackCaptureConfig(cfg).build();
            if (r.getState() != AudioRecord.STATE_INITIALIZED) { r.release(); p.stop(); return "The phone's sound couldn't be opened"; }
        } catch (Exception e) { if (r != null) r.release(); try { p.stop(); } catch (Exception e2) { /* gone */ } return "The phone's sound couldn't be opened: " + e.getMessage(); }
        p.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() {   // the person stopped sharing from the status bar, or Android ended it
                boolean was;
                synchronized (VisCapture.class) { was = run && proj == p; }
                if (!was) return;
                stop();
                JSObject o = new JSObject(); o.put("why", "stopped");
                VisAudioPlugin.emit("ended", o);
            }
        }, new Handler(Looper.getMainLooper()));
        return begin(r, 2, "other", p);
    }

    private static String begin(AudioRecord r, int ch, String m, MediaProjection p) {
        try { r.startRecording(); } catch (Exception e) { r.release(); if (p != null) p.stop(); return "Listening couldn't start: " + e.getMessage(); }
        rec = r; proj = p; mode = m; run = true;
        final AudioRecord rr = r;
        th = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            short[] s = new short[CHUNK * ch];
            byte[] b = new byte[s.length * 2];
            while (run && rec == rr) {
                int n = 0;
                try { n = rr.read(s, 0, s.length); } catch (Exception e) { break; }
                if (n <= 0) { if (n < 0) break; continue; }
                for (int i = 0; i < n; i++) { b[i * 2] = (byte) s[i]; b[i * 2 + 1] = (byte) (s[i] >> 8); }
                JSObject o = new JSObject();
                o.put("d", Base64.encodeToString(b, 0, n * 2, Base64.NO_WRAP));
                o.put("ch", ch); o.put("r", RATE);
                VisAudioPlugin.emit("pcm", o);
            }
        }, "ghz-vis-sound");
        th.start();
        return null;
    }

    static synchronized void stop() {
        run = false;
        if (rec != null) { try { rec.stop(); } catch (Exception e) { /* */ } try { rec.release(); } catch (Exception e) { /* */ } rec = null; }
        if (proj != null) { MediaProjection p = proj; proj = null; try { p.stop(); } catch (Exception e) { /* */ } }
        th = null; mode = "";
    }
}
