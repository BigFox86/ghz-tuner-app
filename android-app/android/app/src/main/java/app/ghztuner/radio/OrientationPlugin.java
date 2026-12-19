package app.ghztuner.radio;

import android.content.pm.ActivityInfo;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * The rotate button: a WebView can't lock the screen itself (screen.orientation.lock only works in a
 * full-screen browser tab), so the app asks for the turn here. Same names as the web's orientation types.
 */
@CapacitorPlugin(name = "ScreenOrientation")
public class OrientationPlugin extends Plugin {

    @PluginMethod
    public void lock(PluginCall call) {
        String o = call.getString("orientation", "portrait-primary");
        int want;
        switch (o) {
            case "landscape-primary": want = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE; break;
            case "landscape-secondary": want = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE; break;
            case "portrait-secondary": want = ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT; break;
            case "landscape": want = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE; break;
            case "portrait": want = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT; break;
            default: want = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        }
        final int w = want;
        getActivity().runOnUiThread(() -> {
            try { getActivity().setRequestedOrientation(w); call.resolve(); }
            catch (Exception e) { call.reject("Couldn't turn the screen: " + e.getMessage()); }
        });
    }

    @PluginMethod
    public void unlock(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            getActivity().setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            call.resolve();
        });
    }
}
