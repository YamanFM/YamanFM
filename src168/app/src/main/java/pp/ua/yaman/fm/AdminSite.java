package pp.ua.yaman.fm;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The site's admin panel as native screens, talking to the same /api/admin/* the page uses.
 *
 * The session is a cookie the login call sets; it is kept encrypted with a key that stays in the phone's
 * keystore, exactly like the Meta Mango session, and it is dropped on sign-out.
 */
public class AdminSite {
    static final String API = "https://yamanfm.pp.ua/api/admin/";
    static final String PREF = "admin_sec", KEY_ALIAS = "admin_session_key";

    final MainActivity a;
    LinearLayout body;
    TextView status, ownStatus;
    String cookie = "", user = "";
    int lastStatus = 0;
    String lastErr = "", rawLast = "", setCookieSeen = "";
    boolean expiredPosted = false;
    boolean loginBusy = false;
    String pendingMsg = "";   // a line to show on the login screen when the session drops
    JSONObject S = new JSONObject();    // the station state
    JSONObject V = new JSONObject();    // the channel state (tv-state)
    JSONObject me = new JSONObject();
    int screen = 0;          // 0 = stations, 1 = channels, 2 = links, 3 = comments, 4 = announce
    String catFilter = "";
    JSONObject linkEdit = null, cmEdit = null;   // the row the form is editing, if any

    AdminSite(MainActivity act) { a = act; loadCookie(); }

    static final long IDLE_MS = 10 * 60 * 1000L;   // ten minutes without a touch and the panel locks
    long lastAct = 0;
    final Runnable idleCheck = new Runnable() {
        @Override public void run() {
            try {
                if (!cookie.isEmpty() && lastAct > 0 && System.currentTimeMillis() - lastAct > IDLE_MS) {
                    cookie = ""; user = ""; saveCookie();
                    a.ui.post(() -> { login(); st(a.T("قُفلت اللوحة بعد عشر دقائق بلا استخدام — أدخل كلمة السر من جديد.",
                                                      "The panel locked after ten idle minutes — enter the password again.")); });
                }
            } catch (Throwable ignored) {}
            a.ui.postDelayed(this, 60000);
        }
    };

    // ---------- small helpers ----------
    int dp(int v) { return a.dp(v); }
    TextView txt(String s, int size, int color, boolean bold) { return a.tv(s, size, color, bold); }
    LinearLayout.LayoutParams lpm(int w, int h, int l, int t, int r, int b) { return a.lpm(w, h, l, t, r, b); }
    void st(String s) { if (status != null) status.setText(s == null ? "" : s); }
    /** A status line that is part of the body: it can never end up detached and silent. */
    void statusLine(boolean atTop) {
        ownStatus = txt("", 12, MainActivity.DIM, false);
        ownStatus.setPadding(dp(2), dp(4), dp(2), dp(8));
        ownStatus.setTextIsSelectable(true);
        body.addView(ownStatus, lpm(-1, -2, 0, atTop ? 0 : 6, 0, atTop ? 6 : 4));
        status = ownStatus;
    }
    /** Reuse the status line only while it still lives in this screen's body; a detached one is silent. */
    void ensureStatus(boolean atTop) { if (status != null && status.getParent() == body) return; statusLine(atTop); }
    /** Never let a failure vanish: the exception itself goes on the status line and to the log. */
    void safe(Runnable r) {
        try { r.run(); }
        catch (Throwable t) {
            android.util.Log.e("YFM-Admin", "ui failure", t);
            stErr(a.T("خطأ: ", "Error: ") + t.getClass().getSimpleName() + " — " + t.getMessage());
        }
    }
    void post(Runnable r) { a.ui.post(() -> safe(r)); }
    void bg(Runnable r) {
        a.pool.execute(() -> {
            try { r.run(); }
            catch (Throwable t) {
                android.util.Log.e("YFM-Admin", "background failure", t);
                post(() -> stErr(a.T("خطأ: ", "Error: ") + t.getClass().getSimpleName() + " — " + t.getMessage()));
            }
        });
    }
    void stErr(String s) { if (status != null) { status.setText(s == null ? "" : s); status.setTextColor(0xFFE05A4F); } }
    /** What was tried and what came back, kept on screen. */
    void stTry(String s) { stErr(a.T("آخر محاولة: ", "Last attempt: ") + s); }
    void stOk(String s) { if (status != null) { status.setText(s == null ? "" : s); status.setTextColor(MainActivity.DIM); } }
    void toast(String s) { android.widget.Toast.makeText(a, s, android.widget.Toast.LENGTH_SHORT).show(); }

    // ================= the one place that knows the site's field names =================
    // When a real response sample shows a different spelling, add it here: every screen reads through these.
    static final String[] K_ID = {"id", "netAudioId", "key", "uuid", "sid"};
    static final String[] K_NAME = {"name", "title", "channelName", "label"};
    static final String[] K_URL = {"url", "link", "stream", "src", "href"};
    static final String[] K_CAT = {"cat", "category", "section"};
    static final String[] K_GROUP = {"group", "grp"};
    static final String[] K_LOGO = {"logo", "icon", "img", "image"};
    static final String[] K_TEXT = {"text", "ann", "message", "body", "ar"};
    static final String[] K_TEXTEN = {"textEn", "text_en", "en", "messageEn"};
    static final String[] K_ITEMS = {"items", "stations", "channels", "links", "comments", "list", "rows"};
    static final String[] K_CATS = {"cats", "categories", "sections"};
    static final String[] K_TRASH = {"trash", "deleted", "removed"};

    /** A list out of a response, whatever wrapper it comes in: {items:[]} or {data:{items:[]}}. */
    static JSONArray listOf(JSONObject j, String... keys) {
        if (j == null) return new JSONArray();
        for (String k : keys) {
            JSONArray a = j.optJSONArray(k);
            if (a != null) return a;
        }
        for (String w : new String[]{"data", "result", "res", "payload"}) {
            JSONObject d = j.optJSONObject(w);
            if (d == null) continue;
            for (String k : keys) {
                JSONArray a = d.optJSONArray(k);
                if (a != null) return a;
            }
        }
        return new JSONArray();
    }
    static JSONArray listOf(JSONObject j) { return listOf(j, K_ITEMS); }

    /** A boolean out of a response, trying every spelling the site might use. */
    static boolean flag(JSONObject j, String... keys) {
        if (j == null) return false;
        for (String k : keys) if (j.has(k) && !j.isNull(k)) return j.optBoolean(k, false);
        return false;
    }

    /** Reads a field that may be a JSON null; returns "" instead of the word null. */
    static String str(JSONObject o, String... keys) {
        if (o == null) return "";
        for (String k : keys) {
            if (!o.has(k) || o.isNull(k)) continue;
            String v = o.optString(k, "");
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    TextView button(String label) {
        TextView t = txt(label, 14, Color.WHITE, true); t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(11), dp(12), dp(11)); a.box(t, MainActivity.ORANGE, MainActivity.ORANGE, 13);
        return t;
    }
    TextView small(String label, int color) {
        TextView t = txt(label, 12, color, true); t.setPadding(dp(10), dp(6), dp(10), dp(6));
        a.box(t, MainActivity.CARD, color, 13);
        return t;
    }
    EditText field(String hint) {
        EditText e = new EditText(a); e.setHint(hint); e.setTextSize(13); e.setTextColor(MainActivity.TXT);
        e.setHintTextColor(MainActivity.DIM); e.setPadding(dp(13), dp(10), dp(13), dp(10));
        a.box(e, MainActivity.CARD, MainActivity.LINE, 12);
        return e;
    }
    TextView switchLine(String label, boolean on, View.OnClickListener click) {
        TextView t = txt((on ? "\u2713  " : "\u25cb  ") + label, 13, on ? Color.WHITE : MainActivity.TXT, true);
        t.setPadding(dp(13), dp(11), dp(13), dp(11)); a.box(t, on ? MainActivity.ORANGE : MainActivity.CARD, on ? MainActivity.ORANGE : MainActivity.LINE, 13);
        t.setOnClickListener(click);
        return t;
    }
    LinearLayout card() {
        LinearLayout c = new LinearLayout(a); c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(11), dp(9), dp(11), dp(9)); a.box(c, MainActivity.CARD, MainActivity.LINE, 13);
        return c;
    }
    LinearLayout rowRTL() {
        LinearLayout r = new LinearLayout(a); r.setGravity(Gravity.CENTER_VERTICAL); r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return r;
    }

    // ---------- session ----------
    SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        KeyGenerator kg = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return kg.generateKey();
    }
    void saveCookie() {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV(), ct = c.doFinal(cookie.getBytes("UTF-8"));
            a.getSharedPreferences(PREF, 0).edit()
                .putString("c", Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP))
                .putString("u", user).apply();
        } catch (Throwable ignored) {}
    }
    void loadCookie() {
        try {
            String s = a.getSharedPreferences(PREF, 0).getString("c", ""); if (s.isEmpty()) return;
            String[] p = s.split(":", 2); if (p.length != 2) return;
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(p[0], Base64.NO_WRAP)));
            cookie = new String(c.doFinal(Base64.decode(p[1], Base64.NO_WRAP)), "UTF-8");
            user = a.getSharedPreferences(PREF, 0).getString("u", "");
        } catch (Throwable ignored) {}
    }
    void forget() {
        cookie = ""; user = "";
        try {
            a.getSharedPreferences(PREF, 0).edit().clear().apply();
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS);
        } catch (Throwable ignored) {}
    }
    boolean signedIn() { return !cookie.isEmpty(); }

    static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        return new String(o.toByteArray(), "UTF-8");
    }

    /** One call to /api/admin/<path>; returns {s: status, j: body}. Never throws. */
    JSONObject call(String path, JSONObject payload) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API + path).openConnection();
            c.setConnectTimeout(12000); c.setReadTimeout(20000); c.setUseCaches(false);
            c.setRequestProperty("x-admin", "1");
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
            if (!cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
            if (payload != null) {
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json");
                c.setDoOutput(true);
                byte[] out = payload.toString().getBytes("UTF-8");
                c.setFixedLengthStreamingMode(out.length);
                OutputStream os = c.getOutputStream(); os.write(out); os.flush(); os.close();
            }
            int code = c.getResponseCode();
            // every header the server sent, with the case it used: Android keeps the server's casing
            java.util.List<String> cookieValues = new java.util.ArrayList<>();
            StringBuilder cookieNames = new StringBuilder();
            for (java.util.Map.Entry<String, java.util.List<String>> e : c.getHeaderFields().entrySet()) {
                String k = e.getKey();
                if (k == null || !k.toLowerCase(java.util.Locale.ROOT).contains("cookie")) continue;
                cookieNames.append(k).append("(").append(e.getValue() == null ? 0 : e.getValue().size()).append(") ");
                if (e.getValue() == null) continue;
                for (String v : e.getValue()) if (v != null) cookieValues.add(v);
            }
            String pick = null, first = null;
            for (String raw : cookieValues) {
                // one header may carry several cookies joined by a comma: take every "name=value" head
                for (String piece : raw.split(",(?=\\s*[A-Za-z0-9_.-]+=)")) {
                    String kv = piece.split(";", 2)[0].trim();
                    if (!kv.contains("=") || kv.startsWith("=")) continue;
                    if (first == null) first = kv;
                    if (kv.startsWith("yadm=")) { pick = kv; break; }
                }
                if (pick != null) break;
            }
            // Only the admin session cookie may replace the session: any other cookie the CDN sends
            // (Cloudflare's __cf_bm, for one) used to overwrite yadm and look like an expired session.
            if (pick != null) cookie = pick;
            setCookieSeen = cookieNames.toString().trim();
            String body = "";
            try {
                java.io.InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                if (in == null) in = c.getInputStream();
                body = in == null ? "" : readAll(in);
            } catch (Throwable ignored) { body = ""; }
            JSONObject j;
            try { j = new JSONObject(body.trim()); } catch (Throwable t) { j = new JSONObject(); }
            if (code == 401 && !"login".equals(path) && !expiredPosted) {
                expiredPosted = true;
                pendingMsg = a.T("انتهت الجلسة (تغيير كلمة السر أو خروج من كل الأجهزة) — أعد الدخول", "The session ended (password changed or signed out everywhere) — sign in again");
                post(() -> { expiredPosted = false; forget(); login(); });
            }
            rawLast = body.length() > 4000 ? body.substring(0, 4000) : body;
            android.util.Log.d("YFM-Admin", path + " -> " + code + " " + rawLast);
            JSONObject r = new JSONObject(); r.put("s", code); r.put("j", j);
            lastStatus = code; lastErr = str(j, "error");
            return r;
        } catch (Throwable t) {
            lastStatus = 0; lastErr = t.getClass().getSimpleName();
            JSONObject r = new JSONObject();
            try { r.put("s", 0); r.put("j", new JSONObject()); } catch (Throwable ignored) {}
            return r;
        } finally { if (c != null) c.disconnect(); }
    }

    static int code(JSONObject r) { return r == null ? 0 : r.optInt("s", 0); }
    static JSONObject body(JSONObject r) { return r == null ? new JSONObject() : r.optJSONObject("j") == null ? new JSONObject() : r.optJSONObject("j"); }

    String why(JSONObject r, String fallback) {
        JSONObject j = body(r);
        String e = str(j, "error", "msg", "message");
        if (!e.isEmpty()) return e;
        int s = code(r);
        return s == 0 ? a.T("تعذر الاتصال", "Couldn't reach the site") : fallback + " (" + s + ")";
    }

    // ---------- entry ----------
    /** Shows one of the site screens inside the admin screen: 0 stations, 1 channels, 2 links, 3 comments, 4 announcement. */
    void attach(LinearLayout host, int which) {
        lastAct = System.currentTimeMillis();
        try {
            host.setOnTouchListener((v, e) -> { lastAct = System.currentTimeMillis(); return false; });
            a.ui.removeCallbacks(idleCheck);
            a.ui.postDelayed(idleCheck, 60000);
        } catch (Throwable ignored) {}
        body = host; screen = which; status = null;
        if (!signedIn()) login(); else load();
    }

    void login() {
        if (body == null) return;
        body.removeAllViews();
        body.addView(txt(a.T("دخول الإدارة", "Admin sign-in"), 17, MainActivity.TXT, true), lpm(-1, -2, 0, 4, 0, 4));
        body.addView(txt(a.T("نفس حساب لوحة الموقع.", "The same account as the site's panel."), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 10));
        final EditText u = field(a.T("اسم المستخدم (اتركه فارغاً للمالك)", "User name (leave it empty for the owner)")); u.setText(user);
        final EditText p = field(a.T("كلمة السر", "Password")); p.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(u, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(p, lpm(-1, -2, 0, 4, 0, 4));
        TextView go = button(a.T("دخول", "Sign in"));
        go.setOnClickListener(v -> safe(() -> doLogin(u.getText().toString().trim(), p.getText().toString())));
        body.addView(go, lpm(-1, -2, 0, 10, 0, 4));
        statusLine(false);
        if (!pendingMsg.isEmpty()) { stErr(pendingMsg); pendingMsg = ""; }
        else st(a.T("أدخل كلمة السر واضغط دخول", "Enter the password and press sign in"));
    }

    void doLogin(final String u, final String p) {
        if (loginBusy) return;                     // one attempt at a time, whatever the finger does
        if (p.isEmpty()) { stErr(a.T("اكتب كلمة السر", "Enter the password")); return; }
        loginBusy = true;
        st(a.T("جاري الدخول...", "Signing in..."));
        bg(() -> {
            String uu = (u == null || u.trim().isEmpty() || "admin".equalsIgnoreCase(u.trim())) ? "" : u.trim();
            JSONObject b = new JSONObject();
            try { b.put("user", uu).put("password", p); } catch (Throwable ignored) {}
            final String sent = b.toString().replace(p, "***");     // the log never holds the password
            final JSONObject r = call("login", b);
            int s = code(r);
            android.util.Log.d("YFM-Admin-login", "POST login body=" + sent
                + " -> " + s + " · cookieHeaders=[" + setCookieSeen + "] · gotCookie=" + !cookie.isEmpty()
                + " · reply=" + (rawLast.length() > 500 ? rawLast.substring(0, 500) : rawLast));
            post(() -> {
                if (s == 200 && !cookie.isEmpty()) {
                    user = u; saveCookie();
                    stOk(a.T("تم الدخول", "Signed in"));
                    load();
                    return;
                }
                JSONObject j = body(r);
                if (s == 200) {
                    // the server said yes but sent no cookie we could keep: name it, never hide it
                    stErr(a.T("قبل الخادم كلمة السر لكن لم يصل كوكي الجلسة (yadm). رؤوس الكوكي: " + (setCookieSeen.isEmpty() ? "لا شيء" : setCookieSeen), "The password was accepted but no session cookie arrived. Cookie headers: " + (setCookieSeen.isEmpty() ? "none" : setCookieSeen)));
                } else if (s == 429 || "locked".equals(str(j, "error"))) {
                    stErr(a.T("الصفحة مقفلة، جرّب بعد ", "Locked, try again in ") + j.optInt("minutes", 15) + a.T(" دقيقة", " min"));
                } else if (j.has("left")) {
                    stErr(a.T("كلمة السر غير صحيحة. بقي لك ", "Wrong password. Attempts left: ") + j.optInt("left", 0));
                } else if (s == 403) {
                    stErr(a.T("رفض الخادم الطلب (csrf) — " , "The server refused the request (csrf) — ") + why(r, "403"));
                } else if (s == 0) {
                    stErr(a.T("لم يصل أي رد من الموقع — تحقق من الشبكة", "No answer from the site — check the connection"));
                } else {
                    stErr(a.T("تعذر الدخول (", "Sign-in failed (") + s + "): " + why(r, a.T("بلا رسالة من الخادم", "no message from the server")));
                }
                loginBusy = false;
            });
        });
    }

    /** Loads the whole state and paints whichever screen is open. */
    void load() {
        if (body == null) return;
        st(a.T("جاري التحميل...", "Loading..."));
        bg(() -> {
            final JSONObject r = call("state", null);
            post(() -> {
                if (code(r) == 401) { forget(); login(); return; }
                if (code(r) != 200) { stErr(why(r, a.T("تعذر التحميل", "Couldn't load"))); return; }
                S = body(r);
                stOk("");
                render();
                bg(() -> {
                    final JSONObject mr = call("me", null);
                    if (code(mr) == 200) post(() -> { me = body(mr); a.fillAdminGrid(); });
                });
            });
        });
    }

    void render() {
        if (screen == 1) channels();
        else if (screen == 2) linksComments();
        else if (screen == 3) announce();
        else if (screen == 4) users();
        else if (screen == 5) site();
        else if (screen == 6) maintenance();
        else if (screen == 7) logos();
        else stations();
    }

    // ---------- 1) stations ----------
    void stations() {
        screen = 0;
        if (body == null) return;
        body.removeAllViews();
        JSONArray items = listOf(S);
        JSONArray trash = listOf(S, K_TRASH);
        JSONArray cats = listOf(S, K_CATS);
        statusLine(true);

        LinearLayout head = rowRTL();
        head.addView(txt(a.T("الإذاعات ", "Stations ") + items.length(), 17, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView tr = small(a.T("المحذوفات " + trash.length(), "Trash " + trash.length()), MainActivity.ORANGE);
        tr.setOnClickListener(v -> stationTrash());
        head.addView(tr, lpm(-2, -2, 0, 0, 4, 0));
        TextView cs = small(a.T("الأقسام", "Sections"), MainActivity.ORANGE);
        cs.setOnClickListener(v -> catsEditor(false));
        head.addView(cs, lpm(-2, -2, 0, 0, 0, 0));
        body.addView(head, lpm(-1, -2, 0, 2, 0, 8));

        final EditText q = field(a.T("ابحث بالاسم أو القسم...", "Search by name or section..."));
        q.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int b, int c, int d) {}
            public void onTextChanged(CharSequence s, int b, int c, int d) {}
            public void afterTextChanged(android.text.Editable e) { catFilter = ""; paintStations(q.getText().toString().trim().toLowerCase(java.util.Locale.ROOT)); }
        });
        body.addView(q, lpm(-1, -2, 0, 0, 0, 6));

        TextView add = button(a.T("\uFF0B إذاعة", "+ Station"));
        add.setOnClickListener(v -> stationForm(null));
        body.addView(add, lpm(-1, -2, 0, 0, 0, 8));

        LinearLayout listHost = new LinearLayout(a); listHost.setOrientation(LinearLayout.VERTICAL);
        body.addView(listHost, lpm(-1, -2, 0, 0, 0, 6));
        stationRows = listHost;
        paintStations("");
    }

    LinearLayout stationRows;

    void paintStations(String q) {
        if (stationRows == null) return;
        stationRows.removeAllViews();
        JSONArray items = listOf(S);
        int shown = 0;
        for (int i = 0; i < items.length(); i++) {
            final JSONObject o = items.optJSONObject(i); if (o == null) continue;
            String nm = str(o, K_NAME), url = str(o, K_URL), cat = str(o, K_CAT);
            if (!q.isEmpty() && !(nm + " " + cat + " " + url).toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
            shown++;
            LinearLayout c = card();
            c.addView(txt(nm, 14, MainActivity.TXT, true));
            TextView u = txt(url, 10, MainActivity.DIM, false); u.setSingleLine(true);
            u.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            c.addView(u);
            LinearLayout acts = rowRTL();
            TextView ed = small(a.T("تعديل", "Edit"), MainActivity.ORANGE);
            ed.setOnClickListener(v -> stationForm(o));
            TextView del = small(a.T("حذف", "Delete"), 0xFFE05A4F);
            del.setOnClickListener(v -> askDelete(o, false));
            acts.addView(ed, lpm(-2, -2, 0, 0, 4, 0));
            acts.addView(del, lpm(-2, -2, 0, 0, 0, 0));
            if (!cat.isEmpty()) acts.addView(txt(cat, 11, MainActivity.DIM, false), new LinearLayout.LayoutParams(0, -2, 1f));
            c.addView(acts, lpm(-1, -2, 0, 6, 0, 0));
            stationRows.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }
        if (shown == 0) stationRows.addView(txt(a.T("لا نتائج", "No results"), 12, MainActivity.DIM, false), lpm(-1, -2, 0, 4, 0, 4));
    }

    /** Add or edit one station. The link is tested first, exactly like the site does. */
    void stationForm(final JSONObject edit) {
        body.removeAllViews();
        body.addView(txt(edit == null ? a.T("إضافة إذاعة", "Add a station") : a.T("تعديل إذاعة", "Edit the station"), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        final EditText nm = field(a.T("الاسم", "Name")); nm.setText(str(edit, K_NAME));
        final EditText ur = field("https://..."); ur.setText(str(edit, K_URL)); ur.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        final EditText gr = field(a.T("المجموعة (اختياري)", "Group (optional)")); gr.setText(str(edit, K_GROUP));
        body.addView(nm, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(ur, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(gr, lpm(-1, -2, 0, 4, 0, 6));

        final String[] pick = {str(edit, K_CAT)};
        body.addView(txt(a.T("القسم", "Section"), 12, MainActivity.DIM, false), lpm(-1, -2, 0, 4, 0, 4));
        LinearLayout chips = new LinearLayout(a); chips.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ScrollView hs = new ScrollView(a); hs.setHorizontalScrollBarEnabled(false); hs.addView(chips);
        body.addView(hs, lpm(-1, -2, 0, 0, 0, 8));
        JSONArray cats = listOf(S, K_CATS);
        final LinearLayout chipsRef = chips;
        for (int i = 0; i < cats.length(); i++) {
            final String c = cats.optString(i, "");
            TextView t = a.chipView(c, c.equals(pick[0]));
            t.setOnClickListener(v -> { pick[0] = c; for (int k = 0; k < chipsRef.getChildCount(); k++) { TextView x = (TextView) chipsRef.getChildAt(k); boolean on = x.getText().toString().equals(c); x.setTextColor(on ? MainActivity.TXT : MainActivity.DIM); a.box(x, on ? MainActivity.ORANGE : MainActivity.CARD, on ? MainActivity.ORANGE : MainActivity.LINE, 21); } });
            chips.addView(t, lpm(-2, -2, 5, 0, 5, 0));
        }

        TextView save = button(a.T("فحص الرابط ثم حفظ", "Check the link, then save"));
        save.setOnClickListener(v -> saveStation(edit, nm.getText().toString().trim(), ur.getText().toString().trim(), pick[0], gr.getText().toString().trim(), false));
        body.addView(save, lpm(-1, -2, 0, 6, 0, 6));
        TextView cancel = small(a.T("رجوع", "Back"), MainActivity.DIM);
        cancel.setOnClickListener(v -> stations());
        body.addView(cancel, lpm(-2, -2, 0, 0, 0, 4));
        st("");
    }

    void saveStation(final JSONObject edit, final String name, final String url, final String cat, final String group, final boolean force) {
        if (edit != null && badId(str(edit, K_ID))) return;
        if (name.isEmpty()) { stErr(a.T("اكتب الاسم", "Enter the name")); return; }
        if (!url.matches("(?i)^https?://.*")) { stErr(a.T("الرابط يجب أن يبدأ بـ http أو https", "The link must start with http or https")); return; }
        st(a.T("جاري فحص الرابط...", "Checking the link..."));
        bg(() -> {
            JSONObject tb = new JSONObject();
            try { tb.put("url", url); } catch (Throwable ignored) {}
            final JSONObject tr = call("test", tb);
            boolean ok = body(tr).optBoolean("ok", false);
            if (code(tr) != 200) {
                post(() -> {
                    stErr(why(tr, a.T("تعذر فحص الرابط", "Couldn't check the link")));
                    TextView again = button(a.T("حفظ رغم ذلك", "Save anyway"));
                    again.setOnClickListener(v -> saveStation(edit, name, url, cat, group, true));
                    if (body != null) body.addView(again, lpm(-1, -2, 0, 6, 0, 4));
                });
                return;
            }
            if (!ok && !force) {
                final int code = body(tr).optInt("status", 0);
                post(() -> {
                    stErr(a.T("الرابط ما استجاب كبث صوتي (حالة " + code + "). اضغط حفظ مرة ثانية إن كنت متأكداً.", "The link did not answer as audio (status " + code + "). Tap save again if you are sure."));
                    if (body != null) {
                        TextView again = button(a.T("حفظ رغم ذلك", "Save anyway"));
                        again.setOnClickListener(v -> saveStation(edit, name, url, cat, group, true));
                        body.addView(again, lpm(-1, -2, 0, 6, 0, 4));
                    }
                });
                return;
            }
            JSONObject b = new JSONObject();
            try {
                b.put("name", name).put("url", url).put("cat", cat).put("group", group);
                if (edit != null) b.put("id", str(edit, K_ID));
                if (url.toLowerCase(java.util.Locale.ROOT).startsWith("http://")) b.put("allowHttp", true);
            } catch (Throwable ignored) {}
            final JSONObject r = call(edit == null ? "add" : "update", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                stOk(a.T("تم الحفظ", "Saved"));
                toast(a.T("تم الحفظ", "Saved"));
                load();
            });
        });
    }

    void askDelete(final JSONObject o, final boolean channel) {
        new android.app.AlertDialog.Builder(a)
            .setMessage(a.T("حذف «" + str(o, K_NAME) + "»؟ تبقى في المحذوفات 30 يوماً.", "Delete \u00ab" + str(o, K_NAME) + "\u00bb? It stays in the trash for 30 days."))
            .setPositiveButton(a.T("حذف", "Delete"), (d, w) -> deleteOne(o, channel))
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
    }

    void deleteOne(final JSONObject o, final boolean channel) {
        final String rowId = str(o, K_ID);
        if (badId(rowId)) return;
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("id", rowId); } catch (Throwable ignored) {}
            final JSONObject r = call(channel ? "tv-delete" : "delete", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الحذف", "Couldn't delete"))); return; }
                toast(a.T("تم الحذف", "Deleted"));
                load();
            });
        });
    }

    void stationTrash() {
        body.removeAllViews();
        JSONArray trash = listOf(S, K_TRASH);
        body.addView(txt(a.T("المحذوفات", "Trash"), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        if (trash.length() == 0) body.addView(txt(a.T("لا توجد محذوفات", "Nothing deleted"), 12, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 6));
        for (int i = 0; i < trash.length(); i++) {
            final JSONObject o = trash.optJSONObject(i); if (o == null) continue;
            LinearLayout c = card();
            c.addView(txt(str(o, K_NAME), 14, MainActivity.TXT, true));
            c.addView(txt(str(o, K_URL), 10, MainActivity.DIM, false));
            TextView back = small(a.T("استرجاع", "Restore"), MainActivity.ORANGE);
            back.setOnClickListener(v -> restoreOne(o, false));
            c.addView(back, lpm(-2, -2, 0, 6, 0, 0));
            body.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }
        TextView back = small(a.T("رجوع", "Back"), MainActivity.DIM);
        back.setOnClickListener(v -> stations());
        body.addView(back, lpm(-2, -2, 0, 6, 0, 4));
    }

    void restoreOne(final JSONObject o, final boolean channel) {
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("id", str(o, K_ID)); } catch (Throwable ignored) {}
            final JSONObject r = call(channel ? "tv-restore" : "restore", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الاسترجاع", "Couldn't restore"))); return; }
                toast(a.T("تم الاسترجاع", "Restored"));
                load();
            });
        });
    }

    // ---------- 2) channels ----------
    void channels() {
        screen = 1;
        if (body == null) return;
        body.removeAllViews();
        statusLine(false);
        st(a.T("جاري التحميل...", "Loading..."));
        bg(() -> {
            final JSONObject r = call("tv-state", null);
            post(() -> {
                if (code(r) == 401) { forget(); login(); return; }
                if (code(r) != 200) { stErr(why(r, a.T("تعذر التحميل", "Couldn't load"))); return; }
                V = body(r);
                stOk("");
                paintChannels();
            });
        });
    }

    void paintChannels() {
        body.removeAllViews();
        JSONArray items = listOf(V);
        JSONArray vtrash = listOf(V, K_TRASH);
        ensureStatus(true);
        LinearLayout head = rowRTL();
        head.addView(txt(a.T("قنوات التلفزيون ", "TV channels ") + items.length(), 17, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView tr = small(a.T("المحذوفات " + vtrash.length(), "Trash " + vtrash.length()), MainActivity.ORANGE);
        tr.setOnClickListener(v -> channelTrash());
        head.addView(tr, lpm(-2, -2, 0, 0, 4, 0));
        TextView cs = small(a.T("الأقسام", "Sections"), MainActivity.ORANGE);
        cs.setOnClickListener(v -> catsEditor(true));
        head.addView(cs, lpm(-2, -2, 0, 0, 0, 0));
        body.addView(head, lpm(-1, -2, 0, 2, 0, 8));
        TextView add = button(a.T("\uFF0B قناة", "+ Channel"));
        add.setOnClickListener(v -> channelForm(null));
        body.addView(add, lpm(-1, -2, 0, 0, 0, 8));
        for (int i = 0; i < items.length(); i++) {
            final JSONObject o = items.optJSONObject(i); if (o == null) continue;
            LinearLayout c = card();
            c.addView(txt(str(o, K_NAME), 14, MainActivity.TXT, true));
            TextView u = txt(str(o, K_URL), 10, MainActivity.DIM, false); u.setSingleLine(true);
            u.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); c.addView(u);
            LinearLayout acts = rowRTL();
            final int row = i;
            TextView up = small("\u25B2", MainActivity.DIM); up.setOnClickListener(v -> moveChannel(items, row, -1));
            TextView dn = small("\u25BC", MainActivity.DIM); dn.setOnClickListener(v -> moveChannel(items, row, 1));
            TextView ed = small(a.T("تعديل", "Edit"), MainActivity.ORANGE);
            ed.setOnClickListener(v -> channelForm(o));
            TextView del = small(a.T("حذف", "Delete"), 0xFFE05A4F);
            del.setOnClickListener(v -> askDelete(o, true));
            acts.addView(up, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(dn, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(ed, lpm(-2, -2, 0, 0, 4, 0));
            acts.addView(del, lpm(-2, -2, 0, 0, 0, 0));
            String cat = str(o, K_CAT);
            if (!cat.isEmpty()) acts.addView(txt(cat, 11, MainActivity.DIM, false), new LinearLayout.LayoutParams(0, -2, 1f));
            c.addView(acts, lpm(-1, -2, 0, 6, 0, 0));
            body.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }
        st("");
    }

    void channelTrash() {
        body.removeAllViews();
        JSONArray trash = listOf(V, K_TRASH);
        body.addView(txt(a.T("محذوفات القنوات", "Deleted channels"), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        if (trash.length() == 0) body.addView(txt(a.T("لا توجد محذوفات", "Nothing deleted"), 12, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 6));
        for (int i = 0; i < trash.length(); i++) {
            final JSONObject o = trash.optJSONObject(i); if (o == null) continue;
            LinearLayout c = card();
            c.addView(txt(str(o, K_NAME), 14, MainActivity.TXT, true));
            c.addView(txt(str(o, K_URL), 10, MainActivity.DIM, false));
            TextView back = small(a.T("استرجاع", "Restore"), MainActivity.ORANGE);
            back.setOnClickListener(v -> restoreOne(o, true));
            c.addView(back, lpm(-2, -2, 0, 6, 0, 0));
            body.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }
        TextView back = small(a.T("رجوع", "Back"), MainActivity.DIM);
        back.setOnClickListener(v -> channels());
        body.addView(back, lpm(-2, -2, 0, 6, 0, 4));
    }

    void channelForm(final JSONObject edit) {
        body.removeAllViews();
        body.addView(txt(edit == null ? a.T("إضافة قناة", "Add a channel") : a.T("تعديل قناة", "Edit the channel"), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        final EditText nm = field(a.T("الاسم", "Name")); nm.setText(str(edit, K_NAME));
        final EditText u1 = field(a.T("رابط السيرفر الأول (.m3u8)", "First server link (.m3u8)")); u1.setText(str(edit, K_URL));
        final EditText u2 = field(a.T("رابط ثانٍ (اختياري)", "Second link (optional)"));
        final EditText u3 = field(a.T("رابط ثالث (اختياري)", "Third link (optional)"));
        JSONArray eu = edit == null ? null : edit.optJSONArray("urls");
        if (eu != null) {
            if (eu.length() > 1) u2.setText(eu.optString(1, ""));
            if (eu.length() > 2) u3.setText(eu.optString(2, ""));
        }
        final EditText cat = field(a.T("القسم", "Section")); cat.setText(str(edit, K_CAT));
        final EditText logo = field(a.T("رابط الشعار (اختياري)", "Logo URL (optional)")); logo.setText(str(edit, K_LOGO));
        body.addView(nm, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(u1, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(u2, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(u3, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(cat, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(logo, lpm(-1, -2, 0, 4, 0, 6));
        final boolean[] appOnly = {edit != null && edit.optBoolean("appOnly", false)};
        final TextView ao = switchLine(a.T("للتطبيق فقط", "In the app only"), appOnly[0], null);
        ao.setOnClickListener(v -> { appOnly[0] = !appOnly[0]; ao.setText((appOnly[0] ? "\u2713  " : "\u25cb  ") + a.T("للتطبيق فقط", "In the app only")); a.box(ao, appOnly[0] ? MainActivity.ORANGE : MainActivity.CARD, appOnly[0] ? MainActivity.ORANGE : MainActivity.LINE, 13); });
        body.addView(ao, lpm(-1, -2, 0, 0, 0, 8));
        TextView save = button(a.T("فحص الرابط ثم حفظ", "Check the link, then save"));
        save.setOnClickListener(v -> saveChannel(edit, nm.getText().toString().trim(), u1.getText().toString().trim(),
            u2.getText().toString().trim(), u3.getText().toString().trim(), cat.getText().toString().trim(),
            logo.getText().toString().trim(), appOnly[0], false));
        body.addView(save, lpm(-1, -2, 0, 4, 0, 6));
        TextView cancel = small(a.T("رجوع", "Back"), MainActivity.DIM);
        cancel.setOnClickListener(v -> channels());
        body.addView(cancel, lpm(-2, -2, 0, 0, 0, 4));
        st("");
    }

    void saveChannel(final JSONObject edit, final String name, final String u1, final String u2, final String u3,
                     final String cat, final String logo, final boolean appOnly, final boolean force) {
        if (edit != null && badId(str(edit, K_ID))) return;
        if (name.isEmpty()) { stErr(a.T("اكتب الاسم", "Enter the name")); return; }
        if (!u1.matches("(?i)^https?://.*")) { stErr(a.T("الرابط الأول مطلوب ويبدأ بـ http", "The first link is required and starts with http")); return; }
        st(a.T("جاري فحص الرابط...", "Checking the link..."));
        bg(() -> {
            JSONObject tb = new JSONObject();
            try { tb.put("url", u1); } catch (Throwable ignored) {}
            final JSONObject tr = call("tv-test", tb);
            if (code(tr) != 200 && !force) {
                post(() -> {
                    stErr(why(tr, a.T("تعذر فحص الرابط", "Couldn't check the link")));
                    TextView again = button(a.T("حفظ رغم ذلك", "Save anyway"));
                    again.setOnClickListener(v -> saveChannel(edit, name, u1, u2, u3, cat, logo, appOnly, true));
                    if (body != null) body.addView(again, lpm(-1, -2, 0, 6, 0, 4));
                });
                return;
            }
            if (!body(tr).optBoolean("ok", false) && !force) {
                final int c = body(tr).optInt("status", 0);
                post(() -> {
                    stErr(a.T("الرابط ما استجاب كبث فيديو (حالة " + c + "). اضغط حفظ مرة ثانية إن كنت متأكداً.", "The link did not answer as video (status " + c + "). Tap save again if you are sure."));
                    TextView again = button(a.T("حفظ رغم ذلك", "Save anyway"));
                    again.setOnClickListener(v -> saveChannel(edit, name, u1, u2, u3, cat, logo, appOnly, true));
                    body.addView(again, lpm(-1, -2, 0, 6, 0, 4));
                });
                return;
            }
            JSONObject b = new JSONObject();
            try {
                JSONArray urls = new JSONArray(); urls.put(u1);
                if (!u2.isEmpty()) urls.put(u2);
                if (!u3.isEmpty()) urls.put(u3);
                b.put("name", name).put("url", u1).put("urls", urls).put("cat", cat).put("logo", logo).put("appOnly", appOnly);
                if (edit != null) b.put("id", str(edit, K_ID));
            } catch (Throwable ignored) {}
            final JSONObject r = call("tv-save", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                toast(a.T("تم الحفظ", "Saved"));
                channels();
            });
        });
    }

    // ---------- 3) links ----------
    /** One card, two sections: the published links and the audio commentaries. */
    int mergeTab = 0;            // 0 = links, 1 = comments
    LinearLayout secHost;

    void links() { mergeTab = 0; linksComments(); }

    void linksComments() {
        screen = 2;
        if (body == null) return;
        body.removeAllViews();
        statusLine(false);
        body.addView(txt(a.T("الروابط والتعليقات", "Links and commentaries"), 17, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        LinearLayout bar = rowRTL();
        TextView l1 = switchLine(a.T("روابط النسخ", "Copy links"), mergeTab == 0, null);
        l1.setOnClickListener(v -> { mergeTab = 0; linksComments(); });
        TextView l2 = switchLine(a.T("التعليقات الصوتية", "Audio commentaries"), mergeTab == 1, null);
        l2.setOnClickListener(v -> { mergeTab = 1; linksComments(); });
        bar.addView(l1, lpm(0, -2, 0, 0, 4, 0)); ((LinearLayout.LayoutParams) l1.getLayoutParams()).weight = 1f;
        bar.addView(l2, lpm(0, -2, 4, 0, 0, 0)); ((LinearLayout.LayoutParams) l2.getLayoutParams()).weight = 1f;
        body.addView(bar, lpm(-1, -2, 0, 0, 0, 8));
        secHost = new LinearLayout(a); secHost.setOrientation(LinearLayout.VERTICAL);
        body.addView(secHost, lpm(-1, -2, 0, 0, 0, 6));
        st(a.T("جاري التحميل...", "Loading..."));
        final boolean wantLinks = mergeTab == 0;
        if (wantLinks) linkEdit = null; else cmEdit = null;
        bg(() -> {
            final JSONObject r = call(wantLinks ? "links-state" : "cm-state", null);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر التحميل", "Couldn't load"))); return; }
                stOk("");
                if (wantLinks) paintLinks(body(r)); else paintComments(body(r));
            });
        });
    }

    void paintLinks(JSONObject L) {
        secHost.removeAllViews();
        final JSONArray items = listOf(L);
        final boolean on = flag(L, "on", "enabled", "linksOn");
        ensureStatus(false);
        secHost.addView(txt(a.T("روابط النسخ ", "Copy links ") + items.length(), 17, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        TextView sw = switchLine(a.T("إظهار التبويب للزوار", "Show the tab to visitors"), on, null);
        sw.setOnClickListener(v -> {
            JSONObject b = new JSONObject();
            try { b.put("on", !on); } catch (Throwable ignored) {}
            bg(() -> {
                final JSONObject r = call("links-flag", b);
                post(() -> {
                    if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                    toast(!on ? a.T("تم التفعيل", "Turned on") : a.T("تم الإخفاء", "Hidden"));
                    links();
                });
            });
        });
        secHost.addView(sw, lpm(-1, -2, 0, 0, 0, 8));

        final EditText nm = field(a.T("الاسم", "Name"));
        final EditText ur = field("https://..."); ur.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        secHost.addView(nm, lpm(-1, -2, 0, 4, 0, 4));
        secHost.addView(ur, lpm(-1, -2, 0, 4, 0, 4));
        TextView add = button(a.T("\uFF0B رابط", "+ Link"));
        add.setOnClickListener(v -> saveLink(linkEdit, nm.getText().toString().trim(), ur.getText().toString().trim()));
        secHost.addView(add, lpm(-1, -2, 0, 6, 0, 10));

        for (int i = 0; i < items.length(); i++) {
            final JSONObject o = items.optJSONObject(i); if (o == null) continue;
            final int idx = i;
            LinearLayout c = card();
            c.addView(txt(str(o, K_NAME), 14, MainActivity.TXT, true));
            TextView u = txt(str(o, K_URL), 10, MainActivity.DIM, false); u.setSingleLine(true);
            u.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); c.addView(u);
            LinearLayout acts = rowRTL();
            TextView up = small("\u25B2", MainActivity.DIM); up.setOnClickListener(v -> moveLink(items, idx, -1));
            TextView dn = small("\u25BC", MainActivity.DIM); dn.setOnClickListener(v -> moveLink(items, idx, 1));
            TextView ed = small(a.T("تعديل", "Edit"), MainActivity.ORANGE);
            ed.setOnClickListener(v -> {
                linkEdit = o;
                nm.setText(str(o, K_NAME)); ur.setText(str(o, K_URL));
                add.setText(a.T("حفظ التعديل", "Save the change"));
                st(a.T("غيّر الحقول ثم اضغط حفظ التعديل", "Change the fields, then press Save the change"));
                nm.requestFocus();
            });
            TextView del = small(a.T("حذف", "Delete"), 0xFFE05A4F);
            del.setOnClickListener(v -> new android.app.AlertDialog.Builder(a)
                .setMessage(a.T("حذف «" + str(o, K_NAME) + "»؟", "Delete \u00ab" + str(o, K_NAME) + "\u00bb?"))
                .setPositiveButton(a.T("حذف", "Delete"), (d, w) -> deleteLink(str(o, K_ID)))
                .setNegativeButton(a.T("إلغاء", "Cancel"), null).show());
            acts.addView(up, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(dn, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(ed, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(del, lpm(-2, -2, 0, 0, 0, 0));
            c.addView(acts, lpm(-1, -2, 0, 6, 0, 0));
            secHost.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }
    }

    void saveLink(final JSONObject edit, final String name, final String url) {
        if (edit != null && badId(str(edit, K_ID))) return;
        if (name.isEmpty()) { stErr(a.T("اكتب الاسم", "Enter the name")); return; }
        if (!url.matches("(?i)^https?://.*")) { stErr(a.T("الرابط يجب أن يبدأ بـ http", "The link must start with http")); return; }
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("name", name).put("url", url); if (edit != null) b.put("id", str(edit, K_ID)); } catch (Throwable ignored) {}
            final JSONObject r = call("links-save", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                toast(a.T("تم الحفظ", "Saved"));
                links();
            });
        });
    }

    void moveLink(JSONArray items, int from, int to) {
        if (to < 0 || to >= items.length()) return;
        JSONArray ids = new JSONArray();
        for (int i = 0; i < items.length(); i++) { String id = str(items.optJSONObject(i), K_ID); if (badId(id)) return; ids.put(id); }
        try {
            Object a1 = ids.get(from), b1 = ids.get(to);
            ids.put(from, b1); ids.put(to, a1);
        } catch (Throwable ignored) {}
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("ids", ids); } catch (Throwable ignored) {}
            final JSONObject r = call("links-order", b);
            post(() -> { if (code(r) == 200) links(); else stErr(why(r, a.T("تعذر الترتيب", "Couldn't reorder"))); });
        });
    }

    void deleteLink(final String id) {
        if (badId(id)) return;
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("id", id); } catch (Throwable ignored) {}
            final JSONObject r = call("links-delete", b);
            post(() -> { if (code(r) == 200) links(); else stErr(why(r, a.T("تعذر الحذف", "Couldn't delete"))); });
        });
    }

    // ---------- 4) audio comments ----------
    void comments() { mergeTab = 1; linksComments(); }

    void paintComments(JSONObject L) {
        secHost.removeAllViews();
        final JSONArray items = listOf(L);
        final boolean on = flag(L, "on", "cmOn", "enabled"), mm = flag(L, "mm", "mmOn");
        ensureStatus(false);
        secHost.addView(txt(a.T("التعليقات الصوتية ", "Audio comments ") + items.length(), 17, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        TextView s1 = switchLine(a.T("إظهار تبويب التعليقات في التطبيق", "Show the comments tab in the app"), on, null);
        s1.setOnClickListener(v -> flag("cmOn", !on));
        TextView s2 = switchLine(a.T("تفعيل ميتا مانجو", "Turn Meta Mango on"), mm, null);
        s2.setOnClickListener(v -> flag("mmOn", !mm));
        secHost.addView(s1, lpm(-1, -2, 0, 0, 0, 6));
        secHost.addView(s2, lpm(-1, -2, 0, 0, 0, 10));

        final EditText nm = field(a.T("الاسم", "Name"));
        final EditText ur = field("https://..."); ur.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        secHost.addView(nm, lpm(-1, -2, 0, 4, 0, 4));
        secHost.addView(ur, lpm(-1, -2, 0, 4, 0, 4));
        TextView add = button(a.T("\uFF0B تعليق صوتي", "+ Audio comment"));
        add.setOnClickListener(v -> saveComment(cmEdit, nm.getText().toString().trim(), ur.getText().toString().trim()));
        secHost.addView(add, lpm(-1, -2, 0, 6, 0, 10));

        for (int i = 0; i < items.length(); i++) {
            final JSONObject o = items.optJSONObject(i); if (o == null) continue;
            final int idx = i;
            LinearLayout c = card();
            c.addView(txt(str(o, K_NAME), 14, MainActivity.TXT, true));
            TextView u = txt(str(o, K_URL), 10, MainActivity.DIM, false); u.setSingleLine(true);
            u.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); c.addView(u);
            LinearLayout acts = rowRTL();
            TextView up = small("\u25B2", MainActivity.DIM); up.setOnClickListener(v -> moveCm(items, idx, -1));
            TextView dn = small("\u25BC", MainActivity.DIM); dn.setOnClickListener(v -> moveCm(items, idx, 1));
            TextView ed = small(a.T("تعديل", "Edit"), MainActivity.ORANGE);
            ed.setOnClickListener(v -> {
                cmEdit = o;
                nm.setText(str(o, K_NAME)); ur.setText(str(o, K_URL));
                add.setText(a.T("حفظ التعديل", "Save the change"));
                st(a.T("غيّر الحقول ثم اضغط حفظ التعديل", "Change the fields, then press Save the change"));
                nm.requestFocus();
            });
            TextView del = small(a.T("حذف", "Delete"), 0xFFE05A4F);
            del.setOnClickListener(v -> new android.app.AlertDialog.Builder(a)
                .setMessage(a.T("حذف «" + str(o, K_NAME) + "»؟", "Delete \u00ab" + str(o, K_NAME) + "\u00bb?"))
                .setPositiveButton(a.T("حذف", "Delete"), (d, w) -> deleteCm(str(o, K_ID)))
                .setNegativeButton(a.T("إلغاء", "Cancel"), null).show());
            acts.addView(up, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(dn, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(ed, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(del, lpm(-2, -2, 0, 0, 0, 0));
            c.addView(acts, lpm(-1, -2, 0, 6, 0, 0));
            secHost.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }
    }

    void flag(final String key, final boolean v) {
        bg(() -> {
            JSONObject b = new JSONObject();
            try {
                // the page sends cmOn / mmOn, the written contract says on / mm: send both so either reading works
                b.put(key, v);
                if ("cmOn".equals(key)) b.put("on", v); else b.put("mm", v);
            } catch (Throwable ignored) {}
            final JSONObject r = call("cm-flag", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                toast(v ? a.T("تم التفعيل", "Turned on") : a.T("تم الإيقاف", "Turned off"));
                comments();
            });
        });
    }

    void saveComment(final JSONObject edit, final String name, final String url) {
        if (edit != null && badId(str(edit, K_ID))) return;
        if (name.isEmpty()) { stErr(a.T("اكتب الاسم", "Enter the name")); return; }
        if (!url.matches("(?i)^https?://.*")) { stErr(a.T("الرابط يجب أن يبدأ بـ http", "The link must start with http")); return; }
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("name", name).put("url", url); if (edit != null) b.put("id", str(edit, K_ID)); } catch (Throwable ignored) {}
            final JSONObject r = call("cm-save", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                toast(a.T("تم الحفظ", "Saved"));
                comments();
            });
        });
    }

    void moveCm(JSONArray items, int from, int to) {
        if (to < 0 || to >= items.length()) return;
        JSONArray ids = new JSONArray();
        for (int i = 0; i < items.length(); i++) { String id = str(items.optJSONObject(i), K_ID); if (badId(id)) return; ids.put(id); }
        try { Object a1 = ids.get(from), b1 = ids.get(to); ids.put(from, b1); ids.put(to, a1); } catch (Throwable ignored) {}
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("ids", ids); } catch (Throwable ignored) {}
            final JSONObject r = call("cm-order", b);
            post(() -> { if (code(r) == 200) comments(); else stErr(why(r, a.T("تعذر الترتيب", "Couldn't reorder"))); });
        });
    }

    void deleteCm(final String id) {
        if (badId(id)) return;
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("id", id); } catch (Throwable ignored) {}
            final JSONObject r = call("cm-delete", b);
            post(() -> { if (code(r) == 200) comments(); else stErr(why(r, a.T("تعذر الحذف", "Couldn't delete"))); });
        });
    }






    // ---------- sections (cats-save / tv-cats-save) and the channel order (tv-order) ----------
    /**
     * The site stores its sections as a plain list of names and saves the whole list at once: a row missing from
     * the payload is a section that goes away. So the editor shows every section, renames in place, and asks
     * before it sends anything.
     */
    java.util.List<String[]> catRows = new java.util.ArrayList<>();
    final java.util.List<EditText> catFields = new java.util.ArrayList<>();

    void catsEditor(final boolean channels) {
        body.removeAllViews();
        ensureStatus(false);
        catFields.clear();
        catRows = new java.util.ArrayList<>();
        JSONArray cats = listOf(channels ? V : S, K_CATS);
        for (int i = 0; i < cats.length(); i++) {
            String c = cats.optString(i, "").trim();
            if (!c.isEmpty()) catRows.add(new String[]{c, c});
        }
        body.addView(txt(channels ? a.T("أقسام القنوات", "Channel sections") : a.T("أقسام الإذاعات", "Station sections"), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 6));
        body.addView(txt(a.T("عدّل الاسم لإعادة التسمية، وامسح ما لا تريده. القسم الذي تمسحه يختفي ومحتواه يصبح بلا قسم، ويُحفظ كل شيء مرة واحدة بعد تأكيدك.",
                           "Edit a name to rename it, and remove what you do not want. A removed section disappears and its content becomes unsectioned; everything is saved at once after you confirm."),
                       11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 8));
        renderCats(channels);
    }

    void renderCats(final boolean channels) {
        while (body.getChildCount() > 3) body.removeViewAt(3);   // keep the status line, the title and the hint
        catFields.clear();
        for (int i = 0; i < catRows.size(); i++) {
            final int idx = i;
            LinearLayout row = rowRTL();
            EditText f = field(channels ? a.T("قسم أو قسم رئيسي > فرعي", "Section or parent > child") : a.T("اسم القسم", "Section name"));
            f.setText(catRows.get(i)[1]);
            catFields.add(f);
            row.addView(f, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView x = small("\u2715", 0xFFE05A4F);
            x.setOnClickListener(v -> { catRows.remove(idx); renderCats(channels); });
            row.addView(x, lpm(-2, -2, 6, 0, 0, 0));
            body.addView(row, lpm(-1, -2, 0, 0, 0, 4));
        }
        final EditText add = field(a.T("قسم جديد", "A new section"));
        body.addView(add, lpm(-1, -2, 0, 6, 0, 4));
        TextView addBtn = small(a.T("\uFF0B إضافة", "+ Add"), MainActivity.ORANGE);
        addBtn.setOnClickListener(v -> {
            String v1 = add.getText().toString().trim();
            if (v1.isEmpty()) return;
            catRows.add(new String[]{null, v1});
            renderCats(channels);
        });
        body.addView(addBtn, lpm(-2, -2, 0, 0, 0, 10));
        TextView save = button(a.T("حفظ الأقسام", "Save the sections"));
        save.setOnClickListener(v -> {
            final java.util.List<String[]> rows = new java.util.ArrayList<>();
            for (int i = 0; i < catRows.size(); i++) {
                String name = i < catFields.size() ? catFields.get(i).getText().toString().trim() : catRows.get(i)[1];
                if (name.isEmpty()) continue;
                rows.add(new String[]{catRows.get(i)[0], name});
            }
            if (rows.isEmpty()) { stErr(a.T("لا يمكن أن تبقى بلا أقسام", "There has to be at least one section")); return; }
            final int removed = catRows.size() - rows.size();
            new android.app.AlertDialog.Builder(a)
                .setMessage(a.T("حفظ " + rows.size() + " قسماً" + (removed > 0 ? " وحذف " + removed : "") + "؟ المحتوى المرتبط بقسم محذوف يصبح بلا قسم.",
                                "Save " + rows.size() + " sections" + (removed > 0 ? " and delete " + removed : "") + "? Content in a deleted section becomes unsectioned."))
                .setPositiveButton(a.T("حفظ", "Save"), (d, w) -> {
                    st(a.T("جاري الحفظ...", "Saving..."));
                    bg(() -> {
                        JSONObject b = new JSONObject();
                        try {
                            JSONArray arr = new JSONArray();
                            for (String[] r : rows) {
                                JSONObject o = new JSONObject();
                                if (r[0] != null) o.put("old", r[0]);
                                o.put("name", r[1]);
                                arr.put(o);
                            }
                            b.put("rows", arr);
                        } catch (Throwable ignored) {}
                        final JSONObject r = call(channels ? "tv-cats-save" : "cats-save", b);
                        post(() -> {
                            if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                            toast(a.T("تم حفظ الأقسام", "Sections saved"));
                            if (channels) channels(); else stations();
                        });
                    });
                })
                .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
        });
        TextView back = small(a.T("رجوع", "Back"), MainActivity.DIM);
        back.setOnClickListener(v -> { if (channels) channels(); else stations(); });
        body.addView(back, lpm(-2, -2, 0, 0, 0, 4));
        st("");
    }

    /** Moves a channel one place among the channels of its own section, like the site's panel does. */
    void moveChannel(JSONArray items, int from, int d) {
        JSONObject cur = items.optJSONObject(from);
        if (cur == null) return;
        final String cat = str(cur, K_CAT);
        int other = -1;
        for (int k = from + d; k >= 0 && k < items.length(); k += d) {
            JSONObject o = items.optJSONObject(k);
            if (o != null && cat.equals(str(o, K_CAT))) { other = k; break; }
        }
        if (other < 0) return;
        JSONArray ids = new JSONArray();
        for (int i = 0; i < items.length(); i++) { String id = str(items.optJSONObject(i), K_ID); if (badId(id)) return; ids.put(id); }
        try {
            Object a1 = ids.get(from), b1 = ids.get(other);
            ids.put(from, b1); ids.put(other, a1);
        } catch (Throwable ignored) {}
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("ids", ids); } catch (Throwable ignored) {}
            final JSONObject r = call("tv-order", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الترتيب", "Couldn't reorder"))); return; }
                toast(a.T("تم الترتيب", "Reordered"));
                channels();
            });
        });
    }

    // ---------- 9) logos: the corner mark and the channel logos, uploaded as base64 ----------
    static final int MAX_LOGO = 600 * 1024;
    JSONObject logoChannel = null;      // null = the corner mark, otherwise the channel to set it on

    void logos() {
        screen = 7;
        if (body == null) return;
        body.removeAllViews();
        statusLine(false);
        body.addView(txt(a.T("الشعارات", "Logos"), 17, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));

        LinearLayout b1 = card();
        b1.addView(txt(a.T("شعار الزاوية في مشغل القنوات", "The corner mark in the channel player"), 14, MainActivity.TXT, true));
        b1.addView(txt(a.T("PNG أو JPEG أو WebP، حتى 600 كيلوبايت. يُقصّ ويُعرض تلقائياً.", "PNG, JPEG or WebP, up to 600 KB. It is scaled and shown automatically."), 11, MainActivity.DIM, false));
        TextView pick = small(a.T("اختر صورة", "Pick an image"), MainActivity.ORANGE);
        pick.setOnClickListener(v -> pickLogo(null));
        b1.addView(pick, lpm(-2, -2, 0, 6, 0, 0));
        body.addView(b1, lpm(-1, -2, 0, 0, 0, 8));

        body.addView(txt(a.T("شعارات القنوات", "Channel logos"), 14, MainActivity.TXT, true), lpm(-1, -2, 0, 4, 0, 4));
        body.addView(txt(a.T("اختر صورة لقناة فتُرفع وتُثبَّت عليها مباشرة.", "Pick an image for a channel and it is uploaded and set on it."), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 6));
        st(a.T("جاري تحميل القنوات...", "Loading the channels..."));
        bg(() -> {
            final JSONObject r = call("tv-state", null);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر تحميل القنوات", "Couldn't load the channels"))); return; }
                stOk("");
                V = body(r);
                JSONArray items = listOf(V);
                if (items.length() == 0) body.addView(txt(a.T("لا توجد قنوات", "No channels"), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 4));
                for (int i = 0; i < items.length(); i++) {
                    final JSONObject o = items.optJSONObject(i); if (o == null) continue;
                    LinearLayout c = card();
                    c.addView(txt(str(o, K_NAME), 13, MainActivity.TXT, true));
                    String lg = str(o, K_LOGO);
                    if (!lg.isEmpty()) c.addView(txt(lg, 10, MainActivity.DIM, false));
                    TextView up = small(a.T("رفع شعار", "Upload a logo"), MainActivity.ORANGE);
                    up.setOnClickListener(v -> pickLogo(o));
                    c.addView(up, lpm(-2, -2, 0, 6, 0, 0));
                    body.addView(c, lpm(-1, -2, 0, 0, 0, 5));
                }
            });
        });
    }

    void pickLogo(JSONObject channel) {
        logoChannel = channel;
        try {
            android.content.Intent it = new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT);
            it.setType("image/*");
            it.addCategory(android.content.Intent.CATEGORY_OPENABLE);
            a.startActivityForResult(android.content.Intent.createChooser(it, a.T("اختر صورة الشعار", "Pick the logo image")), MainActivity.REQ_LOGO);
        } catch (Throwable t) { stErr(a.T("تعذر فتح الصور", "Couldn't open the images")); }
    }

    /** Called back by MainActivity with the picked image: encode it as a data URL and upload it. */
    void onLogoPicked(final android.net.Uri uri) {
        if (uri == null) return;
        final JSONObject target = logoChannel;
        st(a.T("جاري رفع الشعار...", "Uploading the logo..."));
        bg(() -> {
            String data;
            try {
                java.io.InputStream in = a.getContentResolver().openInputStream(uri);
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                byte[] bytes = bo.toByteArray();
                if (bytes.length == 0) { post(() -> stErr(a.T("الملف فارغ", "The file is empty"))); return; }
                if (bytes.length > MAX_LOGO) { post(() -> stErr(a.T("الصورة أكبر من 600 كيلوبايت", "The image is larger than 600 KB"))); return; }
                String mime = a.getContentResolver().getType(uri);
                if (mime == null || !mime.startsWith("image/")) mime = "image/png";
                data = "data:" + mime + ";base64," + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
            } catch (Throwable t) { post(() -> stErr(a.T("تعذر قراءة الصورة: ", "Couldn't read the image: ") + t.getMessage())); return; }

            JSONObject b = new JSONObject();
            try { b.put("data", data); } catch (Throwable ignored) {}
            final JSONObject r = call("tv-logo-upload", b);
            if (code(r) != 200) { post(() -> stErr(why(r, a.T("تعذر رفع الشعار", "Couldn't upload the logo")))); return; }
            final String url = str(body(r), "url", "path", "src");
            if (url.isEmpty()) { post(() -> stErr(a.T("لم يرجع الخادم رابط الشعار", "The server returned no logo URL"))); return; }
            if (target == null) {
                JSONObject bb = new JSONObject();
                try { bb.put("wm", url); } catch (Throwable ignored) {}
                final JSONObject bs = call("brand-save", bb);
                post(() -> {
                    if (code(bs) != 200) { stErr(why(bs, a.T("رُفع الشعار لكن تعذر تثبيته", "Uploaded, but couldn't set it"))); return; }
                    toast(a.T("تم تثبيت شعار الزاوية", "The corner mark is set"));
                    stOk(url);
                });
            } else {
                JSONObject tb = new JSONObject();
                try {
                    tb.put("name", str(target, K_NAME)).put("cat", str(target, K_CAT)).put("url", str(target, K_URL))
                      .put("urls", target.optJSONArray("urls") == null ? new JSONArray() : target.optJSONArray("urls"))
                      .put("logo", url).put("appOnly", target.optBoolean("appOnly", false)).put("id", str(target, K_ID));
                } catch (Throwable ignored) {}
                final JSONObject tr = call("tv-save", tb);
                post(() -> {
                    if (code(tr) != 200) { stErr(why(tr, a.T("رُفع الشعار لكن تعذر تثبيته على القناة", "Uploaded, but couldn't set it on the channel"))); return; }
                    toast(a.T("تم تثبيت شعار القناة", "The channel logo is set"));
                    logos();
                });
            }
        });
    }

    // ---------- 8) the site: tabs, texts, leagues, English section names ----------
    static final String[][] TEXTS = {
        {"title", "عنوان الموقع", "Site title"},
        {"desc", "وصف الموقع", "Site description"},
        {"tvhead", "عنوان صفحة القنوات", "Channels heading"},
        {"footer", "تذييل الصفحة", "Footer"},
        {"email", "البريد في التذييل", "Email in the footer"},
        {"tvfooter", "تذييل القنوات", "Channels footer"},
        {"schedfooter", "تذييل المباريات", "Matches footer"},
        {"share", "نص المشاركة", "Share text"},
        {"shareIdle", "نص المشاركة بدون تشغيل", "Share text when idle"},
    };
    JSONObject siteState;
    java.util.List<String> siteCats = new java.util.ArrayList<>();     // station sections, for tabs[].cats
    java.util.List<String> tvCats = new java.util.ArrayList<>();       // channel sections
    final java.util.Set<String> tabOpen = new java.util.HashSet<>();   // which tab rows are expanded
    final java.util.Map<String, EditText> textFields = new java.util.LinkedHashMap<>();
    final java.util.List<EditText> tabNames = new java.util.ArrayList<>();
    final java.util.List<JSONObject> tabRefs = new java.util.ArrayList<>();
    final java.util.List<JSONObject> leagueRefs = new java.util.ArrayList<>();
    final java.util.List<String> catsKeys = new java.util.ArrayList<>();
    final java.util.List<EditText> catsFields = new java.util.ArrayList<>();

    void site() {
        screen = 5;
        if (body == null) return;
        body.removeAllViews();
        statusLine(false);
        body.addView(txt(a.T("الموقع", "The site"), 17, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        st(a.T("جاري التحميل...", "Loading..."));
        textFields.clear(); tabNames.clear(); tabRefs.clear(); leagueRefs.clear(); catsKeys.clear(); catsFields.clear();
        bg(() -> {
            final JSONObject r = call("site-state", null);
            final JSONObject rs = call("state", null);
            final JSONObject rv = call("tv-state", null);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر التحميل", "Couldn't load"))); return; }
                JSONObject j = body(r);
                siteState = j.optJSONObject("site");
                if (siteState == null) siteState = j;
                siteCats = catsOf(body(rs), body(rv), true);
                tvCats = catsOf(body(rs), body(rv), false);
                stOk("");
                paintSite();
            });
        });
    }

    /** Every section name a tab can show: the stored list first, then whatever the items use. */
    java.util.List<String> catsOf(JSONObject stations, JSONObject tv, boolean forStations) {
        java.util.List<String> out = new java.util.ArrayList<>();
        JSONArray cats = listOf(forStations ? stations : tv, K_CATS);
        for (int i = 0; i < cats.length(); i++) { String c = cats.optString(i, "").trim(); if (!c.isEmpty() && !out.contains(c)) out.add(c); }
        JSONArray items = listOf(forStations ? stations : tv);
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            String c = str(o, K_CAT).trim();
            if (!c.isEmpty() && !out.contains(c)) out.add(c);
        }
        return out;
    }

    /** Copies whatever is typed on the screen into siteState, so a repaint does not lose it. */
    void harvestSite() {
        if (siteState == null) return;
        for (int i = 0; i < tabRefs.size() && i < tabNames.size(); i++) {
            try { tabRefs.get(i).put("name", tabNames.get(i).getText().toString().trim()); } catch (Throwable ignored) {}
        }
        JSONObject texts = siteState.optJSONObject("texts");
        if (texts != null) for (java.util.Map.Entry<String, EditText> e : textFields.entrySet()) {
            try { texts.put(e.getKey(), e.getValue().getText().toString()); } catch (Throwable ignored) {}
        }
        JSONObject catsEn = siteState.optJSONObject("catsEn");
        if (catsEn != null) for (int i = 0; i < catsKeys.size() && i < catsFields.size(); i++) {
            String v = catsFields.get(i).getText().toString().trim();
            try { if (v.isEmpty()) catsEn.remove(catsKeys.get(i)); else catsEn.put(catsKeys.get(i), v); } catch (Throwable ignored) {}
        }
    }

    void paintSite() {
        harvestSite();
        body.removeAllViews();
        ensureStatus(true);
        textFields.clear(); tabNames.clear(); tabRefs.clear(); leagueRefs.clear(); catsKeys.clear(); catsFields.clear();
        final JSONArray tabs = siteState.optJSONArray("tabs");
        final JSONObject texts = siteState.optJSONObject("texts");
        final JSONArray leagues = siteState.optJSONArray("leagues");
        final JSONObject catsEn = siteState.optJSONObject("catsEn");

        body.addView(txt(a.T("التبويبات", "Tabs"), 14, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 4));
        body.addView(txt(a.T("رتّب بالأسهم، وأخفِ ما لا تريده، واختر ما يعرضه كل تبويب. الاسم يُحفظ كما تكتبه.", "Order with the arrows, hide what you do not want, and choose what each tab shows. The name is saved as you type it."), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 6));
        if (tabs != null) for (int i = 0; i < tabs.length(); i++) {
            final JSONObject t = tabs.optJSONObject(i); if (t == null) continue;
            final int idx = i;
            final String tid = t.optString("id", "");
            LinearLayout c = card();
            LinearLayout top = rowRTL();
            final EditText nm = field(a.T("اسم التبويب", "Tab name"));
            nm.setText(t.optString("name", ""));
            tabNames.add(nm); tabRefs.add(t);
            top.addView(nm, new LinearLayout.LayoutParams(0, -2, 1f));
            c.addView(top, lpm(-1, -2, 0, 0, 0, 4));
            final EditText en = field(a.T("الاسم بالإنجليزية", "English name"));
            en.setText(t.optString("en", ""));
            en.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                public void onTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                public void afterTextChanged(android.text.Editable e) { try { t.put("en", e.toString().trim()); } catch (Throwable ignored) {} }
            });
            c.addView(en, lpm(-1, -2, 0, 0, 0, 4));
            LinearLayout acts = rowRTL();
            TextView up = small("\u25B2", MainActivity.DIM); up.setOnClickListener(v -> swap(tabs, idx, -1));
            TextView dn = small("\u25BC", MainActivity.DIM); dn.setOnClickListener(v -> swap(tabs, idx, 1));
            boolean shown = t.optBoolean("show", true);
            final TextView sh = switchLine(shown ? a.T("ظاهر", "Shown") : a.T("مخفي", "Hidden"), shown, null);
            sh.setOnClickListener(v -> {
                boolean now = !t.optBoolean("show", true);
                try { t.put("show", now); } catch (Throwable ignored) {}
                sh.setText((now ? "\u2713  " : "\u25CB  ") + a.T("ظاهر", "Shown"));
                a.box(sh, now ? MainActivity.ORANGE : MainActivity.CARD, now ? MainActivity.ORANGE : MainActivity.LINE, 13);
            });
            acts.addView(up, lpm(-2, -2, 0, 0, 3, 0)); acts.addView(dn, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(sh, lpm(-2, -2, 0, 0, 0, 0));
            final boolean editable = t.optBoolean("custom", false) || "t_all".equals(tid) || "t_tv".equals(tid);
            final boolean open = editable && tabOpen.contains(tid);
            if (editable) {
                TextView more = small(open ? a.T("إغلاق", "Close") : a.T("الأقسام والمحتوى", "Sections and content"), MainActivity.ORANGE);
                more.setOnClickListener(v -> { if (tabOpen.contains(tid)) tabOpen.remove(tid); else tabOpen.add(tid); paintSite(); });
                acts.addView(more, lpm(-2, -2, 6, 0, 0, 0));
            }
            if (t.optBoolean("custom", false)) {
                TextView del = small(a.T("حذف التبويب", "Delete the tab"), 0xFFE05A4F);
                del.setOnClickListener(v -> new android.app.AlertDialog.Builder(a)
                    .setMessage(a.T("حذف التبويب «", "Delete the tab \u00ab") + t.optString("name") + "\u00bb\u061f")
                    .setPositiveButton(a.T("حذف", "Delete"), (d, w) -> { try { tabs.remove(idx); } catch (Throwable ignored) {} tabOpen.remove(tid); paintSite(); })
                    .setNegativeButton(a.T("إلغاء", "Cancel"), null).show());
                acts.addView(del, lpm(-2, -2, 6, 0, 0, 0));
            }
            c.addView(acts, lpm(-1, -2, 0, 0, 0, 0));
            if (open) c.addView(tabDetail(t), lpm(-1, -2, 0, 6, 0, 0));
            body.addView(c, lpm(-1, -2, 0, 0, 0, 5));
        }
        if (tabs != null && tabs.length() < 7) {
            TextView addTab = small(a.T("\uFF0B تبويب جديد", "+ New tab"), MainActivity.ORANGE);
            addTab.setOnClickListener(v -> newTabDialog());
            body.addView(addTab, lpm(-2, -2, 0, 4, 0, 8));
        } else body.addView(txt(a.T("الحد 7 تبويبات.", "7 tabs at most."), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 4, 0, 8));

        // the tab the app opens on
        body.addView(txt(a.T("التبويب الأول", "The first tab"), 14, MainActivity.TXT, true), lpm(-1, -2, 0, 6, 0, 4));
        final LinearLayout homeRow = rowRTL();
        if (tabs != null) for (int i = 0; i < tabs.length(); i++) {
            final JSONObject t = tabs.optJSONObject(i);
            if (t == null || !t.optBoolean("show", true)) continue;
            final String id = t.optString("id", "");
            boolean on = id.equals(siteState.optString("home", ""));
            final TextView chip = switchLine(t.optString("name", id), on, null);
            chip.setOnClickListener(v -> {
                try { siteState.put("home", id); } catch (Throwable ignored) {}
                for (int k = 0; k < homeRow.getChildCount(); k++) {
                    TextView c = (TextView) homeRow.getChildAt(k);
                    boolean sel = id.equals(String.valueOf(c.getTag()));
                    c.setText((sel ? "\u2713  " : "\u25CB  ") + c.getText().toString().replaceFirst("^[\u2713\u25CB]\\s+", ""));
                    a.box(c, sel ? MainActivity.ORANGE : MainActivity.CARD, sel ? MainActivity.ORANGE : MainActivity.LINE, 13);
                }
            });
            chip.setTag(id);
            homeRow.addView(chip, lpm(-2, -2, 0, 0, 5, 5));
        }
        body.addView(homeRow, lpm(-1, -2, 0, 0, 0, 10));

        body.addView(txt(a.T("نصوص الموقع", "Site texts"), 14, MainActivity.TXT, true), lpm(-1, -2, 0, 10, 0, 4));
        for (String[] tx : TEXTS) {
            EditText f = field(a.T(tx[1], tx[2]));
            f.setText(texts == null ? "" : str(texts, tx[0]));
            textFields.put(tx[0], f);
            body.addView(f, lpm(-1, -2, 0, 3, 0, 3));
        }

        body.addView(txt(a.T("الدوريات في جدول المباريات", "Leagues in the match schedule"), 14, MainActivity.TXT, true), lpm(-1, -2, 0, 10, 0, 4));
        if (leagues != null && leagues.length() > 0) {
            for (int i = 0; i < leagues.length(); i++) {
                final JSONObject l = leagues.optJSONObject(i); if (l == null) continue;
                leagueRefs.add(l);
                boolean shown = l.optBoolean("show", true);
                final TextView t = switchLine(str(l, K_NAME) + (shown ? "" : a.T("  (مخفي)", "  (hidden)")), shown, null);
                t.setOnClickListener(v -> {
                    boolean now = !l.optBoolean("show", true);
                    try { l.put("show", now); } catch (Throwable ignored) {}
                    t.setText((now ? "\u2713  " : "\u25CB  ") + str(l, K_NAME) + (now ? "" : a.T("  (مخفي)", "  (hidden)")));
                    a.box(t, now ? MainActivity.ORANGE : MainActivity.CARD, now ? MainActivity.ORANGE : MainActivity.LINE, 13);
                });
                body.addView(t, lpm(-1, -2, 0, 2, 0, 2));
            }
        } else body.addView(txt(a.T("لا توجد دوريات مخصصة", "No custom leagues"), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 4));

        body.addView(txt(a.T("أسماء الأقسام بالإنجليزية", "Section names in English"), 14, MainActivity.TXT, true), lpm(-1, -2, 0, 10, 0, 4));
        body.addView(txt(a.T("القسم العربي ← الاسم الإنجليزي. اتركه فارغاً ليُستخدم المقابل الافتراضي.", "Arabic section \u2190 English name. Leave it empty to use the built-in one."), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 6));
        if (catsEn != null) {
            java.util.Iterator<String> it = catsEn.keys();
            while (it.hasNext()) {
                String k = it.next();
                LinearLayout row = rowRTL();
                TextView lbl = txt(k, 12, MainActivity.DIM, false);
                EditText f = field(a.T("English", "English"));
                f.setText(catsEn.optString(k, ""));
                catsKeys.add(k); catsFields.add(f);
                row.addView(lbl, new LinearLayout.LayoutParams(0, -2, 1f));
                row.addView(f, new LinearLayout.LayoutParams(0, -2, 1f));
                body.addView(row, lpm(-1, -2, 0, 2, 0, 2));
            }
        }

        TextView save = button(a.T("حفظ الموقع", "Save the site"));
        save.setOnClickListener(v -> saveSite());
        body.addView(save, lpm(-1, -2, 0, 12, 0, 6));
        TextView reset = small(a.T("استرجاع الأصلي", "Restore the original"), 0xFFE05A4F);
        reset.setOnClickListener(v -> new android.app.AlertDialog.Builder(a)
            .setMessage(a.T("استرجاع إعدادات الموقع الأصلية؟ ستُستبدل التبويبات والنصوص والدوريات.", "Restore the site's original settings? Tabs, texts and leagues are replaced."))
            .setPositiveButton(a.T("استرجاع", "Restore"), (d, w) -> bg(() -> {
                final JSONObject r = call("site-reset", new JSONObject());
                post(() -> {
                    if (code(r) != 200) { stErr(why(r, a.T("تعذر الاسترجاع", "Couldn't restore"))); return; }
                    toast(a.T("تم الاسترجاع", "Restored"));
                    site();
                });
            }))
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).show());
        body.addView(reset, lpm(-2, -2, 0, 0, 0, 4));
    }

    /** What one tab shows: its sections, and for a custom tab its own text and links. */
    View tabDetail(final JSONObject t) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(4), dp(4), dp(4), dp(2));
        final boolean isChannels = "channels".equals(t.optString("type", "")) || "t_tv".equals(t.optString("id", ""));
        java.util.List<String> all = new java.util.ArrayList<>(isChannels ? tvCats : siteCats);
        if (!isChannels) all.remove("قرآن");
        JSONArray have = t.optJSONArray("cats");
        final java.util.Set<String> chosen = new java.util.HashSet<>();
        if (have != null) for (int i = 0; i < have.length(); i++) chosen.add(have.optString(i, ""));
        box.addView(txt(a.T("أقسام هذا التبويب (لا شيء = كل الأقسام)", "This tab's sections (none = all sections)"), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 4));
        if (all.isEmpty()) box.addView(txt(a.T("لا توجد أقسام محمّلة", "No sections loaded"), 11, MainActivity.DIM, false));
        for (final String c : all) {
            final TextView chip = switchLine(c, chosen.contains(c), null);
            chip.setOnClickListener(v -> {
                boolean now = !chosen.contains(c);
                if (now) chosen.add(c); else chosen.remove(c);
                chip.setText((now ? "\u2713  " : "\u25CB  ") + c);
                a.box(chip, now ? MainActivity.ORANGE : MainActivity.CARD, now ? MainActivity.ORANGE : MainActivity.LINE, 13);
                JSONArray arr = new JSONArray();
                for (String k : chosen) arr.put(k);
                try { t.put("cats", arr); } catch (Throwable ignored) {}
            });
            box.addView(chip, lpm(-1, -2, 0, 2, 0, 2));
        }
        if (t.optBoolean("custom", false) && "page".equals(t.optString("type", ""))) {
            box.addView(txt(a.T("نص التبويب", "The tab's text"), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 8, 0, 4));
            final EditText bodyF = field(a.T("النص الذي يظهر", "The text shown"));
            bodyF.setText(t.optString("body", ""));
            bodyF.setMinLines(3);
            bodyF.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                public void onTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                public void afterTextChanged(android.text.Editable e) { try { t.put("body", e.toString()); } catch (Throwable ignored) {} }
            });
            box.addView(bodyF, lpm(-1, -2, 0, 0, 0, 6));
            box.addView(txt(a.T("النص بالإنجليزية", "English text"), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 4, 0, 4));
            final EditText bodyEn = field("English");
            bodyEn.setText(t.optString("bodyEn", ""));
            bodyEn.setMinLines(2);
            bodyEn.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                public void onTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                public void afterTextChanged(android.text.Editable e) { try { t.put("bodyEn", e.toString()); } catch (Throwable ignored) {} }
            });
            box.addView(bodyEn, lpm(-1, -2, 0, 0, 0, 8));
            final JSONArray links = t.optJSONArray("links") == null ? new JSONArray() : t.optJSONArray("links");
            try { t.put("links", links); } catch (Throwable ignored) {}
            box.addView(txt(a.T("روابط التبويب", "The tab's links"), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 4));
            for (int i = 0; i < links.length(); i++) {
                final int li = i;
                final JSONObject l = links.optJSONObject(i);
                if (l == null) continue;
                LinearLayout row = rowRTL();
                final EditText ln = field(a.T("الاسم", "Name"));
                ln.setText(l.optString("name", ""));
                ln.addTextChangedListener(new android.text.TextWatcher() {
                    public void beforeTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                    public void onTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                    public void afterTextChanged(android.text.Editable e) { try { l.put("name", e.toString()); } catch (Throwable ignored) {} }
                });
                final EditText lu = field("https://...");
                lu.setText(l.optString("url", ""));
                lu.addTextChangedListener(new android.text.TextWatcher() {
                    public void beforeTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                    public void onTextChanged(CharSequence s1, int a1, int b1, int c1) {}
                    public void afterTextChanged(android.text.Editable e) { try { l.put("url", e.toString()); } catch (Throwable ignored) {} }
                });
                row.addView(ln, new LinearLayout.LayoutParams(0, -2, 1f));
                row.addView(lu, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView x = small("\u2715", 0xFFE05A4F);
                x.setOnClickListener(v -> { try { links.remove(li); } catch (Throwable ignored) {} paintSite(); });
                row.addView(x, lpm(-2, -2, 4, 0, 0, 0));
                box.addView(row, lpm(-1, -2, 0, 0, 0, 4));
            }
            TextView addLink = small(a.T("\uFF0B رابط", "+ Link"), MainActivity.ORANGE);
            addLink.setOnClickListener(v -> {
                try { links.put(new JSONObject().put("name", "").put("url", "")); } catch (Throwable ignored) {}
                paintSite();
            });
            box.addView(addLink, lpm(-2, -2, 0, 2, 0, 4));
        }
        return box;
    }

    void newTabDialog() {
        final JSONArray tabs = siteState.optJSONArray("tabs");
        if (tabs == null) { stErr(a.T("لا توجد تبويبات محمّلة", "No tabs loaded")); return; }
        final EditText nm = field(a.T("اسم التبويب", "Tab name"));
        final LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(4), dp(4), dp(4), dp(2));
        final String[] type = {"stations"};
        final String[][] types = {{"stations", "إذاعات", "Stations"}, {"channels", "قنوات", "Channels"}, {"page", "نص وروابط", "Text and links"}};
        final LinearLayout chips = rowRTL();
        for (final String[] tp : types) {
            final TextView chip = switchLine(a.T(tp[1], tp[2]), "stations".equals(tp[0]), null);
            chip.setOnClickListener(v -> {
                type[0] = tp[0];
                for (int i = 0; i < chips.getChildCount(); i++) {
                    TextView c = (TextView) chips.getChildAt(i);
                    boolean on = types[i][0].equals(type[0]);
                    c.setText((on ? "\u2713  " : "\u25CB  ") + a.T(types[i][1], types[i][2]));
                    a.box(c, on ? MainActivity.ORANGE : MainActivity.CARD, on ? MainActivity.ORANGE : MainActivity.LINE, 13);
                }
            });
            chips.addView(chip, lpm(0, -2, 0, 0, 4, 4));
            ((LinearLayout.LayoutParams) chip.getLayoutParams()).weight = 1f;
        }
        box.addView(nm, lpm(-1, -2, 0, 4, 0, 6));
        box.addView(chips, lpm(-1, -2, 0, 0, 0, 4));
        final android.app.AlertDialog[] h = new android.app.AlertDialog[1];
        TextView add = button(a.T("إضافة", "Add"));
        add.setOnClickListener(v -> {
            String name = nm.getText().toString().trim();
            if (name.isEmpty()) { toast(a.T("اكتب الاسم", "Enter the name")); return; }
            h[0].dismiss();
            try {
                JSONObject t = new JSONObject();
                t.put("id", "x" + Long.toString(System.currentTimeMillis(), 36));
                t.put("name", name).put("show", true).put("custom", true).put("type", type[0]);
                t.put("cats", new JSONArray());
                if ("page".equals(type[0])) { t.put("body", "").put("bodyEn", "").put("links", new JSONArray()); }
                tabs.put(t);
            } catch (Throwable ignored) {}
            paintSite();
        });
        box.addView(add, lpm(-1, -2, 0, 6, 0, 4));
        h[0] = new android.app.AlertDialog.Builder(a).setTitle(a.T("تبويب جديد", "A new tab")).setView(box)
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).create();
        h[0].show();
    }

    void swap(JSONArray arr, int i, int d) {
        int j = i + d;
        if (j < 0 || j >= arr.length()) return;
        try {
            Object a1 = arr.get(i), b1 = arr.get(j);
            arr.put(i, b1); arr.put(j, a1);
        } catch (Throwable ignored) {}
        paintSite();
    }

    void saveSite() {
        final JSONArray tabs = siteState.optJSONArray("tabs");
        // Start from what the site sent and change only the fields this screen shows: anything else
        // (title_en, a league's own keys, an unseen text) goes back untouched instead of being dropped.
        JSONObject texts = new JSONObject();
        JSONObject catsEn = new JSONObject();
        try {
            JSONObject ot = siteState.optJSONObject("texts");
            if (ot != null) texts = new JSONObject(ot.toString());
            JSONObject oc = siteState.optJSONObject("catsEn");
            if (oc != null) catsEn = new JSONObject(oc.toString());
        } catch (Throwable ignored) {}
        for (java.util.Map.Entry<String, EditText> e : textFields.entrySet()) {
            try { texts.put(e.getKey(), e.getValue().getText().toString()); } catch (Throwable ignored) {}
        }
        for (int i = 0; i < catsKeys.size(); i++) {
            String v = catsFields.get(i).getText().toString().trim();
            try { if (v.isEmpty()) catsEn.remove(catsKeys.get(i)); else catsEn.put(catsKeys.get(i), v); } catch (Throwable ignored) {}
        }
        final JSONObject textsJ = texts, catsEnJ = catsEn;
        final String home = siteState.optString("home", "");
        for (int i = 0; i < tabRefs.size(); i++) {
            try { tabRefs.get(i).put("name", tabNames.get(i).getText().toString().trim()); } catch (Throwable ignored) {}
        }
        st(a.T("جاري الحفظ...", "Saving..."));
        bg(() -> {
            JSONObject b;
            try { b = new JSONObject(siteState.toString()); } catch (Throwable t) { b = new JSONObject(); }
            try {
                b.put("tabs", tabs == null ? new JSONArray() : tabs);
                b.put("texts", textsJ);
                b.put("catsEn", catsEnJ);
                if (!home.isEmpty()) b.put("home", home);
                JSONArray lg = new JSONArray();
                for (JSONObject l : leagueRefs) lg.put(l);
                b.put("leagues", lg);
            } catch (Throwable ignored) {}
            final JSONObject r = call("site-save", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                toast(a.T("تم الحفظ", "Saved"));
                stOk(a.T("حُفظ. حدّث الصفحة لترى التغيير.", "Saved. Reload the page to see it."));
                site();
            });
        });
    }

    // ---------- 7) listeners: accounts, listening tokens, private stations ----------
    static final String[][] PERMS = {
        {"st_add", "إضافة إذاعة", "Add stations"},
        {"st_edit", "تعديل إذاعة", "Edit stations"},
        {"st_del", "حذف إذاعة", "Delete stations"},
        {"tv_edit", "تعديل قناة", "Edit channels"},
        {"tv_del", "حذف قناة", "Delete channels"},
        {"cats", "الأقسام", "Sections"},
        {"announce", "الإعلان", "Announcement"},
        {"site", "الموقع", "The site"},
        {"backups", "النسخ الاحتياطية", "Backups"},
        {"users", "المستخدمون", "Users"},
    };
    JSONArray users = new JSONArray(), tokens = new JSONArray(), pst = new JSONArray(), userLog = new JSONArray();

    void users() {
        screen = 4;
        if (body == null) return;
        body.removeAllViews();
        statusLine(false);
        body.addView(txt(a.T("المستمعون", "Listeners"), 17, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        st(a.T("جاري التحميل...", "Loading..."));
        bg(() -> {
            final JSONObject r = call("users-list", null);
            final JSONObject r2 = call("tk-list", null);
            final String pstRaw = raw("pst-list");
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر التحميل", "Couldn't load"))); return; }
                users = listOf(body(r), "users");
                userLog = listOf(body(r), "log");
                JSONObject j2 = body(r2);
                tokens = listOf(j2, "tokens", "items", "tk", "list");
                pst = new JSONArray();
                try {
                    JSONObject pj = new JSONObject(pstRaw.trim());
                    pst = listOf(pj, "stations");
                } catch (Throwable t) {
                    try { pst = new JSONArray(pstRaw.trim()); } catch (Throwable t2) { pst = new JSONArray(); }
                }
                stOk("");
                paintUsers();
            });
        });
    }

    void paintUsers() {
        body.removeAllViews();
        ensureStatus(true);
        body.addView(txt(a.T("آخر العمليات", "Last actions"), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 6));
        if (userLog.length() == 0) body.addView(txt(a.T("لا توجد عمليات مسجلة", "Nothing recorded yet"), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 8));
        for (int i = 0; i < userLog.length() && i < 30; i++) {
            JSONObject o = userLog.optJSONObject(i);
            String line;
            if (o == null) line = userLog.optString(i, "");
            else {
                // the site records {u: user, a: action, d: detail, t: epoch millis}
                long t0 = o.optLong("t", 0);
                String at = t0 > 0 ? new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US)
                        .format(new java.util.Date(t0 < 100000000000L ? t0 * 1000 : t0)) : str(o, "at", "time", "ts", "date");
                String who = str(o, "u", "user", "name", "who", "by");
                String what = str(o, "a", "action", "what", "msg", "path", "event");
                String det = str(o, "d", "detail", "target");
                line = (at.isEmpty() ? "" : at + "  ") + (who.isEmpty() ? "" : who + " — ") + what + (det.isEmpty() ? "" : " · " + det);
            }
            if (line.trim().isEmpty()) continue;
            TextView l = txt(line, 11, MainActivity.DIM, false);
            l.setTextIsSelectable(true);
            body.addView(l, lpm(-1, -2, 0, 0, 0, 4));
        }
        body.addView(txt(a.T("الحسابات ", "Accounts ") + users.length(), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 10, 0, 6));
        TextView addU = button(a.T("\uFF0B مستخدم", "+ User"));
        addU.setOnClickListener(v -> userForm(null));
        body.addView(addU, lpm(-1, -2, 0, 0, 0, 8));
        for (int i = 0; i < users.length(); i++) {
            final JSONObject o = users.optJSONObject(i); if (o == null) continue;
            LinearLayout c = card();
            String nm = str(o, K_NAME);
            c.addView(txt(nm.isEmpty() ? str(o, K_ID) : nm, 14, MainActivity.TXT, true));
            JSONArray ps = o.optJSONArray("perms");
            StringBuilder sb = new StringBuilder();
            if (ps != null) for (int k = 0; k < ps.length(); k++) { if (sb.length() > 0) sb.append(" · "); sb.append(ps.optString(k, "")); }
            if (o.optBoolean("off", false)) sb.append(a.T("  (موقوف)", "  (off)"));
            if (sb.length() > 0) c.addView(txt(sb.toString(), 10, MainActivity.DIM, false));
            String last = str(o, "last", "at");
            if (!last.isEmpty()) c.addView(txt(a.T("آخر دخول: ", "Last seen: ") + last, 10, MainActivity.DIM, false));
            LinearLayout acts = rowRTL();
            TextView ed = small(a.T("تعديل", "Edit"), MainActivity.ORANGE);
            ed.setOnClickListener(v -> userForm(o));
            TextView del = small(a.T("حذف", "Delete"), 0xFFE05A4F);
            del.setOnClickListener(v -> {
                final String id = str(o, K_ID);
                if (badId(id)) return;
                new android.app.AlertDialog.Builder(a)
                    .setMessage(a.T("حذف المستخدم «", "Delete the user \u00ab") + nm + "\u00bb\u061f")
                    .setPositiveButton(a.T("حذف", "Delete"), (d, w) -> bg(() -> {
                        JSONObject b = new JSONObject();
                        try { b.put("id", id); } catch (Throwable ignored) {}
                        final JSONObject r = call("users-delete", b);
                        post(() -> {
                            if (code(r) != 200) { stErr(why(r, a.T("تعذر الحذف", "Couldn't delete"))); return; }
                            toast(a.T("تم الحذف", "Deleted"));
                            users();
                        });
                    }))
                    .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
            });
            acts.addView(ed, lpm(-2, -2, 0, 0, 4, 0)); acts.addView(del, lpm(-2, -2, 0, 0, 0, 0));
            c.addView(acts, lpm(-1, -2, 0, 6, 0, 0));
            body.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }

        body.addView(txt(a.T("التوكنات ", "Listening tokens ") + tokens.length(), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 10, 0, 6));
        if (tokens.length() == 0) body.addView(txt(a.T("لا توجد توكنات", "No tokens"), 12, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 6));
        for (int i = 0; i < tokens.length(); i++) {
            final JSONObject o = tokens.optJSONObject(i); if (o == null) continue;
            LinearLayout c = card();
            String nm = str(o, "name", "email", "who");
            c.addView(txt(nm.isEmpty() ? str(o, K_ID) : nm, 13, MainActivity.TXT, true));
            String tok = str(o, "token", "tk", "code");
            if (!tok.isEmpty()) c.addView(txt(tok, 11, MainActivity.DIM, false));
            TextView del = small(a.T("حذف", "Delete"), 0xFFE05A4F);
            del.setOnClickListener(v -> {
                final String id = str(o, K_ID);
                if (badId(id)) return;
                bg(() -> {
                    JSONObject b = new JSONObject();
                    try { b.put("id", id); } catch (Throwable ignored) {}
                    final JSONObject r = call("tk-delete", b);
                    post(() -> {
                        if (code(r) != 200) { stErr(why(r, a.T("تعذر الحذف", "Couldn't delete"))); return; }
                        toast(a.T("تم الحذف", "Deleted"));
                        users();
                    });
                });
            });
            c.addView(del, lpm(-2, -2, 0, 6, 0, 0));
            body.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }

        body.addView(txt(a.T("المحطات الخاصة ", "Private stations ") + pst.length(), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 10, 0, 6));
        TextView addP = button(a.T("\uFF0B محطة خاصة", "+ Private station"));
        addP.setOnClickListener(v -> pstForm(null));
        body.addView(addP, lpm(-1, -2, 0, 0, 0, 8));
        for (int i = 0; i < pst.length(); i++) {
            final JSONObject o = pst.optJSONObject(i); if (o == null) continue;
            final int idx = i;
            LinearLayout c = card();
            String nm = str(o, K_NAME);
            boolean en = !o.has("enabled") || o.optBoolean("enabled", true);
            c.addView(txt(nm + (en ? "" : a.T("  (مخفية)", "  (hidden)")), 13, MainActivity.TXT, true));
            c.addView(txt(str(o, K_URL), 10, MainActivity.DIM, false));
            LinearLayout acts = rowRTL();
            TextView up = small("\u25B2", MainActivity.DIM); up.setOnClickListener(v -> movePst(pst, idx, -1));
            TextView dn = small("\u25BC", MainActivity.DIM); dn.setOnClickListener(v -> movePst(pst, idx, 1));
            TextView ed = small(a.T("تعديل", "Edit"), MainActivity.ORANGE); ed.setOnClickListener(v -> pstForm(o));
            TextView del = small(a.T("حذف", "Delete"), 0xFFE05A4F);
            del.setOnClickListener(v -> {
                final String id = str(o, K_ID);
                if (badId(id)) return;
                new android.app.AlertDialog.Builder(a)
                    .setMessage(a.T("حذف المحطة «", "Delete the station \u00ab") + nm + "\u00bb\u061f")
                    .setPositiveButton(a.T("حذف", "Delete"), (d, w) -> bg(() -> {
                        JSONObject b = new JSONObject();
                        try { b.put("id", id); } catch (Throwable ignored) {}
                        final JSONObject r = call("pst-delete", b);
                        post(() -> {
                            if (code(r) != 200) { stErr(why(r, a.T("تعذر الحذف", "Couldn't delete"))); return; }
                            toast(a.T("تم الحذف", "Deleted"));
                            users();
                        });
                    }))
                    .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
            });
            acts.addView(up, lpm(-2, -2, 0, 0, 3, 0)); acts.addView(dn, lpm(-2, -2, 0, 0, 3, 0));
            acts.addView(ed, lpm(-2, -2, 0, 0, 3, 0)); acts.addView(del, lpm(-2, -2, 0, 0, 0, 0));
            c.addView(acts, lpm(-1, -2, 0, 6, 0, 0));
            body.addView(c, lpm(-1, -2, 0, 0, 0, 6));
        }
    }

    void movePst(JSONArray items, int from, int to) {
        if (to < 0 || to >= items.length()) return;
        JSONArray ids = new JSONArray();
        for (int i = 0; i < items.length(); i++) { String id = str(items.optJSONObject(i), K_ID); if (badId(id)) return; ids.put(id); }
        try { Object a1 = ids.get(from), b1 = ids.get(to); ids.put(from, b1); ids.put(to, a1); } catch (Throwable ignored) {}
        bg(() -> {
            JSONObject b = new JSONObject();
            try { b.put("ids", ids); } catch (Throwable ignored) {}
            final JSONObject r = call("pst-order", b);
            post(() -> { if (code(r) == 200) users(); else stErr(why(r, a.T("تعذر الترتيب", "Couldn't reorder"))); });
        });
    }

    void userForm(final JSONObject edit) {
        body.removeAllViews();
        ensureStatus(true);
        body.addView(txt(edit == null ? a.T("إضافة مستخدم", "Add a user") : a.T("تعديل مستخدم", "Edit the user"), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        final EditText nm = field(a.T("الاسم", "Name")); nm.setText(str(edit, K_NAME));
        final EditText pw = field(edit == null ? a.T("كلمة السر", "Password") : a.T("كلمة سر جديدة (اتركها فارغة للإبقاء)", "New password (leave empty to keep it)"));
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(nm, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(pw, lpm(-1, -2, 0, 4, 0, 8));
        body.addView(txt(a.T("الصلاحيات", "Permissions"), 12, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 4));
        final java.util.Set<String> have = new java.util.HashSet<>();
        JSONArray ps = edit == null ? null : edit.optJSONArray("perms");
        if (ps != null) for (int i = 0; i < ps.length(); i++) have.add(ps.optString(i, ""));
        final LinearLayout grid = new LinearLayout(a); grid.setOrientation(LinearLayout.VERTICAL);
        for (final String[] pr : PERMS) {
            final boolean on0 = have.contains(pr[0]);
            final TextView t = switchLine(a.T(pr[1], pr[2]), on0, null);
            t.setOnClickListener(v -> {
                boolean now = !have.contains(pr[0]);
                if (now) have.add(pr[0]); else have.remove(pr[0]);
                t.setText((now ? "\u2713  " : "\u25CB  ") + a.T(pr[1], pr[2]));
                a.box(t, now ? MainActivity.ORANGE : MainActivity.CARD, now ? MainActivity.ORANGE : MainActivity.LINE, 13);
            });
            grid.addView(t, lpm(-1, -2, 0, 0, 0, 4));
        }
        body.addView(grid, lpm(-1, -2, 0, 0, 0, 6));
        final boolean[] off = {edit != null && edit.optBoolean("off", false)};
        final TextView offT = switchLine(a.T("إيقاف هذا الحساب", "Turn this account off"), off[0], null);
        offT.setOnClickListener(v -> {
            off[0] = !off[0];
            offT.setText((off[0] ? "\u2713  " : "\u25CB  ") + a.T("إيقاف هذا الحساب", "Turn this account off"));
            a.box(offT, off[0] ? MainActivity.ORANGE : MainActivity.CARD, off[0] ? MainActivity.ORANGE : MainActivity.LINE, 13);
        });
        body.addView(offT, lpm(-1, -2, 0, 0, 0, 10));
        TextView save = button(a.T("حفظ", "Save"));
        save.setOnClickListener(v -> {
            final String name = nm.getText().toString().trim(), pass = pw.getText().toString();
            if (name.isEmpty()) { stErr(a.T("اكتب الاسم", "Enter the name")); return; }
            if (edit == null && pass.isEmpty()) { stErr(a.T("اكتب كلمة السر", "Enter the password")); return; }
            if (edit != null && badId(str(edit, K_ID))) return;
            st(a.T("جاري الحفظ...", "Saving..."));
            bg(() -> {
                JSONObject b = new JSONObject();
                try {
                    b.put("name", name).put("off", off[0]);
                    if (!pass.isEmpty()) b.put("password", pass);
                    JSONArray arr = new JSONArray();
                    for (String p1 : have) arr.put(p1);
                    b.put("perms", arr);
                    if (edit != null) b.put("id", str(edit, K_ID));
                } catch (Throwable ignored) {}
                final JSONObject r = call("users-save", b);
                post(() -> {
                    if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                    toast(a.T("تم الحفظ", "Saved"));
                    users();
                });
            });
        });
        body.addView(save, lpm(-1, -2, 0, 0, 0, 6));
        TextView back = small(a.T("رجوع", "Back"), MainActivity.DIM);
        back.setOnClickListener(v -> users());
        body.addView(back, lpm(-2, -2, 0, 0, 0, 4));
    }

    void pstForm(final JSONObject edit) {
        body.removeAllViews();
        ensureStatus(true);
        body.addView(txt(edit == null ? a.T("إضافة محطة خاصة", "Add a private station") : a.T("تعديل محطة خاصة", "Edit the private station"), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        final EditText nm = field(a.T("الاسم", "Name")); nm.setText(str(edit, K_NAME));
        final EditText ur = field("https://..."); ur.setText(str(edit, K_URL)); ur.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        body.addView(nm, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(ur, lpm(-1, -2, 0, 4, 0, 8));
        final boolean[] en = {edit == null || !edit.has("enabled") || edit.optBoolean("enabled", true)};
        final TextView enT = switchLine(a.T("ظاهرة للمستمع", "Visible to the listener"), en[0], null);
        enT.setOnClickListener(v -> {
            en[0] = !en[0];
            enT.setText((en[0] ? "\u2713  " : "\u25CB  ") + a.T("ظاهرة للمستمع", "Visible to the listener"));
            a.box(enT, en[0] ? MainActivity.ORANGE : MainActivity.CARD, en[0] ? MainActivity.ORANGE : MainActivity.LINE, 13);
        });
        body.addView(enT, lpm(-1, -2, 0, 0, 0, 10));
        TextView save = button(a.T("حفظ", "Save"));
        save.setOnClickListener(v -> {
            final String name = nm.getText().toString().trim(), url = ur.getText().toString().trim();
            if (name.isEmpty()) { stErr(a.T("اكتب الاسم", "Enter the name")); return; }
            if (!url.matches("(?i)^https?://.*")) { stErr(a.T("الرابط يجب أن يبدأ بـ http", "The link must start with http")); return; }
            if (edit != null && badId(str(edit, K_ID))) return;
            st(a.T("جاري الحفظ...", "Saving..."));
            bg(() -> {
                JSONObject b = new JSONObject();
                try {
                    b.put("name", name).put("url", url).put("enabled", en[0]).put("sort", edit == null ? pst.length() + 1 : edit.optInt("sort", 0));
                    if (edit != null) b.put("id", str(edit, K_ID));
                } catch (Throwable ignored) {}
                final JSONObject r = call("pst-save", b);
                post(() -> {
                    if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                    toast(a.T("تم الحفظ", "Saved"));
                    users();
                });
            });
        });
        body.addView(save, lpm(-1, -2, 0, 0, 0, 6));
        TextView back = small(a.T("رجوع", "Back"), MainActivity.DIM);
        back.setOnClickListener(v -> users());
        body.addView(back, lpm(-2, -2, 0, 0, 0, 4));
    }

    // ---------- 6) maintenance ----------
    /**
     * Everything that protects the site's data: the server's own backups, a file export, an import that is
     * checked before it writes, a link check that runs in batches of eight, the password, and signing every
     * device out. Nothing here writes without a confirmation.
     */
    void maintenance() {
        screen = 6;
        if (body == null) return;
        body.removeAllViews();
        statusLine(false);
        body.addView(txt(a.T("الصيانة", "Maintenance"), 17, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));

        LinearLayout b1 = card();
        b1.addView(txt(a.T("النسخ الاحتياطية على الخادم", "Backups on the server"), 14, MainActivity.TXT, true));
        b1.addView(txt(a.T("استرجاع نسخة يعيد القائمة كما كانت في تاريخها.", "Restoring puts the list back as it was on that date."), 11, MainActivity.DIM, false));
        LinearLayout r1 = rowRTL();
        TextView bs = small(a.T("نسخ الإذاعات", "Station backups"), MainActivity.ORANGE);
        bs.setOnClickListener(v -> backupList(false));
        TextView bt = small(a.T("نسخ القنوات", "Channel backups"), MainActivity.ORANGE);
        bt.setOnClickListener(v -> backupList(true));
        r1.addView(bs, lpm(-2, -2, 0, 0, 6, 0)); r1.addView(bt, lpm(-2, -2, 0, 0, 0, 0));
        b1.addView(r1, lpm(-1, -2, 0, 6, 0, 0));
        body.addView(b1, lpm(-1, -2, 0, 0, 0, 6));

        LinearLayout b2 = card();
        b2.addView(txt(a.T("ملف نسخة", "A backup file"), 14, MainActivity.TXT, true));
        b2.addView(txt(a.T("تصدير الإذاعات إلى ملف في التنزيلات، أو استيرادها من ملف بعد فحصه.", "Export the stations to a file in Downloads, or import them from one after a check."), 11, MainActivity.DIM, false));
        LinearLayout r2 = rowRTL();
        TextView ex = small(a.T("تصدير", "Export"), MainActivity.ORANGE);
        ex.setOnClickListener(v -> exportStations());
        TextView im = small(a.T("استيراد", "Import"), MainActivity.ORANGE);
        im.setOnClickListener(v -> importDialog());
        r2.addView(ex, lpm(-2, -2, 0, 0, 6, 0)); r2.addView(im, lpm(-2, -2, 0, 0, 0, 0));
        b2.addView(r2, lpm(-1, -2, 0, 6, 0, 0));
        body.addView(b2, lpm(-1, -2, 0, 0, 0, 6));

        LinearLayout b3 = card();
        b3.addView(txt(a.T("فحص الروابط", "Link check"), 14, MainActivity.TXT, true));
        b3.addView(txt(a.T("يفحص كل إذاعة في دفعات من 8 ويحفظ النتيجة.", "Checks every station in batches of 8 and saves the result."), 11, MainActivity.DIM, false));
        TextView ck = small(a.T("ابدأ الفحص", "Start the check"), MainActivity.ORANGE);
        ck.setOnClickListener(v -> checkAll());
        b3.addView(ck, lpm(-2, -2, 0, 6, 0, 0));
        body.addView(b3, lpm(-1, -2, 0, 0, 0, 6));

        LinearLayout b4 = card();
        b4.addView(txt(a.T("الحساب", "The account"), 14, MainActivity.TXT, true));
        LinearLayout r4 = rowRTL();
        TextView pw = small(a.T("تغيير كلمة السر", "Change the password"), MainActivity.ORANGE);
        pw.setOnClickListener(v -> passwordForm());
        TextView lo = small(a.T("خروج من كل الأجهزة", "Sign out everywhere"), 0xFFE05A4F);
        lo.setOnClickListener(v -> confirmLogoutAll());
        r4.addView(pw, lpm(-2, -2, 0, 0, 6, 0)); r4.addView(lo, lpm(-2, -2, 0, 0, 0, 0));
        b4.addView(r4, lpm(-1, -2, 0, 6, 0, 0));
        body.addView(b4, lpm(-1, -2, 0, 0, 0, 6));
        st("");
    }

    /** A GET whose body may be a JSON array (the backup lists are arrays, not objects). */
    String raw(String path) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API + path).openConnection();
            c.setConnectTimeout(12000); c.setReadTimeout(25000); c.setUseCaches(false);
            c.setRequestProperty("x-admin", "1");
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
            if (!cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
            lastStatus = c.getResponseCode();
            java.io.InputStream in = lastStatus >= 400 ? c.getErrorStream() : c.getInputStream();
            return in == null ? "" : readAll(in);
        } catch (Throwable t) { lastStatus = 0; return ""; }
        finally { if (c != null) c.disconnect(); }
    }

    void backupList(final boolean channels) {
        body.removeAllViews();
        statusLine(false);
        body.addView(txt(channels ? a.T("نسخ القنوات", "Channel backups") : a.T("نسخ الإذاعات", "Station backups"), 16, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 8));
        st(a.T("جاري التحميل...", "Loading..."));
        bg(() -> {
            final String bodyText = raw(channels ? "tv-backup" : "backup");
            final int stt = lastStatus;
            post(() -> {
                if (stt != 200) { stErr(a.T("تعذر التحميل (", "Couldn't load (") + stt + ")"); return; }
                JSONArray arr;
                try { arr = new JSONArray(bodyText.trim()); } catch (Throwable t) { arr = new JSONArray(); }
                stOk("");
                if (arr.length() == 0) body.addView(txt(a.T("لا توجد نسخ محفوظة", "No backups saved"), 12, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 6));
                for (int i = 0; i < arr.length(); i++) {
                    final JSONObject o = arr.optJSONObject(i); if (o == null) continue;
                    final String k = str(o, "k", "key");
                    final String at = str(o, "at", "time", "date");
                    LinearLayout c = card();
                    c.addView(txt(at.isEmpty() ? k : at, 13, MainActivity.TXT, true));
                    if (!k.isEmpty() && !k.equals(at)) c.addView(txt(k, 10, MainActivity.DIM, false));
                    TextView rs = small(a.T("استرجاع", "Restore"), MainActivity.ORANGE);
                    rs.setOnClickListener(v -> confirmRestore(channels, k, at));
                    c.addView(rs, lpm(-2, -2, 0, 6, 0, 0));
                    body.addView(c, lpm(-1, -2, 0, 0, 0, 6));
                }
                TextView back = small(a.T("رجوع", "Back"), MainActivity.DIM);
                back.setOnClickListener(v -> maintenance());
                body.addView(back, lpm(-2, -2, 0, 6, 0, 4));
            });
        });
    }

    void confirmRestore(final boolean channels, final String k, final String at) {
        if (badId(k)) return;
        new android.app.AlertDialog.Builder(a)
            .setMessage(a.T("استرجاع نسخة ", "Restore the backup ") + (at.isEmpty() ? k : at) + a.T("؟ تُستبدل القائمة الحالية كاملة.", "? The current list is replaced."))
            .setPositiveButton(a.T("استرجاع", "Restore"), (d, w) -> bg(() -> {
                JSONObject b = new JSONObject();
                try { b.put("k", k); } catch (Throwable ignored) {}
                final JSONObject r = call(channels ? "tv-restore-backup" : "restore-backup", b);
                post(() -> {
                    if (code(r) != 200) { stErr(why(r, a.T("تعذر الاسترجاع", "Couldn't restore"))); return; }
                    toast(a.T("تم الاسترجاع", "Restored"));
                    maintenance();
                });
            }))
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
    }

    void exportStations() {
        st(a.T("جاري التصدير...", "Exporting..."));
        bg(() -> {
            final String bodyText = raw("export");
            final int stt = lastStatus;
            post(() -> {
                if (stt != 200 || bodyText.trim().isEmpty()) { stErr(a.T("تعذر التصدير (", "Export failed (") + stt + ")"); return; }
                saveToDownloads("yaman-fm-stations-" + new java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(new java.util.Date()) + ".json", bodyText);
            });
        });
    }

    /** Writes a text file where the phone's Downloads folder shows it (MediaStore on Android 10+). */
    void saveToDownloads(final String name, final String text) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                android.content.ContentValues v = new android.content.ContentValues();
                v.put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/json");
                android.net.Uri u = a.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u == null) { stErr(a.T("تعذر حفظ الملف", "Couldn't save the file")); return; }
                java.io.OutputStream o = a.getContentResolver().openOutputStream(u);
                o.write(text.getBytes("UTF-8")); o.close();
                stOk(a.T("حُفظ في التنزيلات: ", "Saved to Downloads: ") + name);
            } else {
                java.io.File dir = a.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS);
                if (dir == null) dir = a.getFilesDir();
                java.io.File f = new java.io.File(dir, name);
                java.io.FileOutputStream o = new java.io.FileOutputStream(f);
                o.write(text.getBytes("UTF-8")); o.close();
                stOk(a.T("حُفظ: ", "Saved: ") + f.getAbsolutePath());
            }
            toast(a.T("تم الحفظ", "Saved"));
        } catch (Throwable t) { stErr(a.T("تعذر الحفظ: ", "Couldn't save: ") + t.getMessage()); }
    }

    void importDialog() {
        final EditText e = field(a.T("الصق محتوى ملف النسخة (JSON)", "Paste the backup file content (JSON)"));
        e.setMinLines(6);
        e.setTextSize(11);
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(4), dp(4), dp(4), dp(2));
        box.addView(txt(a.T("يُفحص الملف أولاً بلا كتابة، ثم تؤكّد الإضافة.", "The file is checked first with no writes, then you confirm."), 11, MainActivity.DIM, false));
        box.addView(e, lpm(-1, -2, 0, 6, 0, 6));
        final android.app.AlertDialog[] h = new android.app.AlertDialog[1];
        TextView dry = button(a.T("فحص الملف", "Check the file"));
        dry.setOnClickListener(v -> { String t = e.getText().toString(); h[0].dismiss(); doImport(t, true); });
        box.addView(dry, lpm(-1, -2, 0, 0, 0, 4));
        h[0] = new android.app.AlertDialog.Builder(a).setTitle(a.T("استيراد إذاعات", "Import stations")).setView(box)
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).create();
        h[0].show();
    }

    void doImport(final String text, final boolean dry) {
        if (text == null || text.trim().isEmpty()) { stErr(a.T("الصق محتوى الملف أولاً", "Paste the file content first")); return; }
        st(a.T("جاري الفحص...", "Checking..."));
        bg(() -> {
            JSONArray items;
            try { items = new JSONArray(text.trim()); } catch (Throwable t) { post(() -> stErr(a.T("المحتوى ليس قائمة JSON صالحة", "That is not a valid JSON list"))); return; }
            JSONObject b = new JSONObject();
            try { b.put("items", items).put("dry", dry).put("merge", true); } catch (Throwable ignored) {}
            final JSONObject r = call("import", b);
            post(() -> {
                if (code(r) != 200) { stErr(why(r, a.T("تعذر الاستيراد", "Couldn't import"))); return; }
                JSONObject j = body(r);
                final int valid = j.optInt("valid", 0), total = j.optInt("total", 0), added = j.optInt("added", 0);
                if (dry) {
                    stOk(a.T("سيُضاف ", "Will add ") + valid + a.T(" من ", " of ") + total);
                    TextView go = button(a.T("تأكيد الاستيراد", "Confirm the import"));
                    go.setOnClickListener(v -> { if (body != null) body.removeView(go); doImport(text, false); });
                    if (body != null) body.addView(go, lpm(-1, -2, 0, 6, 0, 4));
                } else {
                    toast(a.T("تم الاستيراد", "Imported"));
                    stOk(a.T("أُضيف ", "Added ") + added);
                    load();
                }
            });
        });
    }

    /** Batches of eight, as the site's own panel does; the result is saved with checksave at the end. */
    void checkAll() {
        final JSONArray items = listOf(S);
        final java.util.List<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < items.length(); i++) { String id = str(items.optJSONObject(i), K_ID); if (!id.isEmpty()) ids.add(id); }
        if (ids.isEmpty()) { stErr(a.T("لا توجد إذاعات لفحصها", "There is nothing to check")); return; }
        st(a.T("جاري الفحص...", "Checking..."));
        bg(() -> {
            JSONArray rows = new JSONArray();
            int bad = 0;
            for (int i = 0; i < ids.size(); i += 8) {
                JSONArray batch = new JSONArray();
                for (int k = i; k < Math.min(i + 8, ids.size()); k++) batch.put(ids.get(k));
                JSONObject b = new JSONObject();
                try { b.put("ids", batch); } catch (Throwable ignored) {}
                final JSONObject r = call("checkbatch", b);
                final int done = Math.min(i + 8, ids.size());
                post(() -> st(a.T("فحص الروابط: ", "Checking links: ") + done + "/" + ids.size()));
                JSONObject res = body(r).optJSONObject("res");
                if (res == null) continue;
                java.util.Iterator<String> it = res.keys();
                while (it.hasNext()) {
                    String id = it.next();
                    JSONObject o = res.optJSONObject(id);
                    if (o == null) continue;
                    boolean ok = o.optBoolean("ok", false);
                    if (!ok) bad++;
                    try { rows.put(new JSONObject().put("id", id).put("ok", ok).put("status", o.optInt("status", 0))); } catch (Throwable ignored) {}
                }
            }
            if (rows.length() > 0) {
                JSONObject b2 = new JSONObject();
                try { b2.put("rows", rows); } catch (Throwable ignored) {}
                call("checksave", b2);
            }
            final int fbad = bad;
            post(() -> stOk(a.T("انتهى الفحص. روابط متعطلة: ", "Check finished. Dead links: ") + fbad + a.T(" من ", " of ") + ids.size()));
        });
    }

    void passwordForm() {
        final EditText oldP = field(a.T("كلمة السر الحالية", "Current password"));
        final EditText newP = field(a.T("كلمة السر الجديدة", "New password"));
        oldP.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        newP.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(4), dp(4), dp(4), dp(2));
        box.addView(oldP, lpm(-1, -2, 0, 4, 0, 4));
        box.addView(newP, lpm(-1, -2, 0, 4, 0, 4));
        box.addView(txt(a.T("بعد التغيير تخرج كل الأجهزة وتحتاج الدخول من جديد.", "After the change every device signs out and has to sign in again."), 11, MainActivity.DIM, false));
        final android.app.AlertDialog[] h = new android.app.AlertDialog[1];
        TextView go = button(a.T("تغيير", "Change"));
        go.setOnClickListener(v -> {
            final String o1 = oldP.getText().toString(), n1 = newP.getText().toString();
            if (o1.isEmpty() || n1.isEmpty()) { toast(a.T("املأ الحقلين", "Fill both fields")); return; }
            h[0].dismiss();
            st(a.T("جاري التغيير...", "Changing..."));
            bg(() -> {
                JSONObject b = new JSONObject();
                try { b.put("old", o1).put("new", n1); } catch (Throwable ignored) {}
                final JSONObject r = call("password", b);
                post(() -> {
                    if (code(r) != 200) { stErr(why(r, a.T("تعذر التغيير", "Couldn't change it"))); return; }
                    toast(a.T("تم التغيير، ادخل بكلمة السر الجديدة", "Changed, sign in with the new password"));
                    forget();
                    login();
                });
            });
        });
        box.addView(go, lpm(-1, -2, 0, 6, 0, 4));
        h[0] = new android.app.AlertDialog.Builder(a).setTitle(a.T("تغيير كلمة السر", "Change the password")).setView(box)
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).create();
        h[0].show();
    }

    void confirmLogoutAll() {
        new android.app.AlertDialog.Builder(a)
            .setMessage(a.T("خروج من كل الأجهزة؟ تحتاج الدخول من جديد على كل جهاز.", "Sign out everywhere? Every device will have to sign in again."))
            .setPositiveButton(a.T("خروج", "Sign out"), (d, w) -> bg(() -> {
                call("logout-all", new JSONObject());
                post(() -> { forget(); login(); });
            }))
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
    }

    // ---------- 5) announcement ----------
    void announce() {
        screen = 3;
        if (body == null) return;
        body.removeAllViews();
        statusLine(true);
        body.addView(txt(a.T("الإعلان", "Announcement"), 17, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 4));
        body.addView(txt(a.T("رسالة قصيرة تظهر للمستمعين في التطبيق.", "A short message shown to listeners in the app."), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 8));
        JSONObject ann = S.optJSONObject("announce");
        if (ann == null) ann = S.optJSONObject("ann");
        if (ann == null) ann = new JSONObject();
        if (ann.length() == 0) body.addView(txt(a.T("لا يوجد إعلان محفوظ بعد", "No announcement is saved yet"), 11, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 8));
        final boolean[] on = {flag(ann, "on", "enabled")};
        final TextView sw = switchLine(a.T("تشغيل الإعلان", "Turn the announcement on"), on[0], null);
        sw.setOnClickListener(v -> { on[0] = !on[0]; sw.setText((on[0] ? "\u2713  " : "\u25cb  ") + a.T("تشغيل الإعلان", "Turn the announcement on")); a.box(sw, on[0] ? MainActivity.ORANGE : MainActivity.CARD, on[0] ? MainActivity.ORANGE : MainActivity.LINE, 13); });
        body.addView(sw, lpm(-1, -2, 0, 0, 0, 8));
        final EditText ar = field(a.T("النص العربي", "Arabic text")); ar.setText(str(ann, K_TEXT));
        final EditText en = field(a.T("النص الإنجليزي", "English text")); en.setText(str(ann, K_TEXTEN));
        body.addView(ar, lpm(-1, -2, 0, 4, 0, 4));
        body.addView(en, lpm(-1, -2, 0, 4, 0, 8));
        TextView save = button(a.T("حفظ الإعلان", "Save the announcement"));
        save.setOnClickListener(v -> {
            bg(() -> {
                JSONObject b = new JSONObject();
                try { b.put("on", on[0]).put("text", ar.getText().toString()).put("textEn", en.getText().toString()); } catch (Throwable ignored) {}
                final JSONObject r = call("announce-save", b);
                post(() -> {
                    if (code(r) != 200) { stErr(why(r, a.T("تعذر الحفظ", "Couldn't save"))); return; }
                    toast(a.T("تم الحفظ", "Saved"));
                    stOk(a.T("تم الحفظ", "Saved"));
                });
            });
        });
        body.addView(save, lpm(-1, -2, 0, 0, 0, 4));
        st("");
    }

    /**
     * No write goes out with an empty id. An empty id on the site means "no such row", and a reorder list
     * of blanks would rebuild the list as empty, so every order, delete and save asks this first.
     */
    boolean badId(String id) {
        if (id != null && !id.trim().isEmpty()) return false;
        stErr(a.T("هذا الصف بلا معرّف — أعد تحميل الشاشة ثم حاول", "This row has no id — reload the screen and try again"));
        return true;
    }

    /** Owner, or the account holds this permission. */
    boolean can(String perm) {
        if (me.optBoolean("owner", false)) return true;
        JSONArray ps = me.optJSONArray("perms");
        if (ps == null) return true;                 // unknown yet: do not hide anything
        for (int i = 0; i < ps.length(); i++) if (perm.equals(ps.optString(i, ""))) return true;
        return false;
    }
    boolean canAny(String a1, String a2) { return can(a1) || can(a2); }

    /** Sign out of the site panel; used by the admin screen's own sign-out line. */
    void signOut() {
        bg(() -> {
            call("logout", new JSONObject());
            post(() -> { forget(); login(); });
        });
    }
}
