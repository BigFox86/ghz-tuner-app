package app.ghztuner.radio;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/**
 * v585 (Mike): when a widget tap starts the app, radio static plays at once - it rolls in low, grows a little,
 * and stops when the radio itself starts playing (the page calls Radio.staticStop), or after 20 s at most.
 */
final class StaticPlayer {

    private static Thread thread;
    private static volatile boolean stopping;
    private static volatile long stopAt;

    static synchronized void start() {
        if (thread != null) return;
        stopping = false;
        thread = new Thread(StaticPlayer::run, "GhzStatic");
        thread.start();
    }

    static void stop() { if (thread != null && !stopping) { stopping = true; stopAt = System.currentTimeMillis(); } }

    private static void run() {
        final int rate = 22050;
        AudioTrack t = null;
        try {
            int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(min, rate / 5 * 2)).setTransferMode(AudioTrack.MODE_STREAM).build();
            t.play();
            short[] buf = new short[rate / 50];   // 20 ms blocks
            java.util.Random rnd = new java.util.Random();
            double b0 = 0, b1 = 0, b2 = 0, b3 = 0, b4 = 0, b5 = 0, b6 = 0, lp = 0, hp = 0;
            long t0 = System.currentTimeMillis();
            final double FADE_OUT = 350;
            while (true) {
                long now = System.currentTimeMillis();
                double s = (now - t0) / 1000.0;
                // rolls in from silence over 0.6 s at a low level, then grows a little over the next 4 s
                double g = Math.min(1, s / .6) * (.045 + .035 * Math.min(1, Math.max(0, (s - .6) / 4)));
                if (stopping) {
                    double k = 1 - (now - stopAt) / FADE_OUT;
                    if (k <= 0) break;
                    g *= k;
                }
                if (s > 20) stop();
                for (int i = 0; i < buf.length; i++) {
                    double w = rnd.nextDouble() * 2 - 1;   // pink noise, the same filter as the app's static
                    b0 = .99886 * b0 + w * .0555179; b1 = .99332 * b1 + w * .0750759; b2 = .969 * b2 + w * .153852;
                    b3 = .8665 * b3 + w * .3104856; b4 = .55 * b4 + w * .5329522; b5 = -.7616 * b5 - w * .016898;
                    double v = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * .5362) * .11; b6 = w * .115926;
                    if (rnd.nextDouble() < .0004) v += (rnd.nextBoolean() ? 1 : -1) * .3 * rnd.nextDouble();   // a little crackle
                    lp += (v - lp) * .55;           // a radio's narrow band: soften the top...
                    hp += (lp - hp) * .02;          // ...and the bottom
                    buf[i] = (short) Math.max(-32767, Math.min(32767, (lp - hp) * g * 32767 * 2.2));
                }
                t.write(buf, 0, buf.length);
            }
        } catch (Exception e) { /* no static then */ }
        finally {
            try { if (t != null) { t.stop(); t.release(); } } catch (Exception e) { /* gone */ }
            synchronized (StaticPlayer.class) { thread = null; }
        }
    }
}
