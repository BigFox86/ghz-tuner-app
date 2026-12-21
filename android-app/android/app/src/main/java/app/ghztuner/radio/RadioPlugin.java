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
    static volatile boolean bgStart;
    static long holdOn;   // v583: set when a tap turned the radio on before the app had started

    /** Read by the page's first script (window.GhzLaunch.bg()), before anything is drawn. */
    public static class Launch {
        @JavascriptInterface public boolean bg() { return bgStart; }   // v604: read live (a rebuilt app learns it in onNewIntent)
    }
    /** v604: the page has asked for its launch action, so it listens for 'action' events from now on. */
    static volatile boolean pageAsked;
    private boolean asked;

    @Override
    public void load() {
        instance = this;
        pageAsked = false;
        try { getBridge().getWebView().addJavascriptInterface(new Launch(), "GhzLaunch"); } catch (Exception e) { /* page starts normally */ }
        RadioWidget.updateAll(getContext());
    }

    @Override
    protected void handleOnDestroy() {
        if (instance == this) instance = null;
        MotionFeed.stop();
        RadioWidget.updateAll(getContext());
    }

    static boolean alive() {
        return instance != null && instance.getBridge() != null && instance.getActivity() != null
            && !instance.getActivity().isFinishing() && !instance.getActivity().isDestroyed();   // v604: a closed app isn't alive
    }

    static void fire(String a) {
        RadioPlugin p = instance;
        if (p == null || !pageAsked) { pending = a; return; }   // v604: the page isn't listening yet - it picks this up at boot
        JSObject o = new JSObject();
        o.put("a", a);
        p.notifyListeners("action", o);
    }

    /** For helpers outside the plugin (notifyListeners is protected). */
    static void emit(String event, JSObject o) {
        RadioPlugin p = instance;
        if (p != null) p.notifyListeners(event, o);
    }

    @PluginMethod
    public void update(PluginCall call) {
        JSONObject j = call.getData();
        // v583 (Mike): a widget's power tap started the app - the page reports "off" while it boots, before it
        // has turned on; don't let that stop the media service (Android won't let it start again from the background)
        if (holdOn != 0 && !j.optBoolean("power")) {
            if (System.currentTimeMillis() - holdOn < 20000) { call.resolve(); return; }
            holdOn = 0;
        }
        if (j.optBoolean("power")) holdOn = 0;
        else StaticPlayer.stop();
        RadioState.save(getContext(), j);
        if (j.optBoolean("power") && !asked && Build.VERSION.SDK_INT >= 33
            && ContextCompat.checkSelfPermission(getContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            asked = true;   // once per start: the radio controls live in a notification
            getActivity().runOnUiThread(() -> ActivityCompat.requestPermissions(getActivity(), new String[] { Manifest.permission.POST_NOTIFICATIONS }, 4713));
        }
        RadioService.refresh(getContext());
        call.resolve();
    }

    /** v596: the menu theme, so the launcher icon can follow it (switched when the app leaves the screen). */
    @PluginMethod
    public void icon(PluginCall call) {
        IconSwitch.want(getContext(), call.getString("theme", "iii"), call.getBoolean("holidays", false),
            call.getString("ranges", ""), call.getString("tryId", ""), call.getString("tryDay", ""));   // v608 seasonal icons
        call.resolve();
    }

    /** v622: which icon is on now and which one shows once the app is left (Holiday days shows it). */
    @PluginMethod
    public void iconState(PluginCall call) {
        JSObject o = new JSObject();
        String t = IconSwitch.target(getContext());
        o.put("target", t == null ? "" : t);
        o.put("current", IconSwitch.current(getContext()));
        o.put("info", IconSwitch.info(getContext()));
        call.resolve(o);
    }

    /** v595: the page asks for motion readings while it is in the background with movement static on. */
    @PluginMethod
    public void motion(PluginCall call) {
        if (call.getBoolean("on", false)) MotionFeed.start(getContext()); else MotionFeed.stop();
        call.resolve();
    }

    /** v585: the radio is playing - the start-up static (StaticPlayer) fades out. */
    @PluginMethod
    public void staticStop(PluginCall call) {
        StaticPlayer.stop();
        call.resolve();
    }

    /** A widget or notification tap that opened the app ("on", "left", ...), once. */
    @PluginMethod
    public void launchAction(PluginCall call) {
        JSObject r = new JSObject();
        r.put("a", pending);
        pending = null;
        pageAsked = true;
        call.resolve(r);
    }
}
