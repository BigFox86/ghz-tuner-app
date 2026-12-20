package app.ghztuner.radio;

import android.app.Activity;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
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
 * Finds Ghz Tuner share and backup files where Quick Share and downloads leave them and moves them into
 * Documents/Ghz Tuner: Sync & Share/Stations, Lineups, Broadcasts, or Backups.
 * v590 (Mike): no "All files access" any more - the person picks the folder to look in once (usually Download)
 * in Android's own folder picker; the app keeps that access and looks only there.
 */
@CapacitorPlugin(name = "Tidy")
public class TidyPlugin extends Plugin {

    @PluginMethod
    public void has(PluginCall call) {
        JSObject r = new JSObject();
        r.put("granted", !Saf.searchTrees(getContext()).isEmpty());
        call.resolve(r);
    }

    /** Opens the folder picker at Download; the folder picked is remembered and searched from then on. */
    @PluginMethod
    public void request(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Saf.initial("Download"));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(call, i, "picked"); }
        catch (Exception e) { call.reject("Couldn't open the folder picker: " + e.getMessage()); }
    }

    @ActivityCallback
    private void picked(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSObject r = new JSObject();
        Intent d = result.getData();
        if (result.getResultCode() == Activity.RESULT_OK && d != null && d.getData() != null) {
            Uri tree = d.getData();
            try { getContext().getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); }
            catch (Exception e) { try { getContext().getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception e2) { /* this session only */ } }
            Saf.addSearch(getContext(), tree);
            r.put("granted", true);
            r.put("folder", nameOf(tree));
        } else r.put("granted", false);
        call.resolve(r);
    }

    private static String nameOf(Uri tree) {
        try { String id = DocumentsContract.getTreeDocumentId(tree); int c = id.indexOf(':'); return c >= 0 ? id.substring(c + 1) : id; } catch (Exception e) { return ""; }
    }

    @PluginMethod
    public void scan(PluginCall call) {
        List<Uri> trees = Saf.searchTrees(getContext());
        if (trees.isEmpty()) { call.reject("not allowed"); return; }
        new Thread(() -> {
            try {
                File home = Saf.home();
                List<String[]> found = new ArrayList<>();   // {tree index, document id, name, size}
                for (int t = 0; t < trees.size(); t++) walk(trees.get(t), t, DocumentsContract.getTreeDocumentId(trees.get(t)), found, 0);
                JSArray moved = new JSArray();
                List<String> scan = new ArrayList<>();
                for (String[] f : found) {
                    Uri tree = trees.get(Integer.parseInt(f[0]));
                    Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, f[1]);
                    String sub;
                    try (ParcelFileDescriptor fd = getContext().getContentResolver().openFileDescriptor(doc, "r")) {
                        sub = fd == null ? null : kindOf(new File("/proc/self/fd/" + fd.getFd()), f[2]);
                    } catch (Exception e) { sub = null; }
                    if (sub == null) continue;
                    File dir = new File(home, sub);
                    if (!dir.isDirectory() && !dir.mkdirs()) continue;
                    File to = freeName(dir, f[2]);
                    long want = Long.parseLong(f[3]);
                    try (ParcelFileDescriptor fd = getContext().getContentResolver().openFileDescriptor(doc, "r");
                         InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(fd); OutputStream out = new FileOutputStream(to)) {
                        byte[] buf = new byte[1 << 20]; int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    } catch (Exception e) { to.delete(); continue; }
                    if (want >= 0 && to.length() != want) { to.delete(); continue; }
                    boolean gone = false;
                    try { gone = DocumentsContract.deleteDocument(getContext().getContentResolver(), doc); } catch (Exception e) { /* the copy is used; the original stays */ }
                    scan.add(to.getAbsolutePath());
                    JSObject m = new JSObject(); m.put("name", to.getName()); m.put("from", nameOf(tree)); m.put("to", sub); m.put("src", doc.toString()); m.put("dst", to.getAbsolutePath()); m.put("left", !gone); m.put("was", f[2]); m.put("size", want); moved.put(m);
                }
                if (!scan.isEmpty()) MediaScannerConnection.scanFile(getContext(), scan.toArray(new String[0]), null, null);
                JSObject r = new JSObject(); r.put("moved", moved); r.put("looked", found.size());
                call.resolve(r);
            } catch (Exception e) {
                call.reject("Scan failed: " + e.getMessage());
            }
        }).start();
    }

    private void walk(Uri tree, int t, String docId, List<String[]> out, int depth) {
        if (depth > 6 || out.size() > 2000) return;
        for (String[] k : Saf.children(getContext(), tree, docId)) {
            String n = k[1] == null ? "" : k[1];
            if (n.startsWith(".")) continue;
            if (DocumentsContract.Document.MIME_TYPE_DIR.equals(k[2])) {
                if (n.equals("Android") || k[0].endsWith("Documents/Ghz Tuner")) continue;   // other apps' data / already in place
                walk(tree, t, k[0], out, depth + 1);
            } else {
                String l = n.toLowerCase();
                long size = Long.parseLong(k[3]);
                if (l.endsWith(".zip") || (l.endsWith(".json") && size < 50L * 1024 * 1024)) out.add(new String[] { String.valueOf(t), k[0], n, k[3] });
            }
        }
    }

    /** Which Ghz Tuner folder a file belongs in, or null if it isn't one of ours. */
    static String kindOf(File f) { return kindOf(f, f.getName()); }

    static String kindOf(File f, String name) {
        try {
            if (name.toLowerCase().endsWith(".json")) {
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

    static String readAll(InputStream in) throws Exception {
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
