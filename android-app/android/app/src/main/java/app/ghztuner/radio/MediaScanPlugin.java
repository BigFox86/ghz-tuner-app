package app.ghztuner.radio;

import android.media.MediaScannerConnection;
import android.net.Uri;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** Tells Android about a file the app just wrote to Documents, so the Files app shows it straight away. */
@CapacitorPlugin(name = "MediaScan")
public class MediaScanPlugin extends Plugin {

    @PluginMethod
    public void scan(PluginCall call) {
        String path = call.getString("path");
        if (path == null || path.isEmpty()) {
            call.reject("No path given");
            return;
        }
        if (path.startsWith("file:")) path = Uri.parse(path).getPath();
        MediaScannerConnection.scanFile(getContext(), new String[] { path }, null, null);
        call.resolve();
    }
}
