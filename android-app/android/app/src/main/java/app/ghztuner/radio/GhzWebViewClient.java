package app.ghztuner.radio;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.webkit.MimeTypeMap;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeWebViewClient;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Lets the app play tracks where they already are on the phone, with no private copy:
 * https://localhost/_ghz/f?u=<path or content uri>[&o=<offset>&l=<length>][&t=<type>]
 * serves that file (or the part of it at offset o, length l, which is how a track is read
 * straight out of a share zip) with byte ranges, so seeking works.
 */
public class GhzWebViewClient extends BridgeWebViewClient {

    private final Context ctx;
    private final Bridge gb;   // v683

    public GhzWebViewClient(Bridge bridge) {
        super(bridge);
        ctx = bridge.getContext().getApplicationContext();
        gb = bridge;
    }

    @Override
    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
        Uri url = request.getUrl();
        if ("/_ghz/f".equals(url.getPath())) return serve(request);
        return super.shouldInterceptRequest(view, request);
    }

    /** v609: the page's process died (Android ran out of memory, or it crashed) - keep a crash report for the next start. */
    @Override
    public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
        boolean crashed = detail != null && detail.didCrash();
        CrashPlugin.write("webview", crashed ? "The app's page crashed" : "Android closed the app's page to free memory",
                "", "web view page process" + (detail != null ? " (priority " + detail.rendererPriorityAtExit() + ")" : ""));
        // v683 (Mike: the radio shut off while he used other apps - Android had closed the page to free memory): returning
        // false let Android end the whole app. Now the page is rebuilt in place and picks the radio back up, no intros.
        try { if (MainActivity.revive(gb.getActivity())) return true; } catch (Exception e) { /* fall back to Android's default */ }
        return super.onRenderProcessGone(view, detail);
    }

    static ParcelFileDescriptor open(Context ctx, String src) throws IOException {
        if (src.startsWith("content:")) {
            ParcelFileDescriptor fd = ctx.getContentResolver().openFileDescriptor(Uri.parse(src), "r");
            if (fd == null) throw new IOException("no descriptor");
            return fd;
        }
        String p = src.startsWith("file:") ? Uri.parse(src).getPath() : src;
        try { return ParcelFileDescriptor.open(new File(p), ParcelFileDescriptor.MODE_READ_ONLY); }
        catch (IOException e) {   // v590: a file in Documents/Ghz Tuner made by an earlier install - read it through the folder the person allowed
            try { return Saf.openHome(ctx, p, "r"); } catch (Exception e2) { throw e; }
        }
    }

    private static long num(String s, long def) {
        try { return s == null || s.isEmpty() ? def : Long.parseLong(s); } catch (Exception e) { return def; }
    }

    private WebResourceResponse fail(int code, String why) { return fail(code, why, why); }

    /** The body says what went wrong (the app shows it), e.g. "open failed: EACCES (Permission denied)". */
    private WebResourceResponse fail(int code, String why, String detail) {
        Map<String, String> h = new HashMap<>();
        h.put("Access-Control-Allow-Origin", "*");
        h.put("Cache-Control", "no-store");
        String d = detail == null ? why : detail;
        android.util.Log.w("GhzFiles", "serve failed " + code + ": " + d);
        return new WebResourceResponse("text/plain", "utf-8", code, why, h, new java.io.ByteArrayInputStream(d.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private WebResourceResponse serve(WebResourceRequest req) {
        Uri url = req.getUrl();
        String src = url.getQueryParameter("u");
        if (src == null || src.isEmpty()) return fail(400, "Bad Request");
        String type = url.getQueryParameter("t");
        if (type == null || type.isEmpty()) {
            String ext = MimeTypeMap.getFileExtensionFromUrl(src.replace(' ', '_'));
            type = ext == null ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
            if (type == null) type = "application/octet-stream";
        }
        ParcelFileDescriptor fd;
        try { fd = open(ctx, src); }
        catch (Exception e) {   // the path can't be read (no permission): use the picker's lasting permission instead
            String alt = url.getQueryParameter("c");
            try { if (alt == null || alt.isEmpty()) throw e; fd = open(ctx, alt); }
            catch (Exception e2) { return fail(404, "Not Found", String.valueOf(e.getMessage())); }
        }
        try {
            long size = fd.getStatSize();
            long off = Math.max(0, num(url.getQueryParameter("o"), 0));
            long len = num(url.getQueryParameter("l"), -1);
            if (size >= 0) { if (off > size) off = size; if (len < 0 || off + len > size) len = size - off; }
            if (len < 0) {   // some providers can't say how big a file is: send it whole (or from the asked byte on), no ranges
                long from = 0;
                String rq = null;
                for (Map.Entry<String, String> e : req.getRequestHeaders().entrySet()) if ("range".equalsIgnoreCase(e.getKey())) rq = e.getValue();
                if (rq != null && rq.startsWith("bytes=")) { int d = rq.indexOf('-'); if (d > 6) from = num(rq.substring(6, d).trim(), 0); }
                FileInputStream in = new ParcelFileDescriptor.AutoCloseInputStream(fd);
                long left = off; while (left > 0) { long sk = in.skip(left); if (sk <= 0) break; left -= sk; }
                Map<String, String> h0 = new HashMap<>();
                h0.put("Access-Control-Allow-Origin", "*");
                h0.put("Cache-Control", "no-store");
                return new WebResourceResponse(type, null, 200, "OK", h0, in);
            }
            long a = 0, b = len - 1;
            boolean part = false;
            String range = null;
            for (Map.Entry<String, String> e : req.getRequestHeaders().entrySet()) if ("range".equalsIgnoreCase(e.getKey())) range = e.getValue();
            if (range != null && range.startsWith("bytes=") && len > 0) {
                String r = range.substring(6).split(",")[0].trim();
                int d = r.indexOf('-');
                if (d >= 0) {
                    String x = r.substring(0, d).trim(), y = r.substring(d + 1).trim();
                    if (x.isEmpty()) { long n = num(y, 0); a = Math.max(0, len - n); }
                    else { a = num(x, 0); if (!y.isEmpty()) b = Math.min(len - 1, num(y, len - 1)); }
                    part = true;
                }
            }
            Map<String, String> h = new HashMap<>();
            h.put("Accept-Ranges", "bytes");
            h.put("Access-Control-Allow-Origin", "*");
            h.put("Cache-Control", "no-store");
            if (part && (a >= len || a > b)) {
                fd.close();
                h.put("Content-Range", "bytes */" + len);
                return new WebResourceResponse(type, null, 416, "Range Not Satisfiable", h, new java.io.ByteArrayInputStream(new byte[0]));
            }
            // WebView itself skips to the start of the asked range in the stream we hand back (as Capacitor's own
            // file server relies on), so the stream starts at the file/slice start, not at byte a. Skipping here as
            // well read every seek from twice as far in, which is why tracks joined mid-way failed to play (v579).
            long count = len == 0 ? 0 : b - a + 1;
            FileInputStream in = new ParcelFileDescriptor.AutoCloseInputStream(fd);
            long start = off;
            try { in.getChannel().position(start); }
            catch (Exception e) { long left = start; while (left > 0) { long s = in.skip(left); if (s <= 0) break; left -= s; } }
            h.put("Content-Length", String.valueOf(count));
            if (part) h.put("Content-Range", "bytes " + a + "-" + b + "/" + len);
            return new WebResourceResponse(type, null, part ? 206 : 200, part ? "Partial Content" : "OK", h, new Bounded(in, len == 0 ? 0 : b + 1));
        } catch (Exception e) {
            try { fd.close(); } catch (Exception e2) { /* gone */ }
            return fail(500, "Read failed", String.valueOf(e.getMessage()));
        }
    }

    /** Reads at most n bytes, then reports the end. */
    static class Bounded extends InputStream {
        private final InputStream in;
        private long left;
        Bounded(InputStream in, long n) { this.in = in; this.left = n; }
        @Override public int read() throws IOException { if (left <= 0) return -1; int c = in.read(); if (c >= 0) left--; return c; }
        @Override public int read(byte[] buf, int o, int n) throws IOException {
            if (left <= 0) return -1;
            int got = in.read(buf, o, (int) Math.min(n, left));
            if (got > 0) left -= got;
            return got;
        }
        @Override public int available() throws IOException { return (int) Math.min(Integer.MAX_VALUE, Math.min(left, Math.max(0, in.available()))); }
        @Override public void close() throws IOException { in.close(); }
    }
}
