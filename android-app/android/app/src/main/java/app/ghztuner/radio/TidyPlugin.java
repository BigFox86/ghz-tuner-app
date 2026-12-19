package app.ghztuner.radio;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.json.JSONObject;

/**
 * Finds Ghz Tuner share and backup files anywhere on the phone (Quick Share drops them in Downloads)
 * and moves them into Documents/Ghz Tuner: Sync & Share/Stations, Lineups, Broadcasts, or Backups.
 * Needs Android's "All files access", which the person turns on once.
 */
@CapacitorPlugin(name = "Tidy")
public class TidyPlugin extends Plugin {

    private boolean granted() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return ContextCompat.checkSelfPermission(getContext(), Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    @PluginMethod
    public void has(PluginCall call) {
        JSObject r = new JSObject();
        r.put("granted", granted());
        call.resolve(r);
    }

    @PluginMethod
    public void request(PluginCall call) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getContext().getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { getContext().startActivity(i); }
                catch (Exception e) { Intent j = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION); j.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); getContext().startActivity(j); }
            } else {
                ActivityCompat.requestPermissions(getActivity(), new String[] { Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE }, 4711);
            }
            call.resolve();
        } catch (Exception e) {
            call.reject("Couldn't open the setting: " + e.getMessage());
        }
    }

    @PluginMethod
    public void scan(PluginCall call) {
        if (!granted()) { call.reject("not allowed"); return; }
        new Thread(() -> {
            try {
                File root = Environment.getExternalStorageDirectory();
                File home = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Ghz Tuner");
                List<File> found = new ArrayList<>();
                walk(root, home, found, 0);
                JSArray moved = new JSArray();
                List<String> scan = new ArrayList<>();
                for (File f : found) {
                    String sub = kindOf(f);
                    if (sub == null) continue;
                    File dir = new File(home, sub);
                    if (!dir.isDirectory() && !dir.mkdirs()) continue;
                    File to = freeName(dir, f.getName());
                    if (!f.renameTo(to)) { copy(f, to); if (to.length() == f.length()) f.delete(); else { to.delete(); continue; } }
                    scan.add(f.getAbsolutePath()); scan.add(to.getAbsolutePath());
                    JSObject m = new JSObject(); m.put("name", to.getName()); m.put("from", f.getParent()); m.put("to", sub); m.put("src", f.getAbsolutePath()); m.put("dst", to.getAbsolutePath()); moved.put(m);
                }
                if (!scan.isEmpty()) MediaScannerConnection.scanFile(getContext(), scan.toArray(new String[0]), null, null);
                JSObject r = new JSObject(); r.put("moved", moved); r.put("looked", found.size());
                call.resolve(r);
            } catch (Exception e) {
                call.reject("Scan failed: " + e.getMessage());
            }
        }).start();
    }

    private void walk(File dir, File home, List<File> out, int depth) {
        if (depth > 9 || out.size() > 5000) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth == 0 && n.equals("Android")) continue;   // other apps' private data
                if (f.getAbsolutePath().equals(home.getAbsolutePath())) continue;   // already in place
                walk(f, home, out, depth + 1);
            } else {
                String l = n.toLowerCase();
                if (l.endsWith(".zip") || (l.endsWith(".json") && f.length() < 50L * 1024 * 1024)) out.add(f);
            }
        }
    }

    /** Which Ghz Tuner folder a file belongs in, or null if it isn't one of ours. */
    static String kindOf(File f) {
        try {
            if (f.getName().toLowerCase().endsWith(".json")) {
                JSONObject j = new JSONObject(readAll(new FileInputStream(f)));
                return "ghz-tuner".equals(j.optString("app")) && "backup".equals(j.optString("kind")) ? "Backups" : null;
            }
            try (ZipFile z = new ZipFile(f)) {
                if (z.getEntry("ghz-backup.json") != null) return "Backups";
                ZipEntry e = z.getEntry("ghz-share.json");
                if (e == null) return null;
                JSONObject j = new JSONObject(readAll(z.getInputStream(e)));
                if (!"ghz-tuner".equals(j.optString("app"))) return null;
                String kind = j.optString("kind");
                if ("lineup".equals(kind)) return "Sync & Share/Lineups";
                if ("station".equals(kind)) return j.optBoolean("sync") ? "Sync & Share/Broadcasts" : "Sync & Share/Stations";
                return null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static String readAll(InputStream in) throws Exception {
        try (InputStream s = in) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[65536]; int n;
            while ((n = s.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static File freeName(File dir, String name) {
        File t = new File(dir, name);
        if (!t.exists()) return t;
        int d = name.lastIndexOf('.');
        String base = d > 0 ? name.substring(0, d) : name, ext = d > 0 ? name.substring(d) : "";
        for (int i = 2; ; i++) { t = new File(dir, base + " (" + i + ")" + ext); if (!t.exists()) return t; }
    }

    static void copy(File a, File b) throws Exception {
        try (InputStream in = new FileInputStream(a); OutputStream out = new FileOutputStream(b)) {
            byte[] buf = new byte[1 << 20]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }
}
