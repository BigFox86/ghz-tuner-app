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
                    JSObject m = moveDoc(DocumentsContract.buildDocumentUriUsingTree(tree, f[1]), f[2], Long.parseLong(f[3]), nameOf(tree), home, scan);
                    if (m != null) moved.put(m);
                }
                if (!scan.isEmpty()) MediaScannerConnection.scanFile(getContext(), scan.toArray(new String[0]), null, null);
                JSObject r = new JSObject(); r.put("moved", moved); r.put("looked", found.size());
                call.resolve(r);
            } catch (Exception e) {
                call.reject("Scan failed: " + e.getMessage());
            }
        }).start();
    }

    /**
     * v591: Android 11+ won't let any app be given the whole Download folder in the folder picker ("Can't use this folder"),
     * so Find and move opens the file picker at Download instead; the files the person picks are checked and ours moved in.
     */
    @PluginMethod
    public void pickFiles(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "application/zip", "application/x-zip-compressed", "application/x-zip", "application/json", "application/octet-stream", "text/plain" });
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Saf.initial("Download"));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try { startActivityForResult(call, i, "filesPicked"); }
        catch (Exception e) { call.reject("Couldn't open the file picker: " + e.getMessage()); }
    }

    @ActivityCallback
    private void filesPicked(PluginCall call, ActivityResult result) {
        if (call == null) return;
        Intent d = result.getData();
        List<Uri> uris = new ArrayList<>();
        if (result.getResultCode() == Activity.RESULT_OK && d != null) {
            if (d.getClipData() != null) for (int k = 0; k < d.getClipData().getItemCount(); k++) uris.add(d.getClipData().getItemAt(k).getUri());
            else if (d.getData() != null) uris.add(d.getData());
        }
        if (uris.isEmpty()) { JSObject r = new JSObject(); r.put("picked", 0); r.put("moved", new JSArray()); call.resolve(r); return; }
        new Thread(() -> {
            try {
                File home = Saf.home();
                JSArray moved = new JSArray();
                List<String> scan = new ArrayList<>();
                int skipped = 0;
                for (Uri u : uris) {
                    String name = null; long size = -1;
                    try (android.database.Cursor c = getContext().getContentResolver().query(u, new String[] { android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE }, null, null, null)) {
                        if (c != null && c.moveToFirst()) { name = c.getString(0); if (!c.isNull(1)) size = c.getLong(1); }
                    } catch (Exception e) { /* unnamed */ }
                    if (name == null) name = "Ghz Tuner file";
                    JSObject m = moveDoc(u, name, size, "Download", home, scan);
                    if (m != null) moved.put(m); else skipped++;
                }
                if (!scan.isEmpty()) MediaScannerConnection.scanFile(getContext(), scan.toArray(new String[0]), null, null);
                JSObject r = new JSObject(); r.put("picked", uris.size()); r.put("moved", moved); r.put("skipped", skipped);
                call.resolve(r);
            } catch (Exception e) {
                call.reject("Move failed: " + e.getMessage());
            }
        }).start();
    }

    /** Copies one of our files into its Documents/Ghz Tuner folder, checks the size, then deletes the original if allowed. Null = not ours / failed. */
    private JSObject moveDoc(Uri doc, String name, long want, String from, File home, List<String> scan) {
        String sub;
        try (ParcelFileDescriptor fd = getContext().getContentResolver().openFileDescriptor(doc, "r")) {
            sub = fd == null ? null : kindOf(new File("/proc/self/fd/" + fd.getFd()), name);
        } catch (Exception e) { sub = null; }
        if (sub == null) return null;
        // v685: a file picked from inside Documents/Ghz Tuner is already in place - use it as it is (no copy, nothing deleted)
        try (ParcelFileDescriptor fd = getContext().getContentResolver().openFileDescriptor(doc, "r")) {
            File real = fd == null ? null : new File("/proc/self/fd/" + fd.getFd()).getCanonicalFile();
            if (real != null && real.getPath().startsWith(home.getCanonicalPath() + File.separator) && real.isFile()) {
                String rel = real.getParentFile().getCanonicalPath().substring(home.getCanonicalPath().length() + 1);
                JSObject m = new JSObject(); m.put("name", real.getName()); m.put("from", "Ghz Tuner"); m.put("to", rel); m.put("src", doc.toString()); m.put("dst", real.getPath()); m.put("left", false); m.put("was", name); m.put("size", real.length()); m.put("same", true);
                return m;
            }
        } catch (Exception e) { /* copy it as before */ }
        File dir = new File(home, sub);
        if (!dir.isDirectory() && !dir.mkdirs()) return null;
        File to = freeName(dir, name);
        try (ParcelFileDescriptor fd = getContext().getContentResolver().openFileDescriptor(doc, "r");
             InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(fd); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[1 << 20]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Exception e) { to.delete(); return null; }
        if (want >= 0 && to.length() != want) { to.delete(); return null; }
        boolean gone = false;
        try { gone = DocumentsContract.deleteDocument(getContext().getContentResolver(), doc); } catch (Exception e) { /* the copy is used; the original stays */ }
        scan.add(to.getAbsolutePath());
        JSObject m = new JSObject(); m.put("name", to.getName()); m.put("from", from); m.put("to", sub); m.put("src", doc.toString()); m.put("dst", to.getAbsolutePath()); m.put("left", !gone); m.put("was", name); m.put("size", want);
        return m;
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
