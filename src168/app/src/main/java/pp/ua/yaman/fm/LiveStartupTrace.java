package pp.ua.yaman.fm;

import android.os.SystemClock;
import android.util.Log;

/** Local diagnostics only. No station names, URLs, headers, or network logging. */
final class LiveStartupTrace {
    private static final String TAG = "YFMLiveTiming";
    private static final long STALL_WINDOW_MS = 10_000L;
    final String id;
    private final long start;
    private boolean manifestSeen, mediaSeen, readySeen;
    private long audioAt = -1;
    private int stalls;

    LiveStartupTrace(String id, long entry, long tap) {
        this.id = id;
        start = tap > 0 && tap <= entry && entry - tap < 60_000L ? tap : entry;
        note(start == tap ? "service_entry" : "service_entry_no_tap", entry);
    }
    private void note(String event, long now) {
        Log.d(TAG, "switch=" + id + " " + event + " elapsed_ms=" + (now - start));
    }
    void mark(String event) { note(event, SystemClock.elapsedRealtime()); }
    synchronized void firstBytes(boolean manifest) {
        if (manifest ? manifestSeen : mediaSeen) return;
        if (manifest) manifestSeen = true; else mediaSeen = true;
        mark(manifest ? "first_manifest_bytes" : "first_media_bytes");
    }
    synchronized void ready() {
        if (!readySeen) { readySeen = true; mark("state_ready"); }
    }
    synchronized boolean audio() {
        if (audioAt >= 0) return false;
        audioAt = SystemClock.elapsedRealtime();
        note("first_audio_advancing", audioAt);
        return true;
    }
    synchronized void stall() {
        long now = SystemClock.elapsedRealtime();
        if (audioAt >= 0 && now - audioAt < STALL_WINDOW_MS) {
            stalls++;
            note("early_stall_" + stalls, now);
        }
    }
    synchronized void finishWindow() { mark("stalls_first_10s=" + stalls); }
}
