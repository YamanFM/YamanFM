package pp.ua.yaman.fm;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.*;

public class PlayerService extends Service {
    public interface Listener {
        void onState(String name, String state);
        default void onAudioTracksChanged() {}
    }
    private AudioTracks stationAudio;
    static AudioTracks stationAudioTracks() { return inst == null ? null : inst.stationAudio; }
    private static void notifyAudioTracksChanged() { if (listener != null) listener.onAudioTracksChanged(); }
    public static Listener listener;
    public static String nowTitle = ""; public static String detail = ""; public static String curName = "", curUrl = "", state = "idle"; public static long sleepEnd = 0; public static final java.util.ArrayList<String> qNames = new java.util.ArrayList<>(), qUrls = new java.util.ArrayList<>(); // idle, loading, playing, error
    static final String CH = "yaman_fm";
    androidx.media3.exoplayer.ExoPlayer mp; DelayProxy proxy; int retry = 0; final Handler h = new Handler(Looper.getMainLooper()); Runnable sleepRun;
    private androidx.media3.common.Player.Listener stationListener;
    private long attempt;
    private androidx.media3.exoplayer.analytics.AnalyticsListener stationAnalytics;
    private static final okhttp3.OkHttpClient MEDIA_HTTP = new okhttp3.OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(true)
        .retryOnConnectionFailure(false).build();
    Runnable timeoutRun; ConnectivityManager.NetworkCallback netCb; static final int MAXRETRY = 5; static final int[] BACKOFF = {1500, 3000, 5000, 8000, 12000};
    PowerManager.WakeLock wl; android.media.session.MediaSession ms; String lastText = "";

    static Context appCtx; public static boolean muted = false; static PlayerService inst;
    static int audioSessionId() { try { return inst != null && inst.mp != null ? inst.mp.getAudioSessionId() : 0; } catch (Throwable t) { return 0; } }
    public static void applyMute() { try { if (inst != null && inst.mp != null) inst.mp.setVolume(muted ? 0f : 1f); } catch (Exception ignored) {} }
    final Runnable listenTick = new Runnable() { public void run() { try { if ("playing".equals(state) && !curUrl.isEmpty()) { android.content.SharedPreferences s = getSharedPreferences("yfm", MODE_PRIVATE); org.json.JSONObject j = new org.json.JSONObject(s.getString("listen", "{}")); j.put(curUrl, j.optLong(curUrl, 0) + 10); if (j.length() > 120) { java.util.List<String> ks = new java.util.ArrayList<>(); java.util.Iterator<String> it = j.keys(); while (it.hasNext()) ks.add(it.next()); java.util.Collections.sort(ks, (x, y) -> Long.compare(j.optLong(x, 0), j.optLong(y, 0))); for (int i = 0; i < ks.size() - 80; i++) j.remove(ks.get(i)); } s.edit().putString("listen", j.toString()).apply(); } } catch (Exception ignored) {} h.postDelayed(this, 10000); } };
    static void set(String s) { state = s; if (listener != null) listener.onState(curName, s); if (appCtx != null) RadioWidget.refresh(appCtx); }

    @Override public IBinder onBind(Intent i) { return null; }
    static String T(String a, String e) { return MainActivity.T(a, e); }
    @Override public void onCreate() {
        super.onCreate(); appCtx = getApplicationContext(); inst = this; h.postDelayed(listenTick, 10000);
        MainActivity.initLang(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, T("تشغيل الإذاعة","Radio playback"), NotificationManager.IMPORTANCE_LOW));
        ms = new android.media.session.MediaSession(this, "yamanfm");
        ms.setCallback(new android.media.session.MediaSession.Callback() {
            @Override public void onPlay() { act("toggle"); }
            @Override public void onPause() { act("toggle"); }
            @Override public void onSkipToNext() { act("next"); }
            @Override public void onSkipToPrevious() { act("prev"); }
            @Override public void onStop() { act("stop"); }
        });
        ms.setActive(true);
        wl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yamanfm:play");
    }
    @Override public int onStartCommand(Intent in, int flags, int id) {
        final long entry = SystemClock.elapsedRealtime();
        if (in == null) return START_NOT_STICKY;
        String act = String.valueOf(in.getAction());
        if (act.startsWith("w_")) { widgetAction(act.substring(2)); return START_NOT_STICKY; }
        if (act.equals("next") || act.equals("prev")) { step(act.equals("next") ? 1 : -1); return START_NOT_STICKY; }
        if (act.equals("stop")) { stopAll(); return START_NOT_STICKY; }
        if (act.equals("sleep")) {
            int m = in.getIntExtra("min", 0);
            if (sleepRun != null) h.removeCallbacks(sleepRun);
            sleepRun = null; sleepEnd = 0;
            if (m > 0) { sleepEnd = System.currentTimeMillis() + m * 60000L; sleepRun = () -> { sleepEnd = 0; stopAll(); }; h.postDelayed(sleepRun, m * 60000L); }
            set(state); if (!curUrl.isEmpty() && !lastText.isEmpty()) notif(lastText);
            return START_NOT_STICKY;
        }
        if (act.equals("toggle")) {
            if (mp != null && "playing".equals(state)) { Recorder.stop(); mp.pause(); set("paused"); notif(T("متوقف مؤقتاً","Paused")); }
            else if (mp != null && "paused".equals(state)) { mp.play(); set("playing"); notif(T("يعمل الآن","Playing now")); }
            else if (!curUrl.isEmpty()) { retry = 0; play(curName, curUrl); }
            return START_NOT_STICKY;
        }
        play(in.getStringExtra("name"), in.getStringExtra("url"), entry, in.getLongExtra("liveTapElapsed", 0L));
        return START_NOT_STICKY;
    }
    // widget buttons: work even when the app is closed (restore last station / build the queue from the saved list)
    void widgetAction(String a) {
        if (curUrl.isEmpty()) { android.content.SharedPreferences sp = getSharedPreferences("yfm", MODE_PRIVATE); curName = sp.getString("last_name", ""); curUrl = sp.getString("last_url", ""); }
        if (qUrls.isEmpty()) loadQueue();
        if (curUrl.isEmpty() && !qUrls.isEmpty()) { curName = qNames.get(0); curUrl = qUrls.get(0); }
        if (curUrl.isEmpty()) { notif(T("لا توجد إذاعة بعد", "No station yet")); stopForeground(true); stopSelf(); return; }
        if (a.equals("toggle")) { if ("loading".equals(state)) { notif(lastText); return; } onStartCommand(new Intent(this, PlayerService.class).setAction("toggle"), 0, 0); }
        else { if (!qUrls.contains(curUrl)) { qNames.add(0, curName); qUrls.add(0, curUrl); } step(a.equals("next") ? 1 : -1); }
        if ("idle".equals(state)) { stopForeground(true); stopSelf(); }
    }
    void loadQueue() {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "stations.cache"); if (!f.exists()) return;
            org.json.JSONArray arr = new org.json.JSONObject(MainActivity.readAll(new java.io.FileInputStream(f))).getJSONArray("stations");
            java.util.List<org.json.JSONObject> l = new java.util.ArrayList<>(); for (int i = 0; i < arr.length(); i++) { org.json.JSONObject o = arr.getJSONObject(i); if (o.optString("url").startsWith("http")) { try { o.put("url", Urls.http(o.optString("url"))); } catch (Throwable ignored) {} l.add(o); } }
            final java.text.Collator col = java.text.Collator.getInstance(new java.util.Locale("ar")); col.setStrength(java.text.Collator.SECONDARY);
            java.util.Collections.sort(l, (x, y) -> { String p = MainActivity.sortKey(x.optString("name")), q = MainActivity.sortKey(y.optString("name")); boolean u = MainActivity.isArabic(p), v = MainActivity.isArabic(q); return u != v ? (u ? -1 : 1) : col.compare(p, q); });
            for (org.json.JSONObject o : l) { qNames.add(o.optString("name")); qUrls.add(o.optString("url")); }
        } catch (Exception ignored) {}
    }
    void act(String a) { onStartCommand(new Intent(this, PlayerService.class).setAction(a), 0, 0); }
    void step(int d) {
        if (qUrls.isEmpty()) return;
        int i = qUrls.indexOf(curUrl); int n = i < 0 ? 0 : (i + d + qUrls.size()) % qUrls.size();
        play(qNames.get(n), qUrls.get(n));
    }
    void play(String name, String url) { play(name, url, SystemClock.elapsedRealtime(), 0L); }
    private void play(String name, String url, long entry, long tap) {
        if (url == null || url.isEmpty()) return;
        url = Urls.http(url);
        final long currentAttempt = ++attempt;
        final String mediaId = Long.toString(currentAttempt);
        final LiveStartupTrace trace = new LiveStartupTrace(mediaId, entry, tap);
        cancelTimeout();
        dropNetWatch();
        if (!url.equals(curUrl)) { retry = 0; Recorder.stop(); }
        curName = name; curUrl = url; nowTitle = "";
        getSharedPreferences("yfm", MODE_PRIVATE).edit().putString("last_name", name).putString("last_url", url).apply();
        if (retry == 0) detail = "";
        set("loading");
        notif(retry == 0 ? T("جاري الاتصال...","Connecting...") : detail);
        try {
            int d = getSharedPreferences("yfm", MODE_PRIVATE).getInt("d_" + url, 0);
            boolean delayed = d > 0 && url.startsWith("http");
            // DelayProxy and failure recovery keep the existing full teardown path.
            if (delayed || proxy != null || retry != 0 || (mp != null && mp.getPlayerError() != null)) {
                release();
            } else if (mp != null) {
                detachStationListener();
                stationAudio.reset();
                mp.setPlayWhenReady(false);
                mp.stop();
                mp.clearMediaItems();
            }
            String src = url;
            if (delayed) {
                proxy = new DelayProxy(url, d);
                src = "http://127.0.0.1:" + proxy.start() + "/";
                if (d > 3) notif(T("جاري التأخير ","Delaying ") + d + T(" ثانية قبل البدء..."," sec before start..."));
            }
            if (mp == null) {
                mp = newPlayer();
                stationAudio = new AudioTracks(this, mp);
            }
            final androidx.media3.exoplayer.ExoPlayer ep = mp;
            ep.setVolume(muted ? 0f : 1f);
            trace.mark("reset_complete");
            androidx.media3.common.MediaItem.Builder item = new androidx.media3.common.MediaItem.Builder().setMediaId(mediaId).setUri(src);
            String mime = delayed ? null : RadioStreamType.mime(url);
            if (mime != null) item.setMimeType(mime);
            androidx.media3.datasource.DataSource.Factory network;
            if (delayed) {
                // The old local proxy path keeps its original transport and source inference.
                network = new androidx.media3.datasource.DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15000).setReadTimeoutMs(20000).setUserAgent("YamanFMApp/2.0 (Android)");
            } else {
                network = new androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(MEDIA_HTTP).setUserAgent("YamanFMApp/2.0 (Android)");
            }
            // Default HLS chunkless preparation remains enabled; don't force an override on other sources.
            androidx.media3.exoplayer.source.DefaultMediaSourceFactory mediaFactory = new androidx.media3.exoplayer.source.DefaultMediaSourceFactory((androidx.media3.datasource.DataSource.Factory) () -> new Recorder.Tee(network.createDataSource(), trace));
            ep.setMediaSource(mediaFactory.createMediaSource(item.build()));
            notifyAudioTracksChanged();
            stationListener = new androidx.media3.common.Player.Listener() {
                private boolean active() {
                    androidx.media3.common.MediaItem item = ep.getCurrentMediaItem();
                    return mp == ep && attempt == currentAttempt && item != null && mediaId.equals(item.mediaId);
                }
                @Override public void onTracksChanged(androidx.media3.common.Tracks tracks) {
                    if (!active()) return;
                    stationAudio.onTracksChanged(tracks);
                    notifyAudioTracksChanged();
                }
                @Override public void onPlaybackStateChanged(int st) {
                    if (!active() || st != ep.getPlaybackState()) return;
                    if (st == androidx.media3.common.Player.STATE_READY) {
                        trace.ready();
                        cancelTimeout();
                        if ("loading".equals(state)) { retry = 0; detail = ""; set("playing"); notif(T("يعمل الآن","Playing now")); }
                    } else if (st == androidx.media3.common.Player.STATE_BUFFERING) {
                        if ("playing".equals(state) && ep.getPlayWhenReady()) trace.stall();
                        if ("playing".equals(state)) { cancelTimeout(); timeoutRun = () -> { if (active() && !"paused".equals(state)) onFail(); }; h.postDelayed(timeoutRun, 20000); }
                    } else if (st == androidx.media3.common.Player.STATE_ENDED) onFail();
                }
                @Override public void onPlayerError(androidx.media3.common.PlaybackException e) {
                    if (active() && ep.getPlayerError() == e) onFail();
                }
                @Override public void onMediaMetadataChanged(androidx.media3.common.MediaMetadata m) {
                    if (!active() || ep.getPlaybackState() != androidx.media3.common.Player.STATE_READY) return;
                    String t = m.title == null ? "" : m.title.toString().trim();
                    if (t.length() < 2 || t.equals(nowTitle) || t.equalsIgnoreCase(curName)) return;
                    nowTitle = t;
                    if ("playing".equals(state)) { set("playing"); notif(T("يعمل الآن","Playing now")); }
                }
            };
            stationAnalytics = new androidx.media3.exoplayer.analytics.AnalyticsListener() {
                @Override public void onAudioPositionAdvancing(EventTime e, long playoutStartSystemTimeMs) {
                    if (mp != ep || attempt != currentAttempt || e.windowIndex < 0 || e.windowIndex >= e.timeline.getWindowCount()) return;
                    if (!mediaId.equals(e.timeline.getWindow(e.windowIndex, new androidx.media3.common.Timeline.Window()).mediaItem.mediaId)) return;
                    if (trace.audio()) h.postDelayed(() -> { if (attempt == currentAttempt) trace.finishWindow(); }, 10_000L);
                }
            };
            ep.addListener(stationListener);
            ep.addAnalyticsListener(stationAnalytics);
            ep.setPlayWhenReady(true);
            trace.mark("prepare_start");
            ep.prepare();
            cancelTimeout();
            timeoutRun = () -> { if (attempt == currentAttempt && mp == ep && "loading".equals(state)) onFail(); };
            h.postDelayed(timeoutRun, 20000);
        } catch (Exception e) { onFail(); }
    }
    private androidx.media3.exoplayer.ExoPlayer newPlayer() {
        return AudioTracks.configureSelector(this, AppPlayback.builder(this))
            .setLoadControl(AppPlayback.radioLoadControl())
            .setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC).setUsage(androidx.media3.common.C.USAGE_MEDIA).build(), true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(androidx.media3.common.C.WAKE_MODE_NETWORK).build();
    }
    void cancelTimeout() { if (timeoutRun != null) { h.removeCallbacks(timeoutRun); timeoutRun = null; } }
    boolean hasNet() { try { ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE); android.net.Network n = cm.getActiveNetwork(); if (n == null) return false; NetworkCapabilities c = cm.getNetworkCapabilities(n); return c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET); } catch (Exception e) { return true; } }
    // auto reconnect: up to 5 tries with growing delay, then a clear message
    void onFail() {
        cancelTimeout(); if (curUrl.isEmpty()) return;
        final long failedAttempt = ++attempt;
        release();
        if (retry < MAXRETRY) {
            int wait = BACKOFF[retry]; retry++;
            detail = T("انقطع البث، إعادة الاتصال (" + retry + "/" + MAXRETRY + ")...", "Stream dropped, reconnecting (" + retry + "/" + MAXRETRY + ")...");
            set("loading"); notif(detail);
            final String n = curName, u = curUrl; h.postDelayed(() -> { if (attempt == failedAttempt && u.equals(curUrl) && "loading".equals(state)) play(n, u); }, wait);
        } else {
            boolean net = hasNet();
            detail = net ? T("تعذر تشغيل هذه الإذاعة، قد يكون الرابط متوقفاً. جرّب الإذاعة التالية.", "Couldn't play this station, its link may be down. Try the next station.")
                         : T("لا يوجد اتصال بالإنترنت. سيعاد التشغيل تلقائياً عند عودة الشبكة.", "No internet connection. Playback will resume when the network is back.");
            set("error"); notif(detail);
            if (!net) watchNet();
        }
    }
    void watchNet() {
        dropNetWatch();
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            netCb = new ConnectivityManager.NetworkCallback() { @Override public void onAvailable(android.net.Network n) { h.post(() -> { if (netCb != this) return; dropNetWatch(); if ("error".equals(state) && !curUrl.isEmpty()) { retry = 0; play(curName, curUrl); } }); } };
            cm.registerDefaultNetworkCallback(netCb);
        } catch (Exception ignored) { netCb = null; }
    }
    void dropNetWatch() { if (netCb != null) { try { ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(netCb); } catch (Exception ignored) {} netCb = null; } }
    private void detachStationListener() {
        if (mp != null && stationListener != null) mp.removeListener(stationListener);
        stationListener = null;
        if (mp != null && stationAnalytics != null) mp.removeAnalyticsListener(stationAnalytics);
        stationAnalytics = null;
    }
    void release() {
        detachStationListener();
        if (stationAudio != null) stationAudio.reset();
        stationAudio = null;
        notifyAudioTracksChanged();
        if (proxy != null) { proxy.stop(); proxy = null; }
        if (mp != null) { androidx.media3.exoplayer.ExoPlayer old = mp; mp = null; try { old.release(); } catch (Exception ignored) {} }
    }
    void stopAll() { ++attempt; retry = 0; nowTitle = ""; Recorder.stop(); release(); cancelTimeout(); dropNetWatch(); detail = ""; curUrl = ""; if (sleepRun != null) { h.removeCallbacks(sleepRun); sleepRun = null; } sleepEnd = 0; set("idle"); stopForeground(true); stopSelf(); }
    PendingIntent svc(int code, String a) { return PendingIntent.getService(this, code, new Intent(this, PlayerService.class).setAction(a), PendingIntent.FLAG_IMMUTABLE); }
    void notif(String text) {
        lastText = text;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        boolean playing = "playing".equals(state) || "loading".equals(state);
        final String shown = "playing".equals(state) && !nowTitle.isEmpty() ? "\u266A " + nowTitle : text;
        try {
            ms.setMetadata(new android.media.MediaMetadata.Builder().putString(android.media.MediaMetadata.METADATA_KEY_TITLE, nowTitle.isEmpty() ? curName : nowTitle).putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, nowTitle.isEmpty() ? T("راديو يمان","Yaman FM") : curName).build());
            ms.setPlaybackState(new android.media.session.PlaybackState.Builder()
                .setActions(android.media.session.PlaybackState.ACTION_PLAY | android.media.session.PlaybackState.ACTION_PAUSE | android.media.session.PlaybackState.ACTION_PLAY_PAUSE | android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT | android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS | android.media.session.PlaybackState.ACTION_STOP)
                .setState(playing ? android.media.session.PlaybackState.STATE_PLAYING : android.media.session.PlaybackState.STATE_PAUSED, android.media.session.PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build());
        } catch (Exception ignored) {}
        Notification.Builder b = new Notification.Builder(this, CH).setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(curName).setContentText(sleepEnd > 0 ? shown + " · " + T("مؤقت النوم","Sleep timer") : shown).setContentIntent(open).setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_previous), T("السابق","Previous"), svc(3, "prev")).build())
            .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play), T("تشغيل/إيقاف","Play/Pause"), svc(2, "toggle")).build())
            .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_next), T("التالي","Next"), svc(4, "next")).build())
            .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), T("إيقاف","Stop"), svc(1, "stop")).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(ms.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        if (sleepEnd > 0) b.setWhen(sleepEnd).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true);
        startForeground(7, b.build(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
    }
    @Override public void onDestroy() { ++attempt; h.removeCallbacksAndMessages(null); if (inst == this) inst = null; release(); dropNetWatch(); try { ms.setActive(false); ms.release(); } catch (Exception ignored) {} super.onDestroy(); }
}
