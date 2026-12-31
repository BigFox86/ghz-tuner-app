package app.ghztuner.radio;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

/**
 * v698 (Mike): Visualizer sound. start({mode: 'mic' | 'other'}) asks for the microphone permission (and, for other
 * apps' sound, Android's screen-sharing consent), then sends 'pcm' events {d: base64 16-bit samples, ch, r} until
 * stop(). 'ended' fires if Android or the person stops it from outside the app.
 */
@CapacitorPlugin(name = "VisAudio", permissions = { @Permission(alias = "mic", strings = { Manifest.permission.RECORD_AUDIO }) })
public class VisAudioPlugin extends Plugin {

    private static VisAudioPlugin inst;

    @Override
    public void load() { inst = this; }

    static void emit(String ev, JSObject o) {
        VisAudioPlugin p = inst;
        if (p != null) p.notifyListeners(ev, o);
    }

    @PluginMethod
    public void info(PluginCall call) {
        JSObject r = new JSObject();
        r.put("mic", true);
        r.put("other", Build.VERSION.SDK_INT >= 29);
        r.put("running", VisCapture.mode());
        call.resolve(r);
    }

    @PluginMethod
    public void start(PluginCall call) {
        if (getPermissionState("mic") != PermissionState.GRANTED) { requestPermissionForAlias("mic", call, "micAsked"); return; }
        go(call);
    }

    @PermissionCallback
    private void micAsked(PluginCall call) {
        if (getPermissionState("mic") == PermissionState.GRANTED) go(call);
        else call.reject("The microphone permission was turned down", "denied");
    }

    private void go(PluginCall call) {
        String mode = call.getString("mode", "mic");
        VisCapture.stop();
        VisCaptureService.end(getContext());
        if ("other".equals(mode)) {
            if (Build.VERSION.SDK_INT < 29) { call.reject("Listening to other apps needs Android 10 or newer"); return; }
            MediaProjectionManager m = (MediaProjectionManager) getContext().getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (m == null) { call.reject("This phone can't share its sound"); return; }
            try { startActivityForResult(call, m.createScreenCaptureIntent(), "consented"); }
            catch (Exception e) { call.reject("This phone can't share its sound: " + e.getMessage()); }
            return;
        }
        String err = VisCapture.startMic(getContext());
        if (err == null) call.resolve(); else call.reject(err);
    }

    @ActivityCallback
    private void consented(PluginCall call, ActivityResult res) {
        if (call == null) return;
        if (res.getResultCode() != Activity.RESULT_OK || res.getData() == null) { call.reject("Sharing the phone's sound was turned down", "denied"); return; }
        VisCaptureService.begin(getContext(), res.getResultCode(), res.getData(), call);
    }

    @PluginMethod
    public void stop(PluginCall call) {
        VisCapture.stop();
        VisCaptureService.end(getContext());
        call.resolve();
    }
}
