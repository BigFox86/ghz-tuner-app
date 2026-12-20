package app.ghztuner.radio;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

/** Draws the band scale with its station dots and the red needle, like the Analog Classic dial. */
public final class RadioDial {

    private RadioDial() {}

    public static Bitmap draw(RadioState s, int w, int h, int ink, int dot, int needle) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float pad = w * 0.04f, x0 = pad, x1 = w - pad, base = h * 0.62f;
        double lo = s.min, hi = s.max;
        if (hi <= lo) { lo = 0; hi = 1; }
        int a = s.power ? 255 : 110;
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(ink); line.setAlpha(a); line.setStrokeWidth(Math.max(1.5f, h * 0.025f));
        c.drawLine(x0, base, x1, base, line);
        Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        txt.setColor(ink); txt.setAlpha(a); txt.setTextSize(h * 0.30f); txt.setTextAlign(Paint.Align.CENTER);
        txt.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        double[] m = s.marks;
        for (int i = 0; i < m.length; i++) {
            float x = (float) (x0 + (x1 - x0) * (m[i] - lo) / (hi - lo));
            c.drawLine(x, base - h * 0.20f, x, base + h * 0.16f, line);
            String t = (m[i] == Math.floor(m[i])) ? String.valueOf((long) m[i]) : String.valueOf(m[i]);
            c.drawText(t, x, h * 0.30f, txt);
            if (i + 1 < m.length) for (int k = 1; k < 4; k++) {
                float xs = x + (float) ((x1 - x0) * (m[i + 1] - m[i]) / (hi - lo)) * k / 4f;
                c.drawLine(xs, base - h * 0.09f, xs, base + h * 0.07f, line);
            }
        }
        Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
        dp.setColor(dot); dp.setAlpha(a);
        for (double f : s.dots) {
            float x = (float) (x0 + (x1 - x0) * (f - lo) / (hi - lo));
            c.drawCircle(x, base, h * 0.07f, dp);
        }
        Paint np = new Paint(Paint.ANTI_ALIAS_FLAG);
        np.setColor(needle); np.setStrokeWidth(Math.max(2f, h * 0.05f)); np.setAlpha(s.power ? 255 : 150);
        float nx = (float) (x0 + (x1 - x0) * Math.max(0, Math.min(1, (s.freq - lo) / (hi - lo))));
        if (s.power) { Paint g = new Paint(np); g.setStrokeWidth(np.getStrokeWidth() * 3); g.setAlpha(60); c.drawLine(nx, h * 0.04f, nx, h * 0.96f, g); }
        c.drawLine(nx, h * 0.04f, nx, h * 0.96f, np);
        return b;
    }

    static int rgb(String hex) { return Color.parseColor(hex); }
}
