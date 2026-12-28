package app.ghztuner.radio;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * Draws the widgets and the notification as small, stripped-down copies of the radio faces (v581, Mike).
 * Each picture is drawn at the exact size it is shown at; see-through buttons in the layouts sit over the
 * parts drawn here, so the zone fractions below must match the weights in the widget / notification layouts.
 *
 *  Analog:  top 66% = display (opens the app); bottom row 24 | 26 | 26 | 24 = power button, seek left, seek right, logo (opens the app)
 *  Digital: 16 | 60 | 12 | 12 = power knob, display (opens the app), seek left, seek right
 *  Desktop: top 64% = window and display (opens the app); bottom row 36 | 32 | 32 = Power, seek left, seek right
 *  Strip (collapsed notification): 16 | 52 | 16 | 16 = power, display (opens the app), seek left, seek right
 */
public final class RadioArt {

    private RadioArt() {}

    static final Typeface COND = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    /** One set of light colours: display ink, button key colour, needle; already dimmed when the radio is off. */
    static final class Lights {
        final int ink, key, needle, ghost, led, ledOff;
        final boolean on;
        Lights(RadioState s, String face) {
            on = s.power;
            int i = s.color(face, "ink", "classic".equals(face) ? "#FFB54D" : "#7DFFE4");
            int k = s.color(face, "key", "classic".equals(face) ? "#FFB54D" : "#7DFFE4");
            int n = s.color(face, "needle", "#E0452C");
            ink = on ? i : RadioState.dim(i);
            key = on ? k : RadioState.dim(k);
            needle = on ? n : RadioState.dim(n);
            ghost = alpha(i, on ? 26 : 14);
            // v584 (Mike): the power light is the face's own Power LED colour, unlit as on the face
            int l = s.color(face, "led", "#FF3A24");
            if ("desktop".equals(face)) {   // v589 (Mike): the desktop players' Power lamp has its own on and off colours
                led = s.color(face, "pwrOn", "#28EB46");
                ledOff = s.color(face, "pwrOff", "#FF281E");
            } else {
                led = l;
                ledOff = "classic".equals(face) ? mix(l, 0xFF2A2A2A, .3f) : mix(l, 0xFF121214, .22f);
            }
        }
    }

    /** Width:height each face keeps (narrowest, widest). Outside that range the face keeps its shape and sits centred. */
    static final float[] AN = { 1.7f, 2.7f }, DG = { 2.8f, 5.2f }, DK = { 1.2f, 1.8f }, ST = { 4.5f, 9f };

    static float[] range(String face) { return "desktop".equals(face) ? DK : "digital".equals(face) ? DG : AN; }

    /** Where the face goes inside a w x h picture. The widget's buttons are padded by the same margins. */
    static RectF box(int w, int h, float[] r) {
        float a = (float) w / Math.max(1, h);
        if (a > r[1]) { float fw = h * r[1]; return new RectF((w - fw) / 2, 0, (w + fw) / 2, h); }
        if (a < r[0]) { float fh = w / r[0]; return new RectF(0, (h - fh) / 2, w, (h + fh) / 2); }
        return new RectF(0, 0, w, h);
    }

    static Bitmap make(int w, int h) { return Bitmap.createBitmap(Math.max(8, w), Math.max(8, h), Bitmap.Config.ARGB_8888); }

    static Paint fill(int c) { Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(c); p.setStyle(Paint.Style.FILL); return p; }

    static Paint line(int c, float w) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(c); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setStrokeCap(Paint.Cap.ROUND); return p;
    }

    static Paint text(int c, float size, Typeface tf, Paint.Align a) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(c); p.setTextSize(size); p.setTypeface(tf); p.setTextAlign(a); return p;
    }

    /** k of colour a mixed into b (like CSS color-mix(a k, b)). */
    static int mix(int a, int b, float k) {
        int r = 0xFF000000;
        for (int sh = 0; sh <= 16; sh += 8) r |= Math.round(((a >> sh) & 255) * k + ((b >> sh) & 255) * (1 - k)) << sh;
        return r;
    }

    static int alpha(int c, int a) { return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

    static void vgrad(Paint p, float y0, float y1, int c0, int c1) { p.setShader(new LinearGradient(0, y0, 0, y1, c0, c1, Shader.TileMode.CLAMP)); }

    /** Text that would run past maxW is cut short with an ellipsis. */
    static String fit(Paint p, String s, float maxW) {
        if (s == null) return "";
        if (p.measureText(s) <= maxW) return s;
        String e = "\u2026";
        for (int n = s.length() - 1; n > 0; n--) { String t = s.substring(0, n).trim() + e; if (p.measureText(t) <= maxW) return t; }
        return "";
    }

    /** Text with a soft glow behind it (drawn a few times, wider and fainter), as the lit faces do at night. */
    static void glowText(Canvas c, String s, float x, float y, Paint p, boolean on) {
        if (on) {
            Paint g = new Paint(p);
            g.setStyle(Paint.Style.STROKE); g.setStrokeJoin(Paint.Join.ROUND);
            g.setStrokeWidth(p.getTextSize() * .16f); g.setColor(alpha(p.getColor(), 40)); c.drawText(s, x, y, g);
            g.setStrokeWidth(p.getTextSize() * .07f); g.setColor(alpha(p.getColor(), 70)); c.drawText(s, x, y, g);
        }
        c.drawText(s, x, y, p);
    }

    static String bandName(RadioState s) { return "am".equals(s.band) ? "AM" : "FM"; }

    static String freqText(RadioState s) { return s.freqTxt == null || s.freqTxt.isEmpty() ? "--" : s.freqTxt; }

    static String nameText(RadioState s) { return s.power ? (s.name.isEmpty() ? "" : s.name) : "Radio off"; }

    /* ------------------------------------------------------------------ shared parts */

    /** A ridged knob like PUSH·VOL / TUNE: dark knurled ring, domed cap, pointer line at deg (0 = up, clockwise). */
    static void knob(Canvas c, float cx, float cy, float r, float deg, int pointer, boolean dot, int dotColor) { knob(c, cx, cy, r, deg, pointer, dot, dotColor, RID_ALL, false); }

    /** Knurling: all round, lower half only (v582: the digital power button), or none (v583: the analog power button). */
    static final int RID_ALL = 2, RID_LOW = 1, RID_NONE = 0;

    /** dotMid (v583, Mike): the red power light sits in the middle of the button. */
    static void knob(Canvas c, float cx, float cy, float r, float deg, int pointer, boolean dot, int dotColor, int ridges, boolean dotMid) {
        knob(c, cx, cy, r, deg, pointer, dot, dotColor, ridges, dotMid, (dotColor >>> 24) == 255 && dotColor != 0xFF4A1A16);
    }

    static void knob(Canvas c, float cx, float cy, float r, float deg, int pointer, boolean dot, int dotColor, int ridges, boolean dotMid, boolean dotGlow) {
        c.drawCircle(cx, cy + r * .06f, r * 1.02f, fill(0x99000000));
        Paint ring = fill(0xFF141312);
        ring.setShader(new RadialGradient(cx, cy - r * .3f, r * 1.2f, new int[] { 0xFF3A3733, 0xFF121110 }, new float[] { 0f, 1f }, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, ring);
        Paint rid = line(0xFF5A544D, Math.max(1f, r * .035f));
        rid.setStrokeCap(Paint.Cap.BUTT);
        for (int i = 0; i < 44; i++) {
            double a = Math.PI * 2 * i / 44;
            float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
            if (ridges == RID_NONE || (ridges == RID_LOW && sy < 0)) continue;
            rid.setColor(sy < 0 ? 0xFF6A645C : 0xFF3A3632);
            c.drawLine(cx + sx * r * .74f, cy + sy * r * .74f, cx + sx * r * .97f, cy + sy * r * .97f, rid);
        }
        Paint cap = fill(0xFF2A2724);
        cap.setShader(new RadialGradient(cx - r * .22f, cy - r * .28f, r * .9f, new int[] { 0xFF5A5650, 0xFF2C2926, 0xFF171513 }, new float[] { 0f, .55f, 1f }, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r * .66f, cap);
        c.drawCircle(cx, cy, r * .66f, line(0xFF0C0B0A, Math.max(1f, r * .03f)));
        double a = Math.toRadians(deg);
        float sx = (float) Math.sin(a), sy = (float) -Math.cos(a);
        if (pointer != 0) {
            c.drawLine(cx + sx * r * .2f, cy + sy * r * .2f, cx + sx * r * .6f, cy + sy * r * .6f, line(alpha(pointer, 60), r * .16f));
            c.drawLine(cx + sx * r * .2f, cy + sy * r * .2f, cx + sx * r * .6f, cy + sy * r * .6f, line(pointer, r * .075f));
        }
        if (dot) {
            float dx = dotMid ? cx : cx + r * .34f, dy = dotMid ? cy : cy - r * .3f, dr = dotMid ? r * .11f : r * .08f;
            if (dotGlow) c.drawCircle(dx, dy, dr * 2, fill(alpha(dotColor, 70)));
            c.drawCircle(dx, dy, dr, fill(dotColor));
        }
    }

    /** Signal strength: 5 bars rising to the right, the first n lit. */
    static void bars(Canvas c, float x1, float y1, float h, int n, int on, int off) {
        float bw = h * .32f, gap = h * .16f;
        for (int i = 0; i < 5; i++) {
            float bh = h * (.36f + .16f * i), x = x1 - (5 - i) * (bw + gap) + gap;
            c.drawRect(new RectF(x, y1 - bh, x + bw, y1), fill(i < n ? on : off));
        }
    }

    /** A six-armed star like the digital faces' rating stars. */
    static void star(Canvas c, float cx, float cy, float r, int col, boolean glow) {
        Paint p = line(col, r * .42f);
        if (glow) { Paint g = line(alpha(col, 60), r * .9f); for (int i = 0; i < 3; i++) arm(c, cx, cy, r, i, g); }
        for (int i = 0; i < 3; i++) arm(c, cx, cy, r, i, p);
    }

    private static void arm(Canvas c, float cx, float cy, float r, int i, Paint p) {
        double a = Math.PI / 3 * i;
        float sx = (float) Math.sin(a) * r, sy = (float) -Math.cos(a) * r;
        c.drawLine(cx - sx, cy - sy, cx + sx, cy + sy, p);
    }

    static void stars(Canvas c, float cx, float cy, float r, int n, int on, int ghost, boolean glow) {
        float step = r * 2.9f, x0 = cx - step * 2.5f;
        for (int i = 0; i < 6; i++) star(c, x0 + step * i, cy, r, i < n ? on : ghost, glow && i < n);
    }

    /* ------------------------------------------------------------------ seven-segment digits (Digital Classic) */

    private static final int[] SEG = { 0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F };

    /** Draws text (digits, '.', '-', ' ') right-aligned in cells digit cells ending at x1; unlit segments show as ghosts. */
    static void seg7(Canvas c, String s, float x1, float yTop, float h, int cells, int on, int ghost, boolean glow) {
        float cw = h * .5f, gap = h * .24f, slant = h * .09f;
        // split into cells: each digit gets a cell, a '.' attaches to the digit before it
        int[] code = new int[cells]; boolean[] dp = new boolean[cells];
        int ci = cells - 1;
        for (int i = s.length() - 1; i >= 0 && ci >= 0; i--) {
            char ch = s.charAt(i);
            if (ch == '.') { dp[ci] = true; continue; }
            code[ci] = ch >= '0' && ch <= '9' ? SEG[ch - '0'] : ch == '-' ? 0x40 : 0;
            ci--;
        }
        float t = h * .1f;
        for (int k = 0; k < cells; k++) {
            float x = x1 - (cells - k) * (cw + gap) + gap;
            for (int sg = 0; sg < 7; sg++) {
                boolean lit = (code[k] >> sg & 1) == 1;
                Path p = segPath(sg, x, yTop, cw, h, t, slant);
                if (lit && glow) { Paint g = fill(alpha(on, 50)); g.setStyle(Paint.Style.FILL_AND_STROKE); g.setStrokeWidth(t * .9f); g.setStrokeJoin(Paint.Join.ROUND); c.drawPath(p, g); }
                c.drawPath(p, fill(lit ? on : ghost));
            }
            float dx = x + cw + gap * .5f - slant * .02f, dy = yTop + h - t * .5f;
            c.drawCircle(dx, dy, t * .55f, fill(dp[k] ? on : ghost));
        }
    }

    private static Path segPath(int sg, float x, float y, float w, float h, float t, float slant) {
        float hh = h / 2, g = t * .18f;
        float ax, ay, bx, by; boolean horiz;
        switch (sg) {
            case 0: ax = x; ay = y; bx = x + w; by = y; horiz = true; break;                 // a top
            case 1: ax = x + w; ay = y; bx = x + w; by = y + hh; horiz = false; break;       // b upper right
            case 2: ax = x + w; ay = y + hh; bx = x + w; by = y + h; horiz = false; break;   // c lower right
            case 3: ax = x; ay = y + h; bx = x + w; by = y + h; horiz = true; break;         // d bottom
            case 4: ax = x; ay = y + hh; bx = x; by = y + h; horiz = false; break;           // e lower left
            case 5: ax = x; ay = y; bx = x; by = y + hh; horiz = false; break;               // f upper left
            default: ax = x; ay = y + hh; bx = x + w; by = y + hh; horiz = true; break;      // g middle
        }
        float yb = y + h;
        Path p = new Path();
        float ht = t / 2;
        if (horiz) {
            float x0 = ax + g + ht, x3 = bx - g - ht;
            pt(p, true, x0 - ht, ay, yb, h, slant); pt(p, false, x0, ay - ht, yb, h, slant); pt(p, false, x3, ay - ht, yb, h, slant);
            pt(p, false, x3 + ht, ay, yb, h, slant); pt(p, false, x3, ay + ht, yb, h, slant); pt(p, false, x0, ay + ht, yb, h, slant);
        } else {
            float y0 = ay + g + ht, y3 = by - g - ht;
            pt(p, true, ax, y0 - ht, yb, h, slant); pt(p, false, ax + ht, y0, yb, h, slant); pt(p, false, ax + ht, y3, yb, h, slant);
            pt(p, false, ax, y3 + ht, yb, h, slant); pt(p, false, ax - ht, y3, yb, h, slant); pt(p, false, ax - ht, y0, yb, h, slant);
        }
        p.close();
        return p;
    }

    /** Adds a point leaned to the right by its height above the bottom (the face's digits are slightly italic). */
    private static void pt(Path p, boolean first, float x, float y, float yb, float h, float slant) {
        float sx = x + (yb - y) / h * slant;
        if (first) p.moveTo(sx, y); else p.lineTo(sx, y);
    }

    /* ------------------------------------------------------------------ Analog Classic */

    /** FM/AM scale positions exactly as the face places them (10% .. 95% of the dial width). */
    static float dialX(float gx, float gw, String band, double f) {
        double min = "am".equals(band) ? 520 : 87.5, max = "am".equals(band) ? 1720 : 108.5;
        return (float) (gx + gw * (.10 + .85 * (f - min) / (max - min)));
    }

    /** The glass dial of Analog Classic: Stereo, signal, FM numbers, ticks, AM numbers, needle. */
    static void analogGlass(Canvas c, RadioState s, Lights L, RectF g, boolean full) {
        float u = g.height() / 100f;
        Paint gl = fill(0xFF17120E);
        vgrad(gl, g.top, g.bottom, 0xFF211A13, 0xFF100D0A);
        c.drawRoundRect(g, u * 7, u * 7, gl);
        if (L.on) {
            Paint glow = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
            glow.setShader(new RadialGradient(g.centerX(), g.centerY(), g.width() * .6f, new int[] { alpha(L.ink, 34), alpha(L.ink, 0) }, new float[] { 0f, 1f }, Shader.TileMode.CLAMP));
            c.drawRoundRect(g, u * 7, u * 7, glow);
        }
        c.drawRoundRect(g, u * 7, u * 7, line(0xFF060504, Math.max(1f, u * 1.6f)));
        c.drawLine(g.left + u * 8, g.bottom - u * .8f, g.right - u * 8, g.bottom - u * .8f, line(0x22FFFFFF, Math.max(1f, u * .8f)));
        float gx = g.left, gw = g.width();
        boolean fm = !"am".equals(s.band);
        int inkFm = fm ? L.ink : alpha(L.ink, 150), inkAm = fm ? alpha(L.ink, 150) : L.ink;
        if (full) {
            boolean stereo = s.power && s.stereo;
            Paint st = text(stereo ? L.ink : L.ghost, u * 9, COND, Paint.Align.LEFT);
            st.setLetterSpacing(.12f);
            glowText(c, "Stereo", gx + gw * .045f, g.top + u * 15, st, stereo);
            bars(c, g.right - gw * .03f, g.top + u * 15, u * 11, s.power ? s.sig : 0, L.ink, L.ghost);
            String nm = s.power ? s.name : "";   // v582: no "Radio off" text
            if (!nm.isEmpty()) {   // between the Stereo lamp and the signal bars
                float a = gx + gw * .045f + st.measureText("Stereo") + u * 5, z = g.right - gw * .03f - u * 11 * 2.4f - u * 5;
                Paint np = text(alpha(L.ink, 210), u * 8.5f, MED, Paint.Align.CENTER);
                if (z - a > u * 10) c.drawText(fit(np, nm, z - a), (a + z) / 2, g.top + u * 15, np);
            }
        }
        float numFm = g.top + u * (full ? 34 : 30), base = g.top + u * (full ? 56 : 58), numAm = g.top + u * (full ? 82 : 88);
        float ts = u * (full ? 12.5f : 13);
        Paint nf = text(inkFm, ts, COND, Paint.Align.CENTER);
        // numbers never wider than 80% of the space between them
        float fmGap = dialX(gx, gw, "fm", 92) - dialX(gx, gw, "fm", 88), amGap = dialX(gx, gw, "am", 800) - dialX(gx, gw, "am", 600);
        float wf = nf.measureText("108");
        if (wf > fmGap * .8f) { ts *= fmGap * .8f / wf; nf.setTextSize(ts); }
        for (int f = 88; f <= 108; f += 4) glowText(c, String.valueOf(f), dialX(gx, gw, "fm", f), numFm, nf, L.on && fm);
        Paint na = text(inkAm, ts * .86f, COND, Paint.Align.CENTER);
        float wa = na.measureText("1000");
        if (wa > amGap * .82f) na.setTextSize(na.getTextSize() * amGap * .82f / wa);
        for (int f = 600; f <= 1600; f += 200) glowText(c, String.valueOf(f), dialX(gx, gw, "am", f), numAm, na, L.on && !fm);
        // FM / AM labels in the left margin
        Paint lb = text(inkFm, u * 10, COND, Paint.Align.LEFT);
        float lx = gx + gw * .018f;
        c.drawText("FM", lx, base - u * 7, lb);
        lb.setColor(inkAm); c.drawText("AM", lx, base + u * 14, lb);
        Paint sm = text(alpha(inkFm, 150), u * 5.5f, COND, Paint.Align.LEFT);
        c.drawText("MHz", lx, base + u * 1, sm);
        sm.setColor(alpha(inkAm, 150)); c.drawText("kHz", lx, base + u * 22, sm);
        // ticks: FM above the line, AM below
        float tw = Math.max(1f, u * 1.1f);
        Paint tk = line(inkFm, tw); tk.setStrokeCap(Paint.Cap.BUTT);
        c.drawLine(dialX(gx, gw, "fm", 87.6), base, dialX(gx, gw, "fm", 108.4), base, tk);
        for (int i = 0; i <= 40; i++) {
            double f = 88 + i * .5;
            boolean whole = i % 2 == 0, even = whole && ((int) Math.round(f)) % 2 == 0;
            float len = u * (even ? 14 : whole ? 9 : 5);
            float x = dialX(gx, gw, "fm", f);
            c.drawLine(x, base, x, base - len, tk);
        }
        tk.setColor(inkAm);
        for (int f = 550; f <= 1700; f += 50) {
            boolean maj = f % 200 == 0, hund = f % 100 == 0;
            float len = u * (maj ? 12 : hund ? 8 : 4.5f);
            float x = dialX(gx, gw, "am", f);
            c.drawLine(x, base, x, base + len, tk);
        }
        // needle
        float nx = dialX(gx, gw, s.band, s.freq);
        nx = Math.max(g.left + u * 4, Math.min(g.right - u * 4, nx));
        Paint nd = line(L.needle, Math.max(2f, u * 2.4f)); nd.setStrokeCap(Paint.Cap.BUTT);
        if (L.on) { Paint ng = line(alpha(L.needle, 70), u * 7); ng.setStrokeCap(Paint.Cap.BUTT); c.drawLine(nx, g.top + u * 4, nx, g.bottom - u * 4, ng); }
        c.drawLine(nx, g.top + u * 4, nx, g.bottom - u * 4, nd);   // v582 (Mike): no station dot on the needle
    }

    /** A raised Analog Classic button (presets, FM AM, SEEK, SCAN). */
    static void analogKey(Canvas c, RectF r, float u) {
        c.drawRoundRect(new RectF(r.left, r.top + u * .8f, r.right, r.bottom + u * .8f), u * 2, u * 2, fill(0xAA000000));
        Paint k = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(k, r.top, r.bottom, 0xFF3D3833, 0xFF26221F);
        c.drawRoundRect(r, u * 2, u * 2, k);
        c.drawRoundRect(r, u * 2, u * 2, line(0xFF0E0D0C, Math.max(1f, u * .5f)));
        c.drawLine(r.left + u * 2, r.top + u * .7f, r.right - u * 2, r.top + u * .7f, line(0x30FFFFFF, Math.max(1f, u * .5f)));
    }

    /** The face's own font for SEEK (Big Shoulders Display Bold, res/font; set by loadLogos). */
    static Typeface SEEKF;

    /**
     * v594 (Mike): a SEEK key's label exactly as the Analog Classic face draws it: "▸ SEEK ▸" in Big Shoulders Display Bold,
     * 10.5 px on a 28 px key (.375 of its height), letter spacing .08 em, small triangles 4 px from the word, both pointing the
     * way the key seeks.
     */
    static void seekLabel(Canvas c, RectF k, boolean right, Lights L) {
        float size = k.height() * .375f;
        Paint p = text(L.key, size, SEEKF != null ? SEEKF : COND, Paint.Align.LEFT);
        p.setLetterSpacing(.08f);
        // v632 (Mike): one arrow only, on the button's outer side ("< SEEK" left, "SEEK >" right); arrow + word centred together
        float tw = p.measureText("SEEK") - .08f * size, ts = size * .52f, gap = size * .38f;   // no trailing letter gap
        float all = ts + gap + tw, room = k.width() * .9f;
        if (all > room) { float f = room / all; size *= f; p.setTextSize(size); tw = p.measureText("SEEK") - .08f * size; ts *= f; gap *= f; all = room; }
        float x = k.centerX() - all / 2, cy = k.centerY();
        if (right) { glowText(c, "SEEK", x, cy + size * .36f, p, L.on); tri(c, x + all - ts / 2, cy, ts, true, L.key); }
        else { tri(c, x + ts / 2, cy, ts, false, L.key); glowText(c, "SEEK", x + ts + gap, cy + size * .36f, p, L.on); }
    }

    /** v631: SEEK label at a given size, for a flatter key (same look as seekLabel). */
    static void seekLabelAt(Canvas c, RectF k, boolean right, Lights L, float size) {
        size = Math.min(size, k.height() * .62f);
        Paint p = text(L.key, size, SEEKF != null ? SEEKF : COND, Paint.Align.LEFT);
        p.setLetterSpacing(.08f);
        // v632 (Mike): one arrow only, on the button's outer side ("< SEEK" left, "SEEK >" right); arrow + word centred together
        float tw = p.measureText("SEEK") - .08f * size, ts = size * .52f, gap = size * .38f;   // no trailing letter gap
        float all = ts + gap + tw, room = k.width() * .9f;
        if (all > room) { float f = room / all; size *= f; p.setTextSize(size); tw = p.measureText("SEEK") - .08f * size; ts *= f; gap *= f; all = room; }
        float x = k.centerX() - all / 2, cy = k.centerY();
        if (right) { glowText(c, "SEEK", x, cy + size * .36f, p, L.on); tri(c, x + all - ts / 2, cy, ts, true, L.key); }
        else { tri(c, x + ts / 2, cy, ts, false, L.key); glowText(c, "SEEK", x + ts + gap, cy + size * .36f, p, L.on); }
    }

    static void tri(Canvas c, float cx, float cy, float s, boolean right, int col) {
        Path p = new Path();
        if (right) { p.moveTo(cx - s * .45f, cy - s * .55f); p.lineTo(cx + s * .55f, cy); p.lineTo(cx - s * .45f, cy + s * .55f); }
        else { p.moveTo(cx + s * .45f, cy - s * .55f); p.lineTo(cx - s * .55f, cy); p.lineTo(cx + s * .45f, cy + s * .55f); }
        p.close();
        c.drawPath(p, fill(col));
    }

    static void analogCase(Canvas c, int W, int H, float u) {
        RectF all = new RectF(u * .6f, u * .6f, W - u * .6f, H - u * .6f);
        Paint body = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(body, 0, H, 0xFF35312C, 0xFF1B1916);
        c.drawRoundRect(all, u * 7, u * 7, body);
        Paint rim = line(0xFF000000, Math.max(1.5f, u * 1.3f));
        rim.setShader(new LinearGradient(0, 0, 0, H, 0xFFA59F96, 0xFF3A3632, Shader.TileMode.CLAMP));
        c.drawRoundRect(all, u * 7, u * 7, rim);
        RectF in = new RectF(u * 2.2f, u * 2.2f, W - u * 2.2f, H - u * 2.2f);
        c.drawRoundRect(in, u * 5.5f, u * 5.5f, line(0xFF0B0A09, Math.max(1f, u * .7f)));
    }

    /** The Analog Classic widget / big notification: dial on top, power knob, seek left/right, tune knob. */
    public static Bitmap analog(RadioState s, int W, int H) {
        Bitmap b = make(W, H);
        RectF f = box(b.getWidth(), b.getHeight(), AN);
        Canvas c = new Canvas(b);
        c.translate(f.left, f.top);
        analogFace(c, s, Math.round(f.width()), Math.round(f.height()));
        return b;
    }

    static void analogFace(Canvas c, RadioState s, int W, int H) {
        float u = H / 100f;
        Lights L = new Lights(s, "classic");
        analogCase(c, W, H, u);
        analogGlass(c, s, L, new RectF(u * 4.5f, u * 4.5f, W - u * 4.5f, u * 63), true);
        float cy = u * 82, kr = Math.min(u * 14, W * .085f);
        // v582-v583 (Mike): a plain power button - no pointer line, no knurling, its red lamp in the middle
        knob(c, W * .12f, cy, kr, 50, 0, true, L.on ? L.led : L.ledOff, RID_NONE, true, L.on);
        Paint lab = text(L.on ? 0xFFE8E2D8 : 0xFF8F8980, u * 5, COND, Paint.Align.CENTER);
        lab.setLetterSpacing(.14f);
        float g = u * 1.4f;
        RectF kl = new RectF(W * .24f + g, u * 71, W * .5f - g * .5f, u * 92), kr2 = new RectF(W * .5f + g * .5f, u * 71, W * .76f - g, u * 92);
        analogKey(c, kl, u); analogKey(c, kr2, u);
        seekLabel(c, kl, false, L); seekLabel(c, kr2, true, L);   // v594 (Mike): exactly the face's SEEK keys
        // v582 (Mike): the tune knob is gone; the face's Ghz Tuner App logo, stacked to fit, takes its place
        // v583 (Mike): 10% smaller, letters only, lit by the dial's colour like the face's badge
        RectF lb = new RectF(W * .76f + u * 2, u * 68, W - u * 5, u * 95);
        float sw = lb.width() * .05f, sh = lb.height() * .05f;
        lb.inset(sw, sh);
        logo(c, L.on ? logoOn : logoOff, lb);
        if (L.on) logoGlow(c, lb, L.ink);
    }

    /* ------------------------------------------------------------------ Digital Classic */

    static void digitalCase(Canvas c, int W, int H, float u) {
        RectF all = new RectF(u * .6f, u * .6f, W - u * .6f, H - u * .6f);
        Paint body = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(body, 0, H, 0xFF2C2F33, 0xFF181A1D);
        c.drawRoundRect(all, u * 9, u * 9, body);
        c.drawRoundRect(all, u * 9, u * 9, line(0xFF3E4246, Math.max(1f, u * 1)));
        c.drawLine(u * 10, u * 1.6f, W - u * 10, u * 1.6f, line(0x22FFFFFF, Math.max(1f, u * .8f)));
    }

    /** The VFD window: FM/AM/ST, stars, seven-segment frequency, unit, CH and signal. */
    static void digitalLcd(Canvas c, RadioState s, Lights L, RectF r, boolean name) {
        float u = r.height() / 100f;
        Paint g = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(g, r.top, r.bottom, 0xFF0C1615, 0xFF070D0C);
        c.drawRoundRect(r, u * 8, u * 8, g);
        c.drawRoundRect(r, u * 8, u * 8, line(0xFF000000, Math.max(1f, u * 2)));
        if (L.on) {
            Paint gw = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
            gw.setShader(new RadialGradient(r.centerX(), r.centerY(), r.width() * .55f, new int[] { alpha(L.ink, 22), alpha(L.ink, 0) }, new float[] { 0f, 1f }, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, u * 8, u * 8, gw);
        }
        boolean fm = !"am".equals(s.band);
        float rw = r.width(), lx = r.left + rw * .04f;
        Paint ic = text(0, u * 10, BOLD, Paint.Align.LEFT);
        ic.setColor(L.on && fm ? L.ink : L.ghost); glowText(c, "FM", lx, r.top + u * 42, ic, L.on && fm);
        ic.setColor(L.on && !fm ? L.ink : L.ghost); glowText(c, "AM", lx, r.top + u * 60, ic, L.on && !fm);
        ic.setColor(L.on && s.stereo ? L.ink : L.ghost); glowText(c, "ST", lx, r.top + u * 78, ic, L.on && s.stereo);
        // frequency: the big seven-segment digits, 4 cells after the icon column
        float dh = Math.min(u * 46, rw * .15f), dBot = r.top + u * 86;   // v583: a little smaller, room for the name above
        float dLeft = lx + ic.measureText("AM") + u * 6, dRight = dLeft + 4 * dh * .74f;
        String f = s.power ? freqText(s) : "";
        seg7(c, f, dRight, dBot - dh, dh, 4, L.ink, L.ghost, L.on);
        Paint un = text(L.on ? L.ink : L.ghost, u * 10, BOLD, Paint.Align.LEFT);
        glowText(c, s.unit, dRight + u * 3, dBot, un, L.on);
        float unitEnd = dRight + u * 3 + un.measureText(s.unit);
        // v583 (Mike): stars centred in the window, the station name under them
        stars(c, r.centerX(), r.top + u * 15, u * 5, s.power ? s.stars : 0, L.ink, L.ghost, L.on);
        // right: CH, station, signal
        float rx = r.right - rw * .04f;
        Paint ch = text(L.on && s.ch > 0 ? L.ink : L.ghost, u * 10, BOLD, Paint.Align.RIGHT);
        glowText(c, "CH " + (s.ch > 0 ? s.ch : "-"), rx, r.top + u * 30, ch, L.on && s.ch > 0);
        bars(c, rx, r.bottom - u * 16, u * 16, s.power ? s.sig : 0, L.ink, L.ghost);
        if (name) {
            String nm = s.power ? s.name : "";   // v582: no "Radio off" text
            float room = rw * .56f;
            if (!nm.isEmpty()) {
                Paint np = text(alpha(L.ink, L.on ? 210 : 255), u * 10, MED, Paint.Align.CENTER);
                glowText(c, fit(np, nm, room), r.centerX(), r.top + u * 33, np, L.on);
            }
        }
    }

    /** The face's split rounded key pair (|<< >>|). */
    static void digitalPair(Canvas c, RectF r, float u, int col, boolean on, boolean skipIcons) {
        float rad = r.height() / 2;
        c.drawRoundRect(new RectF(r.left, r.top + u, r.right, r.bottom + u), rad, rad, fill(0xAA000000));
        Paint k = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(k, r.top, r.bottom, 0xFF33373B, 0xFF212427);
        c.drawRoundRect(r, rad, rad, k);
        c.drawRoundRect(r, rad, rad, line(0xFF111315, Math.max(1f, u * .6f)));
        c.drawLine(r.centerX(), r.top + u, r.centerX(), r.bottom - u, line(0xFF111315, Math.max(1f, u * .9f)));
        c.drawLine(r.left + rad, r.top + u * .8f, r.right - rad, r.top + u * .8f, line(0x26FFFFFF, Math.max(1f, u * .6f)));
        if (skipIcons) return;
        float s = Math.min(r.height() * .26f, r.width() * .11f), y = r.centerY();
        float lx = r.left + r.width() * .25f, rx = r.left + r.width() * .75f;
        skip(c, lx, y, s, false, col, on);
        skip(c, rx, y, s, true, col, on);
    }

    /** v582 (Mike): the seek keys as two separate, squarer keys with rounded corners. */
    static void digitalKeys(Canvas c, RectF r, float u, int col, boolean on) {
        float gap = u * 3, kw = (r.width() - gap) / 2, kh = Math.min(r.height(), kw * 1.3f), top = r.centerY() - kh / 2;
        for (int i = 0; i < 2; i++) digitalKey(c, new RectF(r.left + i * (kw + gap), top, r.left + i * (kw + gap) + kw, top + kh), u, col, on, i == 1);
    }

    /** One Digital Classic seek key. */
    static void digitalKey(Canvas c, RectF k, float u, int col, boolean on, boolean right) {
        float rad = Math.min(k.width(), k.height()) * .2f;
        c.drawRoundRect(new RectF(k.left, k.top + u, k.right, k.bottom + u), rad, rad, fill(0xAA000000));
        Paint p = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(p, k.top, k.bottom, 0xFF33373B, 0xFF212427);
        c.drawRoundRect(k, rad, rad, p);
        c.drawRoundRect(k, rad, rad, line(0xFF111315, Math.max(1f, u * .6f)));
        c.drawLine(k.left + rad, k.top + u * .8f, k.right - rad, k.top + u * .8f, line(0x26FFFFFF, Math.max(1f, u * .6f)));
        skip(c, k.centerX(), k.centerY(), Math.min(k.height() * .24f, k.width() * .25f), right, col, on);   // v583: a touch bigger
    }

    /** Digital Classic's corner logo, on three centred lines: GHZ / TUNER / APP, the G, T and A in the logo light colour. */
    static void digitalLogo(Canvas c, RadioState s, Lights L, float cx, float y, float maxW, float maxH) {
        int base = L.on ? 0xFFEEF1F4 : 0xFF8E9198;
        int brand = L.on ? s.color("digital", "brand", String.format("#%06X", s.color("digital", "ink", "#7DFFE4") & 0xFFFFFF)) : 0xFF8E9198;
        // v583 (Mike): centred under the power button. Spacing is added by hand between letters
        // (not after the last one), so a line's width is exactly its letters and it centres true.
        // v601 (Mike): stacked GHZ over TUNER over APP, each line centred on the one below.
        Paint p = text(base, maxH * .3f, COND, Paint.Align.LEFT);
        float w = lineW("TUNER", p);
        if (w > maxW) p.setTextSize(p.getTextSize() * maxW / w);
        float lh = p.getTextSize() * 1.18f;
        float y1 = y + p.getTextSize() * .9f;
        String[] t = { "GHZ", "TUNER", "APP" };
        for (int i = 0; i < 3; i++) logoLine(c, t[i], cx - lineW(t[i], p) / 2, y1 + lh * i, p, base, brand, L.on);
    }

    /** v629: the same stacked logo, centred on (cx, cy) in a box maxW x maxH (the small digital widget's left side). */
    static void digitalLogoMid(Canvas c, RadioState s, Lights L, float cx, float cy, float maxW, float maxH) {
        int base = L.on ? 0xFFEEF1F4 : 0xFF8E9198;
        int brand = L.on ? s.color("digital", "brand", String.format("#%06X", s.color("digital", "ink", "#7DFFE4") & 0xFFFFFF)) : 0xFF8E9198;
        Paint p = text(base, maxH / 3.3f, COND, Paint.Align.LEFT);
        float w = lineW("TUNER", p);
        if (w > maxW) p.setTextSize(p.getTextSize() * maxW / w);
        float ts = p.getTextSize(), lh = ts * 1.18f, top = cy - (ts * .72f + lh * 2) / 2, y1 = top + ts * .72f;
        String[] t = { "GHZ", "TUNER", "APP" };
        for (int i = 0; i < 3; i++) logoLine(c, t[i], cx - lineW(t[i], p) / 2, y1 + lh * i, p, base, brand, L.on);
    }

    private static float lineW(String t, Paint p) {
        float w = 0;
        for (int i = 0; i < t.length(); i++) w += p.measureText(t.substring(i, i + 1));
        return w + (t.length() - 1) * p.getTextSize() * .2f;
    }

    private static void logoLine(Canvas c, String t, float x, float y, Paint p, int base, int brand, boolean on) {
        for (int i = 0; i < t.length(); i++) {
            String ch = t.substring(i, i + 1);
            boolean b = i == 0 || (i > 0 && t.charAt(i - 1) == ' ');   // G, T, A
            p.setColor(b ? brand : base);
            glowText(c, ch, x, y, p, on);
            x += p.measureText(ch) + p.getTextSize() * .2f;
        }
    }

    /** The analog logo pictures (set once by the app: res/drawable-nodpi/logo_analog_on/off). */
    static Bitmap logoOn, logoOff;

    static void logo(Canvas c, Bitmap b, RectF box) {
        if (b == null) return;
        float k = Math.min(box.width() / b.getWidth(), box.height() / b.getHeight());
        float w = b.getWidth() * k, h = b.getHeight() * k;
        RectF d = new RectF(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2);
        c.drawBitmap(b, null, d, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
    }

    static Bitmap logoLight;

    /** v583 (Mike): the dial's light on the logo, as on the face's badge - the tops of the letters and G, T, A catch it. */
    static void logoGlow(Canvas c, RectF box, int ink) {
        if (logoLight == null) return;
        float k = Math.min(box.width() / logoLight.getWidth(), box.height() / logoLight.getHeight());
        float w = logoLight.getWidth() * k, h = logoLight.getHeight() * k;
        RectF d = new RectF(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new android.graphics.PorterDuffColorFilter(ink | 0xFF000000, android.graphics.PorterDuff.Mode.SRC_IN));
        p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN));
        c.drawBitmap(logoLight, null, d, p);
    }

    static void loadLogos(android.content.res.Resources res) {
        if (logoOn != null) return;
        try {
            logoLight = android.graphics.BitmapFactory.decodeResource(res, R.drawable.logo_analog_glow);
            logoOn = android.graphics.BitmapFactory.decodeResource(res, R.drawable.logo_analog_on);
            logoOff = android.graphics.BitmapFactory.decodeResource(res, R.drawable.logo_analog_off);
        } catch (Exception e) { /* drawn without it */ }
        try { SEEKF = res.getFont(R.font.big_shoulders_bold); } catch (Exception e) { /* condensed sans instead */ }
    }

    /** |<< or >>| icon. */
    static void skip(Canvas c, float cx, float cy, float s, boolean right, int col, boolean glow) {
        int d = right ? 1 : -1;
        Path p = new Path();
        float x0 = cx - d * s * 1.05f;
        p.moveTo(x0, cy - s * .7f); p.lineTo(x0 + d * s * .95f, cy); p.lineTo(x0, cy + s * .7f); p.close();
        float x1 = cx - d * s * .1f;
        p.moveTo(x1, cy - s * .7f); p.lineTo(x1 + d * s * .95f, cy); p.lineTo(x1, cy + s * .7f); p.close();
        if (glow) { Paint g = fill(alpha(col, 55)); g.setStyle(Paint.Style.FILL_AND_STROKE); g.setStrokeWidth(s * .35f); g.setStrokeJoin(Paint.Join.ROUND); c.drawPath(p, g); }
        c.drawPath(p, fill(col));
        float bx = cx + d * s * .98f;
        c.drawRect(new RectF(Math.min(bx, bx + d * s * .22f), cy - s * .7f, Math.max(bx, bx + d * s * .22f), cy + s * .7f), fill(col));
    }

    /* ------------------------------------------------------------------ power on/off fades (v584, Mike) */

    /** Analog Classic warming up or dying away: the whole face eases between its off and on looks (k 0 = off, 1 = on). */
    public static Bitmap analogFade(RadioState off, RadioState on, int W, int H, float k) {
        return blend(analog(off, W, H), analog(on, W, H), null, k, k);
    }

    /** Digital Classic: the display (kScreen) comes in almost at once, the keys and logo (kRest) fade a little slower. */
    public static Bitmap digitalFade(RadioState off, RadioState on, int W, int H, float kScreen, float kRest) {
        Bitmap b = make(W, H);
        RectF f = box(b.getWidth(), b.getHeight(), DG);
        float u = f.height() / 100f, fw = f.width();
        RectF scr = new RectF(f.left + fw * .16f + u * 2, f.top + u * 10, f.left + fw * .76f - u * 2, f.top + u * 90);
        return blend(digital(off, W, H), digital(on, W, H), scr, kScreen, kRest);
    }

    /** The on picture over the off one at k (inside the screen rect at kIn, elsewhere at kOut). */
    static Bitmap blend(Bitmap a, Bitmap b, RectF in, float kIn, float kOut) {
        Canvas c = new Canvas(a);
        RectF all = new RectF(0, 0, a.getWidth(), a.getHeight());
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        if (in == null) { p.setAlpha(Math.round(255 * kOut)); c.drawBitmap(b, null, all, p); return a; }
        c.save(); c.clipOutRect(in); p.setAlpha(Math.round(255 * kOut)); c.drawBitmap(b, null, all, p); c.restore();
        c.save(); c.clipRect(in); p.setAlpha(Math.round(255 * kIn)); c.drawBitmap(b, null, all, p); c.restore();
        return a;
    }

    /** The Digital Classic widget: power knob, display, seek pair. */
    public static Bitmap digital(RadioState s, int W, int H) {
        Bitmap b = make(W, H);
        RectF f = box(b.getWidth(), b.getHeight(), DG);
        Canvas c = new Canvas(b);
        c.translate(f.left, f.top);
        digitalFace(c, s, Math.round(f.width()), Math.round(f.height()));
        return b;
    }

    static void digitalFace(Canvas c, RadioState s, int W, int H) {
        float u = H / 100f;
        Lights L = new Lights(s, "digital");
        digitalCase(c, W, H, u);
        // v631 (Mike): a square power key with a light bar instead of the knob, centred in its column (the power zone, 16% wide)
        float ps = Math.min(u * 46, W * .12f);
        float py = u * 32;   // v682 (Mike): power key and logo moved up together by u*5 (power centre was u*37, logo top u*62)
        digitalPower(c, new RectF(W * .08f - ps / 2, py - ps / 2, W * .08f + ps / 2, py + ps / 2), u, L);
        digitalLogo(c, s, L, W * .08f, py + u * 25, W * .154f, u * 28.6f);   // v681 (Mike): 10% bigger and a bit higher (was u*68, W*.14, u*26)
        digitalLcd(c, s, L, new RectF(W * .16f + u * 2, u * 10, W * .76f - u * 2, u * 90), true);
        digitalKeys(c, new RectF(W * .76f + u * 3, u * 20, W - u * 8, u * 80), u, L.key, L.on);   // v583: taller
    }

    /* ------------------------------------------------------------------ Desktop (Windows 98 / XP skins) */

    static void bevel(Canvas c, RectF r, float u, boolean xp, boolean pressed) {
        if (xp) {
            Paint k = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
            vgrad(k, r.top, r.bottom, 0xFFFFFFFF, 0xFFE3E3DB);
            c.drawRoundRect(r, u * 2.5f, u * 2.5f, k);
            c.drawRoundRect(r, u * 2.5f, u * 2.5f, line(0xFF003C74, Math.max(1f, u * .7f)));
            return;
        }
        float t = Math.max(1f, u * .9f);
        c.drawRect(r, fill(0xFFC0C0C0));
        Paint lt = line(pressed ? 0xFF000000 : 0xFFFFFFFF, t), dk = line(pressed ? 0xFFFFFFFF : 0xFF000000, t), mid = line(0xFF808080, t);
        lt.setStrokeCap(Paint.Cap.SQUARE); dk.setStrokeCap(Paint.Cap.SQUARE); mid.setStrokeCap(Paint.Cap.SQUARE);
        c.drawLine(r.left, r.top, r.right, r.top, lt); c.drawLine(r.left, r.top, r.left, r.bottom, lt);
        c.drawLine(r.left, r.bottom, r.right, r.bottom, dk); c.drawLine(r.right, r.top, r.right, r.bottom, dk);
        c.drawLine(r.left + t, r.bottom - t, r.right - t, r.bottom - t, mid); c.drawLine(r.right - t, r.top + t, r.right - t, r.bottom - t, mid);
    }

    static void desktopWindow(Canvas c, int W, int H, float u, boolean xp, float titleH) {
        if (xp) {
            RectF all = new RectF(0, 0, W, H);
            c.drawRoundRect(all, u * 4, u * 4, fill(0xFF0831D9));
            c.drawRect(new RectF(u * 1.6f, titleH, W - u * 1.6f, H - u * 1.6f), fill(0xFFECE9D8));
            Paint tb = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
            tb.setShader(new LinearGradient(0, 0, 0, titleH, new int[] { 0xFF3D95FF, 0xFF0A5BE8, 0xFF0050E0, 0xFF1E6CF0 }, new float[] { 0f, .25f, .8f, 1f }, Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(0, 0, W, titleH + u * 4), u * 4, u * 4, tb);
            c.drawRect(new RectF(u * 1.6f, titleH, W - u * 1.6f, titleH + u * 4), fill(0xFFECE9D8));
        } else {
            c.drawRect(new RectF(0, 0, W, H), fill(0xFFC0C0C0));
            bevel(c, new RectF(u * .5f, u * .5f, W - u * .5f, H - u * .5f), u, false, false);
            Paint tb = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
            tb.setShader(new LinearGradient(u * 2, 0, W - u * 2, 0, 0xFF000080, 0xFF1084D0, Shader.TileMode.CLAMP));
            c.drawRect(new RectF(u * 2, u * 2, W - u * 2, titleH), tb);
        }
        float th = titleH - (xp ? 0 : u * 2), ty = (xp ? 0 : u * 2) + th / 2;
        Paint tt = text(0xFFFFFFFF, th * .56f, BOLD, Paint.Align.LEFT);
        if (xp) { Paint sh = new Paint(tt); sh.setColor(0x66000000); c.drawText("Ghz Tuner App", u * 5 + u * .5f, ty + th * .2f + u * .5f, sh); }
        c.drawText("Ghz Tuner App", u * (xp ? 5 : 4), ty + th * .2f, tt);
        // title buttons: _  [ ]  X
        float bs = th * .72f, by = ty - bs / 2;
        for (int i = 0; i < 3; i++) {
            float bx = W - u * (xp ? 3 : 3.5f) - (3 - i) * (bs + u * (xp ? 1 : .4f)) + u * (xp ? 1 : .4f);
            RectF br = new RectF(bx, by, bx + bs, by + bs);
            int ink;
            if (xp) {
                Paint k = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
                vgrad(k, br.top, br.bottom, i == 2 ? 0xFFE8826B : 0xFF5C9BFF, i == 2 ? 0xFFC6361C : 0xFF1F5FE0);
                c.drawRoundRect(br, u * 1.6f, u * 1.6f, k);
                c.drawRoundRect(br, u * 1.6f, u * 1.6f, line(0xFFFFFFFF, Math.max(1f, u * .5f)));
                ink = 0xFFFFFFFF;
            } else { bevel(c, br, u * .7f, false, false); ink = 0xFF000000; }
            Paint ip = line(ink, Math.max(1.2f, bs * .12f)); ip.setStrokeCap(Paint.Cap.SQUARE);
            float m = bs * .3f;
            if (i == 0) c.drawLine(br.left + m, br.bottom - m, br.right - m, br.bottom - m, ip);
            else if (i == 1) { Paint q = line(ink, Math.max(1f, bs * .08f)); c.drawRect(new RectF(br.left + m, br.top + m, br.right - m, br.bottom - m), q); c.drawLine(br.left + m, br.top + m, br.right - m, br.top + m, ip); }
            else { c.drawLine(br.left + m, br.top + m, br.right - m, br.bottom - m, ip); c.drawLine(br.right - m, br.top + m, br.left + m, br.bottom - m, ip); }
        }
    }

    /** The desktop players' black (98) or navy (XP) display. */
    static void desktopLcd(Canvas c, RadioState s, Lights L, RectF r, boolean xp, boolean name) {
        float u = r.height() / 100f;
        int off = alpha(L.ink, 30);
        if (xp) { c.drawRect(r, fill(0xFF0A1C3A)); c.drawRect(r, line(0xFF7F9DB9, Math.max(1f, u * 1.4f))); }
        else {
            c.drawRect(r, fill(0xFF000000));
            float t = Math.max(1f, u * 1.4f);
            Paint dk = line(0xFF808080, t), lt = line(0xFFFFFFFF, t);
            c.drawLine(r.left, r.top, r.right, r.top, dk); c.drawLine(r.left, r.top, r.left, r.bottom, dk);
            c.drawLine(r.left, r.bottom, r.right, r.bottom, lt); c.drawLine(r.right, r.top, r.right, r.bottom, lt);
        }
        // v583 (Mike): a PC display, not an LCD - anything not in use isn't drawn at all (no faint unlit text or stars)
        if (!L.on) return;
        float lx = r.left + r.width() * .04f;
        Paint ic = text(L.ink, u * 12, BOLD, Paint.Align.LEFT);
        c.drawText(bandName(s), lx, r.top + u * 30, ic);
        if (s.stereo) c.drawText("ST", lx, r.top + u * 80, ic);
        Paint fp = text(L.ink, u * 54, BOLD, Paint.Align.RIGHT);
        float fx = r.left + r.width() * .64f;
        float room = fx - (lx + ic.measureText("ST") + u * 4), fw0 = fp.measureText("108.8");
        if (fw0 > room) fp.setTextSize(fp.getTextSize() * room / fw0);
        glowText(c, freqText(s), fx, r.top + u * 88, fp, true);
        Paint un = text(L.ink, u * 12, BOLD, Paint.Align.LEFT);
        c.drawText(s.unit, fx + u * 3, r.top + u * 84, un);
        float rx = r.right - r.width() * .04f;
        // the lit stars, centred as a group in the display; the station name under them
        int ns = Math.min(6, s.stars);
        float sr = u * 5.5f, step = sr * 2.9f, x0 = r.centerX() - step * (ns - 1) / 2f;
        for (int i = 0; i < ns; i++) star(c, x0 + step * i, r.top + u * 14, sr, L.ink, false);
        if (s.ch > 0) { Paint ch = text(L.ink, u * 12, BOLD, Paint.Align.RIGHT); c.drawText("CH " + s.ch, rx, r.top + u * 30, ch); }
        if (name && !s.name.isEmpty()) {
            Paint np = text(alpha(L.ink, 220), u * 11, MED, Paint.Align.CENTER);
            c.drawText(fit(np, s.name, r.width() * .5f), r.centerX(), r.top + u * 33, np);
        }
        float bw = u * 16 * .32f, gap = u * 16 * .16f;   // signal: only the lit bars
        for (int i = 0; i < Math.min(5, s.sig); i++) {
            float bh = u * 16 * (.36f + .16f * i), x = rx - (5 - i) * (bw + gap) + gap;
            c.drawRect(new RectF(x, r.top + u * 86 - bh, x + bw, r.top + u * 86), fill(L.ink));
        }
    }

    static void desktopPower(Canvas c, RectF r, float u, boolean xp, Lights L) {
        bevel(c, r, u, xp, false);
        Paint t = text(0xFF000000, r.height() * .34f, BOLD, Paint.Align.CENTER);   // v583 (Mike): a little bigger; v593 (Mike): plain bold again, as on the players
        float tw = t.measureText("Power"), tm = r.width() * .84f;
        if (tw > tm) t.setTextSize(t.getTextSize() * tm / tw);   // v592: never wider than the button
        c.drawText("Power", r.centerX(), r.top + r.height() * .52f, t);
        float bw = r.width() * .4f, by = r.top + r.height() * .7f;
        RectF lamp = new RectF(r.centerX() - bw / 2, by - r.height() * .05f, r.centerX() + bw / 2, by + r.height() * .05f);
        int lc = L.on ? L.led : L.ledOff;   // v589: lit in its on or off colour, as on the player
        c.drawRect(new RectF(lamp.left - u * .8f, lamp.top - u * .8f, lamp.right + u * .8f, lamp.bottom + u * .8f), fill(alpha(lc, 70)));
        c.drawRect(lamp, fill(lc));
    }

    /** The desktop player widget, in the skin the user picked (98 or XP). */
    public static Bitmap desktop(RadioState s, int W, int H) {
        Bitmap b = make(W, H);
        RectF f = box(b.getWidth(), b.getHeight(), DK);
        Canvas c = new Canvas(b);
        c.translate(f.left, f.top);
        desktopFace(c, s, Math.round(f.width()), Math.round(f.height()));
        return b;
    }

    static void desktopFace(Canvas c, RadioState s, int W, int H) {
        float u = H / 100f;
        boolean xp = "xp".equals(s.skin);
        Lights L = new Lights(s, "desktop");
        desktopWindow(c, W, H, u, xp, u * 15);
        desktopLcd(c, s, L, new RectF(u * 5, u * 20, W - u * 5, u * 61), xp, true);
        float y0 = u * 68, y1 = u * 94;
        desktopPower(c, new RectF(W * .03f, y0, W * .34f, y1), u, xp, L);
        RectF a = new RectF(W * .37f, y0, W * .675f, y1), d = new RectF(W * .685f, y0, W * .97f, y1);
        bevel(c, a, u, xp, false); bevel(c, d, u, xp, false);
        float sz = (y1 - y0) * .28f;
        skip(c, a.centerX(), a.centerY(), sz, false, 0xFF000000, false);
        skip(c, d.centerX(), d.centerY(), sz, true, 0xFF000000, false);
    }

    /* ------------------------------------------------------------------ button-only widgets (v592, Mike) */

    /** Width:height of the small widgets. v629 (Mike): a screen on top (band, frequency, station name). v631 (Mike: the small
     *  ones must be smaller than the big ones, tightened up): Analog / Digital = logo beside the screen on the top row (logo
     *  MLOGO of the width), seek | power | seek (37/26/37) across the whole bottom row (MSCR of the height above it);
     *  Desktop = title + screen KTOP of the height over power | seek | seek (36/31.5/32.5). Zone weights in widget_mini_*.xml match. */
    static final float[] MN = { 2.7f, 4.4f }, MK = { 1.9f, 3.4f };
    /** v632 (Mike): the small Digital widget's buttons are half as tall, its bottom comes up with them: 83 of the old 100
     *  units tall, so a wider shape; the screen row is DSCR of the height (widget_mini_digital.xml: 50 / 33). */
    static final float DMH = 83f, DSCR = 50f / DMH;
    static final float[] DMN = { MN[0] * 100f / DMH, MN[1] * 100f / DMH };
    static final float MLOGO = .2f, MSCR = .5f, KTOP = .56f;

    /** The small widgets' screen text: band + frequency on the left, CH (when on a preset) on the right, the station name between. */
    static void miniScreenText(Canvas c, RadioState s, RectF r, int ink, int dim, Typeface big, Typeface small, boolean glow, boolean seg, int ghost) {
        float h = r.height(), pad = h * .16f, cy = r.centerY();
        float x = r.left + pad, right = r.right - pad;
        Paint bd = text(ink, h * .26f, small, Paint.Align.LEFT);
        bd.setLetterSpacing(.06f);
        glowText(c, bandName(s), x, cy + h * .09f, bd, glow);
        x += bd.measureText(bandName(s)) + h * .14f;
        String f = freqText(s);
        if (seg) {
            float dh = h * .46f, cells = 4, dr = x + cells * dh * .74f;
            seg7(c, s.power ? f : "", dr, cy - dh / 2, dh, 4, ink, ghost, glow);
            x = dr;
        } else {
            Paint fp = text(ink, h * .44f, big, Paint.Align.LEFT);
            glowText(c, f, x, cy + h * .18f, fp, glow);
            x += fp.measureText(f);
        }
        Paint un = text(dim, h * .2f, small, Paint.Align.LEFT);
        glowText(c, s.unit, x + h * .06f, cy + h * .18f, un, glow);
        x += h * .06f + un.measureText(s.unit) + h * .22f;
        String nm = s.power ? s.name : "";
        Paint np = text(ink, h * .28f, small, Paint.Align.CENTER);
        if (s.power && s.ch > 0) {
            Paint ch = text(ink, h * .22f, small, Paint.Align.RIGHT);
            String t = "CH " + s.ch;
            float cw = ch.measureText(t) + h * .22f;
            // the station name comes first: CH is left out when the name wouldn't fit beside it
            if (nm.isEmpty() || np.measureText(nm) <= right - cw - x) { glowText(c, t, right, cy + h * .08f, ch, glow); right -= cw; }
        }
        if (!nm.isEmpty() && right - x > h * .5f) {
            float nw = np.measureText(nm);
            if (nw > right - x) np.setTextSize(np.getTextSize() * Math.max(.72f, (right - x) / nw));   // a little smaller before it's cut short
            float cx = (x + right) / 2;
            glowText(c, fit(np, nm, right - x), cx, cy + h * .1f, np, glow);
        }
    }

    /** Analog Classic, small: the face's logo beside a little dial window, then SEEK | power | SEEK. */
    public static Bitmap analogMini(RadioState s, int W, int H) {
        Bitmap b = make(W, H);
        RectF f = box(b.getWidth(), b.getHeight(), MN);
        Canvas c = new Canvas(b);
        c.translate(f.left, f.top);
        float W0 = f.width(), u = f.height() / 100f, x0 = W0 * MLOGO, mid = u * 100 * MSCR;
        Lights L = new Lights(s, "classic");
        analogCase(c, Math.round(W0), Math.round(f.height()), u * .7f);
        // dial window, top row; the badge logo beside it, centred on the window's height
        RectF g = new RectF(x0, u * 6, W0 - u * 6, mid - u * 2);
        RectF lb = new RectF(u * 6, g.top - u * 2, x0 - u * 3, g.bottom + u * 2);
        logo(c, L.on ? logoOn : logoOff, lb);
        if (L.on) logoGlow(c, lb, L.ink);
        Paint gl = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(gl, g.top, g.bottom, 0xFF211A13, 0xFF100D0A);
        float gr = g.height() * .16f;
        c.drawRoundRect(g, gr, gr, gl);
        if (L.on) {
            Paint glow = fill(0xFF000000);
            glow.setShader(new RadialGradient(g.centerX(), g.centerY(), g.width() * .6f, new int[] { alpha(L.ink, 34), alpha(L.ink, 0) }, new float[] { 0f, 1f }, Shader.TileMode.CLAMP));
            c.drawRoundRect(g, gr, gr, glow);
        }
        c.drawRoundRect(g, gr, gr, line(0xFF060504, Math.max(1f, u * 1.2f)));
        miniScreenText(c, s, g, L.ink, alpha(L.ink, 170), COND, COND, L.on, false, L.ghost);
        // bottom row across the whole width: flat SEEK keys (label as tall as before), power in the middle
        float ky0 = mid + u * 7, ky1 = u * 89, kcy = (ky0 + ky1) / 2, lab = u * 30;   // lab = key height the label is sized for
        knob(c, W0 * .5f, kcy, Math.min(u * 21, W0 * .07f), 50, 0, true, L.on ? L.led : L.ledOff, RID_NONE, true, L.on);
        RectF kl = new RectF(u * 6, ky0, W0 * .37f - u * 2, ky1), kr = new RectF(W0 * .63f + u * 2, ky0, W0 - u * 6, ky1);
        analogKey(c, kl, u * 1.4f); analogKey(c, kr, u * 1.4f);
        seekLabelAt(c, kl, false, L, lab * .375f); seekLabelAt(c, kr, true, L, lab * .375f);
        return b;
    }

    /** Digital Classic, small: GHZ / TUNER / APP beside the VFD window, then seek | power | seek. */
    public static Bitmap digitalMini(RadioState s, int W, int H) {
        Bitmap b = make(W, H);
        RectF f = box(b.getWidth(), b.getHeight(), DMN);
        Canvas c = new Canvas(b);
        c.translate(f.left, f.top);
        float W0 = f.width(), u = f.height() / DMH, x0 = W0 * MLOGO, mid = u * 50;   // u = the v631 unit, so the top row is unchanged
        Lights L = new Lights(s, "digital");
        digitalCase(c, Math.round(W0), Math.round(f.height()), u * .7f);
        RectF r = new RectF(x0, u * 5, W0 - u * 6, mid - u * 3);   // v631 (Mike): a few pixels higher
        digitalLogoMid(c, s, L, (u * 4 + x0 - u * 3) / 2, r.centerY(), (x0 - u * 9) * .78f, r.height() * 1.1f * .78f);   // level with the window; v681 (Mike): smaller, same centre
        Paint g = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(g, r.top, r.bottom, 0xFF0C1615, 0xFF070D0C);
        float rr = r.height() * .14f;
        c.drawRoundRect(r, rr, rr, g);
        c.drawRoundRect(r, rr, rr, line(0xFF000000, Math.max(1f, u * 1.2f)));
        if (L.on) {
            Paint gw = fill(0xFF000000);
            gw.setShader(new RadialGradient(r.centerX(), r.centerY(), r.width() * .55f, new int[] { alpha(L.ink, 22), alpha(L.ink, 0) }, new float[] { 0f, 1f }, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, rr, rr, gw);
        }
        miniScreenText(c, s, r, L.on ? L.ink : L.ghost, L.on ? L.ink : L.ghost, BOLD, MED, L.on, true, L.ghost);
        // v632 (Mike): all three keys half as tall (tops where they were), symbols centred in them; the case ends 10 units below
        float ky0 = mid + u * 6, ky1 = ky0 + u * 17, kh = ky1 - ky0;
        RectF pk = new RectF(W0 * .5f - u * 21, ky0, W0 * .5f + u * 21, ky1);
        digitalPower(c, pk, u * 1.2f, L);
        digitalKeyIcon(c, new RectF(u * 6, ky0, W0 * .37f - u * 2, ky1), u * 1.2f, L.key, L.on, false, kh * .32f);
        digitalKeyIcon(c, new RectF(W0 * .63f + u * 2, ky0, W0 - u * 6, ky1), u * 1.2f, L.key, L.on, true, kh * .32f);
        return b;
    }

    /**
     * v631 (Mike): Digital Classic power key for the widgets - a square dash key like the face's keys, POWER in the key
     * colour and a little light bar under it (the face's Power LED colour, like the desktop players' lamp).
     */
    static void digitalPower(Canvas c, RectF k, float u, Lights L) {
        float rad = Math.min(k.width(), k.height()) * .16f;
        c.drawRoundRect(new RectF(k.left, k.top + u, k.right, k.bottom + u), rad, rad, fill(0xAA000000));
        Paint p = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(p, k.top, k.bottom, 0xFF33373B, 0xFF212427);
        c.drawRoundRect(k, rad, rad, p);
        c.drawRoundRect(k, rad, rad, line(0xFF111315, Math.max(1f, u * .6f)));
        c.drawLine(k.left + rad, k.top + u * .8f, k.right - rad, k.top + u * .8f, line(0x26FFFFFF, Math.max(1f, u * .6f)));
        float h = k.height(), flat = k.width() > h * 1.6f ? 1f : 0f;   // v632: a flat key (small Digital) - bigger text and light
        Paint t = text(L.key, h * (.2f + .14f * flat), BOLD, Paint.Align.CENTER);
        t.setLetterSpacing(.12f);
        float tw = t.measureText("POWER"), tm = k.width() * .78f;
        if (tw > tm) t.setTextSize(t.getTextSize() * tm / tw);
        glowText(c, "POWER", k.centerX(), k.top + h * (.46f + .05f * flat), t, L.on);
        float bw = k.width() * (.42f - .1f * flat), bh = Math.max(2f, h * (.09f + .05f * flat)), by = k.top + h * (.7f + .06f * flat);
        RectF lamp = new RectF(k.centerX() - bw / 2, by - bh / 2, k.centerX() + bw / 2, by + bh / 2);
        int lc = L.on ? L.led : L.ledOff;
        c.drawRoundRect(lamp, bh * .3f, bh * .3f, fill(0xFF0A0B0C));   // the dark slot it sits in
        RectF lit = new RectF(lamp.left + bh * .15f, lamp.top + bh * .15f, lamp.right - bh * .15f, lamp.bottom - bh * .15f);
        if (L.on) { Paint gl = fill(alpha(lc, 80)); c.drawRoundRect(new RectF(lit.left - bh * .5f, lit.top - bh * .5f, lit.right + bh * .5f, lit.bottom + bh * .5f), bh, bh, gl); }
        c.drawRoundRect(lit, bh * .2f, bh * .2f, fill(lc));
    }

    /** A Digital Classic seek key with its icon at a given size (so a flatter key keeps the same icon). */
    static void digitalKeyIcon(Canvas c, RectF k, float u, int col, boolean on, boolean right, float icon) {
        float rad = Math.min(k.width(), k.height()) * .2f;
        c.drawRoundRect(new RectF(k.left, k.top + u, k.right, k.bottom + u), rad, rad, fill(0xAA000000));
        Paint p = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
        vgrad(p, k.top, k.bottom, 0xFF33373B, 0xFF212427);
        c.drawRoundRect(k, rad, rad, p);
        c.drawRoundRect(k, rad, rad, line(0xFF111315, Math.max(1f, u * .6f)));
        c.drawLine(k.left + rad, k.top + u * .8f, k.right - rad, k.top + u * .8f, line(0x26FFFFFF, Math.max(1f, u * .6f)));
        skip(c, k.centerX(), k.centerY(), Math.min(icon, k.height() * .3f), right, col, on);   // never closer than 20% to the edges
    }

    /** Desktop player (98 or XP skin): the "Ghz Tuner App" title bar, a display, then Power on the left and seek to its right. */
    public static Bitmap desktopMini(RadioState s, int W, int H) {
        Bitmap b = make(W, H);
        RectF f = box(b.getWidth(), b.getHeight(), MK);
        Canvas c = new Canvas(b);
        c.translate(f.left, f.top);
        float W0 = f.width(), H0 = f.height(), u = H0 / 100f;
        boolean xp = "xp".equals(s.skin);
        Lights L = new Lights(s, "desktop");
        desktopWindow(c, Math.round(W0), Math.round(H0), u, xp, u * 17);
        RectF r = new RectF(u * 4, u * 22, W0 - u * 4, u * 100 * KTOP - u * 2);
        if (xp) { c.drawRect(r, fill(0xFF0A1C3A)); c.drawRect(r, line(0xFF7F9DB9, Math.max(1f, u * .8f))); }
        else {
            c.drawRect(r, fill(0xFF000000));
            float t = Math.max(1f, u * .8f);
            Paint dk = line(0xFF808080, t), lt = line(0xFFFFFFFF, t);
            c.drawLine(r.left, r.top, r.right, r.top, dk); c.drawLine(r.left, r.top, r.left, r.bottom, dk);
            c.drawLine(r.left, r.bottom, r.right, r.bottom, lt); c.drawLine(r.right, r.top, r.right, r.bottom, lt);
        }
        if (L.on) miniScreenText(c, s, r, L.ink, L.ink, BOLD, BOLD, true, false, L.ink);   // v583: nothing shown while off, as on the players
        float y0 = u * 100 * KTOP + u * 2, y1 = u * 94, bu = u * 1.6f;
        desktopPower(c, new RectF(W0 * .035f, y0, W0 * .35f, y1), bu, xp, L);
        RectF a = new RectF(W0 * .38f, y0, W0 * .67f, y1), d = new RectF(W0 * .685f, y0, W0 * .965f, y1);
        bevel(c, a, bu, xp, false); bevel(c, d, bu, xp, false);
        float sz = (y1 - y0) * .3f;
        skip(c, a.centerX(), a.centerY(), sz, false, 0xFF000000, false);
        skip(c, d.centerX(), d.centerY(), sz, true, 0xFF000000, false);
        return b;
    }

    /* ------------------------------------------------------------------ collapsed notification strip */

    /** One row: power, display (frequency + station), seek left, seek right; in the style of the face in use. */
    public static Bitmap strip(RadioState s, int W, int H) {
        Bitmap b = make(W, H);
        RectF f = box(b.getWidth(), b.getHeight(), ST);
        Canvas c = new Canvas(b);
        c.translate(f.left, f.top);
        stripFace(c, s, Math.round(f.width()), Math.round(f.height()));
        return b;
    }

    static void stripFace(Canvas c, RadioState s, int W, int H) {
        float u = H / 100f;
        String face = s.face;
        RectF disp = new RectF(W * .16f + u * 3, u * 9, W * .68f - u * 3, u * 91);
        RectF kl = new RectF(W * .68f + u * 3, u * 14, W * .84f - u * 2, u * 86), kr = new RectF(W * .84f + u * 2, u * 14, W - u * 6, u * 86);
        if ("desktop".equals(face)) {
            boolean xp = "xp".equals(s.skin);
            Lights L = new Lights(s, "desktop");
            c.drawRoundRect(new RectF(0, 0, W, H), u * (xp ? 10 : 0), u * (xp ? 10 : 0), fill(xp ? 0xFFECE9D8 : 0xFFC0C0C0));
            if (!xp) bevel(c, new RectF(u, u, W - u, H - u), u, false, false);
            desktopPower(c, new RectF(u * 6, u * 14, W * .16f - u * 2, u * 86), u, xp, L);
            int off = alpha(L.ink, 30);
            c.drawRect(disp, fill(xp ? 0xFF0A1C3A : 0xFF000000));
            Paint fp = text(L.on ? L.ink : off, u * 56, BOLD, Paint.Align.LEFT);
            String f = (s.power ? freqText(s) : "--");
            float x = disp.left + u * 10, by = disp.top + u * 64;
            glowText(c, f, x, by, fp, L.on);
            Paint un = text(L.on ? L.ink : off, u * 18, BOLD, Paint.Align.LEFT);
            float fw = fp.measureText(f);
            c.drawText(s.unit, x + fw + u * 4, by, un);
            Paint np = text(L.on ? alpha(L.ink, 220) : 0xFF8A8A8A, u * 20, MED, Paint.Align.LEFT);
            float nx = x + fw + u * 8 + un.measureText(s.unit) + u * 10;
            c.drawText(fit(np, nameText(s), disp.right - nx - u * 8), nx, by - u * 2, np);
            bevel(c, kl, u, xp, false); bevel(c, kr, u, xp, false);
            skip(c, kl.centerX(), kl.centerY(), kl.height() * .26f, false, 0xFF000000, false);
            skip(c, kr.centerX(), kr.centerY(), kr.height() * .26f, true, 0xFF000000, false);
        } else if ("digital".equals(face)) {
            Lights L = new Lights(s, "digital");
            digitalCase(c, W, H, u);
            knob(c, W * .08f, H * .5f, Math.min(u * 38, W * .06f), 40, 0, true, L.on ? 0xFFFF3B2A : 0xFF4A1A16);
            Paint g = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
            vgrad(g, disp.top, disp.bottom, 0xFF0C1615, 0xFF070D0C);
            c.drawRoundRect(disp, u * 8, u * 8, g);
            c.drawRoundRect(disp, u * 8, u * 8, line(0xFF000000, Math.max(1f, u * 2)));
            float dh = u * 52, cellW = dh * .74f;
            float dRight = disp.left + u * 10 + cellW * 4;
            seg7(c, s.power ? freqText(s) : "", dRight, disp.top + u * 16, dh, 4, L.ink, L.ghost, L.on);
            Paint un = text(L.on ? L.ink : L.ghost, u * 16, BOLD, Paint.Align.LEFT);
            glowText(c, s.unit, dRight + u * 4, disp.top + u * 68, un, L.on);
            Paint np = text(alpha(L.ink, L.on ? 220 : 255), u * 20, MED, Paint.Align.LEFT);
            float nx = dRight + u * 4 + un.measureText(s.unit) + u * 10;
            c.drawText(fit(np, nameText(s), disp.right - nx - u * 8), nx, disp.top + u * 60, np);
            RectF pr = new RectF(kl.left, kl.top, kr.right, kr.bottom);
            digitalPair(c, pr, u * .5f, L.key, L.on, false);
        } else {
            Lights L = new Lights(s, "classic");
            analogCase(c, W, H, u * .6f);
            float kr0 = Math.min(u * 36, W * .06f);
            knob(c, W * .07f, H * .5f, kr0, 50, L.on ? L.key : 0xFF77716A, false, 0);
            float lx = W * .07f + kr0 + u * 6;
            if (L.on) c.drawCircle(lx, H * .5f + kr0 * .5f, u * 6, fill(0x66FF2A1A));
            c.drawCircle(lx, H * .5f + kr0 * .5f, u * 3, fill(L.on ? 0xFFFF3B2A : 0xFF4A1A16));
            Paint gl = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
            vgrad(gl, disp.top, disp.bottom, 0xFF211A13, 0xFF100D0A);
            c.drawRoundRect(disp, u * 8, u * 8, gl);
            if (L.on) {
                Paint glow = fill(0xFF000000);   // opaque: Android multiplies a shader by the paint's alpha
                glow.setShader(new RadialGradient(disp.centerX(), disp.centerY(), disp.width() * .6f, new int[] { alpha(L.ink, 34), alpha(L.ink, 0) }, new float[] { 0f, 1f }, Shader.TileMode.CLAMP));
                c.drawRoundRect(disp, u * 8, u * 8, glow);
            }
            c.drawRoundRect(disp, u * 8, u * 8, line(0xFF060504, Math.max(1f, u * 2)));
            // a strip of the dial: ticks along the bottom, needle across
            float base = disp.bottom - u * 14, gx = disp.left, gw = disp.width();
            Paint tk = line(alpha(L.ink, 200), Math.max(1f, u * 1.4f)); tk.setStrokeCap(Paint.Cap.BUTT);
            boolean fm = !"am".equals(s.band);
            if (fm) for (int i = 0; i <= 40; i++) { double f = 88 + i * .5; float x = dialX(gx, gw, "fm", f); boolean whole = i % 2 == 0; c.drawLine(x, base, x, base - u * (whole ? 14 : 7), tk); }
            else for (int f = 550; f <= 1700; f += 50) { float x = dialX(gx, gw, "am", f); c.drawLine(x, base, x, base - u * (f % 100 == 0 ? 14 : 7), tk); }
            Paint fp = text(L.ink, u * 34, COND, Paint.Align.LEFT);
            String f = freqText(s) + " " + s.unit;
            float tx = disp.left + gw * .06f;
            glowText(c, f, tx, disp.top + u * 42, fp, L.on);
            Paint np = text(alpha(L.ink, L.on ? 220 : 255), u * 20, MED, Paint.Align.LEFT);
            float nx = tx + fp.measureText(f) + u * 10;
            c.drawText(fit(np, nameText(s), disp.right - nx - u * 8), nx, disp.top + u * 40, np);
            float nxp = Math.max(disp.left + u * 6, Math.min(disp.right - u * 6, dialX(gx, gw, s.band, s.freq)));
            if (L.on) { Paint ng = line(alpha(L.needle, 70), u * 8); ng.setStrokeCap(Paint.Cap.BUTT); c.drawLine(nxp, disp.top + u * 52, nxp, disp.bottom - u * 6, ng); }
            Paint nd = line(L.needle, Math.max(2f, u * 3)); nd.setStrokeCap(Paint.Cap.BUTT);
            c.drawLine(nxp, disp.top + u * 52, nxp, disp.bottom - u * 6, nd);
            analogKey(c, kl, u * .5f); analogKey(c, kr, u * .5f);
            tri(c, kl.centerX(), kl.centerY(), kl.height() * .32f, false, L.key);
            tri(c, kr.centerX(), kr.centerY(), kr.height() * .32f, true, L.key);
        }
    }

    /** The expanded notification: the face in use, drawn like its widget. */
    public static Bitmap big(RadioState s, int W, int H) {
        if ("desktop".equals(s.face)) return desktop(s, W, H);
        if ("digital".equals(s.face)) return digital(s, W, H);
        return analog(s, W, H);
    }

    static int parse(String hex, int def) { try { return Color.parseColor(hex); } catch (Exception e) { return def; } }
}
