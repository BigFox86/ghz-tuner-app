package app.ghztuner.radio;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;

/**
 * v590 (Mike: no "All files access", so the app could go on the Play Store): folders the person picked once in
 * Android's folder picker. "Home" is Documents/Ghz Tuner - after a reinstall the app no longer owns the files it
 * made there, so it reads (and replaces) them through the folder the person allowed. "Search" folders (usually
 * Download) are where Quick Share leaves received files; Find and move looks through them.
 */
final class Saf {

    static final String EXT = "com.android.externalstorage.documents";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("ghz_files", Context.MODE_PRIVATE); }

    static File home() { return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Ghz Tuner"); }

    /** The picker's starting place: Documents/Ghz Tuner (or Download). */
    static Uri initial(String rel) { return DocumentsContract.buildDocumentUri(EXT, "primary:" + rel); }

    static Uri homeTree(Context c) {
        String s = prefs(c).getString("homeTree", null);
        return s == null || !granted(c, Uri.parse(s)) ? null : Uri.parse(s);
    }

    static boolean granted(Context c, Uri tree) {
        try { for (android.content.UriPermission p : c.getContentResolver().getPersistedUriPermissions()) if (p.getUri().equals(tree) && p.isReadPermission()) return true; }
        catch (Exception e) { /* none */ }
        return false;
    }

    static List<Uri> searchTrees(Context c) {
        List<Uri> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("searchTrees", "[]"));
            for (int i = 0; i < a.length(); i++) { Uri u = Uri.parse(a.getString(i)); if (granted(c, u)) out.add(u); }
        } catch (Exception e) { /* none */ }
        return out;
    }

    static void addSearch(Context c, Uri tree) {
        try {
            JSONArray a = new JSONArray(prefs(c).getString("searchTrees", "[]"));
            for (int i = 0; i < a.length(); i++) if (a.getString(i).equals(tree.toString())) return;
            a.put(tree.toString());
            prefs(c).edit().putString("searchTrees", a.toString()).apply();
        } catch (Exception e) { /* keep */ }
    }

    /** The document for a file under Documents/Ghz Tuner (absolute path or path inside it), through the home folder grant. */
    static Uri homeDoc(Context c, String path) {
        Uri tree = homeTree(c);
        if (tree == null) return null;
        String rel = path;
        String hp = home().getAbsolutePath() + "/";
        if (rel.startsWith(hp)) rel = rel.substring(hp.length());
        else if (rel.startsWith("/")) return null;
        String base = DocumentsContract.getTreeDocumentId(tree);   // primary:Documents/Ghz Tuner (or primary:Documents)
        String id = base.endsWith("Ghz Tuner") ? base + "/" + rel : base + "/Ghz Tuner/" + rel;
        return DocumentsContract.buildDocumentUriUsingTree(tree, id);
    }

    /** Read a file the app may not own any more: straight from the path, else through the home folder grant. */
    static ParcelFileDescriptor openHome(Context c, String path, String mode) throws java.io.IOException {
        Uri d = homeDoc(c, path);
        if (d == null) throw new java.io.IOException("no folder access");
        ParcelFileDescriptor fd = c.getContentResolver().openFileDescriptor(d, mode);
        if (fd == null) throw new java.io.IOException("no descriptor");
        return fd;
    }

    /** Children of a folder in a picked tree: {uri, name, mime, size}. */
    static List<String[]> children(Context c, Uri tree, String docId) {
        List<String[]> out = new ArrayList<>();
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        try (Cursor q = c.getContentResolver().query(kids, new String[] { DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE }, null, null, null)) {
            while (q != null && q.moveToNext()) out.add(new String[] { q.getString(0), q.getString(1), q.getString(2), q.isNull(3) ? "-1" : q.getString(3) });
        } catch (Exception e) { /* unreadable */ }
        return out;
    }
}
