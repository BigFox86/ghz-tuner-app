package app.ghztuner.radio;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/**
 * v609 (Mike): crash reports. A native crash (an uncaught Java error, or the web view's page process dying) can't be
 * caught by the page, so it is written here to a file in the app's private folder. At the next start the page takes
 * the reports (Crash.take) and keeps them with its own in Basic options > Crash reports. Nothing is sent anywhere.
 */
@CapacitorPlugin(name = "Crash")
public class CrashPlugin extends Plugin {

    private static final String FILE = "crash-reports.txt";
    private static final int MAX_BYTES = 64 * 1024;
    private static boolean installed;
    private static Context app;

    /** Called from MainActivity and RadioService: either can be the first thing that runs in the process. */
    static synchronized void install(Context c) {
        if (installed || c == null) return;
        installed = true;
        app = c.getApplicationContext();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                String st = sw.toString();
                if (st.length() > 6000) st = st.substring(0, 6000);
                write("native", String.valueOf(e), st, "thread " + t.getName());
            } catch (Throwable ignored) { /* never get in the way of the crash itself */ }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    /** One report per line (JSON), kept small; the page reads and empties the file. */
    static synchronized void write(String kind, String msg, String stack, String where) {
        if (app == null) return;
        try {
            File f = new File(app.getFilesDir(), FILE);
            if (f.length() > MAX_BYTES) return;
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("kind", kind);
            o.put("msg", msg);
            o.put("stack", stack == null ? "" : stack);
            o.put("where", where == null ? "" : where);
            o.put("os", "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), " + Build.MANUFACTURER + " " + Build.MODEL);
            try (FileOutputStream out = new FileOutputStream(f, true)) {
                out.write((o.toString() + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) { }
    }

    @Override
    public void load() { install(getContext()); }

    /** Returns the saved native reports and deletes the file. */
    @PluginMethod
    public void take(PluginCall call) {
        JSArray list = new JSArray();
        synchronized (CrashPlugin.class) {
            File f = new File(getContext().getFilesDir(), FILE);
            if (f.exists()) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        line = line.trim();
                        if (!line.isEmpty()) { try { list.put(new JSObject(line)); } catch (Exception ignored) { } }
                    }
                } catch (Exception ignored) { }
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        JSObject res = new JSObject();
        res.put("reports", list);
        call.resolve(res);
    }

    /** Opens the phone's share sheet with the reports as text; the user picks the app and who it goes to. */
    @PluginMethod
    public void share(PluginCall call) {
        String text = call.getString("text", "");
        String title = call.getString("title", "Ghz Tuner crash reports");
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, title);
            send.putExtra(Intent.EXTRA_TEXT, text);
            Intent chooser = Intent.createChooser(send, title);
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(chooser);
            call.resolve();
        } catch (Exception e) {
            call.reject("Couldn't open the share sheet", e);
        }
    }
}
