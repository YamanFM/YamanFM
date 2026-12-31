package pp.ua.yaman.fm;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.media.AudioManager;
import android.os.*;
import androidx.media3.ui.PlayerView;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/**
 * The app's only Activity and the entry point: start here.
 * Sections in order: site.json (tabs and texts), generic chips / TV view / custom tabs, data, radio tab,
 * lists, app update, ESPN match schedule, TV. Playback is in PlayerService, recording in Recorder,
 * the delayed stream in DelayProxy, home-screen widgets in RadioWidget (see README.md).
 */
public class MainActivity extends Activity implements PlayerService.Listener {
    static final String[] FEEDS = { "https://yamanfm.pp.ua/stations.json" };
    static final String SITE = "https://yamanfm.pp.ua/";
    static int ORANGE = Color.parseColor("#D9A066");
    static final int BLUE = Color.parseColor("#1B5E9B"),
            GREEN = Color.parseColor("#5E9C7A"), TEAL = Color.parseColor("#5FA3A0");
    static int BG = Color.parseColor("#0A0F2C"), CARD = Color.parseColor("#141B45"), LINE = Color.parseColor("#263063"), TXT = Color.WHITE, DIM = Color.parseColor("#9AA5CE");
    static boolean LIGHT = false;
    static final String[][] CTRY = {
        {"http://stream.radiojar.com/8s5u5tpdtwzuv","مصر","Egypt"},
        {"http://stream.zeno.fm/qb1zvsykm98uv","مصر","Egypt"},
        {"http://carina.streamerr.co:2020/stream/OnSportFM","مصر","Egypt"},
        {"http://stream.radiojar.com/0tpy1h0kxtzuv","السعودية","Saudi Arabia"},
        {"http://stream.radiojar.com/4wqre23fytzuv","السعودية","Saudi Arabia"},
        {"http://l3.itworkscdn.net/smcquranlive/quranradiolive/icecast.audio","الإمارات","United Arab Emirates"},
        {"http://stream.skynewsarabia.com/hls/sna.m3u8","الإمارات","United Arab Emirates"},
        {"http://webradio1.tda.dz:8001/Coran_64K.mp3","الجزائر","Algeria"},
        {"http://stream.zeno.fm/fukomobrbxbtv","الجزائر","Algeria"},
        {"http://edge.mixlr.com/channel/rumps","اليمن","Yemen"},
        {"http://edge.mixlr.com/channel/kijwr","اليمن","Yemen"},
        {"http://edge.mixlr.com/channel/boaht","اليمن","Yemen"},
        {"http://dc5.serverse.com/proxy/pbmhbvxs/stream","اليمن","Yemen"},
        {"http://c30.radioboss.fm:18267/stream","اليمن","Yemen"},
        {"http://r.fm-radio.net/bndr","اليمن","Yemen"},
        {"http://r.fm-radio.net/adania","اليمن","Yemen"},
        {"http://node-24.zeno.fm/542gubz258quv","اليمن","Yemen"},
        {"http://node-23.zeno.fm/b67qheuk54zuv","اليمن","Yemen"},
        {"http://ring.streamerr.co/listen/quran_kareem/radio.mp3","اليمن","Yemen"},
        {"http://radio.al7eah.net/8034/stream","اليمن","Yemen"},
        {"http://stream.zeno.fm/dwxw3p9vea0uv","لبنان","Lebanon"},
        {"http://l3.itworkscdn.net/itwaudio/9054/stream","لبنان","Lebanon"},
        {"http://l3.itworkscdn.net/itwaudio/9044/stream","لبنان","Lebanon"},
        {"http://montecarlodoualiya128k.ice.infomaniak.ch/mc-doualiya.mp3","فرنسا","France"},
        {"http://radio-trtarabi.medya.trt.com.tr/master.m3u8","تركيا","Turkey"},
        {"http://stream.live.vc.bbcmedia.co.uk/bbc_arabic_radio","بريطانيا","United Kingdom"},
        {"http://live-hls-web-aja.getaj.net/AJA/06.m3u8","قطر","Qatar"},
        {"http://live.kwikmotion.com/qmcqatarradiolive/qatarradio/playlist.m3u8","قطر","Qatar"},
        {"http://jeishfm-alrayamedia.radioca.st/;","الأردن","Jordan"},
        {"http://tv.elyssatv.com/radio/live.mp3","تونس","Tunisia"},
        {"http://c2.radioboss.fm:8961/stream","فلسطين","Palestine"},
        {"http://cdn.live.easybroadcast.io/medi1radio/Soufi","المغرب","Morocco"},
        {"http://tijaniyyah.asuscomm.com:8000/stream/3/","السودان","Sudan"}};
    static java.util.Map<String,String> ctryMap;
    static String ctryOf(String url) {
        if (ctryMap == null) { ctryMap = new java.util.HashMap<>(); for (String[] r : CTRY) ctryMap.put(r[0], r[1] + " " + r[2]); }
        String v = ctryMap.get(url); return v == null ? "" : v;
    }
    static boolean EN = false; static int DIR = View.LAYOUT_DIRECTION_RTL;
        static long lastFeedAt = 0, lastUpd = 0; static boolean updShown = false;
    static void initLang(Context c) {
        String l = c.getSharedPreferences("yfm", MODE_PRIVATE).getString("lang", "");
        if (l.isEmpty()) l = Locale.getDefault().getLanguage().equals("ar") ? "ar" : "en";
        EN = l.equals("en"); DIR = EN ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL;
    }
    static String T(String ar, String en) { return EN ? en : ar; }
    static final String[][] CD = {{"الكل","All"},{"المفضلة","Favorites"},{"الأكثر استماعاً","Most listened"},{"المضافة","Added"},{"يمنية","Yemeni"},{"قرآن","Quran"},{"أخبار","News"},{"رياضة","Sports"},{"موسيقى","Music"},{"محاضرات","Lectures"},{"اناشيد","Nasheeds"},{"القراء","Reciters"},{"ترجمات","Translations"},{"إذاعات","Stations"},{"صوفية","Sufi"},{"ابتهالات","Supplications"},{"أخرى","Other"},{"دوريات ومسابقات أخرى","Other leagues and cups"},{"منوعة","Variety"},{"دينية","Religious"},{"إخبارية","News"},{"رياضية","Sports"},{"أفلام","Movies"},{"إذاعات القرآن","Quran stations"}};
    static String cd(String k) { if (EN) { String e = CATEN.get(k); if (e != null && !e.isEmpty()) return e; for (String[] x : CD) if (x[0].equals(k)) return x[1]; int i = k.indexOf(" > "); if (i > 0) return cd(k.substring(0, i)) + " > " + cd(k.substring(i + 3)); } return k; }
    static String reason(Exception e) {
        if (e instanceof UnknownHostException || e instanceof ConnectException) return T("لا يوجد اتصال بالإنترنت", "no internet connection");
        if (e instanceof SocketTimeoutException) return T("انتهت مهلة الاتصال", "connection timed out");
        String m = e.getMessage(); return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }
    static void applyTheme(boolean light) {
        LIGHT = light;
        if (light) { BG = Color.parseColor("#F4F1EA"); CARD = Color.WHITE; LINE = Color.parseColor("#D8D2C4"); TXT = Color.parseColor("#1B1F3A"); DIM = Color.parseColor("#6B6F85"); }
        else { BG = Color.parseColor("#0A0F2C"); CARD = Color.parseColor("#141B45"); LINE = Color.parseColor("#263063"); TXT = Color.WHITE; DIM = Color.parseColor("#9AA5CE"); }
    }
    static final String[] TABS = {"الراديو", "إذاعات", "القرآن", "الجدول", "القنوات"}, TABS_EN = {"Home", "Stations", "Quran", "Schedule", "Channels"};
    static final int[] SLEEP = {0, 15, 30, 45, 60, 90, 120};

    final List<JSONObject> all = new ArrayList<>();           // feed stations + custom
    final List<JSONObject> customs = new ArrayList<>();
    final Set<String> favs = new LinkedHashSet<>();
    List<JSONObject> queue = new ArrayList<>();
    final ExecutorService pool = Executors.newFixedThreadPool(3);
    final Handler ui = new Handler(Looper.getMainLooper());
    SharedPreferences sp;

    FrameLayout root; LinearLayout[] panes = new LinearLayout[5]; ScrollView[] scrolls = new ScrollView[5];
    Runnable searchRun, quranRun;
    boolean bootApplied = false;   // bootstrap carried brand + flags, so the separate calls are skipped
    int tab = 0; String curTab = "t_radio"; boolean tabsInit = false; FrameLayout contentFrame; LinearLayout navRow; HorizontalScrollView navScroll;
    static final String MANGO_ID = "xmango1"; boolean mangoOn = false; MangoTab mango;
    static final String LINKS_ID = "xlinks1";
    boolean linksEn = false;                                  // the site file's flag: the SECTION shows only when on
    org.json.JSONArray linkItems = new org.json.JSONArray();   // the published links, as the site sends them
    final java.util.Set<String> selLists = new java.util.HashSet<>();   // which import lists are ticked
    boolean selListsInit = false;

    /** Imported lists live in memory only: they never touch the disk, and they are gone when the app ends. */
    org.json.JSONArray memLists = new org.json.JSONArray();
    org.json.JSONArray lists() { return memLists; }
    /** Every import is kept as a named list, so the tab can show and tick them. */
    /** Keeps only what is new: same link (query string ignored) or same name is dropped. Returns what it kept. */
    java.util.List<String[]> saveList(java.util.List<String[]> items) {
        if (items == null || items.isEmpty()) return new java.util.ArrayList<>();
        java.util.Set<String> urls = new java.util.HashSet<>(), names = new java.util.HashSet<>();
        org.json.JSONArray have = lists();
        for (int i = 0; i < have.length(); i++) {
            org.json.JSONObject o = have.optJSONObject(i); if (o == null) continue;
            org.json.JSONArray arr = o.optJSONArray("items"); if (arr == null) continue;
            for (int k = 0; k < arr.length(); k++) {
                org.json.JSONArray one = arr.optJSONArray(k); if (one == null) continue;
                urls.add(Mango.norm(one.optString(1, "")));
                String n = one.optString(0, "").trim().toLowerCase(java.util.Locale.US);
                if (!n.isEmpty()) names.add(n);
            }
        }
        java.util.List<String[]> keep = new java.util.ArrayList<>();
        int dup = 0;
        for (String[] it : items) {
            String u = Mango.norm(it[1]), n = it[0].trim().toLowerCase(java.util.Locale.US);
            if (u.isEmpty() || urls.contains(u) || (!n.isEmpty() && names.contains(n))) { dup++; continue; }
            urls.add(u); if (!n.isEmpty()) names.add(n);
            keep.add(it);
        }
        if (dup > 0) Toast.makeText(this, T("تجاهلت " + dup + " مكرراً", "Skipped " + dup + " duplicates"), Toast.LENGTH_SHORT).show();
        if (keep.isEmpty()) return keep;
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            String id = String.valueOf(System.currentTimeMillis());
            o.put("id", id);
            o.put("name", new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date()));
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String[] it : keep) {
                org.json.JSONArray one = new org.json.JSONArray(); one.put(it[0]); one.put(it[1]);
                one.put(it.length > 2 && "1".equals(it[2]) ? 1 : 0);
                arr.put(one);
            }
            o.put("items", arr);
            memLists.put(o);
            selLists.add(id);
        } catch (Throwable ignored) {}
        return keep;
    }
    /** Processor chosen for a device (by sn); "general" until someone says otherwise. */
    String devProc(String sn) {
        try {
            org.json.JSONObject j = new org.json.JSONObject(sp.getString("mmdevproc", "{}"));
            String p = j.optString(sn, "");
            return p.isEmpty() ? "general" : p;
        } catch (Throwable t) { return "general"; }
    }
    void setDevProc(String sn, String proc) {
        try {
            org.json.JSONObject j = new org.json.JSONObject(sp.getString("mmdevproc", "{}"));
            j.put(sn, proc);
            sp.edit().putString("mmdevproc", j.toString()).apply();
        } catch (Throwable ignored) {}
    }
    final Map<String, ScrollView> cScroll = new HashMap<>(); final Map<String, LinearLayout> cPane = new HashMap<>(); final Map<String, TextView> navMap = new LinkedHashMap<>(); final Map<String, String[]> cst = new HashMap<>();
    // radio tab
    TextView nextFail, dsToggle, dsUse; String rBase = ""; long dsBase = -1, dsWarnAt = 50L << 20; boolean dsAsked = false;
    TextView liveBtn; View muteBtn, tokenBtn; String undoUrl = ""; int undoDelay = 0; Runnable undoExpire;
    TextView delayBtn, rName, rState, rCount, rCountry, rDate, favBtn, sleepBtn, playBtn;
    WaveView wave; ImageView logoDisc;
    // stations tab
    String chipAll = "الكل", quranQ = "", allQ = ""; LinearLayout allChips, allList, quranList;
    // private stations from the token service: merged into the normal list, read-only, memory only
    List<JSONObject> privRows; boolean privBusy, privDone;
    // schedule
    int mday = 0; LinearLayout matchesBox, dayChips; TextView matchHead;
    final Map<String, List<JSONObject>> mcache = new HashMap<>();
    // tv
    List<JSONObject> tv = new ArrayList<>(); String tvCat = "رياضية"; LinearLayout tvChips, tvList;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    TextView tv(String t, int s, int c, boolean b) { TextView v = new TextView(this); v.setText(t); v.setTextSize(s); v.setTextColor(c); if (b) v.setTypeface(Typeface.DEFAULT_BOLD); return v; }
    void box(View v, int fill, int stroke, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(fill); g.setCornerRadius(dp(r)); g.setStroke(dp(1), stroke); v.setBackground(g); }
    LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    LinearLayout.LayoutParams lpm(int w, int h, int l, int t, int r, int b) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h); p.setMargins(dp(l), dp(t), dp(r), dp(b)); return p; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        CrashLog.install(getApplicationContext());
        initLang(this);
        sp = getSharedPreferences("yfm", MODE_PRIVATE);
        // one-time: older builds kept imported lists and their link tags on the device; 1.31 keeps lists in memory only
        if (!sp.getBoolean("wiped_131", false)) { sp.edit().remove("mmlists").remove("mmtags").putBoolean("wiped_131", true).apply(); }
        applyTheme(sp.getBoolean("light", false));
        String lastTab = sp.getString("last_tab", "");
        if (!lastTab.isEmpty()) curTab = lastTab;
        ORANGE = sp.getInt("accent", ORANGE);
        try {
            JSONArray a = new JSONArray(sp.getString("customs", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject c = a.getJSONObject(i);
                String cu = c.optString("url", "");
                if (cu.startsWith("https://")) { try { c.put("url", Urls.http(cu)); } catch (Throwable ignored) {} }
                customs.add(c);
            }
        } catch (Exception ignored) {}
        favs.addAll(sp.getStringSet("favs", new HashSet<>()));
        try { JSONArray a = new JSONArray(readAll(getResources().openRawResource(R.raw.tv_list))); for (int i = 0; i < a.length(); i++) tv.add(a.getJSONObject(i)); } catch (Exception ignored) {}

        root = new FrameLayout(this); root.setLayoutDirection(DIR); root.setBackgroundColor(BG);
        LinearLayout main = new LinearLayout(this); main.setOrientation(LinearLayout.VERTICAL); root.addView(main, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(dp(13), dp(8), dp(13), dp(8)); head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView title = tv(T("راديو يمان  |  Yaman FM", "Yaman FM Radio"), 14, TXT, true); title.setGravity(Gravity.CENTER); box(title, CARD, LINE, 21); title.setPadding(dp(8), dp(8), dp(8), dp(8)); title.setSingleLine(true); title.setLayoutDirection(DIR);
        TextView th = tv(LIGHT ? "☀" : "☾", 18, TXT, true); th.setGravity(Gravity.CENTER); box(th, CARD, LINE, 21);
        th.setContentDescription(T(LIGHT ? "الوضع الفاتح" : "الوضع الداكن", LIGHT ? "Light mode" : "Dark mode")); th.setOnClickListener(v -> { sp.edit().putBoolean("light", !LIGHT).apply(); recreateKeepTab(); });
        head.addView(th, lpm(dp(43), dp(43), 0, 0, 0, 0));
        TextView pal = tv("\ud83c\udfa8", 14, TXT, true); pal.setGravity(Gravity.CENTER); box(pal, CARD, LINE, 21);
        pal.setContentDescription(T("\u0644\u0648\u0646 \u0627\u0644\u062a\u0637\u0628\u064a\u0642", "App color")); pal.setOnClickListener(v -> accentDialog());
        head.addView(pal, lpm(dp(43), dp(43), 0, 0, 0, 0));
        head.addView(title, lpm(0, -2, 8, 0, 8, 0)); ((LinearLayout.LayoutParams) title.getLayoutParams()).weight = 1;
        TextView lang = tv(EN ? "ع" : "EN", EN ? 20 : 16, ORANGE, true); lang.setGravity(Gravity.CENTER); box(lang, CARD, ORANGE, 21);
        lang.setContentDescription(EN ? "التبديل إلى العربية" : "Switch to English"); lang.setOnClickListener(v -> { sp.edit().putString("lang", EN ? "ar" : "en").apply(); recreateKeepTab(); });
        head.addView(lang, lpm(dp(43), dp(43), 0, 0, 0, 0));
        main.addView(head, lp(-1, -2));
        annBar = new LinearLayout(this); annBar.setGravity(Gravity.CENTER_VERTICAL); annBar.setPadding(dp(13), dp(8), dp(13), dp(8)); annBar.setLayoutDirection(DIR); box(annBar, 0x33F26522, ORANGE, 13); annBar.setVisibility(View.GONE);
        main.addView(annBar, lpm(-1, -2, 13, 0, 13, 5));

        FrameLayout content = new FrameLayout(this); contentFrame = content; main.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        for (int i = 0; i < 5; i++) {
            ScrollView sv = new ScrollView(this); sv.setFillViewport(false); LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(13), dp(5), dp(13), dp(13));
            sv.addView(col); content.addView(sv, new FrameLayout.LayoutParams(-1, -1)); panes[i] = col; scrolls[i] = sv; pull(sv);
        }
        buildRadio(); buildStations(); buildQuran(); buildSchedule(); buildTv();

        navScroll = new HorizontalScrollView(this); navScroll.setHorizontalScrollBarEnabled(false); navScroll.setFillViewport(false); navScroll.setBackgroundColor(CARD); navScroll.setLayoutDirection(DIR);
        navRow = new LinearLayout(this); navRow.setPadding(dp(5), dp(5), dp(5), dp(5)); navScroll.addView(navRow, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout nav = new LinearLayout(this); nav.addView(navScroll, new LinearLayout.LayoutParams(-1, -2));
        main.addView(nav, lp(-1, -2));
        buildTvOverlay(); buildAbout(); buildAdmin();
        setContentView(root);
        readSiteCache(); applySite();
        loadFlags();

        readCache(); loadFeed(false); loadCountry(); tickDate(); checkUpdate(false);
        ui.postDelayed(bgLoop, 30 * 60000L);
    }
    @Override protected void onResume() {
        super.onResume(); Token.onAppResume(); resumeInstall(); PlayerService.listener = this; ui.removeCallbacks(sleepLoop); ui.post(sleepLoop); if (recBtn != null) recTick.run(); onState(PlayerService.curName, PlayerService.state); tickDate();
        long now = System.currentTimeMillis();
        loadFeed(false);
        checkUpdate(false);
    }
    @Override protected void onPause() { super.onPause(); if (PlayerService.listener == this) PlayerService.listener = null; stopRecPlay(); }

    float pullY = -1;
    void pull(final ScrollView sv) {
        sv.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: pullY = sv.getScrollY() == 0 ? e.getY() : -1; break;
                case MotionEvent.ACTION_MOVE: if (pullY < 0 && sv.getScrollY() == 0) pullY = e.getY(); break;
                case MotionEvent.ACTION_UP: if (pullY >= 0 && e.getY() - pullY > dp(110) && sv.getScrollY() == 0) doRefresh(); pullY = -1; break;
                case MotionEvent.ACTION_CANCEL: pullY = -1; break;
            }
            return false;
        });
    }
    /** Theme, language and accent rebuild the screen; the tab the user was on comes back with it. */
    void recreateKeepTab() { try { sp.edit().putString("last_tab", curTab).apply(); } catch (Throwable ignored) {} recreate(); }

    /** Cheap check before a request, so a dead connection is a message and not a half-minute wait. */
    boolean online() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) { return true; }
    }

    void doRefresh() { Toast.makeText(this, T("جاري تحديث القائمة...", "Refreshing the list..."), Toast.LENGTH_SHORT).show(); loadFeed(true); mcache.clear(); if (tab == 3) loadMatches(); if (curTab.equals(LINKS_ID)) loadLinks(); }

    void showTab(int i) { showTabId(IDS[i]); }
    void showTabId(String id) {
        curTab = id; tab = idxOf(id);
        for (int k = 0; k < 5; k++) scrolls[k].setVisibility(IDS[k].equals(id) ? View.VISIBLE : View.GONE);
        for (Map.Entry<String, ScrollView> e : cScroll.entrySet()) e.getValue().setVisibility(e.getKey().equals(id) ? View.VISIBLE : View.GONE);
        for (Map.Entry<String, TextView> e : navMap.entrySet()) { TextView t = e.getValue(); boolean on = e.getKey().equals(id); t.setTextColor(on ? Color.WHITE : DIM); tintTabIcon(t, on ? Color.WHITE : DIM); if (on) box(t, ORANGE, ORANGE, 13); else t.setBackground(null); }
        if (id.equals("t_sched") && matchesBox.getChildCount() == 0) loadMatches();
        if (id.equals(LINKS_ID)) loadLinks();
        if (id.equals("t_all")) renderAll(); if (id.equals("t_quran")) renderQuran(); if (id.equals("t_tv")) renderTv(); if (isCustomId(id)) renderCustom(id);
        final TextView nt = navMap.get(id);
        if (nt != null) ui.post(() -> {
            int w = navScroll.getWidth(), l = nt.getLeft(), r = l + nt.getWidth();
            if (l < navScroll.getScrollX()) navScroll.smoothScrollTo(l, 0);
            else if (r > navScroll.getScrollX() + w) navScroll.smoothScrollTo(r - w, 0);
        });
    }
    String siteHome = "";
    String homeTab() { return visIds.isEmpty() ? "t_radio" : (visIds.contains(siteHome) ? siteHome : (visIds.contains("t_radio") ? "t_radio" : visIds.get(0))); }

    // ================= site.json (tabs, texts, leagues) =================
    static final String[] IDS = {"t_radio", "t_all", "t_quran", "t_sched", "t_tv"};
    static int idxOf(String id) { for (int i = 0; i < 5; i++) if (IDS[i].equals(id)) return i; return -1; }
    static boolean isCustomId(String id) { return id != null && id.matches("^x[a-z0-9]{4,10}$"); }
    static String topOf(String c) { int i = c.indexOf(" > "); return i > 0 ? c.substring(0, i) : c; }
    JSONArray siteTabs, siteLeagues; JSONObject stx = new JSONObject(); boolean leaguesCustom = false;
    final List<String> visIds = new ArrayList<>(); final List<String> tvCatsOrder = new ArrayList<>();
    String tx(String k) { return stx.optString(EN ? k + "_en" : k, "").trim(); }
    static final Map<String, String> CATEN = new HashMap<>();
    static String enOr(JSONObject o, String k, String ke) { String e = EN ? o.optString(ke, "").trim() : ""; return e.isEmpty() ? o.optString(k) : e; }
    JSONObject tabObj(String id) { if (siteTabs != null) for (int i = 0; i < siteTabs.length(); i++) { JSONObject t = siteTabs.optJSONObject(i); if (t != null && id.equals(t.optString("id"))) return t; } return null; }
    List<String> tabCats(String id) { JSONObject t = tabObj(id); if (t == null) return null; JSONArray a = t.optJSONArray("cats"); if (a == null || a.length() == 0) return null; List<String> l = new ArrayList<>(); for (int i = 0; i < a.length(); i++) l.add(a.optString(i)); return l; }
    boolean parseSite(String body) {
        try { JSONObject j = new JSONObject(body); JSONArray t = j.optJSONArray("tabs"); if (t == null || t.length() == 0) return false;
            siteTabs = t; siteHome = j.optString("home", ""); JSONObject x = j.optJSONObject("texts"); stx = x == null ? new JSONObject() : x; siteLeagues = j.optJSONArray("leagues"); leaguesCustom = j.optBoolean("custom", false);
            CATEN.clear(); JSONObject ce = j.optJSONObject("catsEn"); if (ce != null) { java.util.Iterator<String> it = ce.keys(); while (it.hasNext()) { String k = it.next(); String v = ce.optString(k, "").trim(); if (!v.isEmpty()) CATEN.put(k, v); } } return true;
        } catch (Exception e) { return false; }
    }
    boolean parseTv(String body) {
        try { JSONObject j = new JSONObject(body); JSONArray a = j.optJSONArray("channels"); if (a == null || a.length() == 0) return false;
            List<JSONObject> n = new ArrayList<>(); for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); if (o.optString("u").startsWith("http")) n.add(o); }
            if (n.isEmpty()) return false; tv.clear(); tv.addAll(n);
            tvCatsOrder.clear(); JSONArray c = j.optJSONArray("cats"); if (c != null) for (int i = 0; i < c.length(); i++) { String k = c.optString(i, "").trim(); if (!k.isEmpty() && !tvCatsOrder.contains(k)) tvCatsOrder.add(k); }
            return true;
        } catch (Exception e) { return false; }
    }
    void readSiteCache() {
        try { File f = new File(getFilesDir(), "site.cache"); if (f.exists()) parseSite(readAll(new FileInputStream(f))); } catch (Exception ignored) {}
        try { File f = new File(getFilesDir(), "tv.cache"); if (f.exists()) parseTv(readAll(new FileInputStream(f))); } catch (Exception ignored) {}
    }
    void saveFile(String name, String body) { try (FileOutputStream o = new FileOutputStream(new File(getFilesDir(), name))) { o.write(body.getBytes("UTF-8")); } catch (Exception ignored) {} }
    void loadSite(boolean manual) {
        long now = System.currentTimeMillis(), last = sp.getLong("site_at", 0);
        if (now - bootAt < 5 * 60000L) return;          // bootstrap just brought the same content
        if (!manual && now >= last && now - last < 5 * 60000L) return;
        sp.edit().putLong("site_at", now).apply();
        pool.execute(() -> {
            String sb = null, tb = null; long q = System.currentTimeMillis() / 30000;
            try { String b = get(SITE + "site.json?_t=" + q); if (b.trim().startsWith("{")) sb = b; } catch (Exception ignored) {}
            try { String b = get(SITE + "tv.json?_t=" + q); if (b.trim().startsWith("{")) tb = b; } catch (Exception ignored) {}
            final String fs = sb, ft = tb;
            ui.post(() -> {
                boolean ch = false;
                if (fs != null && parseSite(fs)) { saveFile("site.cache", fs); ch = true; }
                if (ft != null && parseTv(ft)) { saveFile("tv.cache", ft); ch = true; }
                if (ch) applySite();
            });
        });
    }
    void applySite() {
        List<String> ids = new ArrayList<>(); final Map<String, String> names = new HashMap<>(); Set<String> seen = new HashSet<>();
        if (siteTabs != null) for (int i = 0; i < siteTabs.length(); i++) { JSONObject t = siteTabs.optJSONObject(i); if (t == null) continue; String id = t.optString("id");
            if (idxOf(id) < 0 && !isCustomId(id)) continue; if (!seen.add(id)) continue; names.put(id, (EN && !t.optString("en", "").trim().isEmpty()) ? t.optString("en").trim() : t.optString("name", "").trim()); if (t.optBoolean("show", true)) ids.add(id); }
        for (String id : IDS) if (!seen.contains(id)) ids.add(id);
        if (ids.isEmpty()) ids.add("t_radio");
        visIds.clear(); visIds.addAll(ids);
        for (String id : ids) if (isCustomId(id) && !cPane.containsKey(id)) {
            ScrollView sv = new ScrollView(this); sv.setFillViewport(false); LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(13), dp(5), dp(13), dp(13));
            sv.addView(col); contentFrame.addView(sv, new FrameLayout.LayoutParams(-1, -1)); sv.setVisibility(View.GONE); cPane.put(id, col); cScroll.put(id, sv); pull(sv);
        }
        navRow.removeAllViews(); navMap.clear(); boolean many = ids.size() > 5;
        final int navPad = dp(5);
        final int screenW = getResources().getDisplayMetrics().widthPixels;
        final int cols = Math.max(5, ids.size() + (mangoOn ? 2 : 1));
        final int tabW = Math.max(dp(64), (screenW - navPad * 2) / cols);
        for (final String id : ids) {
            int ix = idxOf(id); String nm = names.containsKey(id) ? names.get(id) : "";
            String label = ix >= 0 ? (EN ? (nm.isEmpty() ? TABS_EN[ix] : nm) : (nm.isEmpty() ? TABS[ix] : nm)) : (nm.isEmpty() ? id : nm);
            TextView t = tv(label, 12, DIM, true); t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setMaxLines(1);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END); t.setPadding(dp(4), dp(5), dp(4), dp(5));
            int tic = tabIconRes(id); if (tic != 0) { t.setCompoundDrawablesWithIntrinsicBounds(0, tic, 0, 0); t.setCompoundDrawablePadding(dp(2)); } tintTabIcon(t, DIM);
            t.setOnClickListener(v -> showTabId(id));
            navRow.addView(t, new LinearLayout.LayoutParams(tabW, -2));
            navMap.put(id, t);
        }
        ensureLinksPane();
        {
            TextView lt = tv(T("روابط", "Links"), 14, DIM, true); lt.setGravity(Gravity.CENTER); lt.setSingleLine(true);
            lt.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_tab_links, 0, 0); lt.setCompoundDrawablePadding(dp(2)); tintTabIcon(lt, DIM);
            lt.setPadding(many ? dp(13) : 0, dp(8), many ? dp(13) : 0, dp(8));
            lt.setOnClickListener(v -> showTabId(LINKS_ID));
            lt.setTextSize(12); lt.setMaxLines(1); lt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            navRow.addView(lt, new LinearLayout.LayoutParams(tabW, -2));
            navMap.put(LINKS_ID, lt);
        }
        if (mangoOn) {
            TextView mt = tv(T("مانجو", "Mango"), 14, DIM, true); mt.setGravity(Gravity.CENTER); mt.setSingleLine(true);
            mt.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_tab_mango, 0, 0); mt.setCompoundDrawablePadding(dp(2)); tintTabIcon(mt, DIM);
            mt.setPadding(many ? dp(13) : 0, dp(8), many ? dp(13) : 0, dp(8));
            mt.setOnClickListener(v -> showTabId(MANGO_ID));
            mt.setTextSize(12); mt.setMaxLines(1); mt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            navRow.addView(mt, new LinearLayout.LayoutParams(tabW, -2));
            navMap.put(MANGO_ID, mt);
        }
        if (!tabsInit || !(ids.contains(curTab) || curTab.equals(MANGO_ID) || curTab.equals(LINKS_ID))) curTab = homeTab();
        tabsInit = true;
        applyTexts(); renderAll(); renderQuran();
        showTabId(curTab);
        if (curTab.equals("t_sched")) loadMatches();
    }
    TextView schedFt, tvFt, tvHeadTv, allFt;
    void applyTexts() {
        if (schedFt != null) { String v = tx("schedfooter"); schedFt.setText(v.isEmpty() ? T("المباريات من واجهة ESPN العامة المجانية. بتوقيت مكة المكرمة وغرينيتش.","Matches from the free public ESPN API. Times in Makkah time and GMT.") : v); }
        if (tvFt != null) { String v = tx("tvfooter"); tvFt.setText(v.isEmpty() ? T("القنوات من قوائم عامة مجانية، وقد لا يعمل بعضها خارج بلد البث.","Channels come from free public lists, and some may not work outside their home country.") : v); }
        if (tvHeadTv != null) { String v = tx("tvhead"); tvHeadTv.setText(v.isEmpty() ? T("📺 القنوات","📺 Channels") : "📺 " + v); }
        if (allFt != null) { String f = tx("footer"), em = tx("email"); String v = (f + (em.isEmpty() ? "" : " " + em)).trim(); allFt.setText(v); allFt.setVisibility(v.isEmpty() ? View.GONE : View.VISIBLE); }
    }

    /** Meta Mango is behind a flag on the site: without it the tab does not exist at all. */
    void loadFlags() {
        if (bootApplied) return;   // bootstrap carries them
        pool.execute(() -> {
            boolean on = false;
            try {
                String b = get(SITE + "api/commentaries.json?_t=" + (System.currentTimeMillis() / 60000));
                org.json.JSONObject j = new org.json.JSONObject(b);
                on = j.optBoolean("mango", false);
            } catch (Throwable ignored) {}
            final boolean f = on;
            ui.post(() -> { if (f != mangoOn) { mangoOn = f; if (f) ensureMangoPane(); applySite(); } });
        });
    }
    void ensureMangoPane() {
        if (cPane.containsKey(MANGO_ID)) return;
        ScrollView sv = new ScrollView(this); sv.setFillViewport(false);
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col); contentFrame.addView(sv, new FrameLayout.LayoutParams(-1, -1)); sv.setVisibility(View.GONE);
        cPane.put(MANGO_ID, col); cScroll.put(MANGO_ID, sv); pull(sv);
        mango = new MangoTab(this, YamanSession.get(this), false); mango.restoreManualCountry(""); mango.build(col);
    }
    /** The published links from the site: fetched when the tab opens, never cached. */
    void loadLinks() {
        pool.execute(() -> {
            boolean en = false; org.json.JSONArray items = new org.json.JSONArray();
            try {
                String b = getFresh(SITE + "api/copy-links.json?_t=" + System.currentTimeMillis());
                org.json.JSONObject j = new org.json.JSONObject(b);
                en = j.optBoolean("enabled", false);
                if (j.optJSONArray("items") != null) items = j.optJSONArray("items");
            } catch (Throwable ignored) {}
            final boolean f = en; final org.json.JSONArray it = items;
            ui.post(() -> { linksEn = f; linkItems = it; renderLinks(); });
        });
    }
    void ensureLinksPane() {
        if (cPane.containsKey(LINKS_ID)) return;
        ScrollView sv = new ScrollView(this); sv.setFillViewport(false);
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(13), dp(5), dp(13), dp(13));
        sv.addView(col); contentFrame.addView(sv, new FrameLayout.LayoutParams(-1, -1)); sv.setVisibility(View.GONE);
        cPane.put(LINKS_ID, col); cScroll.put(LINKS_ID, sv); pull(sv);
        renderLinks();
    }
    TextView linkBtn(String label) {
        TextView t = tv(label, 13, ORANGE, true); t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(8), dp(12), dp(8)); box(t, CARD, ORANGE, 13);
        return t;
    }
    TextView procChip(String label, boolean on, android.view.View.OnClickListener click) {
        TextView t = tv(label, 12, on ? Color.WHITE : DIM, on);
        t.setPadding(dp(11), dp(6), dp(11), dp(6));
        box(t, on ? ORANGE : CARD, on ? ORANGE : LINE, 15);
        t.setOnClickListener(click);
        return t;
    }
    /** "# ipaudio: 0|k|" then "0|name|url#" for every link of that processor; saved as a file and shared. */
    /** Hands the chosen processor's links to the Meta Mango import (same dedupe and progress screens). */
    void uploadProc(java.util.List<String[]> rows, java.util.List<String> fromLists) {
        if (mango == null) { Toast.makeText(this, T("افتح تبويب ميتا مانجو أولاً", "Open the Meta Mango tab first"), Toast.LENGTH_LONG).show(); return; }
        showTabId(MANGO_ID);
        mango.uploadLinks(rows, fromLists);
    }
    void openSettingsTab() { Toast.makeText(this, T("أضف رمز Yaman FM من الإعدادات", "Add your Yaman FM token in Settings"), Toast.LENGTH_LONG).show(); }
    void copyText(String s) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Yaman FM", s));
            Toast.makeText(this, T("تم النسخ", "Copied"), Toast.LENGTH_SHORT).show();
        } catch (Throwable t) { Toast.makeText(this, T("تعذر النسخ", "Couldn't copy"), Toast.LENGTH_SHORT).show(); }
    }
    // ================= the admin screen =================
    FrameLayout adminOverlay; LinearLayout adminGrid, adminContentPane;
    ScrollView adminGridScroll, adminContentScroll; AdminSite adminSite; int adminCard = 0;

    void buildAdmin() {
        adminOverlay = new FrameLayout(this); adminOverlay.setBackgroundColor(BG); adminOverlay.setVisibility(View.GONE);
        adminOverlay.setClickable(true); adminOverlay.setLayoutDirection(DIR);
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setBackgroundColor(BG);

        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(dp(13), dp(8), dp(13), dp(8)); head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView back = tv("\u2039 " + T("رجوع", "Back"), 13, ORANGE, true); back.setPadding(dp(13), dp(8), dp(13), dp(8)); box(back, CARD, ORANGE, 21);
        back.setOnClickListener(v -> adminBack());
        head.addView(back, lpm(-2, -2, 0, 0, 0, 0));
        TextView title = tv(T("الإدارة", "Admin"), 15, TXT, true); title.setGravity(Gravity.CENTER); title.setPadding(dp(10), dp(8), dp(10), dp(8)); box(title, CARD, LINE, 21);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(head, lp(-1, -2));

        FrameLayout cf = new FrameLayout(this); col.addView(cf, new LinearLayout.LayoutParams(-1, 0, 1f));
        adminGridScroll = new ScrollView(this); adminGridScroll.setFillViewport(false);
        adminGrid = new LinearLayout(this); adminGrid.setOrientation(LinearLayout.VERTICAL); adminGrid.setPadding(dp(13), dp(4), dp(13), dp(21));
        adminGridScroll.addView(adminGrid); cf.addView(adminGridScroll, new FrameLayout.LayoutParams(-1, -1));
        adminContentScroll = new ScrollView(this); adminContentScroll.setFillViewport(false); adminContentScroll.setVisibility(View.GONE);
        adminContentPane = new LinearLayout(this); adminContentPane.setOrientation(LinearLayout.VERTICAL); adminContentPane.setPadding(dp(13), dp(4), dp(13), dp(21));
        adminContentScroll.addView(adminContentPane); cf.addView(adminContentScroll, new FrameLayout.LayoutParams(-1, -1));

        adminOverlay.addView(col, new FrameLayout.LayoutParams(-1, -1));
        root.addView(adminOverlay, new FrameLayout.LayoutParams(-1, -1));
        fillAdminGrid();
    }

    /** The ten cards, in the order agreed: the two app tools first, then the site screens. */
    void fillAdminGrid() {
        adminGrid.removeAllViews();
        String[][] cards = {
            {T("الإذاعات", "Stations"), T("إضافة وتعديل وحذف إذاعات الموقع وأقسامها", "Add, edit and delete the site's stations and their sections")},
            {T("القنوات", "Channels"), T("قنوات التلفزيون وأقسامها وترتيبها", "The TV channels, their sections and their order")},
            {T("الروابط والتعليقات", "Links and commentaries"), T("روابط النسخ والتعليقات الصوتية في مكان واحد", "Copy links and audio commentaries in one place")},
            {T("الإعلان", "Announcement"), T("رسالة المستمعين", "The listeners' message")},
            {T("المستمعون", "Listeners"), T("الحسابات والتوكنات والمحطات الخاصة", "Accounts, tokens and private stations")},
            {T("الموقع", "The site"), T("التبويبات والنصوص والدوريات وأسماء الأقسام", "Tabs, texts, leagues and section names")},
            {T("الصيانة", "Maintenance"), T("النسخ والاسترجاع وفحص الروابط وكلمة السر", "Backups, restore, link check and password")},
            {T("الشعارات", "Logos"), T("شعار الزاوية وشعارات القنوات", "The corner mark and the channel logos")},
        };
        String[] need = {"st_add", "tv_edit", "site", "announce", "users", "site", "backups", "tv_edit"};
        for (int i = 0; i < cards.length; i++) {
            final int n = i + 1;
            boolean allowed = adminSite == null || need[i].isEmpty() || adminSite.can(need[i]) || adminSite.can("owner");
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL);
            c.setPadding(dp(13), dp(11), dp(13), dp(11)); box(c, CARD, LINE, 13);
            LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            TextView num = tv(String.valueOf(n), 12, ORANGE, true); num.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(CARD); g.setStroke(dp(1), ORANGE);
            num.setBackground(g);
            top.addView(num, lpm(dp(26), dp(26), 0, 0, 8, 0));
            top.addView(tv(cards[i][0], 15, TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
            TextView go = tv("\u2039", 16, DIM, true);
            top.addView(go, lpm(-2, -2, 6, 0, 0, 0));
            c.addView(top, lp(-1, -2));
            c.addView(tv(allowed ? cards[i][1] : T("لا صلاحية لهذا الحساب", "This account has no permission for it"), 11, DIM, false), lpm(-1, -2, 0, 4, 0, 0));
            if (allowed) c.setOnClickListener(v -> showAdminCard(n));
            else c.setAlpha(0.45f);
            adminGrid.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }
        // the last crash, readable and copyable from the phone: no logcat needed
        TextView err = tv(T("آخر خطأ", "Last error"), 11, DIM, true);
        err.setGravity(Gravity.CENTER); err.setPadding(dp(8), dp(8), dp(8), dp(8));
        err.setOnClickListener(v -> showLastError());
        adminGrid.addView(err, lpm(-1, -2, 0, 6, 0, 2));
        // the next cards (الموقع، المستمعون، الصيانة) are added when they are ready
        TextView oldp = tv(T("لوحة الموقع (احتياطية)", "The site's panel (fallback)"), 11, DIM, true);
        oldp.setGravity(Gravity.CENTER); oldp.setPadding(dp(8), dp(8), dp(8), dp(8));
        oldp.setOnClickListener(v -> { try { startActivity(new Intent(MainActivity.this, AdminPanel.class)); } catch (Exception ignored) {} });
        adminGrid.addView(oldp, lpm(-1, -2, 0, 6, 0, 4));
        if (adminSite != null && adminSite.signedIn()) {
            TextView out = tv(T("خروج من حساب الإدارة", "Sign out of the admin account"), 12, ORANGE, true);
            out.setGravity(Gravity.CENTER); out.setPadding(dp(8), dp(10), dp(8), dp(10));
            out.setOnClickListener(v -> { adminSite.signOut(); fillAdminGrid(); });
            adminGrid.addView(out, lpm(-1, -2, 0, 10, 0, 4));
        }
    }

    /** The last crash (or the one before it) as selectable text, so it can be copied and sent. */
    void showLastError() {
        String last = CrashLog.read(this, CrashLog.LAST);
        String prev = CrashLog.read(this, CrashLog.PREV);
        if (last.isEmpty() && prev.isEmpty()) {
            Toast.makeText(this, T("لا يوجد خطأ محفوظ", "No saved error"), Toast.LENGTH_SHORT).show();
            return;
        }
        String body = last.isEmpty() ? prev : last;
        final TextView t = tv(body, 10, TXT, false);
        t.setTextIsSelectable(true); t.setPadding(dp(11), dp(9), dp(11), dp(9));
        ScrollView sv = new ScrollView(this); sv.addView(t);
        new AlertDialog.Builder(this)
            .setTitle(T("آخر خطأ", "Last error"))
            .setView(sv)
            .setPositiveButton(T("إغلاق", "Close"), null)
            .setNeutralButton(T("نسخ", "Copy"), (d, w) -> copyText(body))
            .setNegativeButton(T("مسح", "Clear"), (d, w) -> { CrashLog.clear(this); Toast.makeText(this, T("مُسح", "Cleared"), Toast.LENGTH_SHORT).show(); })
            .show();
    }

    void openAdmin() {
        if (adminOverlay == null) buildAdmin();
        showAdminGrid();
        adminOverlay.setVisibility(View.VISIBLE); adminOverlay.bringToFront();
    }
    void closeAdmin() { if (adminOverlay != null) adminOverlay.setVisibility(View.GONE); }
    void showAdminGrid() {
        adminCard = 0;
        if (adminGridScroll != null) adminGridScroll.setVisibility(View.VISIBLE);
        if (adminContentScroll != null) adminContentScroll.setVisibility(View.GONE);
        fillAdminGrid();
    }
    /** Called by the Mango section when its first step's back is pressed. */
    void adminToGrid() { showAdminGrid(); }
    void adminBack() {
        if (adminCard != 0) { showAdminGrid(); return; }
        closeAdmin();
    }
    void showAdminCard(int n) {
        try { showAdminCardIn(n); }
        catch (Throwable t) {
            Toast.makeText(this, T("خطأ: ", "Error: ") + t.getClass().getSimpleName() + " — " + t.getMessage(), Toast.LENGTH_LONG).show();
            try { CrashLog.save(getApplicationContext(), Thread.currentThread(), t); } catch (Throwable ignored) {}
            showAdminGrid();
        }
    }
    void showAdminCardIn(int n) {
        adminCard = n;
        adminGridScroll.setVisibility(View.GONE);
        adminContentScroll.setVisibility(View.VISIBLE);
        adminContentPane.removeAllViews();
        adminContentPane.scrollTo(0, 0);
        if (adminSite == null) adminSite = new AdminSite(this);
        LinearLayout host = new LinearLayout(this); host.setOrientation(LinearLayout.VERTICAL);
        adminContentPane.addView(host, lp(-1, -2));
        adminSite.attach(host, n - 1);      // 1 stations, 2 channels, 3 links, 4 comments, 5 announcement
    }
    void renderLinks() {
        final LinearLayout pn = cPane.get(LINKS_ID); if (pn == null) return;
        pn.removeAllViews();
        if (linksEn) {
            // ================= Yaman FM's own links, from the site only (as in v1.30) =================
            java.util.List<String[]> site = new java.util.ArrayList<>();
            for (int i = 0; i < (linkItems == null ? 0 : linkItems.length()); i++) {
                org.json.JSONObject o = linkItems.optJSONObject(i); if (o == null) continue;
                String u = o.optString("url", "").trim(); if (!u.startsWith("http")) continue;
                site.add(new String[]{o.optString("name", o.optString("id", "")), u});
            }
            pn.addView(tv(T("روابط يمان (" + site.size() + ")", "Yaman FM links (" + site.size() + ")"), 15, TXT, true), lpm(-1, -2, 0, 0, 0, 2));
            pn.addView(tv(T("من الموقع — للنسخ والمشاركة فقط", "From the site — to copy and share only"), 11, DIM, false), lpm(-1, -2, 0, 0, 0, 6));
            if (site.isEmpty()) {
                pn.addView(tv(T("لا توجد روابط منشورة الآن", "No published links right now"), 12, DIM, false), lpm(-1, -2, 0, 0, 0, 6));
            } else {
                TextView copySite = linkBtn(T("نسخ الروابط", "Copy the links"));
                copySite.setOnClickListener(v -> {
                    java.util.List<String> us = new java.util.ArrayList<>();
                    for (String[] r : site) us.add(r[1]);
                    copyText(android.text.TextUtils.join("\n", us));
                });
                pn.addView(copySite, lpm(-1, -2, 0, 0, 0, 4));
                TextView copyNamed = linkBtn(T("نسخ مع الأسماء", "Copy with the names"));
                copyNamed.setOnClickListener(v -> {
                    java.util.List<String> us = new java.util.ArrayList<>();
                    for (String[] r : site) us.add(r[0] + " — " + r[1]);
                    copyText(android.text.TextUtils.join("\n", us));
                });
                pn.addView(copyNamed, lpm(-1, -2, 0, 0, 0, 6));
                for (String[] r : site) pn.addView(linkRow(r), lpm(-1, -2, 0, 4, 0, 4));
            }
            android.view.View div0 = new android.view.View(this); div0.setBackgroundColor(LINE);
            pn.addView(div0, lpm(-1, dp(1), 0, 12, 0, 12));
        }
        pn.addView(tv(T("قوائم الصوتيات", "Audio lists"), 17, TXT, true), lpm(-1, -2, 0, 5, 0, 6));
        pn.addView(tv(T("تبقى في الذاكرة حتى تُرفع إلى ميتا مانجو ثم تُحذف — لا شيء منها يُحفظ على الجهاز", "They stay in memory until they upload to Meta Mango, then they go — nothing is saved on the device"), 11, DIM, false), lpm(-1, -2, 0, 0, 0, 8));

        org.json.JSONArray ls = lists();
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (int i = 0; i < ls.length(); i++) { org.json.JSONObject o = ls.optJSONObject(i); if (o != null) ids.add(o.optString("id")); }
        if (!selListsInit) { selLists.clear(); selLists.addAll(ids); selListsInit = true; }
        selLists.retainAll(ids);
        if (selLists.isEmpty() && !ids.isEmpty()) selLists.addAll(ids);

        java.util.List<String[]> rows = new java.util.ArrayList<>();
        final java.util.List<org.json.JSONArray> refs = new java.util.ArrayList<>();
        for (int i = 0; i < ls.length(); i++) {
            org.json.JSONObject o = ls.optJSONObject(i); if (o == null || !selLists.contains(o.optString("id"))) continue;
            org.json.JSONArray arr = o.optJSONArray("items"); if (arr == null) continue;
            for (int k = 0; k < arr.length(); k++) {
                org.json.JSONArray one = arr.optJSONArray(k); if (one == null) continue;
                String nm = one.optString(0, ""), u = one.optString(1, "");
                if (u.startsWith("http")) { rows.add(new String[]{nm, u}); refs.add(one); }
            }
        }

        TextView imp = linkBtn(T("استيراد ملف (M3U أو ipaudio)", "Import a file (M3U or ipaudio)"));
        imp.setOnClickListener(v -> pickListFile());
        pn.addView(imp, lpm(-1, -2, 0, 0, 0, 4));
        TextView paste = linkBtn(T("لصق قائمة", "Paste a list"));
        paste.setOnClickListener(v -> pasteListDialog());
        pn.addView(paste, lpm(-1, -2, 0, 0, 0, 6));
        // The one upload control sits right under «Paste a list», as asked; no copy anywhere else.
        LinearLayout bar = new LinearLayout(this); bar.setOrientation(LinearLayout.HORIZONTAL);
        TextView up = tv(T("رفع إلى ميتا مانجو (" + rows.size() + ")", "Upload to Meta Mango (" + rows.size() + ")"), 13, Color.WHITE, true);
        up.setGravity(Gravity.CENTER); up.setPadding(dp(12), dp(11), dp(12), dp(11)); box(up, ORANGE, ORANGE, 13);
        final java.util.List<String> fromLists = new java.util.ArrayList<>(selLists);
        up.setOnClickListener(v -> {
            java.util.List<String[]> now = new java.util.ArrayList<>();
            for (org.json.JSONArray one : refs) now.add(new String[]{one.optString(0, ""), one.optString(1, "")});
            uploadProc(now, fromLists);
        });
        bar.addView(up, new LinearLayout.LayoutParams(-1, -2));
        pn.addView(bar, lpm(-1, -2, 0, 0, 0, 6));
        if (ls.length() == 0) {
            pn.addView(tv(T("لا توجد قوائم مستوردة بعد", "No imported lists yet"), 12, DIM, false), lpm(-1, -2, 0, 0, 0, 6));
        } else {
            for (int i = 0; i < ls.length(); i++) {
                org.json.JSONObject o = ls.optJSONObject(i); if (o == null) continue;
                final String id = o.optString("id");
                org.json.JSONArray arr = o.optJSONArray("items");
                int n = arr == null ? 0 : arr.length();
                LinearLayout rowL = new LinearLayout(this); rowL.setOrientation(LinearLayout.HORIZONTAL); rowL.setGravity(Gravity.CENTER_VERTICAL);
                rowL.addView(tv(T("استيراد", "Import") + " · " + o.optString("name", id) + "  (" + n + ")", 13, TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
                TextView del = tv(T("حذف", "Delete"), 12, 0xFFE05A4F, true);
                del.setPadding(dp(10), dp(4), dp(6), dp(4));
                del.setOnClickListener(v -> listDelete(id));
                rowL.addView(del, new LinearLayout.LayoutParams(-2, -2));
                pn.addView(rowL, lpm(-1, -2, 0, 0, 0, 4));
            }
        }

        final java.util.List<String[]> shown = rows;
        for (int i = 0; i < shown.size() && i < refs.size(); i++)
            pn.addView(linkEditRow(refs.get(i), shown.get(i)[1]), lpm(-1, -2, 0, 4, 0, 4));
    }
    /** Delete one imported list; no confirmation, as asked. */
    void listDelete(String id) {
        org.json.JSONArray ls = lists(), out = new org.json.JSONArray();
        for (int i = 0; i < ls.length(); i++) {
            org.json.JSONObject o = ls.optJSONObject(i);
            if (o == null || id.equals(o.optString("id"))) continue;
            out.put(o);
        }
        memLists = out;
        selLists.remove(id);
        renderLinks();
    }
    /**
     * After an upload: the links that made it are dropped from the lists they came from, and a list with nothing
     * left is removed entirely. Returns how many lists were removed.
     */
    int finishUpload(java.util.List<String> ids, java.util.Set<String> done) {
        int removed = 0;
        org.json.JSONArray ls = lists(), out = new org.json.JSONArray();
        for (int i = 0; i < ls.length(); i++) {
            org.json.JSONObject o = ls.optJSONObject(i); if (o == null) continue;
            if (ids == null || !ids.contains(o.optString("id"))) { out.put(o); continue; }
            org.json.JSONArray arr = o.optJSONArray("items"), keep = new org.json.JSONArray();
            if (arr != null) for (int k = 0; k < arr.length(); k++) {
                org.json.JSONArray one = arr.optJSONArray(k); if (one == null) continue;
                if (!done.contains(one.optString(1))) keep.put(one);
            }
            if (keep.length() == 0) { removed++; continue; }
            try { o.put("items", keep); } catch (Throwable ignored) {}
            out.put(o);
        }
        memLists = out;
        renderLinks();
        return removed;
    }
    /** The import button: a plain press opens the device files, a long press opens the paste box. */
    void pickListFile() {
        try {
            android.content.Intent it = new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT);
            it.setType("*/*"); it.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            startActivityForResult(android.content.Intent.createChooser(it, T("اختر ملف القائمة", "Pick a list file")), 80);
        } catch (Throwable t) { Toast.makeText(this, T("تعذر فتح الملفات", "Couldn't open files"), Toast.LENGTH_SHORT).show(); }
    }
    void pasteListDialog() {
        final EditText e = new EditText(this);
        e.setHint("0|اسم القناة|https://example/stream#"); e.setTextSize(12); e.setMinLines(8);
        new android.app.AlertDialog.Builder(this).setTitle(T("الصق نص القائمة", "Paste the list")).setView(e)
            .setPositiveButton(T("استيراد", "Import"), (d2, w) -> doImport(e.getText().toString()))
            .setNegativeButton(T("إلغاء", "Cancel"), null).show();
    }
    void doImport(String text) {
        java.util.List<String[]> items = Mango.parseLinks(text);
        if (items.isEmpty()) { Toast.makeText(this, T("لم أجد روابط في هذه القائمة", "No links found in this list"), Toast.LENGTH_LONG).show(); return; }
        java.util.List<String[]> fresh = saveList(items);
        selListsInit = true;
        renderLinks();
        if (fresh.isEmpty()) { Toast.makeText(this, T("كلها موجودة مسبقاً", "All of them are already there"), Toast.LENGTH_LONG).show(); return; }
        askUpload(fresh);
    }
    /** Right after the import: one button that does the upload, nothing else to choose. */
    void askUpload(final java.util.List<String[]> items) {
        final LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(18), dp(10), dp(18), dp(4));
        box.addView(tv(T("جاهز: " + items.size() + " رابطاً", items.size() + " links ready"), 14, TXT, true), lpm(-1, -2, 0, 0, 0, 8));
        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this).setView(box)
            .setNegativeButton(T("لاحقاً", "Later"), null).create();
        TextView go = tv(T("رفع إلى ميتا مانجو", "Upload to Meta Mango"), 14, Color.WHITE, true);
        go.setGravity(Gravity.CENTER); go.setPadding(dp(12), dp(12), dp(12), dp(12)); box(go, ORANGE, ORANGE, 13);
        go.setOnClickListener(v -> {
            dlg.dismiss();
            java.util.List<String[]> chosen = new java.util.ArrayList<>();
            java.util.Set<String> urls = new java.util.HashSet<>(), names = new java.util.HashSet<>();
            for (String[] it : items) {
                String u = it[1].trim(), n = it[0].trim().toLowerCase(java.util.Locale.US);
                if (!urls.add(u) || !names.add(n)) continue;        // the link goes exactly as the file had it
                chosen.add(new String[]{it[0], u});
            }
            if (chosen.isEmpty()) { Toast.makeText(this, T("لا روابط للرفع", "Nothing to upload"), Toast.LENGTH_LONG).show(); return; }
            uploadProc(chosen, new java.util.ArrayList<>(selLists));
        });
        box.addView(go, lpm(-1, -2, 0, 6, 0, 6));
        dlg.show();
    }
    /** One imported link: its name is editable right here, and the link stays as it is. */
    LinearLayout linkEditRow(final org.json.JSONArray one, final String url) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(13), dp(9), dp(13), dp(9)); box(row, CARD, LINE, 13);
        boolean derived = one.optInt(2, 0) == 1 || one.optString(0, "").trim().isEmpty();
        final EditText nm = new EditText(this);
        nm.setHint(T("اسم القناة", "Channel name")); nm.setHintTextColor(DIM); nm.setTextColor(TXT);
        nm.setText(one.optString(0, ""));
        nm.setTextSize(14);
        nm.setSingleLine(); nm.setPadding(dp(11), dp(6), dp(11), dp(6)); box(nm, BG, LINE, 9);
        nm.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s1, int a1, int b1, int c1) {}
            public void onTextChanged(CharSequence s1, int a1, int b1, int c1) {}
            public void afterTextChanged(android.text.Editable e) {
                try { one.put(0, e.toString().trim()); one.put(2, 0); } catch (Throwable ignored) {}
            }
        });
        row.addView(nm, lpm(-1, -2, 0, 0, 0, 2));
        if (derived) row.addView(tv(T("اسم من الرابط — عدّله إن أردت", "Taken from the link — edit it if you like"), 12, ORANGE, false), lpm(-1, -2, 0, 0, 0, 2));
        TextView u = tv(url, 11, DIM, false); u.setSingleLine(true);
        row.addView(u, lpm(-1, -2, 0, 2, 0, 0));
        return row;
    }

    LinearLayout linkRow(final String[] r) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(13), dp(10), dp(13), dp(10)); box(row, CARD, LINE, 13);
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
        col.addView(tv(r[0], 14, TXT, true));
        TextView u = tv(r[1], 11, DIM, false); u.setSingleLine(true); col.addView(u);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView cp = linkBtn(T("نسخ", "Copy"));
        cp.setOnClickListener(v -> copyText(r[1]));
        row.addView(cp, new LinearLayout.LayoutParams(-2, -2));
        return row;
    }
    // ================= generic chips / TV view / custom tabs =================
    TextView chipView(String label, boolean on) { TextView t = tv(label, 14, on ? TXT : DIM, on); t.setPadding(dp(13), dp(8), dp(13), dp(8)); box(t, on ? ORANGE : CARD, on ? ORANGE : LINE, 21); return t; }
    HorizontalScrollView hsOf(LinearLayout row) { HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.setLayoutDirection(DIR); hs.addView(row); return hs; }
    void tvView(LinearLayout chips, LinearLayout sub, View subHost, LinearLayout list, final String[] st, boolean allChip, boolean pre, List<String> tops, final Runnable rr) {
        List<JSONObject> al = new ArrayList<>(); List<String> cl = new ArrayList<>(); List<String> cs = new ArrayList<>();
        for (JSONObject o : tv) if (tvOk(o.optString("c"), tops)) al.add(o);
        List<String> src = new ArrayList<>(tvCatsOrder); for (JSONObject o : tv) src.add(o.optString("c"));
        for (String c : src) if (tvOk(c, tops) && !cl.contains(c)) cl.add(c);
        for (String c : cl) { String k = topOf(c); if (!cs.contains(k)) cs.add(k); }
        if (allChip) { if (!st[0].equals("الكل") && !cs.contains(st[0])) st[0] = "الكل"; } else if (!cs.contains(st[0])) st[0] = cs.isEmpty() ? "" : cs.get(0);
        List<String> subs = new ArrayList<>(); for (String c : cl) if (c.indexOf(" > ") > 0 && topOf(c).equals(st[0])) { String x = c.substring(st[0].length() + 3); if (!subs.contains(x)) subs.add(x); }
        if (!subs.isEmpty()) { if (!st[1].equals("الكل") && !subs.contains(st[1])) st[1] = "الكل"; } else st[1] = "الكل";
        chips.removeAllViews(); List<String> nm = new ArrayList<>(); if (allChip) nm.add("الكل"); nm.addAll(cs);
        for (final String n : nm) { TextView t = chipView(pre && !n.equals("الكل") ? (EN ? cd(n) + " channels" : "قنوات " + n) : cd(n), n.equals(st[0])); t.setOnClickListener(v -> { st[0] = n; st[1] = "الكل"; rr.run(); }); chips.addView(t, lpm(-2, -2, 5, 0, 5, 0)); }
        sub.removeAllViews();
        if (!subs.isEmpty()) { subHost.setVisibility(View.VISIBLE); List<String> sn = new ArrayList<>(); sn.add("الكل"); sn.addAll(subs);
            for (final String n : sn) { TextView t = chipView(cd(n), n.equals(st[1])); t.setOnClickListener(v -> { st[1] = n; rr.run(); }); sub.addView(t, lpm(-2, -2, 5, 0, 5, 0)); } } else subHost.setVisibility(View.GONE);
        list.removeAllViews(); int shown = 0; tvShown.clear();
        for (final JSONObject o : al) { String c = o.optString("c"); boolean ok;
            if (st[0].equals("الكل")) ok = true; else if (c.equals(st[0])) ok = st[1].equals("الكل"); else ok = topOf(c).equals(st[0]) && c.indexOf(" > ") > 0 && (st[1].equals("الكل") || c.equals(st[0] + " > " + st[1]));
            if (!ok) continue; shown++; tvShown.add(o);
            LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(13), dp(9), dp(13), dp(9)); box(row, CARD, LINE, 13);
            LogoView lg = new LogoView(this); lg.setFallback(o.optString("n")); row.addView(lg, lpm(dp(34), dp(34), 0, 0, 9, 0));
            String lu = o.optString("logo", "").trim(); loadLogo(lu, lg, o.optString("n"));
            LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
            col.addView(tv(o.optString("n"), 14, TXT, true)); col.addView(tv(cd(topOf(c)), 11, DIM, false));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1)); row.addView(tv(T("▶ مشاهدة","▶ Watch"), 14, ORANGE, true));
            row.setOnClickListener(v -> openTv(o)); list.addView(row, lpm(-1, -2, 0, 5, 0, 5)); }
        if (shown == 0) { TextView e = tv(T("لا توجد قنوات","No channels"), 14, DIM, false); e.setGravity(Gravity.CENTER); e.setPadding(0, dp(34), 0, 0); list.addView(e); }
    }
    static boolean tvOk(String c, List<String> tops) { return tops == null || tops.isEmpty() || tops.contains(c) || tops.contains(topOf(c)); }
    void renderCustom(final String id) {
        JSONObject t = tabObj(id); LinearLayout pn = cPane.get(id); if (t == null || pn == null) return;
        pn.removeAllViews(); String type = t.optString("type", "stations");
        if (type.equals("page")) {
            TextView h = tv(enOr(t, "name", "en"), 18, TXT, true); pn.addView(h, lpm(-1, -2, 0, 5, 0, 5));
            String body = EN && !t.optString("bodyEn", "").trim().isEmpty() ? t.optString("bodyEn") : t.optString("body", ""); if (!body.trim().isEmpty()) { TextView b = tv(body, 14, TXT, false); b.setLineSpacing(0, 1.25f); b.setPadding(dp(13), dp(13), dp(13), dp(13)); box(b, CARD, LINE, 13); pn.addView(b, lpm(-1, -2, 0, 2, 0, 8)); }
            JSONArray ls = t.optJSONArray("links");
            if (ls != null) for (int i = 0; i < ls.length(); i++) { final JSONObject l = ls.optJSONObject(i); if (l == null) continue;
                LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(13), dp(13), dp(13), dp(13)); box(row, CARD, LINE, 13);
                row.addView(tv(enOr(l, "name", "nameEn"), 14, TXT, true), new LinearLayout.LayoutParams(0, -2, 1)); row.setContentDescription(enOr(l, "name", "nameEn")); row.addView(tv("↗", 14, ORANGE, true));
                row.setOnClickListener(v -> { String u = l.optString("url"); if (!u.matches("(?i)^https?://.*")) return; try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { Toast.makeText(this, T("تعذر الفتح","Couldn't open"), Toast.LENGTH_SHORT).show(); } });
                pn.addView(row, lpm(-1, -2, 0, 5, 0, 5)); }
            return;
        }
        String[] st = cst.get(id); if (st == null) { st = new String[]{"الكل", "الكل"}; cst.put(id, st); }
        LinearLayout chips = new LinearLayout(this); pn.addView(hsOf(chips), lpm(-1, -2, 0, 5, 0, 5));
        if (type.equals("channels")) {
            LinearLayout sub = new LinearLayout(this); View sh = hsOf(sub); pn.addView(sh, lpm(-1, -2, 0, 0, 0, 5));
            LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); pn.addView(list, lp(-1, -2));
            List<String> tops = new ArrayList<>(); JSONArray ca = t.optJSONArray("cats"); if (ca != null) for (int i = 0; i < ca.length(); i++) tops.add(ca.optString(i));
            tvView(chips, sub, sh, list, st, true, false, tops, () -> renderCustom(id)); return;
        }
        final List<String> cs = new ArrayList<>(); JSONArray ca = t.optJSONArray("cats");
        if (ca != null && ca.length() > 0) for (int i = 0; i < ca.length(); i++) cs.add(ca.optString(i));
        else { for (String c : feedCats) if (!c.equals("قرآن") && !cs.contains(c)) cs.add(c); for (JSONObject o : all) { String c = o.optString("cat"); if (!c.equals("قرآن") && !cs.contains(c)) cs.add(c); } }
        final String[] fst = st; if (!fst[0].equals("الكل") && !cs.contains(fst[0])) fst[0] = "الكل";
        List<String> nm = new ArrayList<>(); nm.add("الكل"); nm.addAll(cs);
        for (final String n : nm) { TextView c = chipView(cd(n), n.equals(fst[0])); c.setOnClickListener(v -> { fst[0] = n; renderCustom(id); }); chips.addView(c, lpm(-2, -2, 5, 0, 5, 0)); }
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); pn.addView(list, lp(-1, -2));
        List<JSONObject> rows = new ArrayList<>();
        for (JSONObject o : all) { String c = o.optString("cat"); boolean ok = fst[0].equals("الكل") ? (cs.contains(c) || cs.contains(topOf(c))) : (c.equals(fst[0]) || c.startsWith(fst[0] + " > ")); if (ok) rows.add(o); }
        sortRows(rows); fillList(list, rows, false, T("لا توجد إذاعات في هذا القسم بعد","No stations in this section yet"));
    }

    // ================= data =================
    static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n); in.close(); return new String(o.toByteArray(), "UTF-8");
    }
    /** No cache anywhere on the way: a new URL each call plus no-store, for files that must always be current. */
    static String getFresh(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
        c.setUseCaches(false);
        c.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0");
        c.setRequestProperty("Pragma", "no-cache");
        c.setRequestProperty("Expires", "0");
        if (c.getResponseCode() != 200) throw new IOException("http " + c.getResponseCode());
        return readAll(c.getInputStream());
    }
    static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)"); c.setUseCaches(false); c.setRequestProperty("Cache-Control", "no-cache");
        if (c.getResponseCode() != 200) throw new IOException("http " + c.getResponseCode());
        return readAll(c.getInputStream());
    }
    // conditional GET: sends the saved ETag / Last-Modified, returns null on 304 (nothing new)
    String getC(String url, String key) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000); c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
        String et = sp.getString("et_" + key, ""), lm = sp.getString("lm_" + key, "");
        if (!et.isEmpty()) c.setRequestProperty("If-None-Match", et); if (!lm.isEmpty()) c.setRequestProperty("If-Modified-Since", lm);
        int rc = c.getResponseCode(); if (rc == 304) { c.disconnect(); return null; }
        if (rc != 200) throw new IOException("http " + rc);
        String body = readAll(c.getInputStream());
        sp.edit().putString("et_" + key, c.getHeaderField("ETag") == null ? "" : c.getHeaderField("ETag")).putString("lm_" + key, c.getHeaderField("Last-Modified") == null ? "" : c.getHeaderField("Last-Modified")).apply();
        return body;
    }
    static final long FEED_EVERY = 6 * 3600000L;
    /** One call carries the whole app: stations, channels, the site's settings, the announcement, the brand and the two flags. */
    static final String BOOTSTRAP = SITE + "api/bootstrap";
    long bootAt = 0;
    void readCache() { try { File f = new File(getFilesDir(), "stations.cache"); if (f.exists()) parseFeed(readAll(new FileInputStream(f))); } catch (Exception ignored) {} }
    boolean feedFail = false;
    String emptyMsg(String dflt) { return !all.isEmpty() ? dflt : feedFail ? T("تعذر الوصول للموقع. تأكد من الإنترنت ثم اسحب الشاشة للأسفل للتحديث.", "Couldn't reach the site. Check your internet, then pull down to refresh.") : T("جاري تحميل الإذاعات...", "Loading stations..."); }
    /**
     * Applies one bootstrap payload: stations, channels, site settings, announcement, brand, links and the two
     * flags. Every key is optional, so a partial answer still fills what it has and never throws. Returns false
     * only when the answer carries none of the three lists, which sends the caller to the old per-file path.
     */
    boolean applyBootstrap(JSONObject b) {
        JSONObject site = b.optJSONObject("site"), tv = b.optJSONObject("tv"), st = b.optJSONObject("stations");
        if (site == null && tv == null && st == null) return false;
        bootApplied = true;
        final String fs = site == null ? null : site.toString();
        final String ft = tv == null ? null : tv.toString();
        final String ff = st == null ? null : st.toString();
        JSONObject brand = b.optJSONObject("brand");
        final String wm = brand == null ? "" : brand.optString("wm", "").trim();
        JSONObject links = b.optJSONObject("links");
        final JSONArray lItems = links == null ? null : links.optJSONArray("items");
        final boolean lOn = links != null && (links.optBoolean("on", false) || links.optBoolean("enabled", false));
        JSONObject cm = b.optJSONObject("commentaries");
        final JSONArray cItems = cm == null ? null : cm.optJSONArray("items");
        final boolean cOn = cm != null && (cm.optBoolean("on", false) || cm.optBoolean("enabled", false));
        JSONObject flags = b.optJSONObject("flags");
        final boolean mango = flags != null && flags.optBoolean("mango", false);
        bootAt = System.currentTimeMillis();
        ui.post(() -> {
            boolean ch = false;
            if (ff != null && parseFeed(ff)) { saveFile("stations.cache", ff); ch = true; }
            if (fs != null && parseSite(fs)) { saveFile("site.cache", fs); ch = true; }
            if (ft != null && parseTv(ft)) { saveFile("tv.cache", ft); ch = true; }
            if (ch) applySite();
            feedFail = false;
            if (!wm.isEmpty() && !wm.equals(sp.getString("wmurl", ""))) {
                sp.edit().putString("wmurl", wm).apply();
                try { new File(getCacheDir(), "wm.png").delete(); } catch (Exception ignored) {}
                loadWm();
            }
            if (lItems != null) { linksEn = lOn; linkItems = lItems; if (curTab.equals(LINKS_ID)) renderLinks(); }
            if (cItems != null) { audEnabled = cOn; audItems = cItems; if (audBtn != null) audBtn.setVisibility(cOn ? View.VISIBLE : View.GONE); }
            if (mango != mangoOn) { mangoOn = mango; if (mango) ensureMangoPane(); applySite(); }
        });
        return true;
    }

    void loadFeed(boolean manual) {
        loadSite(manual);
        long now = System.currentTimeMillis(); long last = sp.getLong("feed_at", 0);
        if (!manual && new File(getFilesDir(), "stations.cache").exists() && now - last < FEED_EVERY && now >= last) return;
        lastFeedAt = now; sp.edit().putLong("feed_at", now).apply();
        if (manual) sp.edit().remove("et_feed").remove("lm_feed").remove("et_feed1").remove("lm_feed1").apply();
        pool.execute(() -> {
            if (!online()) {
                ui.post(() -> {
                    feedFail = all.isEmpty();
                    if (all.isEmpty()) { renderAll(); renderQuran(); }
                    if (manual) Toast.makeText(this, T("لا يوجد اتصال بالإنترنت", "No internet connection"), Toast.LENGTH_SHORT).show();
                });
                return;
            }
            // one call first; the individual files below stay as the fallback when it is missing or broken
            String boot = null;
            try { boot = getFresh(BOOTSTRAP + "?_t=" + (System.currentTimeMillis() / 60000)); } catch (Exception ignored) {}
            JSONObject bj = null;
            try { if (boot != null && boot.trim().startsWith("{")) bj = new JSONObject(boot); } catch (Throwable ignored) {}
            if (bj != null && applyBootstrap(bj)) {
                if (manual) ui.post(() -> Toast.makeText(this, T("تم تحديث القائمة", "Stations updated"), Toast.LENGTH_SHORT).show());
                return;
            }
            try {
                String got = null; boolean unchanged = false; Exception last2 = null;
                for (int fi = 0; fi < FEEDS.length && got == null && !unchanged; fi++) {
                    try { String bb = getC(FEEDS[fi], fi == 0 ? "feed" : "feed" + fi); if (bb == null) unchanged = true; else if (!bb.trim().startsWith("{")) throw new IOException("bad"); else got = bb; } catch (Exception e2) { last2 = e2; }
                }
                if (got == null && !unchanged) throw last2 != null ? last2 : new IOException("bad");
                final String body = got;
                if (body == null) { if (manual) ui.post(() -> Toast.makeText(this, T("تم تحديث القائمة","Stations updated"), Toast.LENGTH_SHORT).show()); return; }
                ui.post(() -> { feedFail = false; if (parseFeed(body)) try (FileOutputStream o = new FileOutputStream(new File(getFilesDir(), "stations.cache"))) { o.write(body.getBytes("UTF-8")); } catch (Exception ignored) {}
                    if (manual) Toast.makeText(this, T("تم تحديث القائمة","Stations updated"), Toast.LENGTH_SHORT).show(); });
            } catch (Exception e) { ui.post(() -> { feedFail = true; if (all.isEmpty()) { renderAll(); renderQuran(); } }); loadBrand(); loadFlags(); if (manual) ui.post(() -> Toast.makeText(this, T("تعذر التحديث، تأكد من الإنترنت","Couldn't refresh, check your internet"), Toast.LENGTH_SHORT).show()); }
        });
    }
    final List<String> feedCats = new ArrayList<>();
    LinearLayout annBar;
    void showAnn(JSONObject an) {
        if (annBar == null) return; annBar.removeAllViews();
        final String txt = an == null ? "" : (EN && !an.optString("textEn", "").trim().isEmpty() ? an.optString("textEn").trim() : an.optString("text", "").trim()); final int id = an == null ? 0 : an.optInt("id", 0);
        if (txt.isEmpty() || sp.getInt("ann_dismissed", -1) == id) { annBar.setVisibility(View.GONE); return; }
        TextView t = tv(txt, 14, TXT, true); t.setLineSpacing(0, 1.2f); t.setLayoutDirection(DIR);
        TextView x = tv("×", 18, TXT, true); x.setGravity(Gravity.CENTER); box(x, BG, LINE, 13); x.setContentDescription(T("إغلاق", "Close"));
        x.setOnClickListener(v -> { sp.edit().putInt("ann_dismissed", id).apply(); annBar.setVisibility(View.GONE); });
        annBar.addView(t, lpm(0, -2, 0, 0, 8, 0)); ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1; annBar.addView(x, lpm(dp(34), dp(34), 0, 0, 0, 0));
        annBar.setVisibility(View.VISIBLE);
    }
    boolean parseFeed(String body) {
        try {
            JSONObject jo = new JSONObject(body); JSONArray a = jo.getJSONArray("stations");
            feedCats.clear(); JSONArray ca = jo.optJSONArray("cats"); if (ca != null) for (int i = 0; i < ca.length(); i++) { String c = ca.optString(i, "").trim(); if (!c.isEmpty() && !feedCats.contains(c)) feedCats.add(c); }
            showAnn(jo.optJSONObject("announce"));
            all.clear(); for (int i = 0; i < a.length(); i++) {
                JSONObject st = a.getJSONObject(i);
                String su = st.optString("url", "");
                if (su.startsWith("https://")) { try { st.put("url", Urls.http(su)); } catch (Throwable ignored) {} }
                all.add(st);
            }
            all.addAll(customs); sortRows(all); rCount.setText(String.valueOf(all.size()));
            renderAll(); renderQuran(); refreshFav(); if (isCustomId(curTab)) renderCustom(curTab); return true;
        } catch (Exception e) { return false; }
    }
    JSONObject current() { for (JSONObject o : all) if (o.optString("url").equals(PlayerService.curUrl)) return o; return null; }
    void saveFavs() { sp.edit().putStringSet("favs", new HashSet<>(favs)).apply(); }
    void saveCustoms() { sp.edit().putString("customs", new JSONArray(customs).toString()).apply(); }

    // ================= radio tab =================
    void buildRadio() {
        LinearLayout p = panes[0]; p.setGravity(Gravity.CENTER_HORIZONTAL); scrolls[0].setFillViewport(true);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(this); left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout c1 = card(); rCountry = tv("...", 14, ORANGE, true); rCountry.setSingleLine(true); c1.addView(tv(T("تستمع من","Listening from"), 11, DIM, false)); c1.addView(rCountry);
        LinearLayout c2 = card(); rCount = tv("0", 14, ORANGE, true); c2.addView(tv(T("الإذاعات", "Stations"), 11, DIM, false)); c2.addView(rCount);
        for (LinearLayout cc : new LinearLayout[]{c1, c2}) { cc.setLayoutDirection(DIR); cc.setGravity(Gravity.CENTER_VERTICAL | Gravity.START); cc.setPadding(dp(8), dp(2), dp(8), dp(2)); }
        left.addView(c1, lpm(-1, dp(34), 0, 0, 0, 5)); left.addView(c2, lp(-1, dp(34)));
        FrameLayout leftWrap = new FrameLayout(this); leftWrap.addView(left, new FrameLayout.LayoutParams(dp(89), -2, Gravity.CENTER));
        top.addView(leftWrap, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView logo = new ImageView(this); logo.setImageResource(R.drawable.logo); logo.setPadding(dp(13), dp(13), dp(13), dp(13)); logo.setContentDescription(T("راديو يمان","Yaman FM"));
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(Color.parseColor("#F4F6FB")); g.setStroke(dp(5), ORANGE); logo.setBackground(g);
        top.addView(logo, lpm(dp(89), dp(89), 8, 0, 8, 0)); logo.setOnClickListener(v -> showAbout()); logoDisc = logo;
        LinearLayout cl = new LinearLayout(this); cl.setOrientation(LinearLayout.VERTICAL); cl.setGravity(Gravity.CENTER);
        cl.addView(new ClockFace(this), lp(dp(70), dp(70)));
        rDate = tv("", 11, DIM, false); rDate.setGravity(Gravity.CENTER); rDate.setSingleLine(true);
        cl.addView(rDate, lpm(-2, -2, 0, 2, 0, 0));
        top.setClipChildren(false); p.setClipChildren(false);
        top.addView(cl, new LinearLayout.LayoutParams(0, dp(89), 1f));
        p.addView(top, lpm(-1, -2, 0, 5, 0, 0)); p.addView(flex(), new LinearLayout.LayoutParams(-1, dp(8), 1f));

        TextView pick = tv(T("اختر إذاعتك للاستماع","Choose your station"), 14, TXT, true); pick.setGravity(Gravity.CENTER); pick.setPadding(0, dp(5), 0, dp(5)); pick.setMinHeight(dp(34)); box(pick, CARD, LINE, 13);
        pick.setOnClickListener(v -> pickDialog()); p.addView(pick, lpm(-1, -2, 5, 0, 5, 8));

        rName = tv(T("لم تختر إذاعة بعد","No station selected"), 18, TXT, true); rName.setTextSize(14f); rName.setGravity(Gravity.CENTER); p.addView(rName, lp(-1, -2));
        rState = tv(T("جاهز","Ready"), 14, DIM, false); rState.setTextSize(11f); rState.setGravity(Gravity.CENTER); p.addView(rState, lpm(-1, -2, 0, 2, 0, 8));
        wave = new WaveView(this); p.addView(wave, lpm(-1, dp(13), 43, 0, 43, 0));
        nextFail = tv(T("⏭  جرّب الإذاعة التالية","⏭  Try the next station"), 14, Color.WHITE, true); nextFail.setGravity(Gravity.CENTER); nextFail.setPadding(dp(21), dp(8), dp(21), dp(8)); box(nextFail, ORANGE, ORANGE, 21); nextFail.setVisibility(View.GONE);
        nextFail.setOnClickListener(v -> step(1)); p.addView(nextFail, lpm(-2, -2, 0, 8, 0, 0)); p.addView(flex(), new LinearLayout.LayoutParams(-1, dp(8), 1f));

        LinearLayout ctr = new LinearLayout(this); ctr.setGravity(Gravity.CENTER); ctr.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView prev = round("⏮", 22, 48); prev.setContentDescription(T("السابق","Previous")); prev.setOnClickListener(v -> step(-1));
        playBtn = round("▶", 34, 78); playBtn.setContentDescription(T("تشغيل/إيقاف","Play/Pause")); playBtn.setOnClickListener(v -> onPlayTap());
        TextView next = round("⏭", 22, 48); next.setContentDescription(T("التالي","Next")); next.setOnClickListener(v -> step(1));
        tokenBtn = new Token.KeyView(this); tokenBtn.setOnClickListener(v -> Token.open(this)); tokenBtn.setContentDescription(T("الحصول على التوكن","Get token"));
        ctr.addView(tokenBtn, lpm(dp(34), dp(34), 0, 0, 5, 0)); ctr.addView(next, lpm(dp(43), dp(43), 13, 0, 13, 0)); ctr.addView(playBtn, lp(dp(70), dp(70))); ctr.addView(prev, lpm(dp(43), dp(43), 13, 0, 13, 0));
        muteBtn = new SpeakerView(this); muteBtn.setOnClickListener(v -> toggleMute()); muteBtn.setContentDescription(T("كتم الصوت","Mute")); ctr.addView(muteBtn, lpm(dp(34), dp(34), 5, 0, 0, 0));
        p.addView(ctr, lpm(-1, -2, 0, 0, 0, 8));

        radioTrackBtn = tv(T("الصوت", "Audio"), 13, TXT, true);
        radioTrackBtn.setGravity(Gravity.CENTER);
        radioTrackBtn.setPadding(dp(16), dp(8), dp(16), dp(8));
        radioTrackBtn.setMinHeight(dp(44));
        box(radioTrackBtn, CARD, LINE, 13);
        radioTrackBtn.setVisibility(View.GONE);
        radioTrackBtn.setOnClickListener(v -> {
            AudioTracks audio = PlayerService.stationAudioTracks();
            if (audio != null) audio.show(this, EN, () -> { if (tvAudio != null) tvAudio.syncPreference(); });
        });
        p.addView(radioTrackBtn, lpm(-2, -2, 0, 0, 0, 4));

        LinearLayout drow = new LinearLayout(this); drow.setOrientation(LinearLayout.HORIZONTAL); drow.setGravity(Gravity.CENTER_VERTICAL); drow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        TextView dminus = round("−", 18, 36); dminus.setOnClickListener(v -> bumpDelay(-1)); dminus.setOnLongClickListener(v -> { bumpDelay(-5); return true; });
        TextView dplus = round("+", 18, 36); dplus.setOnClickListener(v -> bumpDelay(1)); dplus.setOnLongClickListener(v -> { bumpDelay(5); return true; });
        delayBtn = tv(T("⏱  تأخير الصوت","⏱  Audio delay"), 11, TXT, true); delayBtn.setGravity(Gravity.CENTER);
        drow.addView(dminus, lp(dp(34), dp(34))); drow.addView(delayBtn, new LinearLayout.LayoutParams(0, -2, 1f)); drow.addView(dplus, lp(dp(34), dp(34)));
        liveBtn = tv("", 11, Color.WHITE, true); liveBtn.setGravity(Gravity.CENTER); liveBtn.setSingleLine(true); liveBtn.setOnClickListener(v -> liveTap()); drow.addView(liveBtn, lpm(dp(89), dp(34), 8, 0, 0, 0));
        p.addView(drow, lpm(-1, -2, 5, 0, 5, 0)); p.addView(flex(), new LinearLayout.LayoutParams(-1, dp(8), 1f));
        GridLayout gl = new GridLayout(this); gl.setColumnCount(3); gl.setLayoutDirection(DIR);
        favBtn = tv(T("☆  أضف","☆  Add"), 14, TXT, true); favBtn.setGravity(Gravity.CENTER); favBtn.setPadding(dp(5), dp(8), dp(5), dp(8)); favBtn.setOnClickListener(v -> toggleFavCurrent());
        TextView favList = tv(T("☰  المفضلة","☰  Favorites"), 14, TXT, true); favList.setGravity(Gravity.CENTER); favList.setPadding(dp(5), dp(8), dp(5), dp(8)); favList.setOnClickListener(v -> { chipAll = "المفضلة"; showTab(1); });
        LinearLayout favTile = new LinearLayout(this); favTile.setOrientation(LinearLayout.HORIZONTAL); favTile.setLayoutDirection(DIR); favTile.setGravity(Gravity.CENTER_VERTICAL); box(favTile, ORANGE, ORANGE, 13); favTile.setMinimumHeight(dp(43));
        View favDiv = new View(this); favDiv.setBackgroundColor(Color.argb(110, 255, 255, 255));
        favTile.addView(favBtn, new LinearLayout.LayoutParams(0, -1, 1f)); favTile.addView(favDiv, lpm(dp(1), dp(34), 0, 0, 0, 0)); favTile.addView(favList, new LinearLayout.LayoutParams(0, -1, 1f));
        ((LinearLayout.LayoutParams) favDiv.getLayoutParams()).gravity = Gravity.CENTER_VERTICAL;
        sleepBtn = tile(T("⏲  مؤقت النوم","⏲  Sleep timer"), TEAL, v -> sleepDialog());
        TextView stop = tile(T("■  إيقاف نهائي","■  Stop"), Color.parseColor("#B87878"), v -> startService(new Intent(this, PlayerService.class).setAction("stop")));
        final int RECC = Color.parseColor("#C25B5B");
        recBtn = tv(T("●  تسجيل","●  Record"), 14, TXT, true); recBtn.setGravity(Gravity.CENTER); recBtn.setPadding(dp(5), dp(8), dp(5), dp(8)); recBtn.setOnClickListener(v -> toggleRecord());
        TextView recList = tv(T("☰  تسجيلاتي","☰  Recordings"), 14, TXT, true); recList.setGravity(Gravity.CENTER); recList.setPadding(dp(5), dp(8), dp(5), dp(8)); recList.setOnClickListener(v -> recordingsDialog());
        LinearLayout recTile = new LinearLayout(this); recTile.setOrientation(LinearLayout.HORIZONTAL); recTile.setLayoutDirection(DIR); recTile.setGravity(Gravity.CENTER_VERTICAL); box(recTile, RECC, RECC, 13); recTile.setMinimumHeight(dp(43));
        View recDiv = new View(this); recDiv.setBackgroundColor(Color.argb(110, 255, 255, 255));
        recTile.addView(recBtn, new LinearLayout.LayoutParams(0, -1, 1f)); recTile.addView(recDiv, lpm(dp(1), dp(34), 0, 0, 0, 0)); recTile.addView(recList, new LinearLayout.LayoutParams(0, -1, 1f));
        ((LinearLayout.LayoutParams) recDiv.getLayoutParams()).gravity = Gravity.CENTER_VERTICAL;
        TextView add = tile(T("＋  إضافة إذاعة","＋  Add station"), Color.parseColor("#BFA76A"), v -> addDialog());
        TextView wgt = tile(T("▦  أضف ودجت","▦  Add widget"), Color.parseColor("#5B7FA6"), v -> widgetDialog());
        TextView eqT = tile(T("♪  أدوات الصوت","♪  Sound tools"), Color.parseColor("#5B9A8B"), v -> soundDialog());
        for (View t : new View[]{favTile, sleepBtn, recTile, stop, add, wgt, eqT}) {
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            gp.width = 0; gp.setGravity(Gravity.FILL); gp.setMargins(dp(5), dp(5), dp(5), dp(5)); gl.addView(t, gp);
        }
        p.addView(gl, lp(-1, -2)); p.addView(flex(), new LinearLayout.LayoutParams(-1, dp(8), 1f));
        p.addView(tv(T("تابعنا","Follow us"), 11, DIM, false), lpm(-1, -2, 0, 0, 0, 8)); ((TextView) p.getChildAt(p.getChildCount() - 1)).setGravity(Gravity.CENTER);
        p.addView(socialRow(true), lp(-1, -2));
        android.text.SpannableString fs = new android.text.SpannableString(T("صمم بحب ❤ يمان", "Made with ❤ by Yaman")); int hi = fs.toString().indexOf("❤"); fs.setSpan(new android.text.style.ForegroundColorSpan(Color.parseColor("#E25563")), hi, hi + 1, 0);
        TextView sub = tv("", 11, DIM, false); sub.setText(fs); sub.setGravity(Gravity.CENTER); p.addView(sub, lpm(-1, -2, 0, 8, 0, 0)); p.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(70))); // reserved empty strip above tab bar (ads/later)
        updLine = tv(T("اضغط لفحص التحديث", "Tap to check for updates"), 11, DIM, false); updLine.setGravity(Gravity.CENTER); updLine.setPadding(dp(8), dp(5), dp(8), dp(5));
    }
    void soundDialog() {
        String[] names = EN ? SoundTools.PRESETS_EN : SoundTools.PRESETS_AR;
        final String[] labels = new String[names.length];
        int cur = SoundTools.current(this);
        for (int i = 0; i < names.length; i++) labels[i] = (i == cur ? "✓  " : "") + names[i];
        String[] all = new String[labels.length + 1];
        System.arraycopy(labels, 0, all, 0, labels.length);
        all[labels.length] = T("⏱  قياس المزامنة بالميكروفون", "⏱  Measure sync with microphone");
        new android.app.AlertDialog.Builder(this).setTitle(T("أدوات الصوت", "Sound tools")).setItems(all, (d, w) -> {
            if (w < labels.length) { SoundTools.select(this, w); Toast.makeText(this, names[w], Toast.LENGTH_SHORT).show(); }
            else startSyncMeasure();
        }).show();
    }

    void startSyncMeasure() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 8123);
            Toast.makeText(this, T("اسمح بالميكروفون ثم أعد الضغط على القياس", "Allow the microphone then tap measure again"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, T("جاري القياس 30 ثانية — قرّب الجوال لسماعة التلفاز", "Measuring for 30 seconds — bring the phone near the TV"), Toast.LENGTH_LONG).show();
        SyncMeter.measure((delayMs, ok) -> runOnUiThread(() -> {
            if (ok) Toast.makeText(this, T("تأخير الصوت المقترح: ", "Suggested audio delay: ") + delayMs + " ms", Toast.LENGTH_LONG).show();
            else Toast.makeText(this, T("لم يثبت فرق واضح — أعد القياس أثناء اللعب", "No clear difference — measure again during play"), Toast.LENGTH_LONG).show();
        }));
    }


    void tintTabIcon(TextView t, int color) {
        try { t.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(color)); } catch (Throwable ignored) {}
    }
    int tabIconRes(String id) {
        if (id == null) return 0;
        switch (id) {
            case "t_all": return R.drawable.ic_tab_radios;
            case "t_quran": return R.drawable.ic_tab_quran;
            case "t_sched": return R.drawable.ic_tab_schedule;
            case "t_tv": return R.drawable.ic_tab_channels;
            case LINKS_ID: return R.drawable.ic_tab_links;
            case MANGO_ID: return R.drawable.ic_tab_mango;
            default: return 0;
        }
    }

    LinearLayout card() { LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER); c.setPadding(dp(5), dp(5), dp(5), dp(5)); box(c, CARD, LINE, 13); return c; }
    TextView tile(String t, int color, View.OnClickListener l) { TextView v = tv(t, 14, TXT, true); v.setGravity(Gravity.CENTER); v.setPadding(dp(5), dp(8), dp(5), dp(8)); v.setMinHeight(dp(43)); box(v, color, color, 13); v.setOnClickListener(l); return v; }
    /** A plain spacer: its size comes from the layout params at the call site. */
    View flex() { return new View(this); }
    /** Icon row (Facebook, WhatsApp, Telegram). Main screen: only Telegram is active and opens the Yaman FM channel. About screen: all three share the app. */
    LinearLayout socialRow(final boolean mainScreen) {
        LinearLayout soc = new LinearLayout(this); soc.setGravity(Gravity.CENTER); soc.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        soc.addView(socialDot(0, Color.parseColor("#0866FF"), "https://www.facebook.com/sharer/sharer.php?u=", mainScreen), lpm(dp(43), dp(43), 8, 0, 8, 0));
        soc.addView(socialDot(1, Color.parseColor("#25D366"), "https://wa.me/?text=", mainScreen), lpm(dp(43), dp(43), 8, 0, 8, 0));
        soc.addView(socialDot(2, Color.parseColor("#26A5E4"), "https://t.me/share/url?url=" + Uri.encode(SITE) + "&text=", mainScreen), lpm(dp(43), dp(43), 8, 0, 8, 0));
        return soc;
    }
    View socialDot(final int which, int color, final String base, final boolean mainScreen) {
        ImageView v = new ImageView(this); v.setImageResource(which == 0 ? R.drawable.ic_facebook : which == 1 ? R.drawable.ic_whatsapp : R.drawable.ic_telegram);
        v.setPadding(dp(13), dp(13), dp(13), dp(13)); v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(color); v.setBackground(g);
        v.setContentDescription(which == 0 ? "Facebook" : which == 1 ? "WhatsApp" : "Telegram"); if (!mainScreen) v.setOnClickListener(x -> shareTo(base));
        else if (which == 2) v.setOnClickListener(x -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/YamanFM"))); } catch (Exception e) { Toast.makeText(this, T("تعذر الفتح","Couldn't open"), Toast.LENGTH_SHORT).show(); } });
        return v;
    }
    TextView round(String t, int sp, int size) { TextView v = tv(t, sp, TXT, true); v.setGravity(Gravity.CENTER); GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(CARD); g.setStroke(dp(5), size > 60 ? TXT : LINE); v.setBackground(g); return v; }

    final Runnable pulse = new Runnable() { boolean up = false;
        public void run() {
            if (logoDisc == null || !"playing".equals(PlayerService.state)) return;
            up = !up; logoDisc.animate().scaleX(up ? 1.06f : 1f).scaleY(up ? 1.06f : 1f).setDuration(560).start();
            ui.postDelayed(this, 570);
        }
    };
    void accentDialog() {
        final int[] cols = {0xFFD9A066, 0xFF4C8DDA, 0xFF5E9C7A, 0xFF5FA3A0, 0xFF8A6BB8, 0xFFC96B8A};
        LinearLayout rowL = new LinearLayout(this); rowL.setGravity(Gravity.CENTER); rowL.setPadding(dp(13), dp(21), dp(13), dp(21));
        final android.app.AlertDialog[] dlg = new android.app.AlertDialog[1];
        for (final int c2 : cols) {
            TextView dot = new TextView(this);
            GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(c2);
            if (c2 == ORANGE) g.setStroke(dp(5), TXT);
            dot.setBackground(g);
            dot.setOnClickListener(v -> { sp.edit().putInt("accent", c2).apply(); dlg[0].dismiss(); recreateKeepTab(); });
            rowL.addView(dot, lpm(dp(43), dp(43), 5, 0, 5, 0));
        }
        dlg[0] = new android.app.AlertDialog.Builder(this).setTitle(T("لون التطبيق", "App color")).setView(rowL)
            .setNegativeButton(T("إلغاء", "Cancel"), null).create();
        dlg[0].show();
    }
    class WaveView extends View {
        float ph = 0; boolean run = false;
        final Paint pnt = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Runnable loop = new Runnable() { public void run() { if (!run) return; ph += 0.45f; invalidate(); postDelayed(this, 80); } };
        WaveView(Context c) { super(c); pnt.setStrokeCap(Paint.Cap.ROUND); }
        void setRunning(boolean r) { if (r == run) return; run = r; if (r) post(loop); else invalidate(); }
        @Override protected void onDraw(Canvas c) {
            pnt.setColor(ORANGE);
            int n = 26; float w = getWidth(), h = getHeight();
            float gap = w / (n * 1.5f); float bw = gap * 0.55f; float total = n * gap;
            float x0 = (w - total) / 2 + gap / 2; pnt.setStrokeWidth(bw);
            for (int i = 0; i < n; i++) {
                float amp = run ? (float) (0.25 + 0.7 * Math.abs(Math.sin(i * 0.9 + ph) * Math.sin(i * 0.37 + ph * 0.6))) : 0.10f;
                float bh = Math.max(h * amp, bw); float cx = x0 + i * gap;
                c.drawLine(cx, (h - bh) / 2, cx, (h + bh) / 2, pnt);
            }
        }
    }
    class ClockFace extends View {
        final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        ClockFace(Context c) { super(c); }
        final Runnable tick = new Runnable() { public void run() { invalidate(); postDelayed(this, 1000); } };
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(tick); }
        @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), cx = w / 2f, cy = getHeight() / 2f, k = w / 100f;
            int tickCol = LIGHT ? TXT : Color.parseColor("#E6E9F7"), handCol = LIGHT ? TXT : Color.WHITE;
            pt.setStyle(Paint.Style.FILL); pt.setColor(CARD); c.drawCircle(cx, cy, 47 * k, pt);
            pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(3 * k); pt.setColor(LINE); c.drawCircle(cx, cy, 47 * k, pt);
            pt.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 60; i++) {
                boolean big = i % 5 == 0; double a = Math.toRadians(i * 6);
                float r1 = (big ? 40.5f : 42.5f) * k, r2 = 44 * k;
                pt.setColor(tickCol); pt.setAlpha(big ? 217 : 102); pt.setStrokeWidth((big ? 1.5f : 0.6f) * k);
                c.drawLine(cx + (float) Math.sin(a) * r1, cy - (float) Math.cos(a) * r1, cx + (float) Math.sin(a) * r2, cy - (float) Math.cos(a) * r2, pt);
            }
            Calendar kk = Calendar.getInstance(); float sec = kk.get(Calendar.SECOND), min = kk.get(Calendar.MINUTE) + sec / 60f, hr = (kk.get(Calendar.HOUR) % 12) + min / 60f;
            pt.setStyle(Paint.Style.STROKE); pt.setStrokeCap(Paint.Cap.ROUND); pt.setColor(handCol); pt.setAlpha(255);
            hand(c, cx, cy, hr * 30, 21 * k, 2.4f * k); hand(c, cx, cy, min * 6, 33 * k, 1.7f * k);
            pt.setColor(Color.parseColor("#F26522")); pt.setAlpha(255);
            hand(c, cx, cy, sec * 6 + 180, 6 * k, 1f * k); hand(c, cx, cy, sec * 6, 36 * k, 1f * k);
            pt.setStyle(Paint.Style.FILL); c.drawCircle(cx, cy, 3 * k, pt);
        }
        void hand(Canvas c, float cx, float cy, float deg, float len, float wd) {
            pt.setStrokeWidth(wd); double a = Math.toRadians(deg); c.drawLine(cx, cy, cx + (float) Math.sin(a) * len, cy - (float) Math.cos(a) * len, pt);
        }
    }
    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    void tickDate() {
        try { rDate.setText(new SimpleDateFormat(EN ? "EEEE, d MMMM" : "EEEE، d MMMM", Locale.forLanguageTag(EN ? "en" : "ar-u-nu-latn")).format(new Date())); } catch (Exception ignored) {}
    }
    void loadCountry() {
        pool.execute(() -> {
            try {
                String c = new JSONObject(get("https://api.country.is/")).optString("country");
                if (c.length() != 2) return;
                StringBuilder fl = new StringBuilder(); for (char ch : c.toCharArray()) fl.appendCodePoint(127397 + ch);
                final String cn = new Locale("", c).getDisplayCountry(new Locale(EN ? "en" : "ar")); final String txt = EN ? fl + " " + cn : cn + "\u00A0" + fl;
                ui.post(() -> rCountry.setText(txt));
            } catch (Exception e) { ui.post(() -> rCountry.setText("—")); }
        });
    }
    TextView recBtn, recPlayingBtn;
    androidx.media3.exoplayer.ExoPlayer recPlay; Uri recPlayUri; AlertDialog recDlg;
    final Runnable recTick = new Runnable() { public void run() {
        if (Recorder.recording) { long sec = (System.currentTimeMillis() - Recorder.startedAt) / 1000; recBtn.setText(String.format(Locale.US, T("■  إيقاف التسجيل %02d:%02d","■  Stop recording %02d:%02d"), sec / 60, sec % 60)); ui.postDelayed(this, 1000); }
        else recBtn.setText(T("●  تسجيل","●  Record"));
    } };
    void toggleRecord() {
        if (Recorder.recording) { Recorder.stop(); return; }
        JSONObject c = current();
        if (c == null || !PlayerService.state.equals("playing")) { Toast.makeText(this, T("شغّل إذاعة أولاً ثم اضغط تسجيل","Play a station first, then tap Record"), Toast.LENGTH_LONG).show(); return; }
        String url = c.optString("url");
        if (androidx.media3.common.MimeTypes.APPLICATION_MPD.equals(RadioStreamType.mime(url))) {
            Toast.makeText(this, T("تسجيل هذا النوع من البث غير متاح", "Recording is not available for this stream type"), Toast.LENGTH_LONG).show();
            return;
        }
        final Context app = getApplicationContext();
        if (!sp.getBoolean("rec_told", false)) {
            sp.edit().putBoolean("rec_told", true).apply();
            new android.app.AlertDialog.Builder(this)
                .setTitle(T("تسجيل البث", "Recording the stream"))
                .setMessage(T("يُحفظ التسجيل في مكتبة الوسائط على الهاتف (الموسيقى > Yaman FM) ويبقى فيها حتى بعد حذف التطبيق. شغّله أو شاركه أو احذفه من زر «تسجيلاتي».",
                              "The recording goes into the phone's media library (Music > Yaman FM) and stays there even if you remove the app. Play, share or delete it from the Recordings button."))
                .setPositiveButton(T("فهمت", "Got it"), null).show();
        }
        Recorder.start(app, c.optString("name"), url, (msg, ok) -> ui.post(() -> { Toast.makeText(app, msg, Toast.LENGTH_LONG).show(); recTick.run(); }));
        Toast.makeText(this, T("بدأ التسجيل من: ","Recording from: ") + c.optString("name") + T(" (اضغط الزر مرة ثانية للإيقاف والحفظ)"," (tap again to stop and save)"), Toast.LENGTH_LONG).show();
        recTick.run();
    }

    /** One saved recording, from MediaStore on Android 10+ or the app's private Music folder on older phones. */
    static class Rec { Uri uri; String name; long size; long dur; java.io.File legacy; TextView btn; }

    java.util.List<Rec> listRecordings() {
        java.util.List<Rec> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 29) {
            try (android.database.Cursor c = getContentResolver().query(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{android.provider.MediaStore.MediaColumns._ID, android.provider.MediaStore.MediaColumns.DISPLAY_NAME, android.provider.MediaStore.MediaColumns.SIZE, android.provider.MediaStore.Audio.Media.DURATION},
                    android.provider.MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? AND " + android.provider.MediaStore.MediaColumns.IS_PENDING + "=0",
                    new String[]{"Music/Yaman FM%"}, android.provider.MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
                if (c != null) while (c.moveToNext()) { Rec r = new Rec(); r.uri = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0)); r.name = c.getString(1); r.size = c.getLong(2); r.dur = c.getLong(3); out.add(r); }
            } catch (Exception ignored) {}
        } else {
            java.io.File dir = getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC);
            java.io.File[] fs = dir == null ? null : dir.listFiles();
            if (fs != null) { Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified())); for (java.io.File f : fs) { if (!f.isFile()) continue; Rec r = new Rec(); r.uri = Uri.fromFile(f); r.legacy = f; r.name = f.getName(); r.size = f.length(); out.add(r); } }
        }
        return out;
    }

    void recordingsDialog() {
        stopRecPlay();
        final java.util.List<Rec> recs = listRecordings();
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setLayoutDirection(DIR); col.setPadding(dp(13), dp(8), dp(13), dp(8));
        if (recs.isEmpty()) { TextView e = tv(T("لا توجد تسجيلات بعد. شغّل إذاعة واضغط «تسجيل».","No recordings yet. Play a station and tap Record."), 13, DIM, false); e.setGravity(Gravity.CENTER); e.setPadding(0, dp(21), 0, dp(21)); col.addView(e, lp(-1, -2)); }
        for (final Rec r : recs) {
            LinearLayout row = card(); row.setPadding(dp(8), dp(8), dp(8), dp(8));
            TextView nm = tv(r.name, 13, TXT, true); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            row.addView(nm, lp(-1, -2));
            String dur = r.dur > 0 ? String.format(Locale.US, " · %d:%02d", r.dur / 60000, (r.dur / 1000) % 60) : "";
            row.addView(tv(mb(r.size) + dur, 11, DIM, false), lpm(-1, -2, 0, 2, 0, 0));
            LinearLayout btns = new LinearLayout(this); btns.setLayoutDirection(DIR); btns.setGravity(Gravity.CENTER_VERTICAL);
            final TextView play = tv(T("▶  تشغيل","▶  Play"), 12, TXT, true); play.setGravity(Gravity.CENTER); play.setPadding(dp(13), dp(5), dp(13), dp(5)); box(play, TEAL, TEAL, 13);
            r.btn = play; play.setOnClickListener(v -> toggleRecPlay(r));
            final TextView share = tv(T("مشاركة","Share"), 12, TXT, true); share.setGravity(Gravity.CENTER); share.setPadding(dp(13), dp(5), dp(13), dp(5)); box(share, Color.parseColor("#5B7FA6"), Color.parseColor("#5B7FA6"), 13);
            share.setOnClickListener(v -> shareRec(r));
            final TextView del = tv(T("حذف","Delete"), 12, TXT, true); del.setGravity(Gravity.CENTER); del.setPadding(dp(13), dp(5), dp(13), dp(5)); box(del, Color.parseColor("#B87878"), Color.parseColor("#B87878"), 13);
            del.setOnClickListener(v -> confirmDeleteRec(r));
            btns.addView(play, lpm(-2, -2, 0, 5, 5, 0)); btns.addView(share, lpm(-2, -2, 0, 5, 5, 0)); btns.addView(del, lpm(-2, -2, 0, 5, 5, 0));
            row.addView(btns, lpm(-1, -2, 0, 5, 0, 0));
            col.addView(row, lpm(-1, -2, 0, 0, 0, 5));
        }
        ScrollView sv = new ScrollView(this); sv.addView(col);
        recDlg = new AlertDialog.Builder(this).setTitle(T("تسجيلاتي","My recordings")).setView(sv).setNegativeButton(T("إغلاق","Close"), null).create();
        recDlg.setOnDismissListener(d -> stopRecPlay());
        recDlg.show();
    }

    void toggleRecPlay(final Rec r) {
        if (recPlay != null && r.uri.equals(recPlayUri)) { stopRecPlay(); return; }
        stopRecPlay();
        try {
            if ("playing".equals(PlayerService.state) || "loading".equals(PlayerService.state)) startService(new Intent(this, PlayerService.class).setAction("toggle"));
            recPlay = AppPlayback.builder(this).build();
            recPlayUri = r.uri;
            recPlay.addListener(new androidx.media3.common.Player.Listener() {
                @Override public void onPlaybackStateChanged(int st) { if (st == androidx.media3.common.Player.STATE_ENDED) ui.post(() -> stopRecPlay()); }
                @Override public void onPlayerError(androidx.media3.common.PlaybackException e) { ui.post(() -> { Toast.makeText(MainActivity.this, T("تعذر تشغيل التسجيل","Couldn't play the recording"), Toast.LENGTH_LONG).show(); stopRecPlay(); }); }
            });
            recPlay.setMediaItem(androidx.media3.common.MediaItem.fromUri(r.uri));
            recPlay.setPlayWhenReady(true); recPlay.prepare();
            recPlayingBtn = r.btn; if (recPlayingBtn != null) recPlayingBtn.setText(T("■  إيقاف","■  Stop"));
        } catch (Exception e) { Toast.makeText(this, T("تعذر تشغيل التسجيل","Couldn't play the recording"), Toast.LENGTH_LONG).show(); stopRecPlay(); }
    }

    void stopRecPlay() {
        if (recPlay != null) { try { recPlay.stop(); recPlay.release(); } catch (Exception ignored) {} recPlay = null; recPlayUri = null; }
        if (recPlayingBtn != null) { recPlayingBtn.setText(T("▶  تشغيل","▶  Play")); recPlayingBtn = null; }
    }

    void shareRec(Rec r) {
        try {
            Uri u = r.legacy != null ? androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".files", r.legacy) : r.uri;
            Intent i = new Intent(Intent.ACTION_SEND); i.setType("audio/*"); i.putExtra(Intent.EXTRA_STREAM, u); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, T("مشاركة التسجيل","Share recording")));
        } catch (Exception e) { Toast.makeText(this, T("تعذرت المشاركة","Couldn't share"), Toast.LENGTH_LONG).show(); }
    }

    void confirmDeleteRec(final Rec r) {
        new AlertDialog.Builder(this).setTitle(T("حذف التسجيل","Delete recording")).setMessage(T("حذف \"","Delete \"") + r.name + T("\" نهائياً؟","\" permanently?"))
            .setNegativeButton(T("إلغاء","Cancel"), null)
            .setPositiveButton(T("حذف","Delete"), (d, w) -> {
                boolean ok = false;
                try {
                    if (r.uri.equals(recPlayUri)) stopRecPlay();
                    ok = r.legacy != null ? r.legacy.delete() : getContentResolver().delete(r.uri, null, null) > 0;
                } catch (Exception ignored) {}
                Toast.makeText(this, ok ? T("تم الحذف","Deleted") : T("تعذر الحذف","Couldn't delete"), Toast.LENGTH_SHORT).show();
                if (ok && recDlg != null) { recDlg.dismiss(); recordingsDialog(); }
            }).show();
    }

    void confirmDelete(final JSONObject o) {
        new AlertDialog.Builder(this).setTitle(T("حذف الإذاعة","Delete station")).setMessage(T("حذف \"","Delete \"") + o.optString("name") + T("\" من الإذاعات المضافة؟","\" from your added stations?")).setNegativeButton(T("إلغاء","Cancel"), null).setPositiveButton(T("حذف","Delete"), (d, w) -> {
            customs.remove(o); all.remove(o); queue.remove(o); favs.remove(o.optString("url")); saveCustoms(); saveFavs();
            rCount.setText(String.valueOf(all.size())); renderAll(); renderQuran(); refreshFav();
            Toast.makeText(this, T("تم الحذف","Deleted"), Toast.LENGTH_SHORT).show();
        }).show();
    }
    void pickDialog() {
        final List<JSONObject> src = new ArrayList<>(customs);
        if (privRows != null) src.addAll(privRows);
        sortRows(src);
        if (src.isEmpty()) { new AlertDialog.Builder(this).setTitle(T("إذاعاتي المضافة","My added stations")).setMessage(T("لم تضف أي إذاعة بعد.\nاضغط زر «إضافة إذاعة» لإضافة رابط أو ملف M3U.","You have not added any station yet.\nTap \"Add station\" to add a link or an M3U file.")).setPositiveButton(T("حسناً","OK"), null).show(); return; }
        String[] names = new String[src.size()]; for (int i = 0; i < names.length; i++) names[i] = src.get(i).optString("name");
        new AlertDialog.Builder(this).setTitle(T("إذاعاتي المضافة","My added stations")).setItems(names, (d, w) -> play(src.get(w), src)).show();
    }
    void onPlayTap() {
        if (!PlayerService.curUrl.isEmpty()) startService(new Intent(this, PlayerService.class).setAction("toggle"));
        else if (!all.isEmpty()) play(all.get(0), all); else Toast.makeText(this, T("القائمة قيد التحميل","The list is loading"), Toast.LENGTH_SHORT).show();
    }
    void step(int d) {
        if (queue.isEmpty()) queue = new ArrayList<>(all); if (queue.isEmpty()) return;
        int i = -1; for (int k = 0; k < queue.size(); k++) if (queue.get(k).optString("url").equals(PlayerService.curUrl)) i = k;
        int n = i < 0 ? 0 : (i + d + queue.size()) % queue.size(); play(queue.get(n), queue);
    }
    boolean dsOn() { return sp.getBoolean("datasaver", false); }
    boolean metered() { try { return ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).isActiveNetworkMetered(); } catch (Exception e) { return false; } }
    void play(final JSONObject o, final List<JSONObject> q) {
        final long tap = SystemClock.elapsedRealtime();
        if (dsOn() && !dsAsked && metered()) {
            new AlertDialog.Builder(this).setTitle(T("وضع توفير البيانات","Data saver")).setMessage(T("أنت تستخدم بيانات الجوال. البث المباشر يستهلك عادة من 30 إلى 60 ميجا في الساعة حسب الإذاعة. هل تريد المتابعة؟","You are on mobile data. Live radio usually uses about 30 to 60 MB per hour depending on the station. Continue?"))
                .setPositiveButton(T("تشغيل","Play"), (dl, w) -> { dsAsked = true; play(o, q); }).setNegativeButton(T("إلغاء","Cancel"), null).show();
            return;
        }
        if (dsOn() && dsBase < 0) { dsBase = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()); dsWarnAt = 50L << 20; }
        queue = new ArrayList<>(q);
        PlayerService.qNames.clear(); PlayerService.qUrls.clear(); for (JSONObject x : q) { PlayerService.qNames.add(x.optString("name")); PlayerService.qUrls.add(x.optString("url")); }
        closeTv();
        startForegroundService(new Intent(this, PlayerService.class).putExtra("name", o.optString("name")).putExtra("url", o.optString("url")).putExtra("liveTapElapsed", tap));
    }
    void toggleFavCurrent() {
        JSONObject c = current(); if (c == null) { Toast.makeText(this, T("اختر إذاعة أولاً","Pick a station first"), Toast.LENGTH_SHORT).show(); return; }
        toggleFav(c.optString("url"));
    }
    void toggleFav(String url) { if (!favs.remove(url)) favs.add(url); saveFavs(); refreshFav(); renderAll(); renderQuran(); }
    Runnable delayApply;
    void bumpDelay(int d) {
        final JSONObject c = current(); if (c == null) { Toast.makeText(this, T("اختر إذاعة أولاً","Pick a station first"), Toast.LENGTH_SHORT).show(); return; }
        String key = "d_" + c.optString("url");
        int v = Math.max(0, Math.min(120, sp.getInt(key, 0) + d));
        if (d != 0) undoUrl = "";
        sp.edit().putInt(key, v).apply(); refreshFav();
        if (delayApply != null) delayBtn.removeCallbacks(delayApply);
        delayApply = () -> { if (PlayerService.curUrl.equals(c.optString("url")) && !"idle".equals(PlayerService.state)) play(c, queue); };
        delayBtn.postDelayed(delayApply, 1500);
    }
    void updateLive() {
        if (liveBtn == null) return; JSONObject c = current(); String u = c == null ? "" : c.optString("url"); int dd = c == null ? 0 : sp.getInt("d_" + u, 0);
        GradientDrawable g = new GradientDrawable(); g.setCornerRadius(dp(21));
        if (!u.isEmpty() && u.equals(undoUrl) && dd == 0 && undoDelay > 0) { liveBtn.setText(T("↩ ", "↩ ") + undoDelay + T(" ث"," s")); liveBtn.setTextColor(Color.WHITE); g.setColor(CARD); g.setStroke(dp(1), ORANGE); liveBtn.setClickable(true); liveBtn.setContentDescription(T("ارجع لتأخيرك السابق","Restore previous delay")); }
        else if (dd > 0) { liveBtn.setText(T("للمباشر","Back to live")); liveBtn.setTextColor(Color.WHITE); g.setColor(ORANGE); liveBtn.setClickable(true); liveBtn.setContentDescription(T("الرجوع للمباشر","Back to live")); }
        else { liveBtn.setText(T("● مباشر","● LIVE")); liveBtn.setTextColor(Color.parseColor("#8FF0D0")); g.setColor(Color.parseColor("#0F3A33")); liveBtn.setClickable(false); liveBtn.setContentDescription(T("مباشر بدون تأخير","Live, no delay")); }
        liveBtn.setBackground(g);
    }
    void liveTap() {
        JSONObject c = current(); if (c == null) return; String u = c.optString("url"); int dd = sp.getInt("d_" + u, 0);
        if (dd > 0) { undoUrl = u; undoDelay = dd; if (undoExpire != null) ui.removeCallbacks(undoExpire); undoExpire = () -> { undoUrl = ""; updateLive(); }; ui.postDelayed(undoExpire, 10000); bumpDelay(-dd); }
        else if (u.equals(undoUrl) && undoDelay > 0) { int v = undoDelay; undoUrl = ""; bumpDelay(v); }
    }
    void toggleMute() { PlayerService.muted = !PlayerService.muted; PlayerService.applyMute(); muteBtn.setContentDescription(PlayerService.muted ? T("إلغاء الكتم","Unmute") : T("كتم الصوت","Mute")); muteBtn.invalidate(); Toast.makeText(this, PlayerService.muted ? T("مكتوم","Muted") : T("الصوت شغال","Sound on"), Toast.LENGTH_SHORT).show(); }
    class SpeakerView extends View {
        SpeakerView(android.content.Context c) { super(c); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), k = w / 34f; boolean mu = PlayerService.muted; int col = mu ? ORANGE : TXT;
            Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG); pt.setColor(CARD); cv.drawCircle(w / 2, h / 2, w / 2 - k, pt);
            pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(k); pt.setColor(LINE); cv.drawCircle(w / 2, h / 2, w / 2 - k, pt);
            pt.setColor(col); pt.setStyle(Paint.Style.FILL);
            float cx = w / 2 - 2 * k, cy = h / 2; Path ph = new Path(); ph.moveTo(cx - 7 * k, cy - 3 * k); ph.lineTo(cx - 3 * k, cy - 3 * k); ph.lineTo(cx + 2 * k, cy - 7 * k); ph.lineTo(cx + 2 * k, cy + 7 * k); ph.lineTo(cx - 3 * k, cy + 3 * k); ph.lineTo(cx - 7 * k, cy + 3 * k); ph.close(); cv.drawPath(ph, pt);
            pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(1.6f * k); pt.setStrokeCap(Paint.Cap.ROUND);
            cv.drawArc(new RectF(cx - 1 * k, cy - 4.5f * k, cx + 7 * k, cy + 4.5f * k), -50, 100, false, pt);
            cv.drawArc(new RectF(cx - 3 * k, cy - 8.5f * k, cx + 11 * k, cy + 8.5f * k), -50, 100, false, pt);
            if (mu) { pt.setStrokeWidth(2.4f * k); cv.drawLine(w / 2 - 9 * k, h / 2 - 9 * k, w / 2 + 9 * k, h / 2 + 9 * k, pt); }
        }
    }
    String fmtListen(long s) { long h = s / 3600, mi = (s % 3600) / 60; return h > 0 ? h + T(" س "," h ") + mi + T(" د"," m") : mi + T(" د"," m"); }
    java.util.Map<String, Long> listenMap() { java.util.Map<String, Long> r = new java.util.HashMap<>(); try { JSONObject j = new JSONObject(sp.getString("listen", "{}")); java.util.Iterator<String> it = j.keys(); while (it.hasNext()) { String k = it.next(); if (j.optLong(k) >= 60) r.put(k, j.optLong(k)); } } catch (Exception ignored) {} return r; }
    void refreshFav() {
        JSONObject cc = current(); int dd = cc == null ? 0 : sp.getInt("d_" + cc.optString("url"), 0);
        if (delayBtn != null) delayBtn.setText(dd > 0 ? T("⏱  تأخير الصوت: ","⏱  Audio delay: ") + dd + T(" ث"," s") : T("⏱  تأخير الصوت","⏱  Audio delay")); JSONObject c = current(); boolean f = c != null && favs.contains(c.optString("url")); favBtn.setText(f ? T("★  إزالة","★  Remove") : T("☆  أضف","☆  Add")); updateLive(); }
    void sleepDialog() {
        String[] items = new String[SLEEP.length]; int sel = 0;
        long left = PlayerService.sleepEnd > 0 ? (PlayerService.sleepEnd - System.currentTimeMillis()) / 60000 + 1 : 0;
        for (int i = 0; i < SLEEP.length; i++) { items[i] = SLEEP[i] == 0 ? T("بدون","Off") : SLEEP[i] + T(" دقيقة"," min"); if (left > 0 && SLEEP[i] > 0 && SLEEP[i] >= left && (sel == 0)) sel = i; }
        if (left <= 0) sel = 0;
        new AlertDialog.Builder(this).setTitle(T("مؤقت النوم","Sleep timer")).setSingleChoiceItems(items, sel, (d, w) -> {
            startService(new Intent(this, PlayerService.class).setAction("sleep").putExtra("min", SLEEP[w]));
            ui.postDelayed(this::sleepTick, 150); d.dismiss();
        }).setNegativeButton(T("إلغاء","Cancel"), null).show();
    }
    final Runnable sleepLoop = new Runnable() { public void run() { sleepTick(); if (sleepBtn != null) ui.postDelayed(this, 1000); } };
    long dsUsed() { return dsBase < 0 ? 0 : Math.max(0, android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()) - dsBase); }
    String mb(long b) { return String.format(Locale.US, "%,d", b / 1024) + T(" كيلوبايت", " KB"); }
    void dsTick() {
        if (!dsOn() || dsBase < 0) { if (dsUse != null) dsUse.setText(""); return; }
        long u = dsUsed(); if (dsUse != null) dsUse.setText(T("استهلاك هذه الجلسة: ","This session's usage: ") + mb(u));
        if (rState != null && PlayerService.state.equals("playing")) rState.setText(rBase + " · " + mb(u));
        if (u >= dsWarnAt && metered() && PlayerService.state.equals("playing")) {
            dsWarnAt = u + (50L << 20);
            new AlertDialog.Builder(this).setTitle(T("تنبيه البيانات","Data warning")).setMessage(T("استهلكت حوالي " + mb(u) + " من البيانات في هذه الجلسة. هل تريد إيقاف الإذاعة؟","You have used about " + mb(u) + " of data this session. Stop the radio?"))
                .setPositiveButton(T("إيقاف","Stop"), (dl, w) -> startService(new Intent(this, PlayerService.class).setAction("stop"))).setNegativeButton(T("متابعة","Keep playing"), null).show();
        }
    }
    void sleepTick() {
        dsTick();
        if (sleepBtn == null) return;
        long left = PlayerService.sleepEnd - System.currentTimeMillis();
        if (PlayerService.sleepEnd > 0 && left > 0) { long sec = left / 1000; sleepBtn.setText(String.format(Locale.US, T("⏲  متبقي %02d:%02d","⏲  Left %02d:%02d"), sec / 60, sec % 60)); }
        else sleepBtn.setText(T("⏲  مؤقت النوم","⏲  Sleep timer"));
    }
    void shareTo(String base) {
        JSONObject c = current();
        String t = c != null ? T("أسمع الآن ","Listening now to ") + c.optString("name") + T(" على راديو يمان"," on Yaman FM") : T("تعال اسمع إذاعات عربية ويمنية وقرآن على راديو يمان","Come listen to Arabic and Yemeni stations and Quran on Yaman FM");
        String sh = c != null ? tx("share") : tx("shareIdle"); if (!sh.isEmpty()) t = sh.replace("{name}", c != null ? c.optString("name") : "");
        String u = base.contains("t.me") ? base + Uri.encode(t) : base.contains("facebook") ? base + Uri.encode(SITE) : base + Uri.encode(t + "\n" + SITE);
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { Toast.makeText(this, T("تعذر الفتح","Couldn't open"), Toast.LENGTH_SHORT).show(); }
    }
    int addMode = 0; // 0 direct link, 1 M3U link/text, 2 M3U file
    EditText addUrlField;
    void addDialog() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(21), dp(8), dp(21), 0); l.setLayoutDirection(DIR);
        final RadioGroup rg = new RadioGroup(this); rg.setOrientation(RadioGroup.VERTICAL);
        String[] opts = {T("رابط بث مباشر","Direct stream link"), T("رابط قائمة M3U (أو الصق محتواها)","M3U list link (or paste its content)"), T("ملف M3U من الجوال","M3U file from phone")};
        for (int i = 0; i < opts.length; i++) { RadioButton rb = new RadioButton(this); rb.setText(opts[i]); rb.setId(100 + i); rg.addView(rb); }
        rg.check(100); addMode = 0;
        final EditText n = new EditText(this); n.setHint(T("اسم الإذاعة","Station name"));
        final EditText u = new EditText(this); u.setHint(T("رابط البث (http أو https)","Stream link (http or https)")); u.setInputType(InputType.TYPE_TEXT_VARIATION_URI); u.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        final TextView note = new TextView(this); note.setTextSize(11); note.setPadding(0, dp(5), 0, 0);
        l.addView(rg); l.addView(n); l.addView(u); l.addView(note);
        rg.setOnCheckedChangeListener((g, id) -> {
            addMode = id - 100;
            n.setVisibility(addMode == 0 ? View.VISIBLE : View.GONE);
            u.setVisibility(addMode == 2 ? View.GONE : View.VISIBLE);
            u.setHint(addMode == 0 ? T("رابط البث (http أو https)","Stream link (http or https)") : T("رابط ملف M3U (http أو https) أو الصق المحتوى هنا","M3U file link (http or https) or paste the content here"));
            u.setInputType(addMode == 0 ? InputType.TYPE_TEXT_VARIATION_URI : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE));
            note.setText(addMode == 0 ? "" : addMode == 1 ? T("تُضاف كل إذاعات القائمة دفعة واحدة","All stations in the list are added at once") : T("اختر ملف .m3 أو .m3u من جوالك وتُضاف كل إذاعاته","Pick an .m3 or .m3u file from your phone and all its stations are added"));
        });
        final ScrollView sv = new ScrollView(this); sv.addView(l);
        final AlertDialog dlg = new AlertDialog.Builder(this).setTitle(T("إضافة إذاعة (تحفظ على جوالك فقط)","Add station (saved on your phone only)")).setView(sv).setNegativeButton(T("إلغاء","Cancel"), null).setPositiveButton(T("إضافة","Add"), null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String nm = n.getText().toString().trim(), ur = u.getText().toString().trim();
            if (addMode == 0) {
                if (nm.isEmpty() || !(ur.startsWith("https://") || ur.startsWith("http://"))) { Toast.makeText(this, T("الاسم والرابط (يبدأ بـ http أو https) مطلوبان","Name and link (starting with http or https) are required"), Toast.LENGTH_LONG).show(); return; }
                int k = addStations(Collections.singletonList(new String[]{nm, Urls.http(ur)}));
                Toast.makeText(this, k > 0 ? T("تمت الإضافة في قسم إذاعات > المضافة","Added under Stations > Added") : T("هذه الإذاعة مضافة من قبل","This station is already added"), Toast.LENGTH_LONG).show(); dlg.dismiss();
            } else if (addMode == 1) {
                if ((ur.startsWith("https://") || ur.startsWith("http://")) && ur.indexOf('\n') < 0) {
                    final String link = ur; Toast.makeText(this, T("جاري تحميل القائمة...","Loading the list..."), Toast.LENGTH_SHORT).show(); dlg.dismiss();
                    pool.execute(() -> { try { String body = get(link); ui.post(() -> importM3u(body)); } catch (Exception e) { ui.post(() -> Toast.makeText(this, T("تعذر تحميل القائمة، تأكد من الرابط","Couldn't load the list, check the link"), Toast.LENGTH_LONG).show()); } });
                } else if (ur.contains("#EXT") || ur.contains("http")) { dlg.dismiss(); importM3u(ur); }
                else Toast.makeText(this, T("ضع رابط https لملف M3U أو الصق محتواه","Enter an https link to an M3U file or paste its content"), Toast.LENGTH_LONG).show();
            } else {
                dlg.dismiss();
                Intent it = new Intent(Intent.ACTION_GET_CONTENT); it.setType("*/*"); it.addCategory(Intent.CATEGORY_OPENABLE);
                try { startActivityForResult(Intent.createChooser(it, T("اختر ملف M3U","Pick an M3U file")), 77); } catch (Exception e) { Toast.makeText(this, T("تعذر فتح الملفات","Couldn't open files"), Toast.LENGTH_LONG).show(); }
            }
        }));
        dlg.show();
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_LOGO) {
            if (res == RESULT_OK && data != null && data.getData() != null && adminSite != null) adminSite.onLogoPicked(data.getData());
            return;
        }
        if (req == MangoTab.REQ_M3U && res == RESULT_OK && data != null && data.getData() != null && mango != null) { mango.onPickedM3u(data.getData()); return; }
        if (req == 80 && res == RESULT_OK && data != null && data.getData() != null) {   // ipaudio picked in the links tab
            try {
                doImport(readAll(getContentResolver().openInputStream(data.getData())));
            } catch (Exception e) { Toast.makeText(this, T("تعذر قراءة الملف", "Couldn't read the file"), Toast.LENGTH_SHORT).show(); }
        }
        if (req == 78 && res == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            try { JSONObject o = new JSONObject(); o.put("app", "yaman-fm"); o.put("favs", new JSONArray(new ArrayList<>(favs))); o.put("customs", new JSONArray(customs));
                OutputStream os = getContentResolver().openOutputStream(uri); os.write(o.toString().getBytes("UTF-8")); os.close();
                Toast.makeText(this, T("تم حفظ النسخة","Backup saved"), Toast.LENGTH_SHORT).show();
            } catch (Exception e) { Toast.makeText(this, T("تعذر حفظ النسخة","Couldn't save backup"), Toast.LENGTH_SHORT).show(); }
        }
        if (req == 79 && res == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            try { JSONObject o = new JSONObject(readAll(getContentResolver().openInputStream(uri)));
                if (!"yaman-fm".equals(o.optString("app"))) throw new Exception("bad");
                Set<String> f = new HashSet<>(sp.getStringSet("favs", new HashSet<>())); JSONArray fa = o.optJSONArray("favs"); if (fa != null) for (int i = 0; i < fa.length(); i++) f.add(fa.getString(i));
                JSONArray ca = new JSONArray(sp.getString("customs", "[]")); Set<String> have = new HashSet<>(); for (int i = 0; i < ca.length(); i++) have.add(ca.getJSONObject(i).optString("url"));
                JSONArray cb = o.optJSONArray("customs"); if (cb != null) for (int i = 0; i < cb.length(); i++) { JSONObject c = cb.getJSONObject(i); if (have.add(c.optString("url"))) ca.put(c); }
                sp.edit().putStringSet("favs", f).putString("customs", ca.toString()).commit();
                Toast.makeText(this, T("تمت استعادة النسخة","Backup restored"), Toast.LENGTH_SHORT).show(); recreate();
            } catch (Exception e) { Toast.makeText(this, T("ملف النسخة غير صالح","Invalid backup file"), Toast.LENGTH_SHORT).show(); }
        }
        if (req == 77 && res == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            pool.execute(() -> { try { String body = readAll(getContentResolver().openInputStream(uri)); ui.post(() -> importM3u(body)); } catch (Exception e) { ui.post(() -> Toast.makeText(this, T("تعذر قراءة الملف","Couldn't read the file"), Toast.LENGTH_LONG).show()); } });
        }
    }
    // returns number actually added
    int addStations(List<String[]> items) {
        Set<String> have = new HashSet<>(); for (JSONObject o : all) have.add(o.optString("url"));
        int k = 0;
        for (String[] it : items) {
            String u = Urls.http(it[1]);
            if (u.isEmpty() || have.contains(u)) continue;
            try { JSONObject o = new JSONObject().put("name", it[0]).put("cat", "المضافة").put("url", u).put("group", ""); customs.add(o); all.add(o); have.add(u); k++; } catch (Exception ignored) {}
        }
        if (k > 0) { saveCustoms(); rCount.setText(String.valueOf(all.size())); renderAll(); }
        return k;
    }
    void importM3u(String body) {
        List<String[]> items = new ArrayList<>(); String name = null; int skipped = 0;
        for (String raw : body.split("\\r?\\n")) {
            String ln = raw.trim(); if (ln.startsWith("\uFEFF")) ln = ln.substring(1).trim();
            if (ln.isEmpty()) continue;
            if (ln.startsWith("#EXTINF")) { int c = ln.lastIndexOf(','); name = c >= 0 ? ln.substring(c + 1).trim() : null; if (name == null || name.isEmpty()) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("tvg-name=\"([^\"]*)\"").matcher(ln); if (m.find()) name = m.group(1); } }
            else if (ln.startsWith("#")) continue;
            else if (ln.startsWith("https://") || ln.startsWith("http://")) { items.add(new String[]{name == null || name.isEmpty() ? T("إذاعة ","Station ") + (items.size() + 1) : name, Urls.http(ln)}); name = null; if (items.size() >= 2000) break; }
            else { skipped++; name = null; }
        }
        if (items.isEmpty()) { Toast.makeText(this, skipped > 0 ? T("لم أجد روابط صالحة في القائمة","No valid links found in the list") : T("لم أجد إذاعات في القائمة","No stations found in the list"), Toast.LENGTH_LONG).show(); return; }
        int k = addStations(items);
        Toast.makeText(this, T("أضيفت ","Added ") + k + T(" إذاعة"," stations") + (skipped > 0 ? T(" (تخطيت "," (skipped ") + skipped + T(" رابط غير صالح)"," invalid links)") : "") + T(" في إذاعات > المضافة"," under Stations > Added"), Toast.LENGTH_LONG).show();
    }

    TextView radioTrackBtn;
    @Override public void onAudioTracksChanged() {
        if (radioTrackBtn == null) return;
        AudioTracks audio = PlayerService.stationAudioTracks();
        radioTrackBtn.setVisibility(audio != null && audio.hasChoices() ? View.VISIBLE : View.GONE);
    }

    @Override public void onState(String name, String st) {
        onAudioTracksChanged();
        ui.post(() -> {
            if (st.equals("playing") || st.equals("loading")) stopRecPlay();
            JSONObject c = current(); rName.setText(st.equals("idle") || name == null || name.isEmpty() ? T("لم تختر إذاعة بعد","No station selected") : name);
            String dt = PlayerService.detail;
            rBase = st.equals("playing") ? T("يعمل الآن","Playing now") : st.equals("loading") ? (dt.isEmpty() ? T("جاري الاتصال...","Connecting...") : dt) : st.equals("paused") ? T("متوقف مؤقتاً","Paused") : st.equals("error") ? (dt.isEmpty() ? T("تعذر تشغيل هذه الإذاعة، جرّب غيرها","Couldn't play this station, try another") : dt) : T("جاهز","Ready");
            if (st.equals("playing") && !PlayerService.nowTitle.isEmpty()) rBase = "\u266A " + PlayerService.nowTitle;
            // the notification permission is asked when there is something to notify about, not at launch
            if (st.equals("playing") && Build.VERSION.SDK_INT >= 33 && !sp.getBoolean("notif_asked", false)
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                sp.edit().putBoolean("notif_asked", true).apply();
                try { requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1); } catch (Throwable ignored) {}
            }
            rState.setText(rBase); if (nextFail != null) nextFail.setVisibility(st.equals("error") ? View.VISIBLE : View.GONE);
            playBtn.setText(st.equals("playing") || st.equals("loading") ? "❚❚" : "▶");
            if (wave != null) wave.setRunning(st.equals("playing"));
            if (logoDisc != null) { ui.removeCallbacks(pulse); if (st.equals("playing")) ui.post(pulse); else logoDisc.animate().scaleX(1f).scaleY(1f).setDuration(200).start(); }
            sleepTick();
            refreshFav(); renderAll(); renderQuran(); if (isCustomId(curTab)) renderCustom(curTab);
        });
    }

    // ================= lists =================
    LinearLayout allChips2; View allSubHost; String chipAll2 = "الكل";
    void buildStations() {
        LinearLayout p = panes[1];
        EditText s = new EditText(this); s.setHint(T("ابحث بالاسم أو الدولة أو القسم...","Search by name, country or section...")); s.setHintTextColor(DIM); s.setTextColor(TXT); s.setSingleLine(); s.setPadding(dp(13), 0, dp(13), 0); box(s, CARD, LINE, 21);
        s.addTextChangedListener(new TextWatcher() { public void beforeTextChanged(CharSequence a, int b, int c, int d) {} public void onTextChanged(CharSequence a, int b, int c, int d) {}
            public void afterTextChanged(Editable e) {
                final String q = e.toString().trim().toLowerCase(Locale.ROOT);
                ui.removeCallbacks(searchRun);
                searchRun = () -> { allQ = q; renderAll(); };
                ui.postDelayed(searchRun, 250);
            } });
        p.addView(s, lpm(-1, dp(43), 0, 5, 0, 5));
        allChips = new LinearLayout(this); p.addView(hsOf(allChips), lpm(-1, -2, 0, 0, 0, 5));
        allChips2 = new LinearLayout(this); allSubHost = hsOf(allChips2); allSubHost.setVisibility(View.GONE); p.addView(allSubHost, lpm(-1, -2, 0, 0, 0, 5));
        allList = new LinearLayout(this); allList.setOrientation(LinearLayout.VERTICAL); p.addView(allList, lp(-1, -2));
        allFt = tv("", 11, DIM, false); allFt.setGravity(Gravity.CENTER); allFt.setVisibility(View.GONE); p.addView(allFt, lpm(-1, -2, 0, 13, 0, 0));
    }
    void buildQuran() {
        LinearLayout p = panes[2];
        EditText s = new EditText(this); s.setHint(T("ابحث عن قارئ أو إذاعة قرآن...","Search a reciter or Quran station...")); s.setHintTextColor(DIM); s.setTextColor(TXT); s.setSingleLine(); s.setPadding(dp(13), 0, dp(13), 0); box(s, CARD, LINE, 21);
        s.addTextChangedListener(new TextWatcher() { public void beforeTextChanged(CharSequence a, int b, int c, int d) {} public void onTextChanged(CharSequence a, int b, int c, int d) {}
            public void afterTextChanged(Editable e) {
                final String q = e.toString().trim().toLowerCase(Locale.ROOT);
                ui.removeCallbacks(quranRun);
                quranRun = () -> { quranQ = q; renderQuran(); };
                ui.postDelayed(quranRun, 250);
            } });
        p.addView(s, lpm(-1, dp(43), 0, 5, 0, 8));
        HorizontalScrollView qh = new HorizontalScrollView(this); qh.setHorizontalScrollBarEnabled(false); quranChips = new LinearLayout(this); qh.addView(quranChips); p.addView(qh, lpm(-1, -2, 0, 0, 0, 8));
        quranList = new LinearLayout(this); quranList.setOrientation(LinearLayout.VERTICAL); p.addView(quranList, lp(-1, -2));
    }
    void renderAll() {
        if (allChips == null) return;
        if (!privDone && !privBusy && !sp.getString("tok", "").isEmpty()) loadPrivate();
        final List<String> AC = tabCats("t_all"); List<String> src = new ArrayList<>(feedCats); for (JSONObject o : all) src.add(o.optString("cat"));
        List<String> CA = new ArrayList<>(); for (String c : src) if (!c.isEmpty() && !CA.contains(c) && (AC == null || AC.contains(c) || AC.contains(topOf(c)))) CA.add(c);
        final java.util.Map<String, Long> LM = listenMap(); List<String> cats = new ArrayList<>(); cats.add("الكل"); cats.add("المفضلة"); if (!LM.isEmpty()) cats.add("الأكثر استماعاً");
        for (String c : CA) { String k = topOf(c); if (!k.equals("قرآن") && !cats.contains(k)) cats.add(k); }
        if (!cats.contains(chipAll)) chipAll = "الكل";
        List<String> subs = new ArrayList<>(); for (String c : CA) if (c.indexOf(" > ") > 0 && topOf(c).equals(chipAll)) subs.add(c.substring(chipAll.length() + 3));
        if (!subs.isEmpty()) { if (!chipAll2.equals("الكل") && !subs.contains(chipAll2)) chipAll2 = "الكل"; } else chipAll2 = "الكل";
        allChips.removeAllViews();
        for (final String c : cats) { TextView t = chipView(c.equals("المفضلة") ? "★ " + cd(c) + " " + favs.size() : cd(c), c.equals(chipAll));
            t.setOnClickListener(v -> { chipAll = c; chipAll2 = "الكل"; renderAll(); }); if (c.equals("الأكثر استماعاً")) t.setOnLongClickListener(v -> { new AlertDialog.Builder(this).setTitle(T("مسح الأكثر استماعاً؟","Reset most listened?")).setPositiveButton(T("مسح","Reset"), (d, w) -> { sp.edit().remove("listen").apply(); chipAll = "الكل"; renderAll(); }).setNegativeButton(T("إلغاء","Cancel"), null).show(); return true; }); allChips.addView(t, lpm(-2, -2, 5, 0, 5, 0)); }
        allChips2.removeAllViews();
        if (!subs.isEmpty()) { allSubHost.setVisibility(View.VISIBLE); List<String> sn = new ArrayList<>(); sn.add("الكل"); sn.addAll(subs);
            for (final String c : sn) { TextView t = chipView(cd(c), c.equals(chipAll2)); t.setOnClickListener(v -> { chipAll2 = c; renderAll(); }); allChips2.addView(t, lpm(-2, -2, 5, 0, 5, 0)); } } else allSubHost.setVisibility(View.GONE);
        List<JSONObject> rows = new ArrayList<>();
        for (JSONObject o : all) {
            String c = o.optString("cat");
            if (chipAll.equals("المفضلة")) { if (!favs.contains(o.optString("url"))) continue; }
            else if (chipAll.equals("الأكثر استماعاً")) { if (!LM.containsKey(o.optString("url"))) continue; }
            else if (chipAll.equals("الكل")) { if (topOf(c).equals("قرآن")) continue; if (AC != null && !(AC.contains(c) || AC.contains(topOf(c)))) continue; }
            else if (c.equals(chipAll)) { if (!chipAll2.equals("الكل")) continue; }
            else if (!(topOf(c).equals(chipAll) && c.indexOf(" > ") > 0 && (chipAll2.equals("الكل") || c.equals(chipAll + " > " + chipAll2)))) continue;
            if (!allQ.isEmpty() && !(o.optString("name") + " " + o.optString("group") + " " + ctryOf(o.optString("url")) + " " + cd(o.optString("cat"))).toLowerCase(Locale.ROOT).contains(allQ)) continue;
            rows.add(o);
        }
        if (chipAll.equals("الأكثر استماعاً")) { Collections.sort(rows, (x, y) -> Long.compare(LM.get(y.optString("url")), LM.get(x.optString("url")))); if (rows.size() > 10) rows.subList(10, rows.size()).clear(); topMode = true; } else { sortRows(rows); topMode = false; }
        fillList(allList, rows, false, emptyMsg(chipAll.equals("المفضلة") ? T("لا توجد إذاعات مفضلة بعد. اضغط ☆ بجانب أي إذاعة.","No favorites yet. Tap ☆ next to any station.") : (allQ.isEmpty() && feedCats.contains(chipAll) ? T("لا توجد إذاعات في هذا القسم بعد","No stations in this section yet") : T("لا توجد نتائج","No results"))));
    }
    // ================= app update =================
    static final String UPDATE_LAST_CHECK_KEY = "upd_at:/app/updates.json";
    volatile boolean updChecking = false, updDownloading = false;
    final Runnable bgLoop = new Runnable() { public void run() { loadFeed(false); checkUpdate(false); ui.postDelayed(this, 30 * 60000L); } };
    TextView updLine;
    void setUpdLine(String t) { if (updLine != null) updLine.setText(t); if (aboutStatus != null) aboutStatus.setText(t); }
    String versionLabel() {
        String v = "";
        try { v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        return T("الإصدار ", "Version ") + v + (v.startsWith("0.") ? T(" (تجريبي)", " (beta)") : "");
    }
    FrameLayout aboutOverlay; TextView aboutStatus;
    void buildAbout() {
        aboutOverlay = new FrameLayout(this); aboutOverlay.setBackgroundColor(BG); aboutOverlay.setVisibility(View.GONE); aboutOverlay.setClickable(true); aboutOverlay.setLayoutDirection(DIR);
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL); col.setPadding(dp(13), dp(8), dp(13), dp(21));
        LinearLayout hd = new LinearLayout(this); hd.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = tv(DIR == View.LAYOUT_DIRECTION_RTL ? "→" : "←", 18, TXT, true); back.setGravity(Gravity.CENTER); box(back, CARD, LINE, 21); back.setOnClickListener(v -> closeAbout());
        hd.addView(back, lp(dp(43), dp(43)));
        TextView ht = tv(T("حول التطبيق", "About"), 18, TXT, true); ht.setGravity(Gravity.CENTER); hd.addView(ht, new LinearLayout.LayoutParams(0, -2, 1f));
        hd.addView(new View(this), lp(dp(43), dp(43)));
        col.addView(hd, lp(-1, -2));
        ImageView lg = new ImageView(this); lg.setImageResource(R.drawable.logo); lg.setPadding(dp(13), dp(13), dp(13), dp(13));
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(Color.parseColor("#F4F6FB")); g.setStroke(dp(5), ORANGE); lg.setBackground(g);
        col.addView(lg, lpm(dp(120), dp(120), 0, 21, 0, 0));
        // Secret entry: seven quick taps on the logo inside About open the hidden control panel. No visible button.
        final int[] taps = {0};
        final Runnable tapReset = () -> taps[0] = 0;
        lg.setOnClickListener(v -> {
            taps[0]++;
            ui.removeCallbacks(tapReset);
            if (taps[0] == 5 || taps[0] == 6) { try { v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); } catch (Exception ignored) {} }
            if (taps[0] >= 7) {
                taps[0] = 0;
                openAdmin();
                return;
            }
            ui.postDelayed(tapReset, 3000);
        });
        TextView nm = tv(T("راديو يمان  |  Yaman FM", "Yaman FM Radio"), 18, TXT, true); nm.setGravity(Gravity.CENTER); col.addView(nm, lpm(-1, -2, 0, 13, 0, 0));
        TextView ver = tv(versionLabel(), 14, ORANGE, true); ver.setGravity(Gravity.CENTER); ver.setPadding(dp(13), dp(5), dp(13), dp(5)); box(ver, BG, ORANGE, 13); col.addView(ver, lpm(-2, -2, 0, 8, 0, 0));
        TextView ds = tv(T("إذاعات عربية ويمنية وقرآن في تطبيق واحد، مع مؤقت نوم والمفضلة وإضافة إذاعاتك بالرابط أو M3U.", "Arabic, Yemeni and Quran stations in one app, with sleep timer, favorites, and your own stations by link or M3U."), 14, DIM, false); ds.setGravity(Gravity.CENTER); ds.setLineSpacing(dp(5), 1f);
        col.addView(ds, lpm(-1, -2, 13, 13, 13, 21));
        dsToggle = tv("", 14, TXT, true); dsToggle.setGravity(Gravity.CENTER); dsToggle.setPadding(dp(8), dp(13), dp(8), dp(13));
        dsToggle.setOnClickListener(v -> { sp.edit().putBoolean("datasaver", !dsOn()).apply(); dsBase = -1; dsAsked = false; styleDs(); dsTick(); });
        col.addView(dsToggle, lpm(-1, -2, 5, 0, 5, 5));
        dsUse = tv("", 11, DIM, false); dsUse.setGravity(Gravity.CENTER); col.addView(dsUse, lpm(-1, -2, 0, 0, 0, 13)); styleDs();
        LinearLayout bk = new LinearLayout(this); bk.setOrientation(LinearLayout.HORIZONTAL);
        TextView bs = tv(T("حفظ نسخة المفضلة","Save favorites backup"), 14, TXT, true); bs.setGravity(Gravity.CENTER); bs.setPadding(dp(5), dp(13), dp(5), dp(13)); box(bs, CARD, LINE, 13);
        bs.setOnClickListener(v -> { try { Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("application/json"); i.putExtra(Intent.EXTRA_TITLE, "yaman-fm-backup.json"); startActivityForResult(i, 78); } catch (Exception e) { Toast.makeText(this, T("تعذر فتح الملفات","Couldn't open files"), Toast.LENGTH_SHORT).show(); } });
        TextView br = tv(T("استعادة النسخة","Restore backup"), 14, TXT, true); br.setGravity(Gravity.CENTER); br.setPadding(dp(5), dp(13), dp(5), dp(13)); box(br, CARD, LINE, 13);
        br.setOnClickListener(v -> { try { Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*"); startActivityForResult(i, 79); } catch (Exception e) { Toast.makeText(this, T("تعذر فتح الملفات","Couldn't open files"), Toast.LENGTH_SHORT).show(); } });
        bk.addView(bs, lpm(0, -2, 0, 0, 5, 0)); ((LinearLayout.LayoutParams) bs.getLayoutParams()).weight = 1f;
        bk.addView(br, lpm(0, -2, 5, 0, 0, 0)); ((LinearLayout.LayoutParams) br.getLayoutParams()).weight = 1f;
        col.addView(bk, lpm(-1, -2, 5, 0, 5, 13));
        TextView shT = tv(T("شارك التطبيق","Share the app"), 14, DIM, true); shT.setGravity(Gravity.CENTER); col.addView(shT, lpm(-1, -2, 0, 0, 0, 8));
        col.addView(socialRow(false), lpm(-1, -2, 0, 0, 0, 13));
        TextView up = tv(T("تحديث", "Update"), 14, Color.WHITE, true); up.setGravity(Gravity.CENTER); up.setPadding(0, dp(13), 0, dp(13)); box(up, ORANGE, ORANGE, 13); up.setOnClickListener(v -> checkUpdate(true));
        col.addView(up, lpm(-1, -2, 5, 0, 5, 0));
        aboutStatus = tv(updLine != null ? updLine.getText().toString() : "", 11, DIM, false); aboutStatus.setGravity(Gravity.CENTER); aboutStatus.setPadding(0, dp(8), 0, 0); col.addView(aboutStatus, lp(-1, -2));
        TextView love = tv(T("صمم بحب ❤ يمان", "Made with ❤ by Yaman"), 11, DIM, false); love.setGravity(Gravity.CENTER); col.addView(love, lpm(-1, -2, 0, 21, 0, 0));
        ScrollView sv = new ScrollView(this); sv.addView(col); aboutOverlay.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        root.addView(aboutOverlay, new FrameLayout.LayoutParams(-1, -1));
    }
    void styleDs() { boolean on = dsOn(); dsToggle.setText((on ? "✓  " : "") + T("وضع توفير البيانات: ", "Data saver: ") + (on ? T("مفعّل","On") : T("متوقف","Off"))); box(dsToggle, on ? ORANGE : CARD, on ? ORANGE : LINE, 13); dsToggle.setTextColor(on ? Color.WHITE : TXT); }
    void showAbout() { if (aboutOverlay != null) aboutOverlay.setVisibility(View.VISIBLE); }
    void closeAbout() { if (aboutOverlay != null) aboutOverlay.setVisibility(View.GONE); }
    void checkUpdate(final boolean manual) {
        if (updDownloading) { if (manual) setUpdLine(T("جارٍ تنزيل التحديث...", "Downloading the update...")); return; }
        if (updChecking) { if (manual) setUpdLine(T("جارٍ فحص التحديث...", "Checking for updates...")); return; }
        if (!manual && !UpdateChecker.due(this)) return;
        updChecking = true;
        lastUpd = System.currentTimeMillis();
        sp.edit().putLong(UPDATE_LAST_CHECK_KEY, lastUpd).apply();
        if (manual) setUpdLine(T("جارٍ فحص التحديث...", "Checking for updates..."));
        pool.execute(() -> {
            UpdateChecker.Info found = null;
            Exception err = null;
            try { found = UpdateChecker.fetchLatest(); } catch (Exception e) { err = e; }
            UpdateChecker.markChecked(this);
            final UpdateChecker.Info info = found;
            final Exception error = err;
            ui.post(() -> {
                updChecking = false;
                if (isFinishing()) return;
                if (info == null) {
                    setUpdLine(T("تعذر فحص التحديث: ", "Update check failed: ") + (error == null ? "" : reason(error)));
                    return;
                }
                if (info.versionCode <= UpdateChecker.currentVersionCode(this)) {
                    setUpdLine(T("أنت على آخر إصدار", "You have the latest version"));
                    return;
                }
                setUpdLine(T("يتوفر تحديث: ", "Update available: ") + info.versionName);
                if (manual) { sp.edit().remove("update_skip_code").apply(); updShown = false; }
                if (manual || sp.getInt("update_skip_code", 0) != info.versionCode) {
                    if (!updShown && !isFinishing()) showUpdate(info);
                }
            });
        });
    }
    void showUpdate(final UpdateChecker.Info info) {
        updShown = true;
        final Dialog dlg = new Dialog(this); dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(21), dp(21), dp(21), dp(21)); box(box, CARD, LINE, 21);
        box.setLayoutDirection(DIR);
        TextView h = tv(T("يتوفر تحديث جديد","A new update is available"), 18, TXT, true); h.setGravity(Gravity.CENTER); box.addView(h, lp(-1, -2));
        TextView v = tv(T("الإصدار ","Version ") + info.versionName, 14, ORANGE, true); v.setGravity(Gravity.CENTER); box.addView(v, lpm(-1, -2, 0, 5, 0, 8));
        String notes = info.notes == null ? "" : info.notes.trim();
        if (notes.length() > 600) notes = notes.substring(0, 600) + "…";
        if (!notes.isEmpty()) { TextView n = tv(notes, 14, DIM, false); n.setLineSpacing(dp(5), 1f); box.addView(n, lpm(-1, -2, 0, 0, 0, 13)); }
        final TextView go = tv(T("تحميل وتحديث","Download and update"), 14, Color.WHITE, true); go.setGravity(Gravity.CENTER); go.setPadding(0, dp(13), 0, dp(13)); box(go, ORANGE, ORANGE, 13);
        final TextView later = tv(T("لاحقاً","Later"), 14, DIM, false); later.setGravity(Gravity.CENTER); later.setPadding(0, dp(13), 0, 0);
        final ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); pb.setMax(100); pb.setVisibility(View.GONE);
        final TextView cap = tv("", 11, DIM, false); cap.setGravity(Gravity.CENTER); cap.setVisibility(View.GONE);
        box.addView(go, lp(-1, -2)); box.addView(later, lp(-1, -2)); box.addView(pb, lpm(-1, -2, 0, 8, 0, 0)); box.addView(cap, lp(-1, -2));
        later.setOnClickListener(x -> { sp.edit().putInt("update_skip_code", info.versionCode).apply(); dlg.dismiss(); });
        go.setOnClickListener(x -> {
            go.setEnabled(false); go.setAlpha(0.5f); later.setVisibility(View.GONE); pb.setVisibility(View.VISIBLE); cap.setVisibility(View.VISIBLE); cap.setText(T("جارٍ التنزيل...","Downloading..."));
            dlg.setCancelable(false);
            updDownloading = true;
            pool.execute(() -> {
                File f = null; Exception err = null;
                try {
                    f = UpdateChecker.download(this, info, (pct, done, total) -> ui.post(() -> {
                        if (isFinishing()) return;
                        if (pct >= 0) pb.setProgress(pct);
                        cap.setText(T("جارٍ التنزيل... ", "Downloading... ") + (pct >= 0 ? pct + "%" : done / 1024 + " KB"));
                    }));
                } catch (Exception e) { err = e; }
                final File file = f; final Exception error = err;
                ui.post(() -> {
                    updDownloading = false;
                    if (isFinishing()) return;
                    if (file != null && file.exists()) {
                        cap.setText(T("اكتمل التنزيل، أكّد التثبيت","Download complete, confirm install"));
                        dlg.dismiss();
                        installUpdate(file);
                    } else {
                        cap.setText(T("تعذر التحديث: ", "Update failed: ") + (error == null ? "" : reason(error)));
                        pb.setVisibility(View.GONE); go.setEnabled(true); go.setAlpha(1f); later.setVisibility(View.VISIBLE); dlg.setCancelable(true);
                    }
                });
            });
        });
        dlg.setContentView(box); dlg.show();
        if (dlg.getWindow() != null) { dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT)); dlg.getWindow().setLayout((int) (getResources().getDisplayMetrics().widthPixels * 0.88f), -2); }
    }

    File pendingUpdate;
    void openSiteFallback() { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SITE))); } catch (Exception ignored) {} }
    void resumeInstall() {
        if (pendingUpdate != null && !UpdateChecker.needsInstallPermission(this)) {
            File p = pendingUpdate; pendingUpdate = null;
            if (p.exists()) { try { UpdateChecker.install(this, p); } catch (Exception e) { setUpdLine(T("تعذر فتح المثبّت", "Couldn't open the installer")); } }
        }
    }
    void installUpdate(final File apk) {
        if (UpdateChecker.needsInstallPermission(this)) {
            pendingUpdate = apk;
            new AlertDialog.Builder(this)
                .setTitle(T("السماح بالتثبيت", "Allow install"))
                .setMessage(T("فعّل «السماح من هذا المصدر» ثم ارجع للتطبيق لإكمال التحديث.", "Turn on \"Allow from this source\", then return to the app to finish the update."))
                .setNegativeButton(T("إلغاء", "Cancel"), (d, w) -> pendingUpdate = null)
                .setPositiveButton(T("فتح الإعدادات", "Open settings"), (d, w) -> {
                    try { startActivity(UpdateChecker.installPermissionIntent(this)); }
                    catch (Exception e) { pendingUpdate = null; setUpdLine(T("تعذر فتح الإعدادات", "Couldn't open settings")); }
                }).show();
            return;
        }
        try {
            UpdateChecker.install(this, apk);
            Toast.makeText(this, T("أكّد التثبيت لإكمال التحديث", "Confirm the install to finish updating"), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            setUpdLine(T("تعذر فتح المثبّت", "Couldn't open the installer"));
            openSiteFallback();
        }
    }
    void widgetDialog() {
        final String[] items = {T("ودجت صغير 4×1 (شريط)","Small 4x1 (bar)"), T("ودجت مربع 2×2","Square 2x2")};
        new AlertDialog.Builder(this).setTitle(T("اختر شكل الودجت","Choose widget size")).setItems(items, (d, w) -> {
            try {
                android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(this);
                if (Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported()) {
                    m.requestPinAppWidget(new ComponentName(this, w == 0 ? RadioWidget.class : RadioWidget.Small.class), null, null);
                    return;
                }
            } catch (Exception ignored) {}
            Toast.makeText(this, T("اضغط مطولاً على الشاشة الرئيسية ← الودجت ← راديو يمان","Long-press the home screen > Widgets > Yaman FM"), Toast.LENGTH_LONG).show();
        }).setNegativeButton(T("إلغاء","Cancel"), null).show();
    }
    static final int REQ_LOGO = 91;
    String quranGroup = "";
    LinearLayout quranChips;
    void renderQuran() {
        if (quranList == null) return;
        List<String> gs = new ArrayList<>(); Map<String, Integer> cnt = new HashMap<>();
        for (JSONObject o : all) { if (!o.optString("cat").equals("قرآن")) continue; String g = o.optString("group"); if (g.isEmpty()) g = "القراء"; if (!gs.contains(g)) gs.add(g); cnt.put(g, cnt.containsKey(g) ? cnt.get(g) + 1 : 1); }
        final List<String> pref = Arrays.asList("القراء", "إذاعات", "ترجمات"); Collections.sort(gs, (x, y) -> { int a = pref.indexOf(x), b = pref.indexOf(y); return (a < 0 ? 9 : a) - (b < 0 ? 9 : b); });
        if (!gs.contains(quranGroup)) quranGroup = gs.isEmpty() ? "" : gs.get(0);
        quranChips.removeAllViews();
        for (final String g : gs) { boolean on = g.equals(quranGroup); TextView t = tv(cd(g) + " " + cnt.get(g), 14, on ? TXT : DIM, on); t.setPadding(dp(13), dp(8), dp(13), dp(8)); box(t, on ? ORANGE : CARD, on ? ORANGE : LINE, 21);
            t.setOnClickListener(v -> { quranGroup = g; renderQuran(); }); quranChips.addView(t, lpm(-2, -2, 5, 0, 5, 0)); }
        List<JSONObject> rows = new ArrayList<>();
        for (JSONObject o : all) { if (!o.optString("cat").equals("قرآن")) continue;
            String g = o.optString("group"); if (g.isEmpty()) g = "القراء"; if (!g.equals(quranGroup)) continue;
            if (!quranQ.isEmpty() && !(o.optString("name") + " " + o.optString("group")).toLowerCase(Locale.ROOT).contains(quranQ)) continue; rows.add(o); }
        sortRows(rows);
        fillList(quranList, rows, false, emptyMsg(T("لا توجد نتائج","No results")));
    }
    // alphabetical (Arabic) order: ignores tashkeel, hamza forms and the leading "ال"; Arabic names first, then Latin
    static String sortKey(String n) {
        String s = n == null ? "" : n.trim().replaceAll("[\\u064B-\\u065F\\u0670\\u0640]", "").replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ى', 'ي').replace('ة', 'ه');
        if (s.startsWith("ال") && s.length() > 3) s = s.substring(2);
        return s.toLowerCase(Locale.ROOT);
    }
    static boolean isArabic(String s) { for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (c >= 0x0600 && c <= 0x06FF) return true; if (Character.isLetter(c)) return false; } return false; }
    int catIdx(String c) { int i = feedCats.indexOf(c); return i < 0 ? 999 : i; }
    static int gw(JSONObject o) { String g = o.optString("group"); return g.equals("ترجمات") ? 2 : g.equals("القراء") ? 1 : 0; }
    void sortRows(List<JSONObject> rows) {
        final java.text.Collator col = java.text.Collator.getInstance(new Locale("ar")); col.setStrength(java.text.Collator.SECONDARY);
        Collections.sort(rows, (x, y) -> { int cx = catIdx(x.optString("cat")), cy = catIdx(y.optString("cat")); if (cx != cy) return cx - cy;
            int gx = gw(x), gy = gw(y); if (gx != gy) return gx - gy;
            String a = sortKey(x.optString("name")), b = sortKey(y.optString("name")); boolean aa = isArabic(a), ab = isArabic(b);
            if (aa != ab) return aa ? -1 : 1; return col.compare(a, b); });
    }
    boolean topMode = false;
    /** Fetch the account's private stations once per session and merge them into the normal list. Read-only, never stored on disk. */
    void loadPrivate() {
        if (privBusy || privDone) return;
        String tok = sp.getString("tok", "");
        if (tok.isEmpty()) return;
        privBusy = true; privDone = true; privRows = null;
        try {
            JSONObject b = new JSONObject().put("token", tok);
            Token.post(this, "/api/stations/list", b, (st, j) -> {
                privBusy = false;
                if (st == 200 && j.optBoolean("ok")) {
                    List<JSONObject> r = new ArrayList<>();
                    JSONArray a = j.optJSONArray("stations");
                    if (a != null) for (int i = 0; i < a.length(); i++) {
                        JSONObject o = a.optJSONObject(i); if (o == null) continue;
                        String u = o.optString("url", ""); if (!(u.startsWith("http://") || u.startsWith("https://"))) continue;
                        try { r.add(new JSONObject().put("name", o.optString("name", "")).put("url", u).put("cat", "").put("group", "")); } catch (Exception ignored) {}
                    }
                    privRows = r.isEmpty() ? null : r;
                } else if (st == 401 || "bad_token".equals(j.optString("code"))) {
                    // invalid token: no automatic retry (would hit the rate limit); a saved new token resets privDone
                }
            });
        } catch (Exception e) { privBusy = false; }
    }

    void fillList(LinearLayout box, final List<JSONObject> rows, boolean grouped, String empty) {
        box.removeAllViews();
        if (rows.isEmpty()) { TextView e = tv(empty, 14, DIM, false); e.setGravity(Gravity.CENTER); e.setPadding(0, dp(34), 0, 0); box.addView(e); return; }
        String lastG = null; int shownCount = 0; final boolean tm = topMode; topMode = false; final java.util.Map<String, Long> LM2 = tm ? listenMap() : null;
        for (final JSONObject o : rows) {
            if (++shownCount > 400) break;
            if (grouped) { String g = o.optString("group"); if (g.isEmpty()) g = "إذاعات القرآن"; if (!g.equals(lastG)) { TextView h = tv(cd(g), 14, ORANGE, true); h.setPadding(dp(5), dp(13), dp(5), dp(5)); box.addView(h); lastG = g; } }
            LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(13), dp(13), dp(8), dp(13));
            boolean cur = o.optString("url").equals(PlayerService.curUrl) && !PlayerService.state.equals("idle");
            box(row, cur ? Color.parseColor(LIGHT ? "#FFF1DC" : "#2B2330") : CARD, cur ? ORANGE : LINE, 13);
            LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL);
            col.addView(tv((tm ? shownCount + ".  " : "") + o.optString("name"), 14, TXT, true));
            String sub = tm ? T("استمعت ","Listened ") + fmtListen(LM2.get(o.optString("url"))) : cd(o.optString("cat")) + (o.optString("group").isEmpty() ? "" : " · " + cd(o.optString("group"))); col.addView(tv(sub, 11, DIM, false));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            TextView mark = tv(cur ? (PlayerService.state.equals("playing") ? "♪" : "…") : "▶", 18, ORANGE, true); mark.setPadding(dp(8), 0, dp(8), 0); row.addView(mark);
            TextView star = tv(favs.contains(o.optString("url")) ? "★" : "☆", 23, ORANGE, true); star.setPadding(dp(8), dp(2), dp(8), dp(2)); row.addView(star);
            star.setContentDescription(favs.contains(o.optString("url")) ? T("إزالة من المفضلة","Remove from favorites") : T("أضف للمفضلة","Add to favorites")); star.setOnClickListener(v -> toggleFav(o.optString("url")));
            if (customs.contains(o)) { TextView del = tv("🗑", 18, ORANGE, false); del.setPadding(dp(8), dp(2), dp(8), dp(2)); row.addView(del); del.setContentDescription(T("حذف الإذاعة","Delete station")); del.setOnClickListener(v -> confirmDelete(o)); }
            row.setOnClickListener(v -> play(o, rows));
            box.addView(row, lpm(-1, -2, 0, 5, 0, 5));
        }
    }

    // ================= schedule (ESPN) =================
    void buildSchedule() {
        LinearLayout p = panes[3];
        dayChips = new LinearLayout(this); dayChips.setGravity(Gravity.CENTER);
        String[] n = {T("اليوم","Today"), T("غداً","Tomorrow"), T("أمس","Yesterday")}; final int[] d = {0, 1, -1};
        for (int i = 0; i < 3; i++) { final int off = d[i]; final TextView t = tv(n[i], 14, TXT, true); t.setPadding(dp(21), dp(8), dp(21), dp(8)); t.setTag(off);
            t.setOnClickListener(v -> { mday = off; styleDays(); loadMatches(); }); dayChips.addView(t, lpm(-2, -2, 5, 0, 5, 0)); }
        p.addView(dayChips, lpm(-1, -2, 0, 5, 0, 8));
        matchHead = tv("", 14, TXT, true); matchHead.setGravity(Gravity.CENTER); p.addView(matchHead, lpm(-1, -2, 0, 0, 0, 8));
        matchesBox = new LinearLayout(this); matchesBox.setOrientation(LinearLayout.VERTICAL); p.addView(matchesBox, lp(-1, -2));
        TextView ft = tv("", 11, DIM, false); schedFt = ft; ft.setGravity(Gravity.CENTER); p.addView(ft, lpm(-1, -2, 0, 13, 0, 0));
        styleDays();
    }
    void styleDays() { for (int i = 0; i < dayChips.getChildCount(); i++) { TextView t = (TextView) dayChips.getChildAt(i); boolean s = ((Integer) t.getTag()) == mday; t.setTextColor(s ? TXT : DIM); box(t, s ? ORANGE : CARD, s ? ORANGE : LINE, 21); } }
    static final Map<String, String> LG = new HashMap<>(), LGE = new HashMap<>();
    static { String[][] l = {{"775","دوري أبطال أوروبا","UEFA Champions League"},{"776","الدوري الأوروبي","UEFA Europa League"},{"20296","دوري المؤتمر الأوروبي","UEFA Conference League"},{"700","الدوري الإنجليزي الممتاز","English Premier League"},{"3914","الدوري الإنجليزي (تشامبيونشيب)","English Championship"},{"740","الدوري الإسباني","La Liga"},{"730","الدوري الإيطالي","Serie A"},{"720","الدوري الألماني","Bundesliga"},{"710","الدوري الفرنسي","Ligue 1"},{"21231","دوري روشن السعودي","Saudi Pro League"},{"725","الدوري الهولندي","Eredivisie"},{"715","الدوري البرتغالي","Primeira Liga"},{"3946","الدوري التركي","Turkish Super Lig"},{"630","الدوري البرازيلي","Brazilian Serie A"},{"770","الدوري الأمريكي MLS","MLS"},{"3902","دوري أبطال آسيا النخبة","AFC Champions League Elite"},{"2466","دوري أبطال آسيا 2","AFC Champions League Two"},{"2391","دوري أبطال أفريقيا","CAF Champions League"},{"606","كأس العالم","World Cup"},{"3922","مباريات دولية ودية","International friendlies"},{"2395","دوري الأمم الأوروبية","UEFA Nations League"},{"783","كوبا ليبرتادوريس","Copa Libertadores"},{"3918","كأس الاتحاد الإنجليزي","FA Cup"},{"789","تصفيات كأس العالم - آسيا","World Cup qualifiers - Asia"},{"790","تصفيات كأس العالم - أفريقيا","World Cup qualifiers - Africa"},{"786","تصفيات كأس العالم - أوروبا","World Cup qualifiers - Europe"},{"3951","كأس ملك إسبانيا","Copa del Rey"},{"3956","كأس إيطاليا","Coppa Italia"},{"3954","كأس ألمانيا","DFB-Pokal"}}; for (String[] x : l) { LG.put(x[0], x[1]); LGE.put(x[0], x[2]); } }
    static String dayKey(int off) { Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Aden")); c.add(Calendar.DAY_OF_MONTH, off); return new SimpleDateFormat("yyyyMMdd", Locale.US) {{ setTimeZone(TimeZone.getTimeZone("Asia/Aden")); }}.format(c.getTime()); }
    void loadMatches() {
        final int day = mday;
        matchesBox.removeAllViews(); TextView l = tv(T("جاري التحميل...","Loading..."), 14, DIM, false); l.setGravity(Gravity.CENTER); matchesBox.addView(l);
        // one call first: bootstrap carries the day the site already built; anything else falls back to ESPN below
        final String want = dayKey(day);
        pool.execute(() -> {
            if (!online()) { ui.post(() -> { matchesBox.removeAllViews(); TextView e0 = tv(T("لا يوجد اتصال بالإنترنت", "No internet connection"), 14, DIM, false); e0.setGravity(Gravity.CENTER); matchesBox.addView(e0); }); return; }
            JSONArray items = null; String got = "";
            try {
                JSONObject b = new JSONObject(get(SITE + "api/bootstrap?dates=" + want + "&_t=" + (System.currentTimeMillis() / 60000)));
                JSONObject m = b.optJSONObject("matches");
                if (m != null) { got = m.optString("dates", ""); items = m.optJSONArray("items"); }
            } catch (Throwable ignored) {}
            final JSONArray fi = items; final String fg = got;
            if (fi != null && fi.length() > 0 && want.equals(fg)) { ui.post(() -> renderMatchesBoot(fi, day)); return; }
            loadMatchesEspn(day);
        });
    }

    /** The compact match list the site builds: {id,t,lg,h{n,s},a{n,s},st,d,tv}. */
    void renderMatchesBoot(JSONArray items, int day) {
        if (day != mday) return;
        final List<JSONObject> ev = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) { JSONObject o = items.optJSONObject(i); if (o == null) continue; String lg = o.optString("lg", "").trim(); if (!lg.isEmpty() && leagueHidden(lg)) continue; ev.add(o); }
        matchesBox.removeAllViews();
        matchHead.setText(T("مباريات ", "Matches ") + (day == 0 ? T("اليوم","Today") : day == 1 ? T("غداً","Tomorrow") : T("أمس","Yesterday")) + "  •  " + ev.size() + T(" مباراة", " matches"));
        if (ev.isEmpty()) { TextView e = tv(T("لا توجد مباريات في هذا اليوم","No matches on this day"), 14, DIM, false); e.setGravity(Gravity.CENTER); matchesBox.addView(e); return; }
        int noCh = 0;
        for (JSONObject o : ev) if (o.optString("channel", "").trim().isEmpty()) noCh++;
        if (noCh > 0) {
            TextView note = tv(T("قناة " + noCh + " مباراة لم تُعلن بعد", noCh + " matches have no channel yet"), 12, DIM, false);
            note.setGravity(Gravity.CENTER);
            matchesBox.addView(note, lpm(-1, -2, 0, 0, 0, 6));
        }
        final String OTHER = T("دوريات ومسابقات أخرى", "Other leagues and cups");
        final Map<String, List<JSONObject>> tmp = new java.util.LinkedHashMap<>();
        for (JSONObject o : ev) {
            String lg = o.optString("lg", "").trim();
            if (lg.isEmpty()) lg = OTHER;
            if (!tmp.containsKey(lg)) tmp.put(lg, new ArrayList<>());
            tmp.get(lg).add(o);
        }
        List<String> names = new ArrayList<>(tmp.keySet());
        Collections.sort(names, (x, y) -> {
            if (x.equals(OTHER)) return 1;
            if (y.equals(OTHER)) return -1;
            int ox = siteLeagueIndex(x), oy = siteLeagueIndex(y);
            if (ox != oy) return ox - oy;
            return tmp.get(y).size() - tmp.get(x).size();
        });
        boolean first = true;
        for (String n : names) {
            final LinearLayout bodyM = new LinearLayout(this); bodyM.setOrientation(LinearLayout.VERTICAL); bodyM.setVisibility(first ? View.VISIBLE : View.GONE);
            for (JSONObject e : tmp.get(n)) bodyM.addView(matchRowBoot(e), lpm(-1, -2, 0, 2, 0, 2));
            final TextView h = tv((first ? "\u25BE  " : "\u25C2  ") + cd(n) + "   (" + tmp.get(n).size() + ")", 14, TXT, true);
            h.setPadding(dp(13), dp(13), dp(13), dp(13)); box(h, CARD, LINE, 13);
            final String nm = n;
            h.setOnClickListener(v -> {
                boolean open = bodyM.getVisibility() == View.VISIBLE;
                bodyM.setVisibility(open ? View.GONE : View.VISIBLE);
                h.setText((open ? "\u25C2  " : "\u25BE  ") + cd(nm) + h.getText().toString().substring(h.getText().toString().indexOf("   (")));
            });
            matchesBox.addView(h, lpm(-1, -2, 0, 5, 0, 2)); matchesBox.addView(bodyM); first = false;
        }
        matchesBox.addView(matchCredit(), lpm(-1, -2, 0, 14, 0, 8));
    }

    /** Where the channel line comes from, said plainly at the end of the schedule. */
    TextView matchCredit() {
        // the Latin domain is isolated so the colon stays next to its label in RTL
        TextView c = tv(T("المصدر: ضربة — \u2066darbah.com\u2069", "Source: \u2066darbah.com\u2069"), 11, DIM, false);
        c.setGravity(Gravity.CENTER);
        c.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://darbah.com"))); }
            catch (Exception e) { Toast.makeText(this, T("تعذر الفتح", "Couldn't open"), Toast.LENGTH_SHORT).show(); }
        });
        return c;
    }

    /** Position of a league in the site's own league list, so the order matches the site. */
    int siteLeagueIndex(String name) {
        if (siteLeagues != null) for (int i = 0; i < siteLeagues.length(); i++) {
            JSONObject l = siteLeagues.optJSONObject(i);
            if (l == null) continue;
            if (name.equals(l.optString("name", "")) || name.equals(l.optString("en", ""))) return i;
        }
        return 9999;
    }

    boolean leagueHidden(String name) {
        if (siteLeagues != null) for (int i = 0; i < siteLeagues.length(); i++) {
            JSONObject l = siteLeagues.optJSONObject(i);
            if (l == null) continue;
            if (name.equals(l.optString("name", "")) || name.equals(l.optString("en", ""))) return !l.optBoolean("show", true);
        }
        return false;
    }

    /** Parses the site's UTC stamps whether or not they carry seconds: "…T10:30Z" or "…T10:30:00Z". */
    static Date isoDate(String iso) {
        if (iso == null) return null;
        String v = iso.trim();
        if (v.endsWith("Z")) v = v.substring(0, v.length() - 1);
        for (String pat : new String[]{"yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm"}) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(pat, Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date d = f.parse(v);
                if (d != null) return d;
            } catch (Exception ignored) {}
        }
        return null;
    }

    /** A UTC stamp in Aden time as HH:mm. */
    String adenHm(String iso) {
        try {
            Date d = isoDate(iso);
            if (d == null) return "";
            SimpleDateFormat o = new SimpleDateFormat("HH:mm", Locale.US);
            o.setTimeZone(TimeZone.getTimeZone("Asia/Aden"));
            return o.format(d);
        } catch (Exception e) { return ""; }
    }

    View matchRowBoot(JSONObject e) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(13), dp(8), dp(13), dp(8)); box(r, Color.parseColor(LIGHT ? "#FBF9F4" : "#10173C"), LINE, 8);
        JSONObject h = e.optJSONObject("h"), w = e.optJSONObject("a");
        String hn = h == null ? "" : h.optString("n", ""), an = w == null ? "" : w.optString("n", "");
        String hs = h == null ? "" : h.optString("s", ""), as = w == null ? "" : w.optString("s", "");
        String st = e.optString("st", "pre"), dt = e.optString("d", "");
        String sc = (hs.isEmpty() && as.isEmpty()) ? "" : "   " + hs + " - " + as;
        r.addView(tv(hn + " × " + an + sc, 14, TXT, true));
        StringBuilder sub = new StringBuilder(adenHm(e.optString("t", "")));
        sub.append(" ").append(T("بتوقيت عدن", "Aden time"));
        if ("in".equals(st)) sub.append(T("  • مباشر ", "  • Live ")).append(dt);
        else if ("post".equals(st)) sub.append(T("  • انتهت", "  • Finished")).append(dt.isEmpty() ? "" : " " + dt);
        else if (!dt.isEmpty()) sub.append("  • ").append(dt);
        // the Arabic channel carrying the match, as the site's schedule reports it
        String ch = e.optString("channel", "").trim();
        boolean chMissing = ch.isEmpty();
        String tv1 = e.optString("tv", "").trim();
        if (chMissing && !tv1.isEmpty()) sub.append("  • ").append(T("القناة: ", "Channel: ")).append(tv1);
        LinearLayout line = new LinearLayout(this); line.setOrientation(LinearLayout.HORIZONTAL); line.setGravity(Gravity.CENTER_VERTICAL);
        TextView st1 = tv(sub.toString(), 11, "in".equals(st) ? Color.parseColor("#D99A9A") : DIM, false);
        line.addView(st1, new LinearLayout.LayoutParams(0, -2, 1f));
        if (!chMissing) {
            TextView chip = tv(ch, 12, LIGHT ? Color.parseColor("#8A5A18") : ORANGE, true);
            chip.setPadding(dp(8), dp(3), dp(8), dp(3));
            box(chip, LIGHT ? Color.parseColor("#F3ECDD") : Color.parseColor("#1B2450"), ORANGE, 9);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2); cp.setMargins(dp(7), 0, 0, 0);
            line.addView(chip, cp);
        }
        r.addView(line);
        return r;
    }

    void loadMatchesEspn(final int day) {
        pool.execute(() -> {
            final List<JSONObject> ev = new ArrayList<>(); final Set<String> seen = new HashSet<>();
            SimpleDateFormat inF = null;
            SimpleDateFormat dk = new SimpleDateFormat("yyyyMMdd", Locale.US); dk.setTimeZone(TimeZone.getTimeZone("Asia/Aden"));
            String want = dayKey(day); boolean ok = false;
            for (int off = day - 1; off <= day + 1; off++) {
                String k = dayKey(off);
                try {
                    List<JSONObject> list = mcache.get(k);
                    if (list == null) { JSONArray a = new JSONObject(get("https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard?limit=400&dates=" + k)).optJSONArray("events"); list = new ArrayList<>(); if (a != null) for (int i = 0; i < a.length(); i++) list.add(a.getJSONObject(i)); mcache.put(k, list); }
                    ok = true;
                    for (JSONObject e : list) { if (!seen.add(e.optString("id"))) continue; Date d = isoDate(e.optString("date")); if (d != null && dk.format(d).equals(want)) ev.add(e); }
                } catch (Exception ignored) {}
            }
            final boolean okk = ok;
            Collections.sort(ev, (x, y) -> x.optString("date").compareTo(y.optString("date")));
            ui.post(() -> renderMatches(ev, day, okk));
        });
    }
    String hm(String iso, int plusHours) { try { Date d = isoDate(iso); if (d == null) return ""; Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC")); c.setTime(d); c.add(Calendar.HOUR_OF_DAY, plusHours); return String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)); } catch (Exception e) { return ""; } }
    String lgId(JSONObject e) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("l:(\\d+)").matcher(e.optString("uid")); return m.find() ? m.group(1) : ""; }
    boolean lgSite() { return siteLeagues != null && siteLeagues.length() > 0; }
    JSONObject lgRow(String id) { if (lgSite()) for (int i = 0; i < siteLeagues.length(); i++) { JSONObject l = siteLeagues.optJSONObject(i); if (l != null && id.equals(l.optString("id"))) return l; } return null; }
    int lgIndex(String id) { if (lgSite()) for (int i = 0; i < siteLeagues.length(); i++) { JSONObject l = siteLeagues.optJSONObject(i); if (l != null && id.equals(l.optString("id"))) return i; } return 9999; }
    String lgName(String id) { if (lgSite()) { JSONObject l = lgRow(id); if (EN && l != null && !l.optString("en").trim().isEmpty()) return l.optString("en").trim(); return l != null && !l.optString("name").isEmpty() ? l.optString("name") : "دوريات ومسابقات أخرى"; } return LG.containsKey(id) ? LG.get(id) : "دوريات ومسابقات أخرى"; }
    void renderMatches(List<JSONObject> ev0, int day, boolean ok) {
        if (day != mday) return;
        final List<JSONObject> ev = new ArrayList<>(); for (JSONObject e : ev0) { JSONObject l = lgRow(lgId(e)); if (l != null && !l.optBoolean("show", true)) continue; ev.add(e); }
        matchesBox.removeAllViews();
        matchHead.setText(T("مباريات ", "Matches ") + (day == 0 ? T("اليوم","Today") : day == 1 ? T("غداً","Tomorrow") : T("أمس","Yesterday")) + "  •  " + ev.size() + T(" مباراة", " matches"));
        if (!ok) { TextView e = tv(T("تعذر تحميل المباريات. تأكد من الإنترنت.","Couldn't load matches. Check your internet."), 14, DIM, false); e.setGravity(Gravity.CENTER); matchesBox.addView(e); return; }
        if (ev.isEmpty()) { TextView e = tv(T("لا توجد مباريات في هذا اليوم","No matches on this day"), 14, DIM, false); e.setGravity(Gravity.CENTER); matchesBox.addView(e); return; }
        final Map<String, Integer> lgi = new HashMap<>(); Map<String, List<JSONObject>> tmp = new HashMap<>();
        for (JSONObject e : ev) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("l:(\\d+)").matcher(e.optString("uid")); String id = m.find() ? m.group(1) : ""; String nm = lgName(id); if (EN && LGE.containsKey(id) && (!lgSite() || lgRow(id) != null)) nm = LGE.get(id); if (!lgi.containsKey(nm)) lgi.put(nm, lgIndex(id)); if (!tmp.containsKey(nm)) tmp.put(nm, new ArrayList<>()); tmp.get(nm).add(e); }
        List<String> names = new ArrayList<>(tmp.keySet());
        Collections.sort(names, (x, y) -> { int ox = x.equals("دوريات ومسابقات أخرى") ? 1 : 0, oy = y.equals("دوريات ومسابقات أخرى") ? 1 : 0; if (ox != oy) return ox - oy; int d = leaguesCustom ? lgi.get(x) - lgi.get(y) : 0; return d != 0 ? d : tmp.get(y).size() - tmp.get(x).size(); });
        boolean first = true;
        for (String n : names) {
            final LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setVisibility(first ? View.VISIBLE : View.GONE);
            for (JSONObject e : tmp.get(n)) body.addView(matchRow(e), lpm(-1, -2, 0, 2, 0, 2));
            final TextView h = tv((first ? "▾  " : "◂  ") + cd(n) + "   (" + tmp.get(n).size() + ")", 14, TXT, true); h.setPadding(dp(13), dp(13), dp(13), dp(13)); box(h, CARD, LINE, 13); final String nm = n;
            h.setOnClickListener(v -> { boolean open = body.getVisibility() == View.VISIBLE; body.setVisibility(open ? View.GONE : View.VISIBLE); h.setText((open ? "◂  " : "▾  ") + cd(nm) + h.getText().toString().substring(h.getText().toString().indexOf("   ("))); });
            matchesBox.addView(h, lpm(-1, -2, 0, 5, 0, 2)); matchesBox.addView(body); first = false;
        }
        TextView espn = tv(T("القنوات غير متاحة الآن — المصدر ESPN", "Channels are unavailable right now — source ESPN"), 12, DIM, false);
        espn.setGravity(Gravity.CENTER);
        matchesBox.addView(espn, lpm(-1, -2, 0, 14, 0, 8));
    }
    View matchRow(JSONObject e) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.VERTICAL); r.setPadding(dp(13), dp(8), dp(13), dp(8)); box(r, Color.parseColor(LIGHT ? "#FBF9F4" : "#10173C"), LINE, 8);
        try {
            JSONObject c = e.getJSONArray("competitions").getJSONObject(0); JSONArray cs = c.getJSONArray("competitors"); JSONObject h = null, w = null;
            for (int i = 0; i < cs.length(); i++) { JSONObject x = cs.getJSONObject(i); if (x.optString("homeAway").equals("home")) h = x; else w = x; }
            JSONObject st = e.getJSONObject("status").getJSONObject("type"); String state = st.optString("state");
            String sc = state.equals("pre") ? "" : "   " + h.optString("score", "0") + " - " + w.optString("score", "0");
            TextView t = tv(h.getJSONObject("team").optString("displayName") + " × " + w.getJSONObject("team").optString("displayName") + sc, 14, TXT, true); r.addView(t);
            String extra = hm(e.optString("date"), 3) + T(" مكة / "," Makkah / ") + hm(e.optString("date"), 0) + T(" غرينيتش"," GMT") + (state.equals("in") ? T("  • مباشر ","  • Live ") + e.getJSONObject("status").optString("displayClock") : state.equals("post") ? T("  • انتهت","  • Finished") : "");
            r.addView(tv(extra, 11, state.equals("in") ? Color.parseColor("#D99A9A") : DIM, false));
        } catch (Exception ex) { r.addView(tv(e.optString("name"), 14, TXT, true)); }
        return r;
    }

    // ================= TV (channels): media3 player, logos, fullscreen, PiP, gestures, quality =================
    LinearLayout tvChips2; View tvSubHost; final String[] tvSt = {"رياضية", "الكل"};
    final List<JSONObject> tvShown = new ArrayList<>();   // channels visible under the current chips (for swipe switching)
    PlayerView tvPv; androidx.media3.exoplayer.ExoPlayer tvExo; androidx.media3.exoplayer.trackselection.DefaultTrackSelector tvTs;
    FrameLayout tvOverlay; VideoView video; TextView tvMsg, tvTitle, tvQualBtn, tvTrackBtn; AudioTracks tvAudio; WmView tvWm; LinearLayout tvChrome, tvControls; boolean tvTracksCurrent;
    LinearLayout tvServers;   // one small icon per server of the channel open in the player
    ImageButton tvCastBtn; boolean castInit = false;
    JSONObject tvCur; int tvIdx = -1, tvRetry = 0; boolean tvLegacy, tvChromeOn = true, tvInPip = false;
    final java.util.ArrayList<String> tvUrls = new java.util.ArrayList<>(); int tvUi = 0; String tvUrlsFor = "";
    volatile String tvTok = ""; volatile long tvTokExp = 0; int tvTokRetry = 0;
    float tvAspect = 0f;   // width/height of the video actually drawn inside the player view
    AudioManager am;
    static final String[][] TQ = {{"تلقائي (حسب الشبكة)", "Auto (network)"}, {"منخفضة — أقل استهلاك", "Low — least data"}, {"متوسطة", "Medium"}, {"عالية", "High"}};
    static final java.util.Map<String, Bitmap> logoSrc = new java.util.HashMap<>();
    static final java.util.Set<String> logoNo = new java.util.HashSet<>();

    void buildTv() {
        LinearLayout p = panes[4];
        TextView h = tv(T("📺 القنوات","📺 Channels"), 18, TXT, true); tvHeadTv = h; p.addView(h, lpm(-1, -2, 0, 5, 0, 5));
        tvChips = new LinearLayout(this); p.addView(hsOf(tvChips), lpm(-1, -2, 0, 0, 0, 5));
        tvChips2 = new LinearLayout(this); tvSubHost = hsOf(tvChips2); tvSubHost.setVisibility(View.GONE); p.addView(tvSubHost, lpm(-1, -2, 0, 0, 0, 5));
        tvList = new LinearLayout(this); tvList.setOrientation(LinearLayout.VERTICAL); p.addView(tvList, lp(-1, -2));
        TextView ft = tv("", 11, DIM, false); tvFt = ft; ft.setGravity(Gravity.CENTER); p.addView(ft, lpm(-1, -2, 0, 13, 0, 0));
    }
    void renderTv() { tvView(tvChips, tvChips2, tvSubHost, tvList, tvSt, false, true, tabCats("t_tv"), this::renderTv); }

    /** Small round channel logo: the channel's own logo when we have one, otherwise a calm circle with its first letter. */
    class LogoView extends View {
        Bitmap bmp; String letter = "?"; int col = Color.parseColor("#5B7FA6");
        LogoView(Context c) { super(c); }
        void setFallback(String name) {
            String n = name == null ? "" : name.trim();
            letter = n.isEmpty() ? "?" : n.substring(0, 1).toUpperCase(Locale.ROOT);
            int[] P = {Color.parseColor("#5B7FA6"), Color.parseColor("#5E9C7A"), Color.parseColor("#8A6FA8"), Color.parseColor("#B07C4F"), Color.parseColor("#5FA3A0"), Color.parseColor("#A2657A")};
            col = n.toLowerCase(Locale.ROOT).startsWith("bein") ? Color.parseColor("#6A2C8F") : P[Math.abs(n.hashCode()) % P.length];
            invalidate();
        }
        void setBitmap(Bitmap b) { bmp = b; invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(); if (w <= 0 || h <= 0) return;
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            if (bmp != null) {
                p.setColor(Color.parseColor("#F4F6FB")); cv.drawCircle(w / 2, h / 2, w / 2, p);
                Path clip = new Path(); clip.addCircle(w / 2, h / 2, w / 2 - dp(1), Path.Direction.CW); cv.save(); cv.clipPath(clip);
                float pad = dp(3), side = Math.min(w, h) - pad * 2;
                float sc = Math.min(side / bmp.getWidth(), side / bmp.getHeight());
                float bw = bmp.getWidth() * sc, bh = bmp.getHeight() * sc;
                p.setFilterBitmap(true);
                cv.drawBitmap(bmp, null, new RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), p);
                cv.restore();
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(1)); p.setColor(LINE); cv.drawCircle(w / 2, h / 2, w / 2 - dp(0.5f), p);
            } else {
                p.setColor(col); cv.drawCircle(w / 2, h / 2, w / 2, p);
                p.setColor(Color.WHITE); p.setTextSize(w * 0.44f); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Typeface.DEFAULT_BOLD);
                Paint.FontMetrics fm = p.getFontMetrics();
                cv.drawText(letter, w / 2, h / 2 - (fm.ascent + fm.descent) / 2, p);
            }
        }
    }
    /**
     * A channel's round icon. The channel's own logo from the site is tried first; when the channel has none or
     * the picture cannot be downloaded (a dead host, a blocked thumb link), the small copy bundled in the app
     * (assets/tvlogos, named after the channel) is shown, so an icon never stays blank.
     */
    void loadLogo(final String url, final LogoView v, final String name) {
        final boolean remote = url != null && url.startsWith("http");
        if (remote) {
            Bitmap b = logoSrc.get(url); if (b != null) { v.setBitmap(b); return; }
            if (logoNo.contains(url)) { loadPacked(name, v); return; }
        } else { v.setFallback(name); loadPacked(name, v); return; }
        pool.execute(() -> {
            Bitmap bm = null;
            try {
                File f = new File(getCacheDir(), "lg_" + Integer.toHexString(url.hashCode()));
                if (f.exists()) bm = BitmapFactory.decodeFile(f.getPath());
                if (bm == null) {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(12000); c.setReadTimeout(12000); c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
                    InputStream in = c.getInputStream(); java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    in.close(); byte[] data = bo.toByteArray();
                    BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    int ss = 1; while (o.outWidth / (ss * 2) >= 160 && o.outHeight / (ss * 2) >= 160) ss *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options(); o2.inSampleSize = ss;
                    bm = BitmapFactory.decodeByteArray(data, 0, data.length, o2);
                    if (bm != null) { try (FileOutputStream fo = new FileOutputStream(f)) { fo.write(data); } catch (Exception ignored) {} }
                }
            } catch (Exception ignored) {}
            final Bitmap fb = bm;
            ui.post(() -> { if (fb != null) { logoSrc.put(url, fb); v.setBitmap(fb); } else { logoNo.add(url); loadPacked(name, v); } });
        });
    }

    /** The logos that travel inside the app, by the channel name turned into a file name ("beIN Sports 1 HD"). */
    static final java.util.HashSet<String> PACKED_LOGOS = new java.util.HashSet<>(java.util.Arrays.asList(
        "bein-sports-1-hd", "bein-sports-2-hd", "bein-sports-3-hd", "bein-sports-4-hd", "bein-sports-5-hd",
        "bein-sports-6-hd", "bein-sports-7-hd", "bein-sports-8-hd", "bein-sports-9-hd",
        "bein-sports-xtra", "bein-sports-xtra-esp",
        "bein-movies-1", "bein-movies-2", "bein-movies-3", "bein-movies-4"));
    static final java.util.Map<String, Bitmap> packedSrc = new java.util.HashMap<>();

    static String logoFileName(String name) {
        try {
            String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < n.length(); i++) {
                char c = n.charAt(i);
                if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) b.append(c);
                else if (b.length() > 0 && b.charAt(b.length() - 1) != '-') b.append('-');
            }
            String s = b.toString();
            while (s.startsWith("-")) s = s.substring(1);
            while (s.endsWith("-")) s = s.substring(0, s.length() - 1);
            return PACKED_LOGOS.contains(s) ? s + ".png" : null;
        } catch (Throwable e) { return null; }
    }

    void loadPacked(String name, LogoView v) {
        String fn = logoFileName(name);
        if (fn == null) return;
        Bitmap b = packedSrc.get(fn);
        if (b != null) { v.setBitmap(b); return; }
        try (InputStream in = getAssets().open("tvlogos/" + fn)) {
            Bitmap bm = BitmapFactory.decodeStream(in);
            if (bm != null) { packedSrc.put(fn, bm); v.setBitmap(bm); }
        } catch (Throwable ignored) {}
    }
    /**
     * The Yaman FM corner mark. The soft white ring is derived from the logo's own alpha channel at runtime
     * (dilate a few pixels, fill white at ~20%, blur the edge), so any logo uploaded from the admin panel gets
     * the same treatment with no hand-made ring image. The logo itself is drawn untouched on top.
     */
    static final int WM_ALPHA = 112;   // the corner mark's opacity: 44%
    class WmView extends View {
        Bitmap bmp, ring; int ringPad = 0;
        WmView(Context c) { super(c); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }
        void setBitmap(Bitmap b) { bmp = b; ring = b == null ? null : makeRing(b, this); invalidate(); }
        @Override protected void onDraw(Canvas cv) {
            if (bmp == null) return;
            float w = getWidth(), h = getHeight(); if (w <= 0 || h <= 0) return;
            float bw = bmp.getWidth(), bh = bmp.getHeight();
            if (ring != null && ringPad > 0) {
                float sc = Math.min(w / (bw + 2 * ringPad), h / (bh + 2 * ringPad));
                float hw = (bw + 2 * ringPad) * sc, hh = (bh + 2 * ringPad) * sc;
                float lx = (w - bw * sc) / 2, ly = (h - bh * sc) / 2;
                Paint hp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                cv.drawBitmap(ring, null, new RectF(lx - ringPad * sc, ly - ringPad * sc, lx + bw * sc + ringPad * sc, ly + bh * sc + ringPad * sc), hp);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                p.setAlpha(WM_ALPHA);   // 44%: a quiet corner mark that never fights the picture
                p.setShadowLayer(dp(4), 0, 0, 0x33000000); cv.drawBitmap(bmp, null, new RectF(lx, ly, lx + bw * sc, ly + bh * sc), p);
                p.clearShadowLayer(); cv.drawBitmap(bmp, null, new RectF(lx, ly, lx + bw * sc, ly + bh * sc), p);
                return;
            }
            RectF dst = new RectF(0, 0, w, h);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            p.setAlpha(WM_ALPHA);   // 44%: a quiet corner mark that never fights the picture
            p.setShadowLayer(dp(4), 0, 0, 0x33000000); cv.drawBitmap(bmp, null, dst, p);
            p.clearShadowLayer(); cv.drawBitmap(bmp, null, dst, p);
        }
    }
    /**
     * A thin white line that follows the logo's own outline. It comes from the logo's alpha channel at run time, so
     * any logo uploaded from the admin panel gets the same treatment with no hand-made image: dilate the alpha by a
     * few pixels, subtract the original alpha, and the difference is a ring that follows every edge, inner holes
     * included. Nothing is filled inside the logo, nothing is blurred; the edge only gets a ~0.6px smoothing pass.
     * The ring is drawn under the untouched logo.
     */
    Bitmap makeRing(Bitmap b, WmView owner) {
        try {
            int w = b.getWidth(), h = b.getHeight();
            if (w < 4 || h < 4) return null;
            int th = Math.max(1, Math.round(w * 0.0227f));   // 5px on a 220px logo, scales with the logo
            int pad = th + 2;
            int[] px = new int[w * h];
            b.getPixels(px, 0, w, 0, 0, w, h);
            int[] a = new int[w * h];
            for (int i = 0; i < px.length; i++) a[i] = (px[i] >>> 24) & 0xff;
            // dilate the alpha (separable max filter)
            int[] tmp = new int[w * h], d = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int m = 0; for (int k = -th; k <= th; k++) { int xx = x + k; if (xx < 0 || xx >= w) continue; int v = a[y * w + xx]; if (v > m) m = v; } tmp[y * w + x] = m; }
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int m = 0; for (int k = -th; k <= th; k++) { int yy = y + k; if (yy < 0 || yy >= h) continue; int v = tmp[yy * w + x]; if (v > m) m = v; } d[y * w + x] = m; }
            int[] r = new int[w * h];
            for (int i = 0; i < r.length; i++) { int v = d[i] - a[i]; r[i] = v > 0 ? v : 0; }   // band outside the logo only
            int[] s1 = new int[w * h], s2 = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int c = r[y * w + x], l = x > 0 ? r[y * w + x - 1] : c, rr = x < w - 1 ? r[y * w + x + 1] : c; s1[y * w + x] = (l + 2 * c + rr) / 4; }
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { int c = s1[y * w + x], u = y > 0 ? s1[(y - 1) * w + x] : c, dn = y < h - 1 ? s1[(y + 1) * w + x] : c; s2[y * w + x] = (u + 2 * c + dn) / 4; }
            int W = w + 2 * pad, H = h + 2 * pad;
            Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            int[] o = new int[W * H];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int al = (s2[y * w + x] * 72) / 255;    // white at 28%: a hint of an edge, not a frame
                if (al <= 0) continue;
                o[(y + pad) * W + (x + pad)] = (al << 24) | 0x00FFFFFF;
            }
            out.setPixels(o, 0, W, 0, 0, W, H);
            owner.ringPad = pad;
            return out;
        } catch (Throwable e) { return null; }
    }

    void loadWm() {
        final WmView v = tvWm; if (v == null) return;
        pool.execute(() -> {
            Bitmap bm = null;
            try {
                File f = new File(getCacheDir(), "wm.png");
                String u = sp.getString("wmurl", "");
                if (f.exists() && System.currentTimeMillis() - f.lastModified() < 86400000L) bm = BitmapFactory.decodeFile(f.getPath());
                if (bm == null && !u.isEmpty() && u.startsWith("http")) {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection) new URL(u).openConnection();
                    c.setConnectTimeout(12000); c.setReadTimeout(12000); c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
                    InputStream in = c.getInputStream(); java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close();
                    byte[] data = bo.toByteArray(); bm = BitmapFactory.decodeByteArray(data, 0, data.length);
                    if (bm != null) { try (FileOutputStream fo = new FileOutputStream(f)) { fo.write(data); } catch (Exception ignored) {} }
                }
            } catch (Exception ignored) {}
            if (bm == null) { try { bm = BitmapFactory.decodeStream(getAssets().open("wm-yaman.png")); } catch (Exception ignored) {} }
            final Bitmap fb = bm; ui.post(() -> v.setBitmap(fb));
        });
    }
    /** The corner logo can be changed from the site's admin panel; /brand.json carries it so no app rebuild is needed. */
    long lastBrandAt = 0;
    void loadBrand() {
        if (bootApplied) return;   // bootstrap carries it
        long now = System.currentTimeMillis();
        if (now - lastBrandAt < 300000L) return;
        lastBrandAt = now;
        pool.execute(() -> {
            String wm = "";
            try {
                String b = get(SITE + "brand.json?_t=" + (System.currentTimeMillis() / 60000));
                org.json.JSONObject j = new org.json.JSONObject(b);
                wm = j.optString("wm", "").trim();
            } catch (Exception ignored) {}
            final String fw = wm;
            ui.post(() -> {
                String old = sp.getString("wmurl", "");
                if (!fw.equals(old)) {
                    sp.edit().putString("wmurl", fw).apply();
                    try { new File(getCacheDir(), "wm.png").delete(); } catch (Exception ignored) {}
                    loadWm();
                }
            });
        });
    }

    void buildTvOverlay() {
        tvOverlay = new FrameLayout(this); tvOverlay.setBackgroundColor(Color.BLACK); tvOverlay.setVisibility(View.GONE); tvOverlay.setClickable(true);
        tvPv = new PlayerView(this); tvPv.setUseController(false); tvPv.setLayoutParams(new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)); tvOverlay.addView(tvPv);
        tvOverlay.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> layoutWm());
        video = new VideoView(this); video.setVisibility(View.GONE); tvOverlay.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        tvWm = new WmView(this); FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(dp(46), dp(61), Gravity.TOP | Gravity.RIGHT); wlp.setMargins(0, dp(10), dp(10), 0);
        tvOverlay.addView(tvWm, wlp);
        View g = new View(this); tvOverlay.addView(g, new FrameLayout.LayoutParams(-1, -1)); g.setOnTouchListener(gesture());
        tvChrome = new LinearLayout(this); tvChrome.setOrientation(LinearLayout.HORIZONTAL); tvChrome.setGravity(Gravity.CENTER_VERTICAL);
        tvChrome.setPadding(dp(6), dp(6), dp(6), dp(6)); tvChrome.setBackgroundColor(Color.parseColor("#66000000"));
        TextView x = tv("✕", 23, Color.WHITE, true); x.setPadding(dp(13), dp(4), dp(13), dp(4)); x.setContentDescription(T("إغلاق","Close")); x.setOnClickListener(v -> closeTv()); tvChrome.addView(x, lp(-2, -2));
        // One button, two ways to reach the TV (0.83): Google Cast devices by name, or the phone's own mirroring.
        try {
            tvCastBtn = new ImageButton(this);
            tvCastBtn.setImageResource(R.drawable.ic_cast);
            tvCastBtn.setBackgroundColor(Color.TRANSPARENT);
            tvCastBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tvCastBtn.setPadding(dp(5), dp(5), dp(5), dp(5));
            tvCastBtn.setContentDescription(T("البث إلى التلفزيون","Cast to TV"));
            tvCastBtn.setOnClickListener(v -> openCastMenu());
            tvChrome.addView(tvCastBtn, lpm(dp(34), dp(34), 6, 0, 0, 0));
            tvCastBtn.setVisibility(View.VISIBLE);
        } catch (Throwable ignored) { tvCastBtn = null; }
        tvQualBtn = tv("", 11, Color.WHITE, true); tvQualBtn.setPadding(dp(10), dp(8), dp(10), dp(8)); tvQualBtn.setOnClickListener(v -> qualityDialog()); tvChrome.addView(tvQualBtn, lpm(-2, -2, 6, 0, 0, 0));
        audBtn = tv(T("الصوتيات","Audio"), 12, Color.WHITE, true); audBtn.setPadding(dp(9), dp(6), dp(9), dp(6)); audBtn.setVisibility(View.GONE);
        audBtn.setOnClickListener(v -> openAudioMenu()); tvChrome.addView(audBtn, lpm(-2, -2, 6, 0, 0, 0));
        tvTrackBtn = tv(T("الصوت", "Audio"), 12, Color.WHITE, true);
        tvTrackBtn.setPadding(dp(14), 0, dp(14), 0);
        tvTrackBtn.setGravity(Gravity.CENTER);
        tvTrackBtn.setMinHeight(dp(48));
        box(tvTrackBtn, 0xDD141B45, 0xAA9AA5CE, 12);
        tvTrackBtn.setVisibility(View.GONE);
        tvTrackBtn.setOnClickListener(v -> {
            if (tvAudio != null) tvAudio.show(this, EN, () -> {
                AudioTracks audio = PlayerService.stationAudioTracks();
                if (audio != null) audio.syncPreference();
            });
        });
        TextView rot = tv("⛶", 18, Color.WHITE, true); rot.setPadding(dp(10), dp(4), dp(10), dp(4)); rot.setContentDescription(T("شاشة كاملة","Full screen")); rot.setOnClickListener(v -> toggleRotate()); tvChrome.addView(rot, lpm(-2, -2, 6, 0, 0, 0));
        TextView pip = tv("⧉", 18, Color.WHITE, true); pip.setPadding(dp(10), dp(4), dp(10), dp(4)); pip.setContentDescription(T("صورة داخل صورة","Picture in picture")); pip.setOnClickListener(v -> enterPip()); tvChrome.addView(pip, lpm(-2, -2, 6, 0, 0, 0));
        tvTitle = tv("", 13, Color.WHITE, true); tvTitle.setSingleLine(true); tvTitle.setPadding(dp(8), 0, dp(8), 0); tvChrome.addView(tvTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        // Keep the language control on its own line so it cannot squeeze out the existing TV controls.
        tvControls = new LinearLayout(this); tvControls.setOrientation(LinearLayout.VERTICAL);
        tvControls.addView(tvChrome, lp(-1, -2));
        LinearLayout.LayoutParams trackLp = lpm(-2, -2, 8, 4, 8, 0);
        trackLp.gravity = Gravity.START;
        tvControls.addView(tvTrackBtn, trackLp);
        tvOverlay.addView(tvControls, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.LEFT));
        tvServers = new LinearLayout(this); tvServers.setOrientation(LinearLayout.HORIZONTAL); tvServers.setGravity(Gravity.CENTER);
        tvServers.setVisibility(View.GONE);
        FrameLayout.LayoutParams svp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        svp.setMargins(0, 0, 0, dp(16));
        tvOverlay.addView(tvServers, svp);
        tvMsg = tv("", 14, Color.WHITE, false); tvMsg.setGravity(Gravity.CENTER); tvMsg.setPadding(dp(21), dp(21), dp(21), dp(21)); tvOverlay.addView(tvMsg, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        root.addView(tvOverlay, new FrameLayout.LayoutParams(-1, -1));
        updateQualBtn();
        buildAudBar();
        loadAud();
        loadWm();
    }
    void updateQualBtn() { if (tvQualBtn != null) tvQualBtn.setText(T("الجودة: ", "Quality: ") + TQ[Math.max(0, Math.min(3, sp.getInt("tvq", 0)))][EN ? 1 : 0]); }
    void qualityDialog() {
        final String[] names = new String[4]; for (int i = 0; i < 4; i++) names[i] = TQ[i][EN ? 1 : 0];
        new AlertDialog.Builder(this).setTitle(T("جودة البث","Stream quality")).setItems(names, (d, w) -> { sp.edit().putInt("tvq", w).apply(); updateQualBtn(); applyQuality(); if (tvCur != null) playTv(tvCur); }).setNegativeButton(T("إلغاء","Cancel"), null).show();
    }
    void applyQuality() {
        try {
            if (tvTs == null) tvTs = AudioTracks.newSelector(this);
            androidx.media3.common.TrackSelectionParameters.Builder b = tvTs.buildUponParameters();
            int q = sp.getInt("tvq", 0);
            if (q == 1) b.setMaxVideoSize(854, 480).setMaxVideoBitrate(900000);
            else if (q == 2) b.setMaxVideoSize(1280, 720).setMaxVideoBitrate(2000000);
            else if (q == 3) b.setMaxVideoSize(1920, 1080).setMaxVideoBitrate(Integer.MAX_VALUE);
            tvTs.setParameters(b.build());
        } catch (Exception ignored) {}
    }
    /**
     * One icon per server of the channel on screen (its urls[] in tv.json), under the picture: tap one to switch to
     * it at once, and the one playing is marked. Channels with a single link show no bar. The automatic move to the
     * next server when the current one fails stays as it is.
     */
    void buildServerBar() {
        if (tvServers == null) return;
        tvServers.removeAllViews();
        if (tvCur == null || tvUrls.size() < 2 || tvOverlay == null || tvOverlay.getVisibility() != View.VISIBLE) {
            tvServers.setVisibility(View.GONE); return;
        }
        int active = Math.min(tvUi, tvUrls.size() - 1);
        for (int i = 0; i < tvUrls.size(); i++) {
            final int idx = i; boolean on = i == active;
            TextView b = tv(serverLabel(tvUrls.get(i), i), 12, on ? Color.parseColor("#141414") : Color.WHITE, true);
            b.setGravity(Gravity.CENTER); b.setPadding(dp(11), dp(7), dp(11), dp(7));
            box(b, on ? ORANGE : Color.parseColor("#66000000"), on ? ORANGE : Color.parseColor("#66FFFFFF"), 16);
            b.setOnClickListener(v -> {
                if (tvCur == null || tvOverlay == null || tvOverlay.getVisibility() != View.VISIBLE) return;
                ui.removeCallbacks(tvGuard);
                try { if (tvExo != null) tvExo.stop(); } catch (Exception ignored) {}
                tvUi = idx; tvStart();
            });
            tvServers.addView(b, lpm(-2, -2, 4, 0, 4, 0));
        }
        tvServers.setVisibility(View.VISIBLE);
    }

    /** The server's short name: its quality when the link names one (720p, 240p...), otherwise its number. */
    String serverLabel(String u, int i) {
        try {
            String s1 = u == null ? "" : u.toLowerCase(Locale.ROOT);
            if (s1.contains("1080")) return "1080p";
            if (s1.contains("720")) return "720p";
            if (s1.contains("480")) return "480p";
            if (s1.contains("360")) return "360p";
            if (s1.contains("240")) return "240p";
        } catch (Throwable ignored) {}
        return T("سيرفر " + (i + 1), "Server " + (i + 1));
    }

    /**
     * Playback token (0.85). The site hands out a short-lived token; since 0.99 it is added as ?t= to the channel
     * list link only. Variants and segments are requested exactly as the playlist names them, so the CDN keeps one
     * cached copy instead of a new one per viewer (that per-request token is what made playback stutter).
     */
    void tvEnsureToken(final Runnable then) {
        if (tvTok != null && !tvTok.isEmpty() && tvTokExp - System.currentTimeMillis() > 300000L) { then.run(); return; }
        pool.execute(() -> {
            String t = ""; long exp = 0;
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(SITE + "api/tv-token").openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setUseCaches(false);
                c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
                c.setRequestProperty("Accept", "application/json");
                java.io.InputStream in = c.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close();
                org.json.JSONObject j = new org.json.JSONObject(bo.toString("UTF-8"));
                t = j.optString("t", "").trim();
                exp = j.optLong("exp", 0);
                if (exp > 0 && exp < 100000000000L) exp = exp * 1000L;   // seconds -> milliseconds
            } catch (Throwable ignored) {}
            tvTok = t;
            tvTokExp = exp > 0 ? exp : System.currentTimeMillis() + 300000L;
            ui.post(then);
        });
    }
    /** The link with ?t=<token>; other query parameters are kept and an older t= is replaced. */
    String tvWithToken(String u) {
        try {
            String tok = tvTok;
            if (tok == null || tok.isEmpty()) return u;
            Uri uri = Uri.parse(u);
            Uri.Builder b = uri.buildUpon().clearQuery();
            for (String n : uri.getQueryParameterNames()) {
                if ("t".equals(n)) continue;
                for (String v : uri.getQueryParameters(n)) b.appendQueryParameter(n, v);
            }
            b.appendQueryParameter("t", tok);
            return b.build().toString();
        } catch (Throwable e) { return u; }
    }
    /**
     * Data source for the TV player. It adds nothing: the token rides on the channel link itself, and variants and
     * segments go out untouched so a shared cache can serve them.
     */
    androidx.media3.datasource.DataSource.Factory tvDataSource() {
        return new androidx.media3.datasource.DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15000).setReadTimeoutMs(20000)
            .setUserAgent("YamanFMApp/2.0 (Android)");
    }
    /** A rejected token (403): renew it once and restart the same link. */
    void tvRenewAndRetry() {
        ui.removeCallbacks(tvGuard);
        tvMsg.setText(T("تحديث التصريح وإعادة المحاولة...","Refreshing the token and retrying...")); tvMsg.setVisibility(View.VISIBLE);
        tvTok = ""; tvTokExp = 0;
        tvEnsureToken(() -> { if (tvCur != null && tvOverlay != null && tvOverlay.getVisibility() == View.VISIBLE) tvStart(); });
    }
    /** Every stream link for a channel: urls[] from tv.json when present, otherwise the single u (older entries). */
    void tvLoadUrls(JSONObject o) {
        tvUrls.clear(); tvUi = 0;
        try {
            org.json.JSONArray a = o.optJSONArray("urls");
            if (a != null) for (int i = 0; i < a.length(); i++) { String u = a.optString(i, "").trim(); if (u.startsWith("http")) tvUrls.add(u); }
        } catch (Throwable ignored) {}
        if (tvUrls.isEmpty()) { String u = o.optString("u", "").trim(); if (u.startsWith("http")) tvUrls.add(u); }
        String ok = sp.getString("tvok:" + o.optString("n"), "");   // start with the link that worked last time
        int i = tvUrls.indexOf(ok);
        if (i > 0) { String t = tvUrls.remove(i); tvUrls.add(0, t); }
    }
    /** Plays the current link in the list; the 3s guard moves on to the next one if it is not ready by then. */
    void tvStart() {
        try {
            if (tvUrls.isEmpty()) { tvFail(); return; }
            String u = tvUrls.get(Math.min(tvUi, tvUrls.size() - 1));
            tvMsg.setText(T("جاري الاتصال بالقناة...","Connecting to the channel...")); tvMsg.setVisibility(View.VISIBLE);
            buildServerBar();
            resetTvAudioTracks();
            String tvU = tvWithToken(u);
            tvExo.setMediaItem(tvDrm != null
                ? new androidx.media3.common.MediaItem.Builder().setUri(tvU).setDrmConfiguration(new androidx.media3.common.MediaItem.DrmConfiguration.Builder(androidx.media3.common.C.CLEARKEY_UUID).build()).build()
                : androidx.media3.common.MediaItem.fromUri(tvU));   // the token goes on the channel list only
            tvTracksCurrent = true;
            tvExo.setPlayWhenReady(true); tvExo.prepare();
            ui.removeCallbacks(tvGuard); ui.postDelayed(tvGuard, TV_LINK_WAIT);
        } catch (Exception e) { tvTryNext(); }
    }
    /** Next link in the list, or the normal failure path once every link has been tried. */
    void tvTryNext() {
        ui.removeCallbacks(tvGuard);
        if (tvCur == null || tvOverlay == null || tvOverlay.getVisibility() != View.VISIBLE) return;
        if (tvLegacy) return;
        if (tvUi + 1 < tvUrls.size()) {
            tvUi++;
            tvMsg.setText(T("تعذر هذا الرابط، تجربة الرابط التالي...","This link failed, trying the next one..."));
            tvMsg.setVisibility(View.VISIBLE);
            try { if (tvExo != null) tvExo.stop(); } catch (Exception ignored) {}
            tvStart();
            return;
        }
        tvFail();
    }
    ClearKeyDrm tvDrm;   // ClearKey (W3C EME) manager for the channel on screen; null for clear channels
    /** 1.63: tv.json stores "keys" as a JSON array (["kid:key"]); accept both array and plain string. */
    String keysOf(JSONObject o) {
        StringBuilder sb = new StringBuilder();
        try {
            org.json.JSONArray a = o.optJSONArray("keys");
            if (a != null) {
                for (int i = 0; i < a.length(); i++) { String k = a.optString(i, "").trim(); if (!k.isEmpty()) { if (sb.length() > 0) sb.append(','); sb.append(k); } }
            } else {
                sb.append(o.optString("keys", "").trim());
            }
        } catch (Throwable ignored) {}
        return sb.toString().replace("[", "").replace("]", "").replace("\"", "").trim();
    }
    void playTv(final JSONObject o) {
        tvCur = o;
        resetTvAudioTracks();
        tvDrm = null;
        try { String ks = keysOf(o); if (!ks.isEmpty()) tvDrm = ClearKeyDrm.create(ks); } catch (Throwable ignored) {} tvTitle.setText(o.optString("n")); tvMsg.setText(T("جاري الاتصال بالقناة...","Connecting to the channel...")); tvMsg.setVisibility(View.VISIBLE);
        String nm = o.optString("n");
        if (!nm.equals(tvUrlsFor)) { tvLoadUrls(o); tvUrlsFor = nm; }
        if (tvLegacy) { playTvLegacy(o); return; }
        try {
            if (tvExo == null) {
                applyQuality();
                tvExo = AppPlayback.builder(this).setTrackSelector(tvTs)
                    .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(tvDataSource())
                        .setDrmSessionManagerProvider(item -> tvDrm != null ? tvDrm : androidx.media3.exoplayer.drm.DrmSessionManager.DRM_UNSUPPORTED)).build();
                tvExo.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE).setUsage(androidx.media3.common.C.USAGE_MEDIA).build(), true);
                tvPv.setPlayer(tvExo);
                final AudioTracks audio = new AudioTracks(this, tvExo);
                tvAudio = audio;
                tvExo.addListener(new androidx.media3.common.Player.Listener() {
                    @Override public void onTracksChanged(androidx.media3.common.Tracks tracks) {
                        if (tvAudio != audio || !tvTracksCurrent) return;
                        audio.onTracksChanged(tracks);
                        tvTrackBtn.setVisibility(audio.hasChoices() ? View.VISIBLE : View.GONE);
                    }
                    @Override public void onPlaybackStateChanged(int st) {
                        if (st == androidx.media3.common.Player.STATE_READY) { tvRetry = 0; tvTokRetry = 0; tvMsg.setVisibility(View.GONE); ui.removeCallbacks(tvGuard); try { if (!tvUrls.isEmpty()) sp.edit().putString("tvok:" + tvCur.optString("n"), tvUrls.get(Math.min(tvUi, tvUrls.size() - 1))).apply(); } catch (Throwable ignored) {} }
                        else if (st == androidx.media3.common.Player.STATE_BUFFERING) { tvMsg.setText(T("جاري التحميل...","Buffering...")); tvMsg.setVisibility(View.VISIBLE); }
                        else if (st == androidx.media3.common.Player.STATE_ENDED) tvFail();
                    }
                    @Override public void onPlayerError(androidx.media3.common.PlaybackException e) {
                        boolean forbidden = false;
                        try {
                            Throwable c = e.getCause();
                            if (c instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)
                                forbidden = ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) c).responseCode == 403;
                        } catch (Throwable ignored) {}
                        if (forbidden && tvTokRetry < 1) { tvTokRetry++; tvRenewAndRetry(); return; }
                        tvTryNext();
                    }
                    @Override public void onVideoSizeChanged(androidx.media3.common.VideoSize vs) {
                        if (vs.width > 0 && vs.height > 0) { tvAspect = (vs.width * vs.pixelWidthHeightRatio) / vs.height; ui.post(MainActivity.this::layoutWm); }
                    }
                });
            }
            applyQuality();
            tvTokRetry = 0;
            tvEnsureToken(this::tvStart);
        } catch (Exception e) { tvFail(); }
    }
    /** How long a link gets before the next one is tried. The Saudi channels fetch a token from their authority on
     *  every request, which can take longer than 3 seconds from Yemen (1.00: 8 seconds). */
    static final long TV_LINK_WAIT = 10000L;
    /** 8 seconds per link, then the next one; tvFail() only once every link has been tried. */
    final Runnable tvGuard = () -> { if (tvOverlay != null && tvOverlay.getVisibility() == View.VISIBLE && !tvLegacy && tvExo != null && tvExo.getPlaybackState() != androidx.media3.common.Player.STATE_READY) tvTryNext(); };
    void playTvLegacy(final JSONObject o) {
        buildServerBar();
        tvMsg.setText(T("جاري الاتصال بمشغل بديل...","Connecting with the backup player...")); tvMsg.setVisibility(View.VISIBLE);
        video.setVisibility(View.VISIBLE); tvPv.setVisibility(View.GONE);
        video.setOnPreparedListener(m -> { tvMsg.setVisibility(View.GONE); try { int vw = m.getVideoWidth(), vh = m.getVideoHeight(); if (vw > 0 && vh > 0) { tvAspect = vw / (float) vh; layoutWm(); } } catch (Exception ignored) {} video.start(); });
        video.setOnErrorListener((m, w, e) -> { tvMsg.setText(T("تعذر تشغيل هذه القناة الآن. قد تكون متوقفة أو محجوبة في منطقتك. جرّب قناة أخرى.","Couldn't play this channel now. It may be down or blocked in your region. Try another channel.")); tvMsg.setVisibility(View.VISIBLE); return true; });
        try { video.stopPlayback(); video.setVideoURI(Uri.parse(tvWithToken(tvUrls.isEmpty() ? o.optString("u") : tvUrls.get(Math.min(tvUi, tvUrls.size() - 1))))); } catch (Exception e) { tvMsg.setText(T("تعذر تشغيل هذه القناة الآن.","Couldn't play this channel now.")); tvMsg.setVisibility(View.VISIBLE); }
    }
    void tvFail() {
        ui.removeCallbacks(tvGuard); if (tvCur == null || tvOverlay.getVisibility() != View.VISIBLE) return;
        if (!tvLegacy && tvRetry < 2) {
            tvRetry++; final int r = tvRetry; final JSONObject o = tvCur; tvUi = 0;
            tvMsg.setText(T("تعذر التشغيل، إعادة المحاولة (" + r + "/2)...", "Couldn't play, retrying (" + r + "/2)..."));
            tvMsg.setVisibility(View.VISIBLE);
            ui.postDelayed(() -> { if (tvCur == o && !tvLegacy) playTv(o); }, 1500L * r);
            return;
        }
        if (!tvLegacy) {   // rollback: the old player takes over automatically
            tvLegacy = true;
            releaseTvExo();
            tvMsg.setText(T("المشغل الجديد تعذر، تجربة المشغل البديل...","New player failed, trying the backup player..."));
            tvMsg.setVisibility(View.VISIBLE);
            playTvLegacy(tvCur);
            return;
        }
        tvMsg.setText(T("تعذر تشغيل هذه القناة الآن. قد تكون متوقفة أو محجوبة في منطقتك. جرّب قناة أخرى.","Couldn't play this channel now. It may be down or blocked in your region. Try another channel."));
        tvMsg.setVisibility(View.VISIBLE);
    }
    void resetTvAudioTracks() {
        tvTracksCurrent = false;
        if (tvAudio != null) tvAudio.reset();
        if (tvTrackBtn != null) tvTrackBtn.setVisibility(View.GONE);
    }
    void releaseTvExo() { resetTvAudioTracks(); tvAudio = null; ui.removeCallbacks(tvGuard); if (tvExo != null) { try { tvExo.stop(); tvExo.release(); } catch (Exception ignored) {} tvExo = null; } if (tvPv != null) tvPv.setPlayer(null); }
    // ---- in-app audio commentaries (0.86) ----
    boolean audEnabled = false; org.json.JSONArray audItems = new org.json.JSONArray();
    androidx.media3.exoplayer.ExoPlayer audExo; String audName = "", audUrl = ""; float audDelay = 0f; boolean audMuted = false;
    LinearLayout audBar; TextView audBtn, audLabel, audMuteBtn, audDelayTxt;

    /** Reads /api/commentaries.json: the button exists only when the site says enabled=true. */
    void loadAud() {
        pool.execute(() -> {
            boolean en = false; org.json.JSONArray items = new org.json.JSONArray();
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(SITE + "api/commentaries.json?_t=" + (System.currentTimeMillis() / 60000)).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setUseCaches(false);
                c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
                c.setRequestProperty("Accept", "application/json");
                java.io.InputStream in = c.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close();
                org.json.JSONObject j = new org.json.JSONObject(bo.toString("UTF-8"));
                en = j.optBoolean("enabled", false);
                if (j.optJSONArray("items") != null) items = j.optJSONArray("items");
            } catch (Throwable ignored) {}
            final boolean fe = en; final org.json.JSONArray fi = items;
            ui.post(() -> { audEnabled = fe; audItems = fi; if (audBtn != null) audBtn.setVisibility(fe ? View.VISIBLE : View.GONE); });
        });
    }
    String fmtDelay(float d) { return String.format(java.util.Locale.US, "%+.1f", d) + T("ث","s"); }
    /** The strip under the controls: commentary name, mute, and the delay in half-second steps. */
    void buildAudBar() {
        audBar = new LinearLayout(this); audBar.setOrientation(LinearLayout.HORIZONTAL); audBar.setGravity(Gravity.CENTER_VERTICAL);
        audBar.setPadding(dp(6), dp(3), dp(6), dp(3)); audBar.setBackgroundColor(Color.parseColor("#66000000"));
        audLabel = tv("", 12, Color.WHITE, true); audBar.addView(audLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        audMuteBtn = tv(T("كتم","Mute"), 12, Color.WHITE, true); audMuteBtn.setPadding(dp(9), dp(3), dp(9), dp(3)); audMuteBtn.setOnClickListener(v -> toggleAudMute()); audBar.addView(audMuteBtn, lp(-2, -2));
        TextView minus = tv("−", 18, Color.WHITE, true); minus.setPadding(dp(11), 0, dp(11), 0); minus.setOnClickListener(v -> setAudDelay(audDelay - 0.5f)); audBar.addView(minus, lp(-2, -2));
        audDelayTxt = tv("0.0", 12, Color.WHITE, true); audBar.addView(audDelayTxt, lp(-2, -2));
        TextView plus = tv("+", 18, Color.WHITE, true); plus.setPadding(dp(11), 0, dp(11), 0); plus.setOnClickListener(v -> setAudDelay(audDelay + 0.5f)); audBar.addView(plus, lp(-2, -2));
        audBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams abp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.LEFT);
        abp.topMargin = dp(46);
        tvOverlay.addView(audBar, abp);
    }
    /** Picker: the available commentaries, plus the delay slider and stop for the one that is playing. */
    void openAudioMenu() {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(4), dp(6), dp(4), dp(2));
        final AlertDialog[] holder = new AlertDialog[1];
        if (!audUrl.isEmpty()) {
            box.addView(castHead(T("يعمل الآن: ","Now playing: ") + audName));
            final TextView val = castNote(T("التأخير: ","Delay: ") + fmtDelay(audDelay));
            box.addView(val);
            SeekBar sb = new SeekBar(this);
            sb.setMax(20);
            sb.setProgress(Math.round((audDelay + 5f) / 0.5f));
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int p, boolean fromUser) { if (fromUser) { setAudDelay(-5f + p * 0.5f); val.setText(T("التأخير: ","Delay: ") + fmtDelay(audDelay)); } }
                public void onStartTrackingTouch(SeekBar s) {}
                public void onStopTrackingTouch(SeekBar s) {}
            });
            box.addView(sb);
            TextView stop = castDev(T("إيقاف التعليق الصوتي","Stop the audio commentary"));
            stop.setOnClickListener(v -> { stopAud(); if (holder[0] != null) holder[0].dismiss(); });
            box.addView(stop);
        }
        box.addView(castHead(T("التعليقات المتاحة","Available commentaries")));
        boolean any = false;
        for (int i = 0; i < audItems.length(); i++) {
            final org.json.JSONObject it = audItems.optJSONObject(i);
            if (it == null) continue;
            String u = it.optString("url", "").trim();
            if (!u.startsWith("http")) continue;
            any = true;
            TextView row = castDev(it.optString("name", it.optString("id", "")));
            row.setOnClickListener(v -> { startAud(it); if (holder[0] != null) holder[0].dismiss(); });
            box.addView(row);
        }
        if (!any) box.addView(castNote(T("لا توجد تعليقات الآن","No commentaries right now")));
        AlertDialog dlg = new AlertDialog.Builder(this)
            .setTitle(T("الصوتيات","Audio commentaries"))
            .setView(box)
            .setNegativeButton(T("إغلاق","Close"), null)
            .create();
        holder[0] = dlg;
        dlg.show();
    }
    void startAud(final org.json.JSONObject it) {
        try {
            stopAud();
            audUrl = it.optString("url", "").trim();
            audName = it.optString("name", it.optString("id", ""));
            audMuted = false;
            audDelay = sp.getFloat("audelay:" + (tvCur == null ? "" : tvCur.optString("n")), 0f);
            if (audExo == null) {
                audExo = AppPlayback.builder(this).build();
                audExo.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_SPEECH)
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA).build(), true);
            }
            audExo.setVolume(audMuted ? 0f : 1f);
            audExo.setMediaItem(androidx.media3.common.MediaItem.fromUri(audUrl));
            audExo.setPlayWhenReady(true); audExo.prepare();
            if (audBar != null) { audBar.setVisibility(View.VISIBLE); }
            if (audLabel != null) audLabel.setText(audName);
            if (audMuteBtn != null) audMuteBtn.setText(T("كتم","Mute"));
            if (audDelayTxt != null) audDelayTxt.setText(fmtDelay(audDelay));
            ui.removeCallbacks(audSync); ui.postDelayed(audSync, 700);
        } catch (Throwable t) { Toast.makeText(this, T("تعذر تشغيل التعليق الصوتي","Couldn't start the audio commentary"), Toast.LENGTH_SHORT).show(); }
    }
    void stopAud() {
        ui.removeCallbacks(audSync);
        try { if (audExo != null) { audExo.stop(); audExo.clearMediaItems(); } } catch (Throwable ignored) {}
        audUrl = ""; audName = "";
        if (audBar != null) audBar.setVisibility(View.GONE);
    }
    void toggleAudMute() {
        audMuted = !audMuted;
        try { if (audExo != null) audExo.setVolume(audMuted ? 0f : 1f); } catch (Throwable ignored) {}
        if (audMuteBtn != null) audMuteBtn.setText(audMuted ? T("تشغيل","Unmute") : T("كتم","Mute"));
    }
    /** Delay in seconds, -5..+5 in half-second steps: positive means the commentary runs behind the picture. */
    void setAudDelay(float v) {
        if (v < -5f) v = -5f; if (v > 5f) v = 5f;
        audDelay = Math.round(v * 2f) / 2f;
        try { sp.edit().putFloat("audelay:" + (tvCur == null ? "" : tvCur.optString("n")), audDelay).apply(); } catch (Throwable ignored) {}
        if (audDelayTxt != null) audDelayTxt.setText(fmtDelay(audDelay));
        audNudge();
    }
    /** Keeps the commentary on the picture: target position is the video position minus the delay. */
    final Runnable audSync = new Runnable() {
        @Override public void run() {
            audNudge();
            ui.postDelayed(this, 1000);
        }
    };
    void audNudge() {
        try {
            if (audExo == null || tvExo == null || audUrl.isEmpty()) return;
            long v = tvExo.getCurrentPosition();
            long target = v - (long) (audDelay * 1000f);
            if (target < 0) target = 0;
            boolean playing = tvExo.isPlaying();
            if (playing && !audExo.isPlaying()) audExo.play();
            if (!playing && audExo.isPlaying()) audExo.pause();
            if (audExo.getPlaybackState() != androidx.media3.common.Player.STATE_IDLE
                && Math.abs(audExo.getCurrentPosition() - target) > 800) audExo.seekTo(target);
        } catch (Throwable ignored) {}
    }
    /**
     * The bar's single cast button (0.84). One screen, split in two halves stacked vertically: the top half lists the
     * Google Cast devices actually visible on the network (by name, or "لا توجد أجهزة"), the bottom half opens the
     * phone's own screen mirroring settings. No menu of options and no extra step.
     */
    void openCastMenu() {
        try { initCast(); } catch (Throwable ignored) {}
        androidx.mediarouter.media.MediaRouteSelector s = null;
        try {
            s = new androidx.mediarouter.media.MediaRouteSelector.Builder()
                .addControlCategory(com.google.android.gms.cast.CastMediaControlIntent.categoryForCast("CC1AD845"))
                .build();
        } catch (Throwable ignored) {}
        final androidx.mediarouter.media.MediaRouteSelector sel = s;
        final androidx.mediarouter.media.MediaRouter router = androidx.mediarouter.media.MediaRouter.getInstance(this);

        LinearLayout halves = new LinearLayout(this);
        halves.setOrientation(LinearLayout.VERTICAL);
        halves.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        halves.setPadding(dp(2), dp(2), dp(2), dp(2));

        // top half: Google Cast devices
        LinearLayout colA = castHalf();
        colA.addView(castHead(T("كروم كاست","Chromecast")));
        final LinearLayout devs = new LinearLayout(this);
        devs.setOrientation(LinearLayout.VERTICAL);
        colA.addView(devs);

        View div = new View(this);
        div.setBackgroundColor(0x22000000);

        // bottom half: screen mirroring
        LinearLayout colB = castHalf();
        colB.addView(castHead(T("نقل الشاشة","Screen mirroring")));
        colB.addView(castNote(T("فتح إعدادات نقل الشاشة في النظام","Opens the phone's mirroring settings")));

        halves.addView(colA, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        halves.addView(div, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        halves.addView(colB, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final AlertDialog dlg = new AlertDialog.Builder(this)
            .setTitle(T("البث إلى التلفزيون","Cast to TV"))
            .setView(halves)
            .setNegativeButton(T("إغلاق","Close"), null)
            .create();

        final Runnable fill = () -> {
            devs.removeAllViews();
            java.util.List<androidx.mediarouter.media.MediaRouter.RouteInfo> found = new java.util.ArrayList<>();
            if (sel != null) for (androidx.mediarouter.media.MediaRouter.RouteInfo r : router.getRoutes())
                if (r.isEnabled() && r.matchesSelector(sel)) found.add(r);
            if (found.isEmpty()) { devs.addView(castNote(T("لا توجد أجهزة","No devices"))); return; }
            for (final androidx.mediarouter.media.MediaRouter.RouteInfo r : found) {
                TextView t = castDev(r.getName());
                t.setOnClickListener(v -> { try { r.select(); } catch (Throwable ignored) {} dlg.dismiss(); });
                devs.addView(t);
            }
        };
        final androidx.mediarouter.media.MediaRouter.Callback cb = new androidx.mediarouter.media.MediaRouter.Callback() {
            @Override public void onRouteAdded(androidx.mediarouter.media.MediaRouter r, androidx.mediarouter.media.MediaRouter.RouteInfo i) { fill.run(); }
            @Override public void onRouteRemoved(androidx.mediarouter.media.MediaRouter r, androidx.mediarouter.media.MediaRouter.RouteInfo i) { fill.run(); }
            @Override public void onRouteChanged(androidx.mediarouter.media.MediaRouter r, androidx.mediarouter.media.MediaRouter.RouteInfo i) { fill.run(); }
        };
        colB.setOnClickListener(v -> { dlg.dismiss(); openMirrorSettings(); });
        dlg.setOnDismissListener(x -> { try { router.removeCallback(cb); } catch (Throwable ignored) {} });
        fill.run();
        try { if (sel != null) router.addCallback(sel, cb, androidx.mediarouter.media.MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY); } catch (Throwable ignored) {}
        dlg.show();
    }
    /** One half of the split screen: same size as its sibling, a light card so the two halves read as two panels. */
    LinearLayout castHalf() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setMinimumHeight(dp(96));
        c.setGravity(Gravity.TOP);
        c.setBackgroundColor(0xFFF4F6F9);
        c.setPadding(dp(4), dp(4), dp(4), dp(10));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(6), dp(6), dp(6), dp(6));
        c.setLayoutParams(p);
        return c;
    }
    TextView castHead(String text) {
        TextView t = new TextView(this);
        t.setText(text); t.setTextSize(16); t.setTypeface(Typeface.DEFAULT_BOLD); t.setTextColor(0xFF14161A);
        t.setPadding(dp(10), dp(12), dp(10), dp(8));
        return t;
    }
    TextView castNote(String text) {
        TextView t = new TextView(this);
        t.setText(text); t.setTextSize(14); t.setTextColor(0xFF6B7280);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        return t;
    }
    TextView castDev(String name) {
        TextView t = new TextView(this);
        t.setText(name); t.setTextSize(15); t.setTextColor(0xFF1B5E9B); t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(10), dp(10), dp(10), dp(10));
        t.setBackgroundColor(0x141B5E9B);
        return t;
    }
    /**
     * Screen mirroring (Smart View on Samsung, Screen Share on LG) is done by the system, not by the app: this only
     * opens the phone's own picker. Tries the cast settings screen first (Android 9+), then the Wi-Fi display screen,
     * then the display settings, and says so plainly if none of them exists on this phone.
     */
    void openMirrorSettings() {
        String[] acts = { "android.settings.CAST_SETTINGS", "android.settings.WIFI_DISPLAY_SETTINGS",
                          android.provider.Settings.ACTION_DISPLAY_SETTINGS };
        for (String a : acts) {
            try {
                Intent it = new Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (it.resolveActivity(getPackageManager()) != null) { startActivity(it); return; }
            } catch (Throwable ignored) {}
        }
        Toast.makeText(this, T("لم أجد إعدادات نقل الشاشة على هذا الجهاز. افتحها من إعدادات الجهاز ← العرض أو الاتصال.",
                               "Couldn't find screen mirroring settings on this phone."), Toast.LENGTH_LONG).show();
    }
    /** Shown when a TV is already connected, so the button can also stop casting. */
    void castConnectedDialog() {
        String name = "";
        try { name = com.google.android.gms.cast.framework.CastContext.getSharedInstance(this).getSessionManager().getCurrentCastSession().getCastDevice().getFriendlyName(); } catch (Throwable ignored) {}
        new AlertDialog.Builder(this).setTitle(T("البث إلى التلفزيون","Cast to TV"))
            .setMessage(T("يُبث الآن على: ","Casting to: ") + name)
            .setPositiveButton(T("إيقاف البث","Stop casting"), (dd, w) -> { try { com.google.android.gms.cast.framework.CastContext.getSharedInstance(this).getSessionManager().endCurrentSession(true); } catch (Throwable ignored) {} })
            .setNegativeButton(T("إغلاق","Close"), null).show();
    }

    /** Chromecast: the Default Media Receiver (CC1AD845) needs no registered app id and plays HLS/audio. */
    void initCast() {
        if (castInit) return; castInit = true;
        try {
            com.google.android.gms.cast.framework.CastContext cc = com.google.android.gms.cast.framework.CastContext.getSharedInstance(this);
            cc.getSessionManager().addSessionManagerListener(new com.google.android.gms.cast.framework.SessionManagerListener<com.google.android.gms.cast.framework.CastSession>() {
                @Override public void onSessionStarted(com.google.android.gms.cast.framework.CastSession s, String id) { sendToCast(s); }
                @Override public void onSessionResumed(com.google.android.gms.cast.framework.CastSession s, boolean was) { sendToCast(s); }
                @Override public void onSessionStartFailed(com.google.android.gms.cast.framework.CastSession s, int err) { toastCastFail(); }
                @Override public void onSessionEnded(com.google.android.gms.cast.framework.CastSession s, int err) { }
                @Override public void onSessionResumeFailed(com.google.android.gms.cast.framework.CastSession s, int err) { }
                @Override public void onSessionStarting(com.google.android.gms.cast.framework.CastSession s) { }
                @Override public void onSessionEnding(com.google.android.gms.cast.framework.CastSession s) { }
                @Override public void onSessionResuming(com.google.android.gms.cast.framework.CastSession s, String id) { }
                @Override public void onSessionSuspended(com.google.android.gms.cast.framework.CastSession s, int r) { }
            }, com.google.android.gms.cast.framework.CastSession.class);
        } catch (Throwable ignored) { }
    }
    void toastCastFail() { Toast.makeText(this, T("تعذر الاتصال بالتلفزيون","Couldn't connect to the TV"), Toast.LENGTH_SHORT).show(); }
    void sendToCast(com.google.android.gms.cast.framework.CastSession s) {
        try {
            if (tvCur == null || s == null || s.getRemoteMediaClient() == null) return;
            String u = tvCur.optString("u");
            String ct = u.toLowerCase().contains(".m3u8") ? "application/x-mpegurl" : (u.toLowerCase().contains(".mp3") ? "audio/mpeg" : (u.toLowerCase().contains(".aac") ? "audio/aac" : "video/mp4"));
            com.google.android.gms.cast.MediaMetadata md = new com.google.android.gms.cast.MediaMetadata(com.google.android.gms.cast.MediaMetadata.MEDIA_TYPE_MOVIE);
            md.putString(com.google.android.gms.cast.MediaMetadata.KEY_TITLE, tvCur.optString("n"));
            com.google.android.gms.cast.MediaInfo mi = new com.google.android.gms.cast.MediaInfo.Builder(u)
                .setStreamType(com.google.android.gms.cast.MediaInfo.STREAM_TYPE_LIVE).setContentType(ct).setMetadata(md).build();
            s.getRemoteMediaClient().load(mi);
            if (tvExo != null) tvExo.setPlayWhenReady(false);   // avoid double audio
            Toast.makeText(this, T("يُبث الآن على التلفزيون","Casting to the TV"), Toast.LENGTH_SHORT).show();
        } catch (Throwable t) { toastCastFail(); }
    }
    void openTv(JSONObject o) {
        initCast();
        startService(new Intent(this, PlayerService.class).setAction("stop"));
        tvRetry = 0; tvLegacy = false; tvIdx = tvShown.indexOf(o);
        if (tvPv != null) { tvPv.setVisibility(View.VISIBLE); } if (video != null) video.setVisibility(View.GONE);
        tvOverlay.setVisibility(View.VISIBLE); tvMsg.setVisibility(View.VISIBLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try { setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR); } catch (Exception ignored) {}
        immersive(true); tvAspect = 0f; layoutWm();
        if (tvControls != null) { tvControls.setVisibility(View.VISIBLE); tvChromeOn = true; }
        if (tvWm != null) tvWm.setVisibility(View.VISIBLE);
        playTv(o);
    }
    void closeTv() {
        if (tvOverlay == null || tvOverlay.getVisibility() != View.VISIBLE) return;
        stopAud();
        releaseTvExo();
        try { video.stopPlayback(); } catch (Exception ignored) {}
        video.setVisibility(View.GONE);
        tvOverlay.setVisibility(View.GONE); tvMsg.setVisibility(View.GONE); tvCur = null;
        if (tvServers != null) { tvServers.removeAllViews(); tvServers.setVisibility(View.GONE); }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try { setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); } catch (Exception ignored) {}
        immersive(false);
    }
    void immersive(boolean on) {
        View d = getWindow().getDecorView();
        if (on) d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        else d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    /** 46dp in the normal view, 74dp in fullscreen landscape, like the site (46px / 74px). */
    /**
     * The corner logo belongs to the picture, not to the window: compute the rectangle the video is actually
     * drawn in (letterboxing and pillarboxing included) and pin the logo to its top-right corner.
     */
    void layoutWm() {
        if (tvWm == null || tvOverlay == null) return;
        int cw = tvOverlay.getWidth(), ch = tvOverlay.getHeight();
        if (cw <= 0 || ch <= 0) return;
        boolean land = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int pad = dp(land ? 14 : 10);
        int w = dp(land ? 53 : 33);   // 10% smaller again: 33dp normal, 53dp fullscreen
        int h = (int) (w * 293f / 220f);
        int vw = cw, vh = ch;
        if (tvAspect > 0.01f) {
            float boxAr = cw / (float) ch;
            if (boxAr > tvAspect) { vh = ch; vw = Math.round(ch * tvAspect); }
            else { vw = cw; vh = Math.round(cw / tvAspect); }
        }
        int left = (cw - vw) / 2, top = (ch - vh) / 2;
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) tvWm.getLayoutParams();
        p.width = w; p.height = h; p.gravity = Gravity.TOP | Gravity.LEFT;
        p.leftMargin = Math.max(0, left + vw - w - pad);
        p.topMargin = Math.max(0, top + pad);
        tvWm.setLayoutParams(p);
    }
    void toggleRotate() {
        boolean land = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        try { setRequestedOrientation(land ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); } catch (Exception ignored) {}
    }
    void stepTv(int d) {
        if (tvShown.isEmpty()) return;
        int n = tvShown.size(), i = tvIdx < 0 ? 0 : (tvIdx + d + n) % n;
        JSONObject o = tvShown.get(i);
        stopAud();
        Toast.makeText(this, o.optString("n"), Toast.LENGTH_SHORT).show();
        tvRetry = 0; tvLegacy = false; releaseTvExo(); if (video != null) video.setVisibility(View.GONE); if (tvPv != null) tvPv.setVisibility(View.VISIBLE);
        playTv(o); tvIdx = i;
    }
    /** Vertical drag = volume, horizontal swipe = previous/next channel, tap = show/hide the buttons. */
    View.OnTouchListener gesture() {
        return (v, e) -> {
            if (am == null) am = (AudioManager) getSystemService(AUDIO_SERVICE);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    gx = e.getX(); gy = e.getY(); gMoved = false;
                    gVol0 = am == null ? 0 : am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    gVolMax = am == null ? 15 : am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getX() - gx, dy = e.getY() - gy;
                    if (Math.abs(dy) > dp(16) && Math.abs(dy) > Math.abs(dx) * 1.4f && am != null) {
                        gMoved = true;
                        float frac = -dy / Math.max(dp(160), getResources().getDisplayMetrics().heightPixels * 0.55f);
                        int nv = Math.max(0, Math.min(gVolMax, Math.round(gVol0 + frac * gVolMax)));
                        if (nv != am.getStreamVolume(AudioManager.STREAM_MUSIC)) { try { am.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0); } catch (Exception ignored) {} }
                        tvMsg.setText(T("الصوت: ", "Volume: ") + Math.round(100f * nv / Math.max(1, gVolMax)) + "%");
                        tvMsg.setVisibility(View.VISIBLE); gVolShown = true;
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    float dx = e.getX() - gx, dy = e.getY() - gy;
                    if (gVolShown) { gVolShown = false; ui.postDelayed(() -> { if (tvMsg != null && tvMsg.getText().toString().startsWith(T("الصوت: ","Volume: "))) tvMsg.setVisibility(View.GONE); }, 900); }
                    if (Math.abs(dx) > dp(60) && Math.abs(dy) < dp(45)) { stepTv(dx < 0 ? 1 : -1); return true; }
                    if (!gMoved && Math.abs(dx) < dp(12) && Math.abs(dy) < dp(12)) {
                        tvChromeOn = !tvChromeOn;
                        if (tvControls != null) tvControls.setVisibility(tvChromeOn ? View.VISIBLE : View.GONE);
                        if (tvWm != null) tvWm.setVisibility(View.VISIBLE);
                    }
                    return true;
                }
            }
            return false;
        };
    }
    float gx, gy; int gVol0, gVolMax; boolean gMoved, gVolShown;
    void enterPip() {
        if (Build.VERSION.SDK_INT < 26) { Toast.makeText(this, T("التصغير يحتاج أندرويد 8 أو أحدث","Picture in picture needs Android 8+"), Toast.LENGTH_SHORT).show(); return; }
        try {
            android.app.PictureInPictureParams.Builder b = new android.app.PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(16, 9));
            if (Build.VERSION.SDK_INT >= 33) b.setSeamlessResizeEnabled(true);
            enterPictureInPictureMode(b.build());
        } catch (Exception e) { Toast.makeText(this, T("تعذر التصغير","Couldn't shrink"), Toast.LENGTH_SHORT).show(); }
    }
    @Override public void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (tvOverlay != null && tvOverlay.getVisibility() == View.VISIBLE && tvCur != null) enterPip();
    }
    @Override public void onPictureInPictureModeChanged(boolean in, android.content.res.Configuration cfg) {
        super.onPictureInPictureModeChanged(in, cfg);
        tvInPip = in;
        if (tvControls != null) tvControls.setVisibility(in ? View.GONE : View.VISIBLE);
        if (tvWm != null) tvWm.setVisibility(View.VISIBLE);
        if (tvMsg != null && in) tvMsg.setVisibility(View.GONE);
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        if (tvOverlay != null && tvOverlay.getVisibility() == View.VISIBLE) { ui.postDelayed(this::layoutWm, 120); if (!tvInPip) immersive(true); }
    }
    @Override public void onBackPressed() {
        if (adminOverlay != null && adminOverlay.getVisibility() == View.VISIBLE) { adminBack(); return; }
        if (aboutOverlay != null && aboutOverlay.getVisibility() == View.VISIBLE) closeAbout();
        else if (tvOverlay != null && tvOverlay.getVisibility() == View.VISIBLE) closeTv();
        else if (!curTab.equals(homeTab())) showTabId(homeTab());
        else super.onBackPressed();
    }
}
