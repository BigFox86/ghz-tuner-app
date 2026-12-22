package app.ghztuner.radio;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

/**
 * v596 (Mike): the launcher icon follows the menu theme (III / VC / SA). Each icon is an activity-alias in the manifest;
 * the page reports the theme and the switch happens when the app leaves the screen, because some launchers redraw or
 * briefly restart around a change and that shouldn't happen while the person is using the app.
 *
 * v625 (Mike): the seasonal holiday icons were removed. A phone that showed one had all three theme aliases turned off,
 * so after the update {@link Updated} turns the picked theme's icon back on (otherwise the app would have no icon).
 */
final class IconSwitch {

    static final String[] THEMES = { "iii", "vc", "sa" }, ALIAS = { ".IconIII", ".IconVC", ".IconSA" };

    static void want(Context c, String theme) {
        if (theme == null) return;
        c.getSharedPreferences("ghz_icon", Context.MODE_PRIVATE).edit().putString("want", theme).apply();
    }

    /** Turns on the wanted icon (if it isn't already) and turns the other two off. */
    static void apply(Context c) {
        String want = c.getSharedPreferences("ghz_icon", Context.MODE_PRIVATE).getString("want", "iii");
        int w = 0;
        for (int i = 0; i < THEMES.length; i++) if (THEMES[i].equals(want)) w = i;
        PackageManager pm = c.getPackageManager();
        String pkg = c.getPackageName();
        for (int i = 0; i < ALIAS.length; i++) {
            try {   // the wanted one first, so the app is never left without an icon
                int k = i == 0 ? w : (i == w ? 0 : i);
                ComponentName cn = new ComponentName(pkg, pkg + ALIAS[k]);
                boolean on = k == w, isOn = isOn(pm, cn, k == 0);
                if (on != isOn) pm.setComponentEnabledSetting(cn, on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            } catch (Exception e) { /* keep that one as it is */ }
        }
    }

    private static boolean isOn(PackageManager pm, ComponentName cn, boolean byDefault) {
        int s = pm.getComponentEnabledSetting(cn);
        return s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || (s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && byDefault);
    }

    /** After an app update: make sure one theme icon is on. */
    public static class Updated extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) { apply(c.getApplicationContext()); }
    }
}
