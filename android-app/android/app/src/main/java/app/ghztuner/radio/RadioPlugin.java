package app.ghztuner.radio;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.webkit.JavascriptInterface;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONObject;

/** The app tells the notification and widgets what the radio is doing; their buttons come back as 'action' events. */
@CapacitorPlugin(name = "Radio")
public class RadioPlugin extends Plugin {

    static RadioPlugin instance;
    static String pending;
    /** True when a widget started the app in the background: the page then skips its startup sequence and splash. */
    static boolean bgStart;

    /** Read by the page's first script (window.GhzLaunch.bg()), before anything is drawn. */
    public static class Launch {
        private final boolean bg;
        Launch(boolean bg) { this.bg = bg; }
        @JavascriptInterface public boolean bg() { return bg; }
    }
    private boolean asked;

    @Override
    public void load() {
        instance = this;
        try { getBridge().getWebView().addJavascriptInterface(new Launch(bgStart), "GhzLaunch"); } catch (Exception e) { /* page starts normally */ }
        RadioWidget.updateAll(getContext());
    }

    @Override
    protected void handleOnDestroy() {
        if (instance == this) instance = null;
        RadioWidget.updateAll(getContext());
    }

    static boolean alive() { return instance != null && instance.getBridge() != null && instance.getActivity() != null && !instance.getActivity().isFinishing(); }

    static void fire(String a) {
        RadioPlugin p = instance;
        if (p == null) { pending = a; return; }
        JSObject o = new JSObject();
        o.put("a", a);
        p.notifyListeners("action", o);
    }

    @PluginMethod
    public void update(PluginCall call) {
        JSONObject j = call.getData();
        RadioState.save(getContext(), j);
        if (j.optBoolean("power") && !asked && Build.VERSION.SDK_INT >= 33
            && ContextCompat.checkSelfPermission(getContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            asked = true;   // once per start: the radio controls live in a notification
            getActivity().runOnUiThread(() -> ActivityCompat.requestPermissions(getActivity(), new String[] { Manifest.permission.POST_NOTIFICATIONS }, 4713));
        }
        RadioService.refresh(getContext());
        call.resolve();
    }

    /** A widget or notification tap that opened the app ("on", "left", ...), once. */
    @PluginMethod
    public void launchAction(PluginCall call) {
        JSObject r = new JSObject();
        r.put("a", pending);
        pending = null;
        call.resolve(r);
    }
}
