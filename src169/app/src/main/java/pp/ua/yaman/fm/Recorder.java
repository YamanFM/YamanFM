package pp.ua.yaman.fm;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Records the stream the player is already playing: the bytes ExoPlayer reads are copied to a file in the stream's own
 * format (no re-encoding, no second connection). The file is created when the first bytes arrive.
 */
@UnstableApi
public class Recorder {
    public interface Done { void onDone(String message, boolean ok); }
    static volatile boolean recording = false;
    static volatile long startedAt = 0;
    static volatile String stationName = "";
    static final long MAX_MS = 3L * 3600 * 1000;
    static final Object LOCK = new Object();
    static Context ctx; static Done done; static String curUrl = "";
    static volatile int opens = 0; static volatile long seenBytes = 0; static volatile boolean hls = false; static final LinkedHashSet<String> seen = new LinkedHashSet<>();
    static OutputStream out; static Uri uri; static File file; static long bytes = 0; static String fn = ""; static volatile String lastCt = "";

    static void start(Context c, String name, String url, Done d) {
        synchronized (LOCK) {
            if (recording) return;
            ctx = c.getApplicationContext(); done = d; curUrl = url; stationName = name; bytes = 0; out = null; uri = null; file = null; fn = "";
            hls = url.toLowerCase(Locale.ROOT).contains(".m3u8"); seen.clear(); opens = 0; seenBytes = 0;
            startedAt = System.currentTimeMillis(); recording = true;
        }
    }

    /** Called with every chunk the player reads from the network. */
    static void write(byte[] b, int off, int n) {
        if (!recording || n <= 0) return;
        String err = null;
        synchronized (LOCK) {
            if (!recording) return;
            try {
                if (out == null) open();
                out.write(b, off, n); bytes += n;
                if (System.currentTimeMillis() - startedAt > MAX_MS) { finish(MainActivity.T("وصل التسجيل للحد الأقصى (3 ساعات) وتم حفظه", "Recording reached the 3 hour limit and was saved")); return; }
            } catch (Exception e) { finish(bytes > 0 ? MainActivity.T("تعذر الاستمرار في الكتابة، تم حفظ ما سُجّل", "Couldn't keep writing, what was recorded was saved") : MainActivity.T("تعذر التسجيل، تأكد من مساحة التخزين", "Couldn't record, check storage space")); }
        }
    }

    static void open() throws IOException {
        String ext = hls ? "aac" : ext(lastCt, curUrl);
        String base = stationName.replaceAll("[\\\\/:*?\"<>|\\n\\r]", " ").trim(); if (base.isEmpty()) base = "radio";
        fn = base + " " + new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(new Date()) + "." + ext;
        String mime = ext.equals("ogg") ? "audio/ogg" : ext.equals("aac") ? "audio/aac" : "audio/mpeg";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver r = ctx.getContentResolver(); ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, fn); v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Music/Yaman FM"); v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            uri = r.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v); out = new BufferedOutputStream(r.openOutputStream(uri), 65536);
        } else {
            File dir = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC); dir.mkdirs(); file = new File(dir, fn); out = new BufferedOutputStream(new FileOutputStream(file), 65536);
        }
    }

    /** Ends the recording with a message (used when an HLS stream has segments we can't save as raw AAC). */
    static void fail(String msg) { synchronized (LOCK) { if (recording) finish(bytes > 0 ? msg : msg); } }

    /** Stops and saves. Safe to call from any thread, and when not recording. */
    static void stop() { synchronized (LOCK) { if (recording) finish(null); } }

    private static void finish(String custom) {
        recording = false; boolean ok;
        try { if (out != null) out.close(); } catch (Exception ignored) {}
        try {
            if (uri != null) { if (bytes > 0) { ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.IS_PENDING, 0); ctx.getContentResolver().update(uri, v, null, null); } else ctx.getContentResolver().delete(uri, null, null); }
            else if (file != null && bytes == 0) file.delete();
        } catch (Exception ignored) {}
        ok = bytes > 0;
        String msg = custom != null && !ok ? custom : ok ? (custom != null ? custom + "\n" : "") + MainActivity.T("تم حفظ التسجيل: ", "Recording saved: ") + fn + (Build.VERSION.SDK_INT >= 29 ? MainActivity.T("\nالمكان: الموسيقى > Yaman FM", "\nLocation: Music > Yaman FM") : MainActivity.T("\nالمكان: ", "\nLocation: ") + (file == null ? "" : file.getParent()))
                  : MainActivity.T("ما وصلت بيانات من البث", "No data came from the stream") + "\n[" + stationName + " | " + (hls ? "HLS" : lastCt == null || lastCt.isEmpty() ? "?" : lastCt) + " | open " + opens + " | read " + (seenBytes / 1024) + "KB | " + ((System.currentTimeMillis() - startedAt) / 1000) + "s]";
        out = null; uri = null; file = null;
        Done d = done; if (d != null) d.onDone(msg, ok);
    }

    static String ext(String ct, String url) {
        String c = ct == null ? "" : ct.toLowerCase(Locale.ROOT); String u = url.toLowerCase(Locale.ROOT);
        if (c.contains("aac") || u.contains(".aac")) return "aac";
        if (c.contains("ogg") || c.contains("opus") || u.contains(".ogg")) return "ogg";
        return "mp3";
    }

    static boolean isPlaylist(DataSpec spec, String ct) {
        String p = spec.uri.getPath() == null ? "" : spec.uri.getPath().toLowerCase(Locale.ROOT);
        return p.endsWith(".m3u8") || p.endsWith(".m3u") || (ct != null && ct.toLowerCase(Locale.ROOT).contains("mpegurl"));
    }

    /** Wraps the player's data source and copies what it reads while recording. For HLS only raw .aac segments are kept (playlists and ID3 tags dropped). */
    static class Tee implements DataSource {
        final DataSource src;
        final LiveStartupTrace trace;
        boolean traceManifest, traceReported;
        boolean copy; String segKey; boolean hdrDone; final byte[] hdr = new byte[10]; int hdrLen = 0; long skip = 0;
        Tee(DataSource s, LiveStartupTrace t) { src = s; trace = t; }
        @Override public void addTransferListener(TransferListener l) { src.addTransferListener(l); }
        @Override public long open(DataSpec spec) throws IOException {
            long n = src.open(spec);
            String ct = null;
            try { for (Map.Entry<String, List<String>> entry : src.getResponseHeaders().entrySet()) { List<String> l = entry.getValue(); if ("Content-Type".equalsIgnoreCase(entry.getKey()) && l != null && !l.isEmpty()) { ct = l.get(0); lastCt = ct; break; } } } catch (Exception ignored) {}
            traceReported = false;
            String path = spec.uri.getPath();
            traceManifest = isPlaylist(spec, ct) || (path != null && path.toLowerCase(Locale.ROOT).endsWith(".mpd")) || (ct != null && ct.toLowerCase(Locale.ROOT).contains("dash+xml"));
            copy = false; hdrLen = 0; skip = 0; hdrDone = false; segKey = null; opens++;
            if (!hls) { copy = true; hdrDone = true; return n; }
            if (!recording) return n;
            if (isPlaylist(spec, ct)) return n;
            String p = spec.uri.getPath() == null ? "" : spec.uri.getPath().toLowerCase(Locale.ROOT);
            if (!p.endsWith(".aac")) { fail(MainActivity.T("قطع هذا البث ليست AAC خام، لا يمكن تسجيله", "This stream's segments are not raw AAC, so it can't be recorded")); return n; }
            segKey = spec.uri.toString();
            synchronized (LOCK) { if (seen.contains(segKey)) return n; }
            copy = true; return n;
        }
        void flushHdr() { if (hdrLen > 0) { write(hdr, 0, hdrLen); hdrLen = 0; } hdrDone = true; }
        void feed(byte[] b, int off, int n) {
            if (!hls) { write(b, off, n); return; }
            while (n > 0 && recording) {
                if (skip > 0) { int t = (int) Math.min(skip, n); off += t; n -= t; skip -= t; continue; }
                if (hdrDone) { write(b, off, n); return; }
                int take = Math.min(10 - hdrLen, n); System.arraycopy(b, off, hdr, hdrLen, take); hdrLen += take; off += take; n -= take;
                if (hdrLen >= 3 && !(hdr[0] == 'I' && hdr[1] == 'D' && hdr[2] == '3')) { flushHdr(); continue; }
                if (hdrLen == 10) { long size = ((hdr[6] & 0x7F) << 21) | ((hdr[7] & 0x7F) << 14) | ((hdr[8] & 0x7F) << 7) | (hdr[9] & 0x7F); if ((hdr[5] & 0x10) != 0) size += 10; skip = size; hdrLen = 0; hdrDone = true; }
            }
        }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = src.read(b, off, len);
            if (n > 0) {
                seenBytes += n;
                if (!traceReported) { traceReported = true; trace.firstBytes(traceManifest); }
            }
            if (copy && recording) {
                if (n > 0) feed(b, off, n);
                else if (n < 0 && segKey != null) { if (!hdrDone) flushHdr(); synchronized (LOCK) { seen.add(segKey); if (seen.size() > 60) { Iterator<String> it = seen.iterator(); it.next(); it.remove(); } } copy = false; }
            }
            return n;
        }
        @Override public Uri getUri() { return src.getUri(); }
        @Override public Map<String, List<String>> getResponseHeaders() { return src.getResponseHeaders(); }
        @Override public void close() throws IOException { src.close(); }
    }
}
