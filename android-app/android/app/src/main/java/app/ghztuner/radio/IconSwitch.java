package app.ghztuner.radio;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

/**
 * v596 (Mike): the launcher icon follows the menu theme (III / VC / SA). Each icon is an activity-alias in the manifest;
 * the page reports the theme and the switch happens when the app leaves the screen, because some launchers redraw or
 * briefly restart around a change and that shouldn't happen while the person is using the app.
 */
final class IconSwitch {

    static final String[] THEMES = { "iii", "vc", "sa" }, ALIAS = { ".IconIII", ".IconVC", ".IconSA" };

    static void want(Context c, String theme) {
        if (theme == null) return;
        c.getSharedPreferences("ghz_icon", Context.MODE_PRIVATE).edit().putString("want", theme).apply();
    }

    /** Turns on the wanted icon (if it isn't already) and turns the other two off. */
    static void apply(Context c) {
        String want = c.getSharedPreferences("ghz_icon", Context.MODE_PRIVATE).getString("want", null);
        if (want == null) return;
        int w = 0;
        for (int i = 0; i < THEMES.length; i++) if (THEMES[i].equals(want)) w = i;
        PackageManager pm = c.getPackageManager();
        String pkg = c.getPackageName();
        try {
            ComponentName on = new ComponentName(pkg, pkg + ALIAS[w]);
            if (isOn(pm, on, w == 0) && !anyOtherOn(pm, pkg, w)) return;   // already showing
            pm.setComponentEnabledSetting(on, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            for (int i = 0; i < ALIAS.length; i++) if (i != w)
                pm.setComponentEnabledSetting(new ComponentName(pkg, pkg + ALIAS[i]), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } catch (Exception e) { /* keep the current icon */ }
    }

    private static boolean isOn(PackageManager pm, ComponentName cn, boolean byDefault) {
        int s = pm.getComponentEnabledSetting(cn);
        return s == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || (s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && byDefault);
    }

    private static boolean anyOtherOn(PackageManager pm, String pkg, int w) {
        for (int i = 0; i < ALIAS.length; i++) if (i != w && isOn(pm, new ComponentName(pkg, pkg + ALIAS[i]), i == 0)) return true;
        return false;
    }
}
