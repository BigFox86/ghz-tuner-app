package app.ghztuner.radio;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import java.util.Calendar;

/**
 * v596 (Mike): the launcher icon follows the menu theme (III / VC / SA). Each icon is an activity-alias in the manifest;
 * the page reports the theme and the switch happens when the app leaves the screen, because some launchers redraw or
 * briefly restart around a change and that shouldn't happen while the person is using the app.
 *
 * v608 (Mike): seasonal icons - when turned on (Basic options > App Theme Options), on a holiday the same logo is shown
 * with that holiday's accents (aliases .Icon_<theme>_<holiday>, made by scripts/holiday_icons.py). A daily alarm just
 * after midnight puts the holiday icon on and takes it off again even when the app isn't opened that day.
 */
final class IconSwitch {

    static final String[] THEMES = { "iii", "vc", "sa" }, ALIAS = { ".IconIII", ".IconVC", ".IconSA" };
    /** Must match HOLIDAYS in scripts/holiday_icons.py. */
    static final String[] HOLIDAYS = { "newyear", "valentine", "stpatrick", "easter", "cinco", "starwars", "mother", "memorial",
        "flag", "father", "july4", "halloween", "veterans", "thanksgiving", "christmas" };

    /** True while the app is on screen (the icon is never switched then). */
    static volatile boolean visible;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("ghz_icon", Context.MODE_PRIVATE); }

    static void want(Context c, String theme, boolean holidays) {
        if (theme == null) return;
        prefs(c).edit().putString("want", theme).putBoolean("holidays", holidays).apply();
    }

    /** The holiday shown on this day (US dates), or null. */
    static String holiday(Calendar d) {
        int m = d.get(Calendar.MONTH) + 1, day = d.get(Calendar.DAY_OF_MONTH), y = d.get(Calendar.YEAR);
        int dow = d.get(Calendar.DAY_OF_WEEK), nth = (day - 1) / 7 + 1;
        boolean lastWeek = day + 7 > d.getActualMaximum(Calendar.DAY_OF_MONTH);
        if ((m == 12 && day == 31) || (m == 1 && day == 1)) return "newyear";
        if (m == 2 && day == 14) return "valentine";
        if (m == 3 && day == 17) return "stpatrick";
        int[] e = easter(y);
        if (m == e[0] && day == e[1]) return "easter";
        if (m == 5 && day == 4) return "starwars";
        if (m == 5 && day == 5) return "cinco";
        if (m == 5 && dow == Calendar.SUNDAY && nth == 2) return "mother";
        if (m == 5 && dow == Calendar.MONDAY && lastWeek) return "memorial";
        if (m == 6 && day == 14) return "flag";
        if (m == 6 && dow == Calendar.SUNDAY && nth == 3) return "father";
        if (m == 7 && day == 4) return "july4";
        if (m == 10 && day == 31) return "halloween";
        if (m == 11 && day == 11) return "veterans";
        if (m == 11 && dow == Calendar.THURSDAY && nth == 4) return "thanksgiving";
        if (m == 12 && (day == 24 || day == 25)) return "christmas";
        return null;
    }

    /** Easter Sunday (Gregorian), as { month, day }. */
    static int[] easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451, month = (h + l - 7 * m + 114) / 31, day = (h + l - 7 * m + 114) % 31 + 1;
        return new int[] { month, day };
    }

    /** Turns on the wanted icon (if it isn't already) and turns all the others off. */
    static void apply(Context c) {
        SharedPreferences p = prefs(c);
        String want = p.getString("want", null);
        if (want == null) return;
        int w = 0;
        for (int i = 0; i < THEMES.length; i++) if (THEMES[i].equals(want)) w = i;
        boolean hol = p.getBoolean("holidays", false);
        String h = hol ? holiday(Calendar.getInstance()) : null;
        String target = h == null ? ALIAS[w] : ".Icon_" + THEMES[w] + "_" + h;
        PackageManager pm = c.getPackageManager();
        String pkg = c.getPackageName();
        try {
            set(pm, pkg, target, true);
            for (String a : ALIAS) if (!a.equals(target)) set(pm, pkg, a, false);
            for (String t : THEMES) for (String x : HOLIDAYS) {
                String a = ".Icon_" + t + "_" + x;
                if (!a.equals(target)) set(pm, pkg, a, false);
            }
        } catch (Exception e) { /* keep the current icon */ }
        schedule(c, hol);
    }

    /** Changes an alias only when it isn't in that state already (.IconIII is the one on by default). */
    private static void set(PackageManager pm, String pkg, String alias, boolean on) {
        ComponentName cn = new ComponentName(pkg, pkg + alias);
        int s = pm.getComponentEnabledSetting(cn);
        boolean isOn = s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || (s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && alias.equals(".IconIII"));
        if (isOn == on) return;
        pm.setComponentEnabledSetting(cn, on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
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
            if (visible) { schedule(c, prefs(c).getBoolean("holidays", false)); return; }   // switched when the app is left
            apply(c.getApplicationContext());
        }
    }
}
