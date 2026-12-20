package app.ghztuner.radio;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

/** The radio's last known state, as the app reported it. Kept so the notification and widgets can be drawn while the app is closed. */
public class RadioState {

    public boolean power;
    public String band = "fm", freqTxt = "", unit = "MHz", name = "", track = "";
    public double freq = 98, min = 87.5, max = 108.5;
    public double[] marks = new double[0], dots = new double[0];

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("ghz_radio", Context.MODE_PRIVATE); }

    public static RadioState load(Context c) {
        RadioState s = new RadioState();
        try { s.read(new JSONObject(prefs(c).getString("state", "{}"))); } catch (Exception e) { /* defaults */ }
        return s;
    }

    public static void save(Context c, JSONObject j) { prefs(c).edit().putString("state", j.toString()).apply(); }

    public static void setPower(Context c, boolean on) {
        try { JSONObject j = new JSONObject(prefs(c).getString("state", "{}")); j.put("power", on); save(c, j); } catch (Exception e) { /* keep */ }
    }

    void read(JSONObject j) {
        power = j.optBoolean("power", false);
        band = j.optString("band", "fm");
        freqTxt = j.optString("freqTxt", "");
        unit = j.optString("unit", "am".equals(band) ? "kHz" : "MHz");
        name = j.optString("name", "");
        track = j.optString("track", "");
        freq = j.optDouble("freq", 98);
        min = j.optDouble("min", 87.5);
        max = j.optDouble("max", 108.5);
        marks = arr(j.optJSONArray("marks"));
        dots = arr(j.optJSONArray("dots"));
    }

    private static double[] arr(JSONArray a) {
        if (a == null) return new double[0];
        double[] d = new double[a.length()];
        for (int i = 0; i < d.length; i++) d[i] = a.optDouble(i, 0);
        return d;
    }

    String freqLine() { return freqTxt.isEmpty() ? "" : freqTxt + " " + unit; }

    String nameLine() {
        if (!power) return name.isEmpty() ? "Radio off" : name + " · off";
        return name.isEmpty() ? "Between stations" : name;
    }
}
