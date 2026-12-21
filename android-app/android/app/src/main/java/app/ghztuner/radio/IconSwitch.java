package app.ghztuner.radio;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.Calendar;

/**
 * v596 (Mike): the launcher icon follows the menu theme (III / VC / SA). Each icon is an activity-alias in the manifest;
 * the page reports the theme and the switch happens when the app leaves the screen, because some launchers redraw or
 * briefly restart around a change and that shouldn't happen while the person is using the app.
 *
 * v608 (Mike): seasonal icons - when turned on (Basic options > App Theme Options), on a holiday the same logo is shown
 * with that holiday's accents (aliases .Icon_<theme>_<holiday>, made by scripts/holiday_icons.py). A daily alarm just
 * after midnight puts the holiday icon on and takes it off again even when the app isn't opened that day.
 * v621 (Mike): each holiday's days can reach up to 30 days before / after it (Holiday days), and "Show it today" shows
 * any holiday's icon until midnight.
 */
final class IconSwitch {

    static final String[] THEMES = { "iii", "vc", "sa" }, ALIAS = { ".IconIII", ".IconVC", ".IconSA" };
    /** Must match HOLIDAYS in scripts/holiday_icons.py. */
    static final String[] HOLIDAYS = { "newyear", "valentine", "stpatrick", "easter", "cinco", "starwars", "mother", "memorial",
        "flag", "father", "july4", "halloween", "veterans", "thanksgiving", "christmas" };

    /** True while the app is on screen (the icon is never switched then). */
    static volatile boolean visible;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("ghz_icon", Context.MODE_PRIVATE); }

    static void want(Context c, String theme, boolean holidays, String ranges, String tryId, String tryDay) {
        if (theme == null) return;
        prefs(c).edit().putString("want", theme).putBoolean("holidays", holidays).putString("ranges", ranges == null ? "" : ranges)
            .putString("tryId", tryId == null ? "" : tryId).putString("tryDay", tryDay == null ? "" : tryDay).apply();
    }

    /** The holiday's date in year y (US dates). */
    static LocalDate dateOf(String h, int y) {
        switch (h) {
            case "newyear": return LocalDate.of(y, 1, 1);
            case "valentine": return LocalDate.of(y, 2, 14);
            case "stpatrick": return LocalDate.of(y, 3, 17);
            case "easter": { int[] e = easter(y); return LocalDate.of(y, e[0], e[1]); }
            case "starwars": return LocalDate.of(y, 5, 4);
            case "cinco": return LocalDate.of(y, 5, 5);
            case "mother": return LocalDate.of(y, 5, 1).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.SUNDAY));
            case "memorial": return LocalDate.of(y, 5, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.MONDAY));
            case "flag": return LocalDate.of(y, 6, 14);
            case "father": return LocalDate.of(y, 6, 1).with(TemporalAdjusters.dayOfWeekInMonth(3, DayOfWeek.SUNDAY));
            case "july4": return LocalDate.of(y, 7, 4);
            case "halloween": return LocalDate.of(y, 10, 31);
            case "veterans": return LocalDate.of(y, 11, 11);
            case "thanksgiving": return LocalDate.of(y, 11, 1).with(TemporalAdjusters.dayOfWeekInMonth(4, DayOfWeek.THURSDAY));
            default: return LocalDate.of(y, 12, 25);   // christmas
        }
    }

    /** v621 (Mike): "id:before:after,..." from Holiday days (each 0-30 days; missing = the day itself). */
    static int[] range(String ranges, String h) {
        if (ranges != null) for (String part : ranges.split(",")) {
            String[] f = part.split(":");
            if (f.length == 2 && f[0].equals(h) && f[1].equals("x")) return null;   // v624: holiday ticked off
            if (f.length == 3 && f[0].equals(h)) try {
                return new int[] { Math.max(0, Math.min(30, Integer.parseInt(f[1]))), Math.max(0, Math.min(30, Integer.parseInt(f[2]))) };
            } catch (NumberFormatException e) { break; }
        }
        return new int[] { 0, 0 };
    }

    /** The holiday whose days include today, or null. Where two overlap, the one whose own day is nearest wins. */
    static String holiday(LocalDate t, String ranges) {
        String best = null; long bestDist = Long.MAX_VALUE;
        for (String h : HOLIDAYS) {
            int[] r = range(ranges, h);
            if (r == null) continue;
            for (int y = t.getYear() - 1; y <= t.getYear() + 1; y++) {
                LocalDate d = dateOf(h, y);
                if (t.isBefore(d.minusDays(r[0])) || t.isAfter(d.plusDays(r[1]))) continue;
                long dist = Math.abs(ChronoUnit.DAYS.between(t, d));
                if (dist < bestDist) { best = h; bestDist = dist; }
            }
        }
        return best;
    }

    /** Easter Sunday (Gregorian), as { month, day }. */
    static int[] easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451, month = (h + l - 7 * m + 114) / 31, day = (h + l - 7 * m + 114) % 31 + 1;
        return new int[] { month, day };
    }

    /** Turns on the wanted icon (if it isn't already) and turns all the others off. */
    /** v622: the alias that should be showing today (null before the page has said which logo). */
    static String target(Context c) {
        SharedPreferences p = prefs(c);
        String want = p.getString("want", null);
        if (want == null) return null;
        int w = 0;
        for (int i = 0; i < THEMES.length; i++) if (THEMES[i].equals(want)) w = i;
        boolean hol = p.getBoolean("holidays", false);
        LocalDate today = LocalDate.now();
        String tryId = p.getString("tryId", ""), h;
        boolean trying = !tryId.isEmpty() && today.toString().equals(p.getString("tryDay", ""));   // v621: "Show it today"
        if (trying) h = tryId;
        else h = hol ? holiday(today, p.getString("ranges", "")) : null;
        return h == null ? ALIAS[w] : ".Icon_" + THEMES[w] + "_" + h;
    }

    /** v622: what the page last sent and what the last switch did, for the Holiday days page. */
    static String info(Context c) {
        SharedPreferences p = prefs(c);
        return "logo " + p.getString("want", "?") + ", seasonal " + (p.getBoolean("holidays", false) ? "on" : "off")
            + ", christmas days " + java.util.Arrays.toString(range(p.getString("ranges", ""), "christmas"))
            + ", last switch " + p.getString("last", "never");
    }

    /** v622: the alias that is on right now. */
    static String current(Context c) {
        PackageManager pm = c.getPackageManager();
        String pkg = c.getPackageName();
        for (String a : ALIAS) if (on(pm, pkg, a)) return a;
        for (String t : THEMES) for (String x : HOLIDAYS) if (on(pm, pkg, ".Icon_" + t + "_" + x)) return ".Icon_" + t + "_" + x;
        return "";
    }

    private static boolean on(PackageManager pm, String pkg, String alias) {
        try {
            int s = pm.getComponentEnabledSetting(new ComponentName(pkg, pkg + alias));
            return s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || (s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && alias.equals(".IconIII"));
        } catch (Exception e) { return false; }
    }

    static void apply(Context c) {
        SharedPreferences p = prefs(c);
        String target = target(c);
        if (target == null) return;
        boolean hol = p.getBoolean("holidays", false);
        boolean trying = !p.getString("tryId", "").isEmpty() && LocalDate.now().toString().equals(p.getString("tryDay", ""));
        PackageManager pm = c.getPackageManager();
        String pkg = c.getPackageName();
        lastErr = "";
        try {
            set(pm, pkg, target, true);
            for (String a : ALIAS) if (!a.equals(target)) set(pm, pkg, a, false);
            for (String t : THEMES) for (String x : HOLIDAYS) {
                String a = ".Icon_" + t + "_" + x;
                if (!a.equals(target)) set(pm, pkg, a, false);
            }
        } catch (Exception e) { lastErr = e.toString(); }
        // v622: what happened, for the Holiday days page
        p.edit().putString("last", new java.text.SimpleDateFormat("MMM d h:mm a", java.util.Locale.US).format(new java.util.Date())
            + " -> " + target + (lastErr.isEmpty() ? "" : " (error " + lastErr + ")")).apply();
        schedule(c, hol || trying);
    }

    /** Changes an alias only when it isn't in that state already (.IconIII is the one on by default). */
    static String lastErr = "";
    private static void set(PackageManager pm, String pkg, String alias, boolean on) {
        try {   // v622: one alias failing must not stop the others
            ComponentName cn = new ComponentName(pkg, pkg + alias);
            if (on(pm, pkg, alias) == on) return;
            pm.setComponentEnabledSetting(cn, on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (Exception e) { if (lastErr.isEmpty()) lastErr = alias + ": " + e; }
    }

    /** With seasonal icons on, wakes up once just after the next midnight to change the icon for the new day. */
    private static void schedule(Context c, boolean on) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = PendingIntent.getBroadcast(c, 4720, new Intent(c, Daily.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            if (!on) { am.cancel(pi); return; }
            Calendar t = Calendar.getInstance();
            t.add(Calendar.DAY_OF_MONTH, 1);
            t.set(Calendar.HOUR_OF_DAY, 0); t.set(Calendar.MINUTE, 1); t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0);
            am.setWindow(AlarmManager.RTC, t.getTimeInMillis(), 30 * 60 * 1000L, pi);   // inexact: no special alarm permission needed
        } catch (Exception e) { /* the icon still changes the next time the app is left */ }
    }

    /** The daily alarm, and phone restarts / app updates (alarms don't survive those). */
    public static class Daily extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            if (visible) { schedule(c, true); return; }   // switched when the app is left
            apply(c.getApplicationContext());
        }
    }
}
