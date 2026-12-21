package app.ghztuner.radio;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import org.json.JSONArray;

/**
 * Tracks and share files stay where they are on the phone: pick() hands back where each picked file
 * lives (a real path when the app can read it there, otherwise a lasting content:// permission),
 * adopt() puts a received zip into Documents/Ghz Tuner/Sync & Share (or Backups) so it is kept with
 * the rest, and exists() tells which remembered files are gone.
 */
@CapacitorPlugin(name = "GhzFiles")
public class GhzFilesPlugin extends Plugin {

    static File home() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Ghz Tuner");
    }

    @PluginMethod
    public void pick(PluginCall call) {
        JSArray mimes = call.getArray("mimes");
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            if (mimes != null && mimes.length() > 0) {
                String[] m = new String[mimes.length()];
                for (int k = 0; k < m.length; k++) m[k] = mimes.getString(k);
                if (m.length == 1) i.setType(m[0]); else i.putExtra(Intent.EXTRA_MIME_TYPES, m);
            }
        } catch (Exception e) { /* any type */ }
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, call.getBoolean("multiple", false));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(call, i, "picked");
    }

    @ActivityCallback
    private void picked(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSArray out = new JSArray();
        Intent data = result.getData();
        if (result.getResultCode() == Activity.RESULT_OK && data != null) {
            java.util.List<Uri> uris = new java.util.ArrayList<>();
            if (data.getClipData() != null) for (int k = 0; k < data.getClipData().getItemCount(); k++) uris.add(data.getClipData().getItemAt(k).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            for (Uri u : uris) { JSObject o = describe(u); if (o != null) out.put(o); }
        }
        JSObject r = new JSObject();
        r.put("files", out);
        call.resolve(r);
    }

    private JSObject describe(Uri u) {
        Context ctx = getContext();
        ContentResolver cr = ctx.getContentResolver();
        String name = null; long size = -1;
        try (Cursor c = cr.query(u, new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE }, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                if (!c.isNull(0)) name = c.getString(0);
                if (!c.isNull(1)) size = c.getLong(1);
            }
        } catch (Exception e) { /* keep going */ }
        String type = cr.getType(u);
        String path = pathOf(u);
        String src;
        String alt = null;
        try { cr.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); alt = u.toString(); }   // v590: write too, so a received zip can be moved
        catch (Exception e) { try { cr.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); alt = u.toString(); } catch (Exception e2) { /* this session only */ } }
        if (path != null && new File(path).canRead()) {
            src = path;
            File f = new File(path);
            if (name == null) name = f.getName();
            size = f.length();
        } else {
            src = u.toString(); alt = null;
            if (size < 0) { try (ParcelFileDescriptor fd = cr.openFileDescriptor(u, "r")) { if (fd != null) size = fd.getStatSize(); } catch (Exception e) { /* unknown */ } }
        }
        if (name == null) name = "Track";
        if (type == null || type.equals("application/octet-stream")) {
            int d = name.lastIndexOf('.');
            String t = d > 0 ? MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(d + 1).toLowerCase()) : null;
            if (t != null) type = t;
        }
        JSObject o = new JSObject();
        o.put("u", src); if (alt != null) o.put("c", alt); o.put("name", name); o.put("size", size); o.put("type", type == null ? "" : type);
        return o;
    }

    /** The real path behind a picker uri, when there is one. */
    private String pathOf(Uri u) {
        try {
            if ("file".equals(u.getScheme())) return u.getPath();
            if (!DocumentsContract.isDocumentUri(getContext(), u)) return null;
            String id = DocumentsContract.getDocumentId(u), auth = u.getAuthority();
            if ("com.android.externalstorage.documents".equals(auth)) {
                int c = id.indexOf(':'); if (c < 0) return null;
                String vol = id.substring(0, c), rest = id.substring(c + 1);
                if ("primary".equalsIgnoreCase(vol)) return new File(Environment.getExternalStorageDirectory(), rest).getAbsolutePath();
                return "/storage/" + vol + "/" + rest;
            }
            if ("com.android.providers.downloads.documents".equals(auth)) {
                if (id.startsWith("raw:")) return id.substring(4);
                if (id.startsWith("msf:")) return dataOf(ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), Long.parseLong(id.substring(4))));
                return null;
            }
            if ("com.android.providers.media.documents".equals(auth)) {
                String[] p = id.split(":");
                if (p.length < 2) return null;
                Uri base = "audio".equals(p[0]) ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI : MediaStore.Files.getContentUri("external");
                return dataOf(ContentUris.withAppendedId(base, Long.parseLong(p[1])));
            }
        } catch (Exception e) { /* fall back to the uri */ }
        return null;
    }

    @SuppressWarnings("deprecation")
    private String dataOf(Uri u) {
        try (Cursor c = getContext().getContentResolver().query(u, new String[] { MediaStore.MediaColumns.DATA }, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (Exception e) { /* none */ }
        return null;
    }

    /* ---- v590 (Mike): Documents/Ghz Tuner through a folder the person allows once (no All files access) ---- */

    /** needed: the folder is there but this install can't read what an earlier install left in it. */
    @PluginMethod
    public void homeState(PluginCall call) {
        JSObject r = new JSObject();
        boolean g = Saf.homeTree(getContext()) != null;
        r.put("granted", g);
        r.put("needed", !g && Saf.home().isDirectory());
        call.resolve(r);
    }

    @PluginMethod
    public void grantHome(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Saf.initial("Documents/Ghz Tuner"));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(call, i, "homePicked"); }
        catch (Exception e) { call.reject("Couldn't open the folder picker: " + e.getMessage()); }
    }

    @ActivityCallback
    private void homePicked(PluginCall call, ActivityResult result) {
        if (call == null) return;
        JSObject r = new JSObject();
        Intent d = result.getData();
        boolean ok = false;
        if (result.getResultCode() == Activity.RESULT_OK && d != null && d.getData() != null) {
            Uri tree = d.getData();
            String id = "";
            try { id = DocumentsContract.getTreeDocumentId(tree); } catch (Exception e) { /* not a tree */ }
            if (id.endsWith("Documents/Ghz Tuner") || id.endsWith(":Documents")) {
                try { getContext().getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); }
                catch (Exception e) { try { getContext().getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception e2) { /* session */ } }
                Saf.prefs(getContext()).edit().putString("homeTree", tree.toString()).apply();
                ok = true;
            } else r.put("wrong", id);
        }
        r.put("granted", ok);
        call.resolve(r);
    }

    /** Text of a file in Documents/Ghz Tuner (path inside it), whoever made it. */
    @PluginMethod
    public void readHome(PluginCall call) {
        String path = call.getString("path", "");
        new Thread(() -> {
            try {
                File f = new File(Saf.home(), path);
                String text;
                try { text = TidyPlugin.readAll(new java.io.FileInputStream(f)); }
                catch (Exception e) {
                    if (Saf.homeTree(getContext()) == null) { call.reject("folder", "folder"); return; }
                    text = TidyPlugin.readAll(new ParcelFileDescriptor.AutoCloseInputStream(Saf.openHome(getContext(), path, "r")));
                }
                JSObject r = new JSObject(); r.put("data", text); call.resolve(r);
            } catch (Exception e) { call.reject("missing: " + e.getMessage()); }
        }).start();
    }

    /** Replace a file in Documents/Ghz Tuner that an earlier install made (base64 data), through the folder grant. */
    @PluginMethod
    public void writeHome(PluginCall call) {
        String path = call.getString("path", ""), data = call.getString("data", "");
        new Thread(() -> {
            try {
                Uri doc = Saf.homeDoc(getContext(), path);
                if (doc == null) { call.reject("folder", "folder"); return; }
                byte[] bytes = android.util.Base64.decode(data, android.util.Base64.DEFAULT);
                try (ParcelFileDescriptor fd = getContext().getContentResolver().openFileDescriptor(doc, "wt");
                     OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(fd)) { out.write(bytes); }
                call.resolve();
            } catch (Exception e) { call.reject("Couldn't save: " + e.getMessage()); }
        }).start();
    }

    /** Ask once for permission to read music files where they are (Android 13+: music; older: storage). */
    @PluginMethod
    public void ensureRead(PluginCall call) {
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : android.Manifest.permission.READ_EXTERNAL_STORAGE;
        boolean has = androidx.core.content.ContextCompat.checkSelfPermission(getContext(), perm) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (!has) androidx.core.app.ActivityCompat.requestPermissions(getActivity(), new String[] { perm }, 4712);
        JSObject r = new JSObject();
        r.put("granted", has);
        call.resolve(r);
    }

    /** Keep a received share or backup zip in Documents/Ghz Tuner (moved there when it can be, otherwise copied). */
    @PluginMethod
    public void adopt(PluginCall call) {
        String src = call.getString("u");
        if (src == null) { call.reject("no file"); return; }
        new Thread(() -> {
            try {
                File home = home();
                String homeP = home.getCanonicalPath() + File.separator;
                boolean isPath = !src.startsWith("content:");
                File f = isPath ? new File(src.startsWith("file:") ? Uri.parse(src).getPath() : src) : null;
                if (f != null && f.getCanonicalPath().startsWith(homeP)) { call.resolve(same(src, f.length())); return; }
                File tmp = null;
                String name = call.getString("name", f != null ? f.getName() : "Ghz Tuner share.zip");
                String sub;
                if (f != null && f.canRead()) sub = TidyPlugin.kindOf(f);
                else {   // read it once into the folder, then sort it
                    File dir = new File(home, "Sync & Share");
                    if (!dir.isDirectory() && !dir.mkdirs()) { call.resolve(same(src, -1)); return; }
                    tmp = TidyPlugin.freeName(dir, name);
                    try (ParcelFileDescriptor fd = GhzWebViewClient.open(getContext(), src);
                         InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(fd); OutputStream out = new FileOutputStream(tmp)) {
                        byte[] buf = new byte[1 << 20]; int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    sub = TidyPlugin.kindOf(tmp);
                }
                if (sub == null) {
                    if (tmp != null) tmp.delete();
                    call.resolve(same(src, f != null ? f.length() : -1)); return;
                }
                File dir = new File(home, sub);
                if (!dir.isDirectory() && !dir.mkdirs()) { call.resolve(same(src, -1)); return; }
                File to = TidyPlugin.freeName(dir, (f != null ? f : tmp).getName());
                File from = f != null && f.canRead() ? f : tmp;
                if (!from.renameTo(to)) {
                    TidyPlugin.copy(from, to);
                    if (to.length() != from.length()) { to.delete(); call.resolve(same(src, from.length())); return; }
                    from.delete();   // if the phone won't let us, the original stays and the copy is used
                }
                // v590: picked through the file picker (no All files access): take the original away too, when Android allows it
                if (!isPath) { try { DocumentsContract.deleteDocument(getContext().getContentResolver(), Uri.parse(src)); } catch (Exception e) { /* it stays */ } }
                MediaScannerConnection.scanFile(getContext(), new String[] { to.getAbsolutePath(), from.getAbsolutePath() }, null, null);
                JSObject r = new JSObject();
                r.put("u", to.getAbsolutePath()); r.put("size", to.length()); r.put("name", to.getName()); r.put("to", sub); r.put("moved", true);
                call.resolve(r);
            } catch (Exception e) {
                call.resolve(same(src, -1));
            }
        }).start();
    }

    private static JSObject same(String src, long size) {
        JSObject r = new JSObject();
        r.put("u", src); r.put("size", size); r.put("moved", false);
        return r;
    }

    /** Which of these remembered files can no longer be opened. */
    @PluginMethod
    public void exists(PluginCall call) {
        JSArray list = call.getArray("list");
        new Thread(() -> {
            JSArray gone = new JSArray();
            try {
                JSONArray a = list == null ? new JSONArray() : list;
                for (int k = 0; k < a.length(); k++) {
                    String s = a.getString(k);
                    boolean ok;
                    if (s.startsWith("content:")) {
                        try (ParcelFileDescriptor fd = getContext().getContentResolver().openFileDescriptor(Uri.parse(s), "r")) { ok = fd != null; }
                        catch (Exception e) { ok = false; }
                    } else {
                        String p = s.startsWith("file:") ? Uri.parse(s).getPath() : s;
                        ok = new File(p).isFile();
                        if (!ok) { try (ParcelFileDescriptor fd = Saf.openHome(getContext(), p, "r")) { ok = fd != null; } catch (Exception e) { ok = false; } }   // v590
                    }
                    if (!ok) gone.put(s);
                }
            } catch (Exception e) { /* report what we have */ }
            JSObject r = new JSObject();
            r.put("missing", gone);
            call.resolve(r);
        }).start();
    }

    /**
     * v608 (Mike): open Android's share sheet for a file the app saved in Documents/Ghz Tuner, so it can go by
     * messages, email, Drive, Bluetooth, Quick Share or any other app. path = path inside Documents/Ghz Tuner.
     * The file is handed over through our FileProvider (or, after a reinstall, through the folder the person allowed).
     */
    @PluginMethod
    public void share(PluginCall call) {
        String path = call.getString("path", ""), title = call.getString("title", "Send with");
        if (path.isEmpty() || path.startsWith("/") || java.util.Arrays.asList(path.split("/")).contains("..")) { call.reject("no file"); return; }
        Context c = getContext();
        Uri u = null;
        File f = new File(home(), path);
        try { if (f.isFile() && f.canRead()) u = androidx.core.content.FileProvider.getUriForFile(c, c.getPackageName() + ".fileprovider", f); }
        catch (Exception e) { u = null; }
        if (u == null) u = Saf.homeDoc(c, path);
        if (u == null) { call.reject("Couldn't open the saved file to send it"); return; }
        String name = f.getName(), low = name.toLowerCase(java.util.Locale.ROOT);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(low.endsWith(".zip") ? "application/zip" : low.endsWith(".json") ? "application/json" : "application/octet-stream");
        send.putExtra(Intent.EXTRA_STREAM, u);
        send.putExtra(Intent.EXTRA_SUBJECT, name.replaceAll("\\.[^.]+$", ""));
        send.putExtra(Intent.EXTRA_TITLE, name);
        send.setClipData(android.content.ClipData.newUri(c.getContentResolver(), name, u));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Intent chooser = Intent.createChooser(send, title);
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            Activity a = getActivity();
            if (a != null) a.startActivity(chooser); else { chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(chooser); }
            call.resolve();
        } catch (Exception e) { call.reject("Couldn't open the share sheet: " + e.getMessage()); }
    }
}
