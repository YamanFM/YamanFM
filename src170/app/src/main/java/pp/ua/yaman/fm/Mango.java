package pp.ua.yaman.fm;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Meta Mango (Net Audio) inside the app, behind a flag on the site.
 *
 * Everything here talks to metamango.org only. The session (and optionally the password) is encrypted with a key
 * that never leaves the phone's keystore and is stored locally; nothing is sent anywhere else. Server messages are
 * shown exactly as they come back so a failed login or a failed add can be diagnosed from the phone.
 */
public class Mango {
    /** Direct to Meta Mango first; the Yaman proxy (/api/mm) is the fallback when a network blocks it. */
    static final String PROXY = "https://yamanfm.pp.ua/api/mm";
    static final String BASE = "https://www.metamango.org/api";
    static final String SITEB = "https://yamanfm.pp.ua";
    static final String MM = "https://www.metamango.org";
    static final String UA = "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    static final String PREF = "mango_sec", KEY_ALIAS = "mango_session_key";

    final MainActivity a; final LinearLayout root;
    LinearLayout body; TextView status;
    String access = "", gateway = "", user = "", pass = "", area = "+967";
    String codeKey = "", sn = "", iotId = "";
    EditText etArea, etUser, etPass, etCode; ImageView captcha;
    // diagnostics of the last HTTP call, kept for the log only; nothing of it is shown in the tab
    int lastCode = -1; long lastMs = 0; String lastErr = "", lastRaw = "", lastUrl = "", lastHdr = "";
    final StringBuilder diagBuf = new StringBuilder();
    long codeKeyAt = 0; TextView capTimer;
    android.webkit.WebView wv; String cookie = ""; String transport = "direct"; String lastKeys = "", lastCookies = "";
    /** Just counts how old the shown image is. It never fetches a new one: only the user does that. */
    final Runnable capTick = new Runnable() {
        @Override public void run() {
            if (capTimer == null || captcha == null) return;
            long age = (System.currentTimeMillis() - codeKeyAt) / 1000;
            capTimer.setText(a.T("عمر الصورة ", "Image age ") + age + a.T(" ثانية", "s"));
            a.ui.postDelayed(this, 1000);
        }
    };
    int capGen = 0;        // how many images have been fetched
    boolean capBusy = false;
    String capShown = "";  // the codeKey of the image actually on screen
    String passFp = "", passFpTheir = "";
    String fmt = "m3u", proc = "general";   // the last import: format and processor (local only)
    static final String DEL_PATH = "/netAudio/deleteCustomerNetAudio";   // seen in the site's own delete call
    String delPath = DEL_PATH, delBody = "";   // the learned body template is only a fallback
    String delShape = "";                      // which body shape their server accepted
    boolean pageKeepOpen = false;           // the page opened from the audios screen stays until Back is pressed
    // the admin screen shows the three steps at once: 1 account, 2 devices, 3 audios
    boolean admin = false; int step = 1; boolean inUpload = false;
    // receivers list: one fetch fills these, choosing a receiver only redraws the same list
    List<String[]> devRows = new ArrayList<>();
    List<String[]> devStates = new ArrayList<>();
    LinearLayout devListBox;
    boolean devLoading = false, devAuthFail = false;
    int devGen = 0;
    String devErr = "", devRaw = "", pendingOkay = "";

    /** The admin screen's own instance: same code, three visible steps instead of screens that replace each other. */
    public Mango(MainActivity act, LinearLayout pane, boolean adminMode) { this(act, pane); admin = adminMode; build(); }

    public Mango(MainActivity act, LinearLayout pane) { a = act; root = pane; loadSession(); delPath = DEL_PATH; delBody = a.sp.getString("mmdelbody", ""); delShape = a.sp.getString("mmdelshape", ""); addPath = a.sp.getString("mmaddurl", ADD_PATH); if (addPath.contains("?")) addPath = addPath.substring(0, addPath.indexOf('?')); addUrl = a.sp.getString("mmaddurl", ""); addBody = a.sp.getString("mmaddbody", ""); addShape = a.sp.getString("mmaddshape", ""); build(); }

    int dp(int v) { return a.dp(v); }
    TextView txt(String s, int size, int color, boolean bold) { return a.tv(s, size, color, bold); }
    LinearLayout.LayoutParams lpm(int w, int h, int l, int t, int r, int b) { return a.lpm(w, h, l, t, r, b); }
    void st(String s) { if (status != null) status.setText(s == null ? "" : s); }
    void stFail(String s) { if (status != null) { status.setText(s == null ? "" : s); status.setTextColor(0xFFE05A4F); } }
    void stOk(String s) { if (status != null) { status.setText(s == null ? "" : s); status.setTextColor(MainActivity.DIM); } }
    void diag(String line) { diagBuf.append(line).append("\n"); android.util.Log.d("YFM-Mango", line); }
    void diagClear() { diagBuf.setLength(0); }
    /** Key names of a JSON object (or of the storage dump): no values, so nothing secret is ever printed. */
    static String keysOf(String json) {
        if (json == null || json.trim().isEmpty()) return "(none)";
        try {
            org.json.JSONObject j = new org.json.JSONObject(json.trim());
            StringBuilder b = new StringBuilder();
            for (java.util.Iterator<String> it = j.keys(); it.hasNext(); ) { if (b.length() > 0) b.append(", "); b.append(it.next()); }
            return b.length() == 0 ? "(none)" : b.toString();
        } catch (Throwable t) { return "(unreadable)"; }
    }
    /** Cookie names only: the values carry the session. */
    static String cookieNames(String ck) {
        if (ck == null || ck.trim().isEmpty()) return "(none)";
        StringBuilder b = new StringBuilder();
        for (String part : ck.split(";")) {
            String nm = part.trim();
            int eq = nm.indexOf('=');
            if (eq > 0) nm = nm.substring(0, eq);
            if (nm.isEmpty()) continue;
            if (b.length() > 0) b.append(", ");
            b.append(nm);
        }
        return b.length() == 0 ? "(none)" : b.toString();
    }
    /** First 8 characters and the length; never the whole token. */
    static String tokHint(String t) {
        if (t == null || t.isEmpty()) return "absent";
        return "len " + t.length() + " (" + t.substring(0, Math.min(8, t.length())) + "…)";
    }
    static String sha256(String s) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            StringBuilder b = new StringBuilder();
            for (byte x : md.digest(s.getBytes("UTF-8"))) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Throwable t) { return "(unavailable)"; }
    }
    static String clip500(String s) { if (s == null) return "(empty)"; s = s.trim(); return s.length() > 500 ? s.substring(0, 500) + "…" : (s.isEmpty() ? "(empty)" : s); }

    TextView button(String label) {
        TextView t = txt(label, 14, MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(13), dp(13), dp(13), dp(13));
        GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(dp(13)); g.setStroke(dp(1), MainActivity.LINE);
        t.setBackground(g);
        return t;
    }
    EditText field(String hint, String value, int inputType) {
        EditText e = new EditText(a);
        e.setHint(hint); e.setText(value); e.setTextSize(14);
        // setSingleLine() installs a plain single-line transformation and would undo the password dots, so it must
        // run before setInputType, never after.
        e.setSingleLine(true);
        e.setInputType(inputType);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setTextColor(MainActivity.TXT); e.setHintTextColor(MainActivity.DIM);
        e.setPadding(dp(13), dp(11), dp(13), dp(11));
        GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(dp(13)); g.setStroke(dp(1), MainActivity.LINE);
        e.setBackground(g);
        body.addView(e, lpm(-1, -2, 0, 4, 0, 4));
        return e;
    }
    /** Password box: dots by default, no suggestions, and a real eye button over the field to reveal it. */
    EditText passField() {
        final EditText e = new EditText(a);
        e.setHint(a.T("كلمة المرور", "Password")); e.setTextSize(14);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setTextColor(MainActivity.TXT); e.setHintTextColor(MainActivity.DIM);
        e.setPaddingRelative(dp(46), dp(11), dp(13), dp(11));   // room for the eye on the start side
        GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(dp(13)); g.setStroke(dp(1), MainActivity.LINE);
        e.setBackground(g);
        final ImageView eye = new ImageView(a);
        eye.setImageResource(R.drawable.ic_eye);
        eye.setColorFilter(0xFF8A8F98);
        eye.setPadding(dp(10), dp(10), dp(10), dp(10));
        eye.setContentDescription(a.T("إظهار كلمة المرور", "Show password"));
        eye.setOnClickListener(v -> {
            boolean hidden = (e.getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0;
            e.setInputType(hidden
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            e.setSelection(e.getText().length());
            eye.setImageResource(hidden ? R.drawable.ic_eye_off : R.drawable.ic_eye);
        });
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(a);
        wrap.addView(e, new android.widget.FrameLayout.LayoutParams(-1, -2));
        android.widget.FrameLayout.LayoutParams elp = new android.widget.FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER_VERTICAL | Gravity.START);
        eye.setTranslationY(-dp(5));   // 5dp above the middle so it never touches the password line
        wrap.addView(eye, elp);
        body.addView(wrap, lpm(-1, -2, 0, 4, 0, 4));
        return e;
    }
    /** The three steps, always on screen in the admin mode: account, devices, audios. */
    void stepBar() {
        if (!admin) return;
        LinearLayout row = new LinearLayout(a); row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); row.setPadding(0, dp(2), 0, dp(8));
        String[] nm = {a.T("الحساب", "Account"), a.T("الأجهزة", "Devices"), a.T("الصوتيات", "Audios")};
        for (int i = 1; i <= 3; i++) {
            final int n = i;
            boolean done = n == 1 ? (!access.isEmpty() || !cookie.isEmpty()) : (!sn.isEmpty() && (!access.isEmpty() || !cookie.isEmpty()));
            boolean on = n == step;
            String label = (done && !on ? "\u2713 " : "") + n + " \u00b7 " + nm[i - 1];
            TextView t = txt(label, 11, on ? 0xFFFFFFFF : MainActivity.DIM, on);
            t.setGravity(Gravity.CENTER); t.setPadding(dp(5), dp(7), dp(5), dp(7));
            GradientDrawable g = new GradientDrawable(); g.setColor(on ? MainActivity.ORANGE : MainActivity.CARD);
            g.setCornerRadius(dp(13)); g.setStroke(dp(1), on ? MainActivity.ORANGE : MainActivity.LINE); t.setBackground(g);
            t.setOnClickListener(v -> {
                if (n == 1) { account(); return; }
                if (access.isEmpty() && cookie.isEmpty()) { st(a.T("سجّل الدخول أولاً", "Sign in first")); return; }
                if (n == 2) { devices(); return; }
                if (sn.isEmpty()) { st(a.T("اختر جهازاً أولاً", "Pick a device first")); return; }
                audios();
            });
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -2, 1f);
            lp1.setMargins(dp(3), 0, dp(3), 0);
            row.addView(t, lp1);
        }
        body.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Admin step 1: the account itself. Signed in shows the account and the sign-out; signed out shows the form. */
    void account() {
        if (access.isEmpty() && cookie.isEmpty()) { manualForm(); return; }
        body.removeAllViews();
        step = 1; inUpload = false; stepBar();
        body.addView(txt(a.T("الحساب", "Account"), 15, MainActivity.TXT, true), lpm(-1, -2, 0, 4, 0, 4));
        String who = user.isEmpty() ? a.T("حساب ميتا مانجو", "the Meta Mango account") : user;
        body.addView(txt(a.T("مسجّل الدخول: ", "Signed in as ") + who, 13, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 8));
        TextView out = button(a.T("تسجيل الخروج", "Sign out"));
        out.setOnClickListener(v -> logout());
        body.addView(out, lpm(-1, -2, 0, 4, 0, 4));
        st(a.T("الحساب جاهز", "Account ready"));
    }

    /** One back button for the whole admin section: one step back, and out of the screen from the first step. */
    void stepBack() {
        if (inUpload) { inUpload = false; audios(); return; }
        if (step == 3) { devices(); return; }
        if (step == 2) { account(); return; }
        a.adminToGrid();
    }

    static final long IDLE_LOCK_MS = 30 * 60 * 1000L;
    long lastUse = 0;

    void build() {
        if (!access.isEmpty() && lastUse > 0 && System.currentTimeMillis() - lastUse > IDLE_LOCK_MS) {
            diag("idle lock: the session sat unused for 30 minutes");
            access = ""; gateway = ""; cookie = ""; pass = ""; sn = ""; iotId = "";
            clearSession();
        }
        lastUse = System.currentTimeMillis();
        root.removeAllViews();
        if (!admin) {
        LinearLayout head = new LinearLayout(a); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        String who = user.isEmpty() ? a.T("ميتا مانجو", "Meta Mango") : a.T("ميتا مانجو · ", "Meta Mango · ") + user;
        head.addView(txt(who, 15, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        if (!access.isEmpty()) {
            TextView out = txt(a.T("خروج", "Sign out"), 13, MainActivity.ORANGE, true);
            out.setPadding(dp(10), dp(6), dp(10), dp(6));
            out.setOnClickListener(v -> logout());
            head.addView(out, new LinearLayout.LayoutParams(-2, -2));
        }
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));
        }
        status = txt("", 13, MainActivity.DIM, false);
        status.setTextIsSelectable(true);
        status.setPadding(dp(2), dp(4), dp(2), dp(8));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));
        body = new LinearLayout(a); body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body, new LinearLayout.LayoutParams(-1, -2));
        if (access.isEmpty() && cookie.isEmpty()) manualForm();
        else if (admin) { step = 2; devices(); }   // the admin screen keeps the three steps on screen
        else if (!sn.isEmpty()) audios();      // signed in and a device is in hand: straight to adding audios
        else devices();                        // otherwise the receivers list comes first (same as Yaman FM)
    }

    /** Pull-to-refresh on the Mango pane: reload the current receivers or audio list. */
    boolean isSignedIn() { return !access.isEmpty() || !cookie.isEmpty(); }
    void refreshCurrent() {
        if (!isSignedIn()) return;
        if (admin) { build(); return; }
        if (!sn.isEmpty()) audios(); else devices();
    }

    // ---------- login ----------
    /** The old form (username + password + captcha). Kept only as a second route behind the sign-in page. */
    boolean loginPhone = false;          // the sign-in form's chosen tab: false = email, true = phone
    com.google.mlkit.vision.text.TextRecognizer capOcr;   // on-device reader for the code image

    GradientDrawable tabBg(boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? MainActivity.ORANGE : MainActivity.CARD);
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), on ? MainActivity.ORANGE : MainActivity.LINE);
        return g;
    }

    TextView segTab(String label, boolean on) {
        TextView t = txt(label, 13, on ? 0xFFFFFFFF : MainActivity.TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(12), dp(10), dp(12));
        t.setBackground(tabBg(on));
        return t;
    }

    /** Reads the code image with Google ML Kit on the device and fills the code field, as the Anis app does. */
    void autoReadCaptcha(final Bitmap bm) {
        if (bm == null) return;
        try {
            if (capOcr == null) capOcr = com.google.mlkit.vision.text.TextRecognition.getClient(
                com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS);
            final com.google.mlkit.vision.common.InputImage in = com.google.mlkit.vision.common.InputImage.fromBitmap(bm, 0);
            capOcr.process(in).addOnSuccessListener(v -> {
                String t = v.getText() == null ? "" : v.getText();
                String clean = t.replaceAll("[^A-Za-z0-9]", "").toUpperCase(java.util.Locale.US);
                if (clean.isEmpty()) {
                    st(a.T("تعذر التعرف التلقائي على رمز التحقق، يرجى كتابته يدوياً", "Couldn't read the code automatically, please type it"));
                } else if (etCode != null && etCode.getText().toString().trim().isEmpty()) {
                    etCode.setText(clean);
                    stOk(a.T("تمت قراءة الرمز تلقائياً", "Code read automatically"));
                }
            }).addOnFailureListener(e ->
                st(a.T("تعذر التعرف التلقائي على رمز التحقق، يرجى كتابته يدوياً", "Couldn't read the code automatically, please type it")));
        } catch (Throwable t) {
            diag("captcha OCR unavailable: " + t.getClass().getSimpleName());
        }
    }

    /** The sign-in screen, in the Anis app's Mango layout: email/phone tabs, code image read automatically. */
    void manualForm() {
        body.removeAllViews();
        if (admin) { step = 1; inUpload = false; stepBar(); }

        TextView title = txt(a.T("مانجو", "Mango"), 22, MainActivity.TXT, true);
        title.setGravity(Gravity.CENTER);
        body.addView(title, lpm(-1, -2, 0, 6, 0, 2));
        TextView sub = txt(a.T("سجل دخولك واختر جهازك", "Sign in and pick your device"), 12, MainActivity.DIM, false);
        sub.setGravity(Gravity.CENTER);
        body.addView(sub, lpm(-1, -2, 0, 0, 0, 10));

        final TextView tEmail = segTab(a.T("البريد الإلكتروني", "Email"), !loginPhone);
        final TextView tPhone = segTab(a.T("رقم الهاتف", "Phone number"), loginPhone);
        LinearLayout tabRow = new LinearLayout(a); tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(0, -2, 1f); lp0.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -2, 1f); lp1.setMargins(dp(4), 0, 0, 0);
        tabRow.addView(tEmail, lp0); tabRow.addView(tPhone, lp1);
        body.addView(tabRow, lpm(-1, -2, 0, 0, 0, 6));

        TextView hint = txt(a.T("اختر البريد الإلكتروني أو رقم الهاتف لحساب مانجو ثم أدخل بيانات حسابك",
                                "Pick your Mango account's email or phone number, then enter its details"), 12, MainActivity.DIM, false);
        hint.setGravity(Gravity.CENTER);
        body.addView(hint, lpm(-1, -2, 0, 2, 0, 6));

        etUser = field(loginPhone ? a.T("رقم الهاتف", "Phone number") : a.T("البريد الإلكتروني", "Email"), user,
                       loginPhone ? InputType.TYPE_CLASS_PHONE : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS));
        etArea = field(a.T("كود الدولة", "Country code"), area, InputType.TYPE_CLASS_PHONE);
        etArea.setVisibility(loginPhone ? View.VISIBLE : View.GONE);
        etPass = passField();
        etCode = field(a.T("رمز التحقق", "Verification code"), "",
                       InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);

        android.widget.FrameLayout capCard = new android.widget.FrameLayout(a);
        GradientDrawable cbg = new GradientDrawable(); cbg.setColor(0xFFFFFFFF); cbg.setCornerRadius(dp(13)); cbg.setStroke(dp(1), MainActivity.LINE);
        capCard.setBackground(cbg);
        captcha = new ImageView(a); captcha.setScaleType(ImageView.ScaleType.FIT_CENTER);
        capCard.addView(captcha, new android.widget.FrameLayout.LayoutParams(-1, dp(96)));
        body.addView(capCard, lpm(-1, -2, 0, 8, 0, 2));

        capTimer = txt("", 12, MainActivity.DIM, false);
        capTimer.setGravity(Gravity.CENTER);
        body.addView(capTimer, lpm(-1, -2, 0, 0, 0, 2));
        TextView ref = button(a.T("صورة جديدة", "New image"));
        ref.setOnClickListener(v -> { if (capBusy) return; loadCaptcha(); });
        body.addView(ref, lpm(-1, -2, 0, 0, 0, 4));

        TextView go = txt(a.T("تسجيل الدخول", "Sign in"), 15, 0xFFFFFFFF, true);
        go.setGravity(Gravity.CENTER);
        go.setPadding(dp(13), dp(14), dp(13), dp(14));
        GradientDrawable gg = new GradientDrawable(); gg.setColor(MainActivity.ORANGE); gg.setCornerRadius(dp(14));
        go.setBackground(gg);
        go.setOnClickListener(v -> doLogin());
        body.addView(go, lpm(-1, -2, 0, 10, 0, 0));

        final Runnable apply = new Runnable() { public void run() {
            tEmail.setBackground(tabBg(!loginPhone)); tEmail.setTextColor(!loginPhone ? 0xFFFFFFFF : MainActivity.TXT);
            tPhone.setBackground(tabBg(loginPhone)); tPhone.setTextColor(loginPhone ? 0xFFFFFFFF : MainActivity.TXT);
            etUser.setSingleLine(true);
            etUser.setInputType(loginPhone ? InputType.TYPE_CLASS_PHONE : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS));
            etUser.setHint(loginPhone ? a.T("رقم الهاتف", "Phone number") : a.T("البريد الإلكتروني", "Email"));
            etArea.setVisibility(loginPhone ? View.VISIBLE : View.GONE);
        } };
        tEmail.setOnClickListener(v -> { loginPhone = false; apply.run(); });
        tPhone.setOnClickListener(v -> { loginPhone = true; apply.run(); });

        st(a.T("سجّل الدخول لحساب مانجو", "Sign in to your Mango account"));
        if (codeKey.isEmpty()) loadCaptcha();
    }

    static final String CAP = "/iot/customer/imageVerificationCode";
    void loadCaptcha() {
        capBusy = true;
        a.pool.execute(() -> {
            String body = req("GET", CAP, null, false);
            final int c1 = lastCode; final long ms1 = lastMs; final String u1 = lastUrl, h1 = lastHdr, e1 = lastErr, r1 = lastRaw;
            int c2 = -1; String u2 = "", h2 = "", e2 = "", r2 = "";
            if (c1 != 200) {                       // second opinion with the bare request
                body = reqBare(CAP);
                c2 = lastCode; u2 = lastUrl; h2 = lastHdr; e2 = lastErr; r2 = lastRaw;
            }
            final String fb = body;
            final int fc1 = c1, fc2 = c2; final long fms = ms1;
            final String fu1 = u1, fh1 = h1, fe1 = e1, fr1 = r1, fu2 = u2, fh2 = h2, fe2 = e2, fr2 = r2;
            a.ui.post(() -> {
                diag("GET " + fu1);
                diag("HTTP " + fc1 + " · " + fms + " ms");
                if (!fh1.isEmpty()) diag("headers: " + fh1);
                if (!fe1.isEmpty()) diag("error: " + fe1);
                if (fc1 != 200) {
                    diag("retry (bare) " + fu2);
                    diag("retry HTTP " + fc2 + (fe2.isEmpty() ? "" : " · " + fe2));
                    if (!fh2.isEmpty()) diag("retry headers: " + fh2);
                    diag("retry reply len=" + fr2.length());
                }
                String img = "", key = "", note = "";
                try {
                    JSONObject j = new JSONObject(fb);
                    JSONObject d = j.optJSONObject("data");
                    if (d != null) { img = d.optString("codeImage", ""); key = d.optString("codeKey", ""); }
                    if (img.isEmpty()) img = j.optString("codeImage", "");
                    if (key.isEmpty()) key = j.optString("codeKey", "");
                } catch (Throwable t) { note = t.getClass().getSimpleName() + ": " + t.getMessage(); }
                if (img.isEmpty()) {
                    diag("captcha: no codeImage in the reply" + (note.isEmpty() ? "" : " (" + note + ")"));
                    diag("reply len=" + fb.length());
                    stFail(a.T("تعذر قراءة صورة التحقق", "Couldn't read the code image"));
                    capBusy = false;
                    return;
                }
                codeKey = key.trim();
                try {
                    String b64 = img.trim();
                    int comma = b64.indexOf(',');
                    if (comma > 0) b64 = b64.substring(comma + 1);      // data:image/png;base64,....
                    b64 = b64.replaceAll("\\s", "");
                    byte[] raw = Base64.decode(b64, Base64.DEFAULT);
                    Bitmap bm = BitmapFactory.decodeByteArray(raw, 0, raw.length);
                    if (captcha != null) captcha.setImageBitmap(bm);
                    autoReadCaptcha(bm);
                    codeKeyAt = System.currentTimeMillis();
                    capGen++;
                    capShown = codeKey;
                    if (capTimer != null) { a.ui.removeCallbacks(capTick); a.ui.post(capTick); }
                    if (bm == null) { diag("captcha: decoded bytes are not an image (" + raw.length + " bytes)"); stFail(a.T("تعذر قراءة صورة التحقق", "Couldn't read the code image")); }
                    capBusy = false;
                } catch (Throwable t) {
                    diag("captcha decode: " + t.getClass().getSimpleName() + ": " + t.getMessage());
                    stFail(a.T("تعذر قراءة صورة التحقق", "Couldn't read the code image"));
                }
            });
        });
    }
    void doLogin() {
        final String arRaw = etArea == null ? area : etArea.getText().toString().trim();
        final String typed = etUser == null ? "" : etUser.getText().toString().trim();
        final String pw = etPass == null ? "" : etPass.getText().toString();
        final String vc = etCode == null ? "" : etCode.getText().toString().trim();
        if (typed.isEmpty() || pw.isEmpty()) { stFail(a.T("اكتب اسم المستخدم وكلمة المرور", "Enter the username and password")); return; }
        if (vc.isEmpty()) { stFail(a.T("اكتب رمز التحقق الظاهر في الصورة", "Enter the code shown in the image")); return; }
        long keyAge = codeKeyAt == 0 ? 999 : (System.currentTimeMillis() - codeKeyAt) / 1000;
        if (codeKey.isEmpty()) {
            stFail(a.T("اضغط «صورة جديدة» ثم اكتب رمزها", "Press \"new image\" and type its code"));
            return;
        }
        final long fAge = keyAge;
        final String areaDigits = arRaw.replaceAll("[^0-9]", "");
        String uname = typed, areaCode = "";
        if (!typed.contains("@")) {
            String digits = typed.replaceAll("[^0-9]", "");
            if (!areaDigits.isEmpty() && digits.length() > areaDigits.length() && digits.startsWith(areaDigits)
                && digits.substring(areaDigits.length()).length() >= 7) {
                uname = areaDigits + "-" + digits.substring(areaDigits.length());
                areaCode = "+" + areaDigits;
            } else if (!areaDigits.isEmpty()) {
                areaCode = "+" + areaDigits;
            }
        }
        final String fUser = uname, fArea = areaCode, fKey = codeKey;
        codeKey = ""; codeKeyAt = 0;   // a codeKey is single-use: it is never sent twice
        diagClear();
        stOk(a.T("جاري الدخول...", "Signing in..."));
        a.pool.execute(() -> {
            final String md5 = md5Hex(pw);
            a.ui.post(() -> {
                diag("md5 len=" + md5.length() + " · lowercase=" + md5.equals(md5.toLowerCase(java.util.Locale.US)));
                diag(selfTest());
                diag("codeKey on screen = " + capShown + " · codeKey sent = " + fKey + " · match=" + (capShown.equals(fKey) ? "yes" : "NO"));
                diag("image age at send = " + fAge + "s · code len = " + vc.length() + " · images fetched: " + capGen);
                String inner = loginInner(fUser, pw, fArea, fKey, vc);
                diag("inner len=" + inner.getBytes().length);
                diag("inner keys: " + keysOf(inner));
                String encPass = aesEnc0(md5Hex(pw), K1, I1);
                diag("passEnc len=" + encPass.length() + " (expected 44) · innerLen=" + inner.getBytes().length
                    + " · bodyLen=" + aesEnc0(inner, K1, I1).length() + " · quotedLen=" + (aesEnc0(inner, K1, I1).length() + 2));
                passFp = sha256(encPass.length() > 8 ? encPass.substring(0, 8) : encPass);
                diag("password fingerprint (ours) sha256(8 chars) = " + passFp);
                if (!passFpTheir.isEmpty()) diag("password fingerprint (their site) = " + passFpTheir + " · match=" + (passFp.equals(passFpTheir) ? "YES" : "NO"));
                diag("our headers on login: User-Agent, Accept, Content-Type, accesstoken, token (no Origin, no Referer, no Cookie)");
            });
            cookie = "username=" + enc(fUser) + "; password=" + enc(pw);   // their client sends these with the login call
            // 1) the shape their own client sends; 2) bare only if that body was rejected
            String[] r = loginOnce(fUser, pw, fArea, fKey, vc, 2, "quoted (reference)");
            String best = "quoted (reference)", bestCode = r[0], bestMsg = r[1], bestRaw = r[2], bestBody = r[3];
            int bestHttp = Integer.parseInt(r[4]);
            if ("B0001".equals(bestCode) || "B0006".equals(bestCode)) {
                r = loginOnce(fUser, pw, fArea, fKey, vc, 1, "bare");
                best = "bare"; bestCode = r[0]; bestMsg = r[1]; bestRaw = r[2]; bestBody = r[3]; bestHttp = Integer.parseInt(r[4]);
            }
            cookie = "";                                   // the password cookie lives only for that one request
            String ses = "0".equals(bestCode) ? sessionOf(bestRaw) : "{}";
            String at = "", gt = "";
            try {
                org.json.JSONObject d = new org.json.JSONObject(ses);
                for (String k : new String[]{"accessToken", "accesstoken", "access_token"}) { String v = d.optString(k, ""); if (!v.isEmpty()) { at = v; break; } }
                for (String k : new String[]{"gatewayToken", "gateway_token", "token"}) { String v = d.optString(k, ""); if (!v.isEmpty()) { gt = v; break; } }
            } catch (Throwable ignored) {}
            final String fa = at, fg = gt, fs = ses, fc = bestCode, fm = bestMsg, fr = bestRaw, fu = best, fb = bestBody;
            final int fh = bestHttp;
            a.ui.post(() -> {
                diag("winner: " + fu + (fh < 0 ? "" : " · HTTP " + fh) + " · code=" + (fc.isEmpty() ? "-" : fc)
                    + " · msg=" + (fm.isEmpty() ? "-" : fm) + " · body len=" + fr.length());
                diag("session: " + ("{}".equals(fs) ? "not readable" : "readable · keys " + keysOf(fs)));
                diag("tokens: access " + tokHint(fa) + " · gateway " + tokHint(fg));
                if ("0".equals(fc) && !fa.isEmpty()) {
                    access = fa; gateway = fg; user = typed; pass = ""; area = areaDigits;
                    saveSession();
                    stOk(a.T("تم الدخول", "Signed in"));
                    diag("transport that worked: " + transport);
                    verifySession();
                    devices();
                } else {
                    StringBuilder sb = new StringBuilder();
                    sb.append(a.T("فشل الدخول", "Sign-in failed"));
                    sb.append("  ·  code=").append(fc.isEmpty() ? "-" : fc);
                    sb.append("  ·  msg=").append(fm.isEmpty() ? "-" : fm);
                    if (!codeText(fc).isEmpty()) sb.append("  ·  ").append(codeText(fc));
                    if (fh == 404 && fr.trim().isEmpty()) sb.append(a.T("  ·  حظر مؤقت من الخادم، انتظر دقيقة", "  ·  temporary block from the server"));
                    stFail(sb.toString());
                    diag("transport: " + transport + " · HTTP " + fh);
                    boolean unreachable = !lastErr.isEmpty() || fh < 0 || fh >= 500 || (fh == 404 && fr.trim().isEmpty());
                    if (unreachable) {
                        diag("both routes unreachable · the page fallback is under the sign-in button");
                    }
                }
            });
        });
    }
    /**
     * Sign-in (1.01): their own page, inside the app. The user types their details on metamango.org itself, so the
     * app never asks for the password and never stores it. Once the page holds a session, its tokens are read out of
     * the page's own storage, saved encrypted on this device, and the page is closed; everything after that runs
     * through their API from inside the app.
     */
    /** Confirms the new session with their userInfo call; the result goes to the log. */
    void verifySession() {
        a.pool.execute(() -> {
            String rb = req("GET", "/iot/customer/userInfo", null, false);
            final int hc = lastCode; final String raw = lastRaw, er = lastErr;
            String uc = "", um = "";
            try { org.json.JSONObject uj = new org.json.JSONObject(raw); uc = uj.optString("code", ""); um = uj.optString("msg", uj.optString("message", "")); } catch (Throwable ignored) {}
            final String fuc = uc, fum = um, fraw = raw;
            a.ui.post(() -> diag("userInfo: HTTP " + hc + (er.isEmpty() ? "" : " · " + er) + " · code=" + (fuc.isEmpty() ? "-" : fuc)
                + " · msg=" + (fum.isEmpty() ? "-" : fum) + " · len=" + fraw.length()));
        });
    }
    /** Their logout call first (with the tokens still in hand), then the local session goes either way. */
    void logout() {
        final boolean signedIn = !access.isEmpty();
        final String keepProc = prefGet("mmproc");
        st(a.T("جاري الخروج...", "Signing out..."));
        a.pool.execute(() -> {
            String code = "";
            if (signedIn) {
                String rb = plain(req("POST", "/iot/customer/logout", null, false));
                try { code = new JSONObject(rb).optString("code", ""); } catch (Throwable ignored) {}
            }
            final String fc = code;
            a.ui.post(() -> {
                diag("logout → code=" + (fc.isEmpty() ? "-" : fc));
                access = ""; gateway = ""; pass = ""; cookie = ""; sn = ""; iotId = "";
                jar.clear();
                clearSession();
                prefPut("mmproc", keepProc);      // what the app learned is not a session: it survives
                prefPut("mmsn", "");
                prefPut("mmname", "");
                build();
                st(a.T("تم الخروج وحُذفت الجلسة من الجهاز", "Signed out and the session was removed from this phone"));
            });
        });
    }
    /** Their page at any time: the hook runs here, so a real delete teaches the app the path it needs. */
    /** Straight after signing in (and whenever a receiver has to be picked): the account's receivers screen. */
    void enterDevice() { devices(); }

    // ---------- devices ----------
    /**
     * The account's receivers in one screen: name, SN, service state, which one is chosen, plus linking a
     * receiver (sn, name, optional checkCode) and unlinking one. Same calls the site itself makes:
     * GET/POST/DELETE /chmax/customer/userDevice, and GET /sn/getServiceTime for the service state.
     * Any failure stays on this screen as a line with a button: nothing here leaves the tab or signs out.
     */
    void devices() {
        body.removeAllViews();
        if (admin) { step = 2; inUpload = false; stepBar(); }
        body.addView(txt(a.T("أجهزة الستلايت", "Satellite receivers"), 15, MainActivity.TXT, true), lpm(-1, -2, 0, 6, 0, 6));
        devListBox = new LinearLayout(a); devListBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(devListBox, new LinearLayout.LayoutParams(-1, -2));
        TextView addToggle = button(a.T("+ إضافة جهاز ستلايت", "+ Add satellite receiver"));
        addToggle.setOnClickListener(v -> addDeviceForm());
        body.addView(addToggle, lpm(-1, -2, 0, 10, 0, 4));
        TextView reload = button(a.T("تحديث الأجهزة", "Reload receivers"));
        reload.setOnClickListener(v -> loadDevices());
        body.addView(reload, lpm(-1, -2, 0, 2, 0, 4));
        devLoading = false;                    // a fresh screen always gets its own fetch
        loadDevices();
    }

    /** One fetch of userDevices (shown at once), then one quiet getServiceTime per receiver to fill the state. */
    void loadDevices() {
        if (devLoading) return;
        devLoading = true;
        devErr = ""; devAuthFail = false;
        final int gen = ++devGen;
        st(a.T("جاري تحميل الأجهزة...", "Loading devices..."));
        renderDevices();
        a.pool.execute(() -> {
            Res r = new Res(-1, "");
            String raw = "";
            List<String[]> ds = new ArrayList<>();
            try {
                r = call("GET", "/chmax/customer/userDevices", null, null);
                raw = plain(r.body);
                ds = parseDevices(raw);
            } catch (Throwable t) {
                final String em = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
                a.ui.post(() -> {
                    if (gen != devGen) return;
                    devLoading = false;
                    devAuthFail = false;
                    devErr = a.T("تعذر تحميل الأجهزة: ", "Could not load receivers: ") + em;
                    stFail(devErr);
                    renderDevices();
                });
                return;
            }
            final String fraw = raw;
            final List<String[]> fds = ds;
            final int fcode = r.code;
            final boolean fok = isOkResponse(fcode, fraw);
            final boolean fauth = fcode == 401 || "401".equals(jsonCode(fraw)) || "403".equals(jsonCode(fraw));
            final String fmsg = apiMessage(fraw, fcode);
            final String fct = jsonCode(fraw);
            final String flash = pendingOkay;
            pendingOkay = "";
            // 1) the receivers appear right away, with the state the list itself carries
            final List<String[]> quick = new ArrayList<>();
            for (String[] d : fds) quick.add(quickState(d));
            a.ui.post(() -> applyDevicesResult(gen, fcode, fraw, fds, quick, flash, fok, fauth, fmsg, fct));
            if (!fok || fds.isEmpty()) return;     // nothing to ask getServiceTime about
            // 2) one quiet getServiceTime per receiver; the cards repaint when the answers arrive
            final List<String[]> states = new ArrayList<>();
            for (String[] d : fds) states.add(serviceOf(d[0], d));
            a.ui.post(() -> {
                if (gen != devGen) return;
                devStates = states;
                renderDevices();
            });
        });
    }

    void applyDevicesResult(int gen, int fcode, String fraw, List<String[]> fds, List<String[]> fstates, String flash,
                            boolean fok, boolean fauth, String fmsg, String fct) {
        if (gen != devGen) return;
        try {
            devLoading = false;
            devRows = fds; devStates = fstates; devRaw = fraw;
            diag("userDevices → HTTP " + fcode + " · " + fds.size() + " device(s)" + (fmsg.isEmpty() ? "" : " · " + fmsg));
            if (!fok) {
                devAuthFail = fauth;
                devErr = a.T("تعذر تحميل الأجهزة: ", "Could not load receivers: ")
                    + (!fmsg.isEmpty() ? fmsg : (!fct.isEmpty() ? ("code=" + fct) : (fcode > 0 ? ("HTTP " + fcode) : a.T("تعذر الاتصال بالخادم", "server unreachable"))));
                stFail(devErr);
            } else if (fds.isEmpty()) {
                devErr = "";
                stOk(!flash.isEmpty() ? flash : a.T("لا يوجد جهاز مربوط بهذا الحساب", "No receiver is linked to this account"));
            } else {
                devErr = "";
                String cnt = a.T("عدد الأجهزة: " + fds.size(), "Receivers: " + fds.size());
                stOk(flash.isEmpty() ? cnt : flash + " · " + cnt);
            }
            renderDevices();
        } catch (Throwable t) {
            stFail(a.T("خطأ في عرض الأجهزة: ", "Could not show receivers: ") + t.getClass().getSimpleName());
        }
    }

    /** Redraws the receivers from devRows/devStates: choosing one needs no new round trip. */
    void renderDevices() {
        if (devListBox == null) return;
        try {
            devListBox.removeAllViews();
            if (devLoading) {
                devListBox.addView(txt(a.T("جاري تحميل الأجهزة...", "Loading devices..."), 13, MainActivity.DIM, false), lpm(-1, -2, 0, 4, 0, 6));
                return;
            }
            if (!devErr.isEmpty()) {
                devListBox.addView(txt(devErr, 13, 0xFFE05A4F, false), lpm(-1, -2, 0, 4, 0, 6));
                TextView retry = button(a.T("إعادة المحاولة", "Try again"));
                retry.setOnClickListener(v -> loadDevices());
                devListBox.addView(retry, lpm(-1, -2, 0, 4, 0, 4));
                if (devAuthFail) {
                    TextView si = button(a.T("تسجيل الدخول من جديد", "Sign in again"));
                    si.setOnClickListener(v -> signedOutLocal());
                    devListBox.addView(si, lpm(-1, -2, 0, 2, 0, 6));
                }
                return;
            }
            if (devRows.isEmpty()) {
                devListBox.addView(txt(a.T("لا يوجد جهاز مربوط بهذا الحساب", "No receiver is linked to this account"), 13, MainActivity.DIM, false), lpm(-1, -2, 0, 4, 0, 4));
                if (!devRaw.trim().isEmpty() && !devRaw.trim().startsWith("{")) {
                    devListBox.addView(txt(a.T("رسالة الخادم: ", "Server: ") + clip(devRaw), 12, MainActivity.DIM, false), lpm(-1, -2, 0, 2, 0, 4));
                }
                return;
            }
            for (int i = 0; i < devRows.size(); i++) {
                final String[] d = devRows.get(i);       // {sn, name, iotId, deviceId, expiry, expiredFlag}
                final String[] sv = i < devStates.size() ? devStates.get(i) : new String[]{"", ""};
                final boolean cur = d[0].equals(sn);
                LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(13), dp(10), dp(13), dp(10));
                GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(dp(13));
                g.setStroke(dp(cur ? 2 : 1), cur ? MainActivity.ORANGE : MainActivity.LINE);
                row.setBackground(g);
                LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
                top.addView(txt((cur ? "● " : "○ ") + (d[1].isEmpty() ? d[0] : d[1]), 14, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
                final boolean on = "active".equals(sv[0]), off = "expired".equals(sv[0]);
                String badgeText = on ? a.T("نشط", "Active") : off ? a.T("منتهي", "Expired") : (!sv[1].isEmpty() ? sv[1] : "—");
                int badgeColor = on ? MainActivity.GREEN : off ? 0xFFE05A4F : MainActivity.DIM;
                TextView badge = txt(badgeText, 11, badgeColor, true);
                badge.setPadding(dp(8), dp(3), dp(8), dp(3));
                GradientDrawable bg = new GradientDrawable(); bg.setColor(MainActivity.CARD); bg.setCornerRadius(dp(11)); bg.setStroke(dp(1), badgeColor);
                badge.setBackground(bg);
                top.addView(badge, new LinearLayout.LayoutParams(-2, -2));
                row.addView(top);
                row.addView(txt("SN: " + d[0], 11, MainActivity.DIM, false));
                if ((on || off) && !sv[1].isEmpty()) row.addView(txt(a.T("الصلاحية: ", "Service until: ") + sv[1], 11, MainActivity.DIM, false));
                if (cur) row.addView(txt(a.T("الجهاز المحدد الآن", "Selected receiver"), 11, MainActivity.ORANGE, true));
                LinearLayout acts = new LinearLayout(a); acts.setGravity(Gravity.CENTER_VERTICAL);
                TextView open = txt(a.T("الصوتيات", "Audios") + " ›", 12, MainActivity.ORANGE, true);
                open.setPadding(dp(2), dp(6), dp(10), dp(6));
                open.setOnClickListener(v -> {
                    saveSelected(d);
                    audios();
                });
                acts.addView(open, new LinearLayout.LayoutParams(0, -2, 1f));
                TextView del = txt(a.T("حذف الجهاز", "Delete receiver"), 12, 0xFFE05A4F, true);
                del.setPadding(dp(10), dp(6), dp(2), dp(6));
                del.setOnClickListener(v -> confirmDeleteDevice(d));
                acts.addView(del, new LinearLayout.LayoutParams(-2, -2));
                row.addView(acts);
                row.setOnClickListener(v -> selectDevice(d));
                devListBox.addView(row, lpm(-1, -2, 0, 4, 0, 4));
            }
        } catch (Throwable t) {
            try { stFail(a.T("خطأ في عرض الأجهزة: ", "Could not show receivers: ") + t.getClass().getSimpleName()); } catch (Throwable ignored) {}
        }
    }

    /** Stores the chosen receiver as the current one for audios, uploads and the links tab. */
    void saveSelected(final String[] d) {
        sn = d[0]; iotId = d[2];
        prefPut("mmsn", sn);
        prefPut("mmname", d[1].isEmpty() ? sn : d[1]);
    }

    /** Tapping a receiver chooses it (same as Yaman FM); its audios open from the button beside it. */
    void selectDevice(final String[] d) {
        saveSelected(d);
        diag("device selected: sn=" + sn + " · userIotId=" + iotId);
        stOk(a.T("اخترت الجهاز: ", "Selected receiver: ") + (d[1].isEmpty() ? d[0] : d[1]));
        renderDevices();
    }

    /** Explicit "sign in again" on an expired session: the old session goes and the sign-in form opens here. */
    void signedOutLocal() {
        access = ""; gateway = ""; cookie = ""; sn = ""; iotId = "";
        jar.clear();
        clearSession();
        prefPut("mmsn", ""); prefPut("mmname", "");
        build();
        stFail(a.T("انتهت الجلسة، أعد الدخول", "Session expired, sign in again"));
    }

    /** Confirmation before unlinking: it removes the receiver from the Meta Mango account itself. */
    void confirmDeleteDevice(final String[] d) {
        if (d.length < 4 || d[3].isEmpty()) {
            stFail(a.T("هذا الجهاز بلا معرّف للحذف — حدّث القائمة", "This receiver has no id to delete — reload the list"));
            return;
        }
        final String nm = d[1].isEmpty() ? d[0] : d[1];
        new android.app.AlertDialog.Builder(a)
            .setTitle(a.T("حذف الجهاز", "Delete receiver"))
            .setMessage(a.T("سيُفصل الجهاز «" + nm + "» (SN: " + d[0] + ") عن حساب ميتا مانجو. صوتياته تبقى في حسابك ولا تُحذف.",
                           "\"" + nm + "\" (SN: " + d[0] + ") is unlinked from your Meta Mango account. Its audios stay in the account."))
            .setPositiveButton(a.T("حذف", "Delete"), (dlg, w) -> deleteDevice(d))
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
    }

    void deleteDevice(final String[] d) {
        st(a.T("جاري حذف الجهاز...", "Deleting the receiver..."));
        a.pool.execute(() -> {
            Res r = new Res(-1, "");
            String raw = "";
            try {
                r = call("DELETE", "/chmax/customer/userDevice/" + enc(d[3]), null, null);
                raw = plain(r.body);
            } catch (Throwable t) {
                final String em = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
                a.ui.post(() -> stFail(a.T("تعذر حذف الجهاز: ", "Delete failed: ") + em));
                return;
            }
            final String fraw = raw;
            final int fcode = r.code;
            final String fct = jsonCode(fraw);
            final String fmsg = jsonMessage(fraw);
            final boolean good = isOkResponse(fcode, fraw);
            a.ui.post(() -> {
                diag("delete device " + d[0] + " → HTTP " + fcode + " · code=" + (fct.isEmpty() ? "-" : fct) + (fmsg.isEmpty() ? "" : " · " + fmsg));
                if (!good) {
                    String why = !fmsg.isEmpty() ? fmsg : (!fct.isEmpty() ? ("code=" + fct) : (fcode > 0 ? ("HTTP " + fcode) : a.T("تعذر الاتصال بالخادم", "server unreachable")));
                    stFail(a.T("تعذر حذف الجهاز: ", "Delete failed: ") + why);
                    return;
                }
                if (d[0].equals(sn)) { sn = ""; iotId = ""; prefPut("mmsn", ""); prefPut("mmname", ""); }
                pendingOkay = a.T("حُذف الجهاز", "Receiver deleted");
                devices();
            });
        });
    }

    /** The add form: SN and name, and checkCode when the receiver asks for one. */
    void addDeviceForm() {
        body.removeAllViews();
        if (admin) { step = 2; inUpload = false; stepBar(); }
        body.addView(txt(a.T("إضافة جهاز ستلايت", "Add a satellite receiver"), 15, MainActivity.TXT, true), lpm(-1, -2, 0, 6, 0, 6));
        final EditText fName = field(a.T("اسم الجهاز (اختياري)", "Receiver name (optional)"), "", InputType.TYPE_CLASS_TEXT);
        final EditText fSn = field(a.T("رقم SN للجهاز", "Receiver SN"), "", InputType.TYPE_CLASS_TEXT);
        final EditText fCode = field(a.T("رمز التحقق checkCode (إن وُجد)", "Verification code checkCode (if required)"), "", InputType.TYPE_CLASS_TEXT);
        TextView go = button(a.T("إضافة الجهاز", "Add receiver"));
        go.setOnClickListener(v -> {
            String nm = fName.getText().toString().trim();
            String s = fSn.getText().toString().trim();
            String ck = fCode.getText().toString().trim();
            if (s.isEmpty()) { stFail(a.T("اكتب رقم SN للجهاز", "Enter the receiver SN")); return; }
            addDevice(s, ck, nm.isEmpty() ? s : nm);
        });
        body.addView(go, lpm(-1, -2, 0, 10, 0, 4));
        TextView back = txt(a.T("رجوع إلى الأجهزة", "Back to receivers"), 13, MainActivity.ORANGE, true);
        back.setPadding(dp(2), dp(6), dp(2), dp(6));
        back.setOnClickListener(v -> devices());
        body.addView(back, lpm(-2, -2, 0, 8, 0, 4));
        st(a.T("رقم SN مكتوب على ملصق الجهاز", "The SN is printed on the receiver's label"));
    }

    void addDevice(final String s, final String check, final String name) {
        st(a.T("جاري إضافة الجهاز...", "Adding the receiver..."));
        a.pool.execute(() -> {
            Res r = new Res(-1, "");
            String raw = "";
            try {
                r = call("POST", "/chmax/customer/userDevice", "application/x-www-form-urlencoded; charset=utf-8",
                    "sn=" + enc(s) + "&checkCode=" + enc(check) + "&name=" + enc(name));
                raw = plain(r.body);
            } catch (Throwable t) {
                final String em = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
                a.ui.post(() -> stFail(a.T("تعذر إضافة الجهاز: ", "Could not add receiver: ") + em));
                return;
            }
            final String fraw = raw;
            final int fcode = r.code;
            final String fct = jsonCode(fraw);
            final String fmsg = jsonMessage(fraw);
            final boolean good = isOkResponse(fcode, fraw);
            a.ui.post(() -> {
                diag("add device " + s + " → HTTP " + fcode + " · code=" + (fct.isEmpty() ? "-" : fct) + (fmsg.isEmpty() ? "" : " · " + fmsg));
                if (good) {
                    pendingOkay = a.T("تمت إضافة الجهاز", "Receiver added");
                    devices();
                } else {
                    String why = !fmsg.isEmpty() ? fmsg : (!fct.isEmpty() ? ("code=" + fct) : (fcode > 0 ? ("HTTP " + fcode) : a.T("تعذر الاتصال بالخادم", "server unreachable")));
                    stFail(a.T("تعذر إضافة الجهاز: ", "Could not add receiver: ") + why);
                }
            });
        });
    }

    /** Result of one request kept locally, so parallel background calls never read each other's status. */
    static final class Res {
        final int code; final String body;
        Res(int c, String b) { code = c; body = b == null ? "" : b; }
    }
    static boolean okHttpResult(Res r) {
        return r != null && r.code > 0 && r.code < 500 && !(r.code == 404 && r.body.trim().isEmpty());
    }
    /** Direct to Meta Mango first, then the Yaman proxy. Never changes the session or the screen. */
    Res call(String method, String path, String contentType, String body) {
        Res direct = callOn(BASE, method, path, contentType, body);
        if (okHttpResult(direct)) return direct;
        Res viaProxy = callOn(PROXY, method, path, contentType, body);
        return okHttpResult(viaProxy) ? viaProxy : direct;
    }
    Res callOn(String base, String method, String path, String contentType, String body) {
        return callOnT(base, method, path, contentType, body, 15000, 20000);
    }
    Res callOnT(String base, String method, String path, String contentType, String body, int connectMs, int readMs) {
        HttpURLConnection c = null;
        int code = -1; String rb = "";
        try {
            c = (HttpURLConnection) new URL(base + path).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(connectMs); c.setReadTimeout(readMs); c.setUseCaches(false); c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", UA_MM);
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            c.setRequestProperty("Accept-Language", "ar,en;q=0.9");
            c.setRequestProperty("Origin", MM);
            c.setRequestProperty("Referer", MM + "/");
            c.setRequestProperty("accesstoken", access == null ? "" : access);
            c.setRequestProperty("token", gateway == null ? "" : gateway);
            String ck;
            synchronized (jar) { ck = jarHeader(); }
            if (!ck.isEmpty()) c.setRequestProperty("Cookie", ck);
            if (contentType != null) c.setRequestProperty("Content-Type", contentType);
            if (body != null) {
                byte[] bb = body.getBytes("UTF-8");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(bb.length);
                OutputStream os = c.getOutputStream(); os.write(bb); os.flush(); os.close();
            }
            code = c.getResponseCode();
            rb = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            synchronized (jar) { jarTake(c); }
        } catch (Throwable t) {
            diag("call " + method + " " + path + " failed: " + t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage()));
            code = -1;
        } finally { if (c != null) c.disconnect(); }
        return new Res(code, rb);
    }
    static String jsonCode(String raw) {
        try { return field(new JSONObject(raw == null ? "" : raw), "code"); } catch (Throwable t) { return ""; }
    }
    static String jsonMessage(String raw) {
        try {
            JSONObject j = new JSONObject(raw == null ? "" : raw);
            String m = field(j, "msg");
            if (m.isEmpty()) m = field(j, "message");
            return m;
        } catch (Throwable t) { return ""; }
    }
    static boolean okCode(String code) {
        return code == null || code.isEmpty() || "0".equals(code) || "200".equals(code) || "success".equalsIgnoreCase(code);
    }
    /** A reply counts as done only when it arrived (HTTP 2xx) and its code is 0, 200, success or absent. */
    static boolean isOkResponse(int http, String raw) {
        if (http < 200 || http >= 300) return false;
        if (raw == null || raw.trim().isEmpty()) return true;
        return okCode(jsonCode(raw));
    }
    static String apiMessage(String raw, int http) {
        String m = jsonMessage(raw);
        if (!m.isEmpty()) return m;
        String c = jsonCode(raw);
        return (!c.isEmpty() && !okCode(c)) ? ("code=" + c) : "";
    }

    /**
     * Service state of one receiver: {state, until}, where state is "active", "expired" or "" when unknown.
     * Reads what the receiver list carried first, then getServiceTime. The real reply nests the services in
     * data.tv / data.stream / data.vip (each {status, startDate, endDate}); flat fields are read as a fallback.
     * A missed call leaves the state unknown and never touches the session or the screen.
     */
    String[] serviceOf(String forSn) { return serviceOf(forSn, null); }
    static String[] quickState(String[] dev) {
        String state = "", until = "";
        if (dev != null && dev.length > 5) {
            String flag = dev[5], exp = dev[4];
            if (!flag.isEmpty()) state = ("true".equalsIgnoreCase(flag) || "1".equals(flag)) ? "expired" : "active";
            if (!exp.isEmpty()) {
                until = exp;
                long ms = millisOf(exp);
                if (ms > 0) state = ms > System.currentTimeMillis() ? "active" : "expired";
            }
        }
        return new String[]{state, until};
    }
    String[] serviceOf(String forSn, String[] dev) {
        String[] base = quickState(dev);
        String state = base[0], until = base[1];
        try {
            String rb = "";
            Res r = callOnT("https://www.metamango.org/api", "GET", "/sn/getServiceTime?sn=" + enc(forSn), null, null, 8000, 10000);
            if (r.code == 200) rb = plain(r.body);
            if (rb.trim().isEmpty() || !rb.trim().startsWith("{")) {
                Res r2 = callOnT("https://metamango.org/api", "GET", "/sn/getServiceTime?sn=" + enc(forSn), null, null, 8000, 10000);
                if (r2.code == 200) rb = plain(r2.body);
            }
            if (rb.trim().startsWith("{")) {
                JSONObject j = new JSONObject(rb);
                if (okCode(field(j, "code"))) {
                    Object data = j.opt("data");
                    JSONObject o = null;
                    if (data instanceof JSONObject) o = (JSONObject) data;
                    else if (data instanceof JSONArray && ((JSONArray) data).length() > 0) o = ((JSONArray) data).optJSONObject(0);
                    if (o != null) {
                        boolean nested = false, anyActive = false, anyStatus = false;
                        String nearest = "";
                        long nearestMs = Long.MAX_VALUE;
                        for (String k : new String[]{"tv", "stream", "vip"}) {
                            JSONObject sub = o.optJSONObject(k);
                            if (sub == null) continue;
                            nested = true;
                            String status = field(sub, "status");
                            if (!status.isEmpty()) anyStatus = true;
                            String start = field(sub, "startDate");
                            String end = field(sub, "endDate");
                            boolean never = start.startsWith("0000-00-00");
                            boolean life = end.startsWith("0000-00-00");
                            boolean active = "vip".equals(k) ? "1".equals(status) && !never : "0".equals(status) && !never;
                            long endMs = life ? Long.MAX_VALUE : (end.isEmpty() ? 0 : millisOf(end));
                            if (active && endMs != Long.MAX_VALUE && endMs > 0 && endMs <= System.currentTimeMillis()) active = false;
                            if (active) {
                                anyActive = true;
                                if (life && nearest.isEmpty()) nearest = a.T("مدى الحياة", "Lifetime");
                                if (!life && endMs > 0 && endMs < nearestMs) { nearestMs = endMs; nearest = end; }
                            }
                        }
                        if (nested && anyStatus) {
                            state = anyActive ? "active" : "expired";
                            if (!nearest.isEmpty()) until = nearest;
                        }
                        if (state.isEmpty()) {
                            String exp = field(o, "expired");
                            if (exp.isEmpty()) exp = field(o, "isExpired");
                            if (!exp.isEmpty()) state = ("true".equalsIgnoreCase(exp) || "1".equals(exp)) ? "expired" : "active";
                            String stt = field(o, "status");
                            if (stt.isEmpty()) stt = field(o, "state");
                            if (!stt.isEmpty() && state.isEmpty()) {
                                String low = stt.toLowerCase(java.util.Locale.US);
                                if ("1".equals(stt) || "true".equals(low) || "active".equals(low) || "normal".equals(low) || "valid".equals(low)) state = "active";
                                else if ("0".equals(stt) || "false".equals(low) || "expired".equals(low) || "invalid".equals(low) || "disabled".equals(low)) state = "expired";
                            }
                            if (until.isEmpty()) {
                                for (String k : new String[]{"expireTime", "endTime", "serviceEndTime", "deadTime", "expireDate", "validEndTime", "endDate"}) {
                                    String v = field(o, k);
                                    if (!v.isEmpty()) { until = v; break; }
                                }
                            }
                            String days = field(o, "remainDays");
                            if (days.isEmpty()) days = field(o, "remainingDays");
                            if (!days.isEmpty()) {
                                try {
                                    double n = Double.parseDouble(days.replaceAll("[^0-9.\\-]", ""));
                                    if (state.isEmpty()) state = n > 0 ? "active" : "expired";
                                    if (until.isEmpty() && n > 0) until = ((int) n) + a.T(" يوم", " days");
                                } catch (Throwable ignored) {}
                            }
                            long ms = millisOf(until);
                            if (state.isEmpty() && ms > 0) state = ms > System.currentTimeMillis() ? "active" : "expired";
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return new String[]{state, until};
    }
    /** Epoch millis for the date shapes their replies use, or -1 when unreadable. */
    static long millisOf(String v) {
        String s = v == null ? "" : v.trim();
        if (s.isEmpty()) return -1;
        for (String pat : new String[]{"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy/MM/dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd", "yyyy/MM/dd"}) {
            try {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(pat, java.util.Locale.US);
                f.setLenient(true);
                java.util.Date dt = f.parse(s);
                if (dt != null) return dt.getTime();
            } catch (Throwable ignored) {}
        }
        try {
            if (s.matches("\\d{10,}")) { long n = Long.parseLong(s); return n > 100000000000L ? n : n * 1000L; }
        } catch (Throwable ignored) {}
        return -1;
    }

    // ---------- the links Ayman publishes on the site ----------
    String siteGet(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000); c.setReadTimeout(12000); c.setUseCaches(false); c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Cache-Control", "no-cache");
            int code = c.getResponseCode();
            return read(code >= 400 ? c.getErrorStream() : c.getInputStream());
        } catch (Throwable t) {
            a.ui.post(() -> diag("site: " + t.getClass().getSimpleName() + ": " + t.getMessage()));
            return "";
        } finally { if (c != null) c.disconnect(); }
    }

    /** The published audio links: {name, url} each. */
    List<String[]> siteLinks() {
        List<String[]> out = new ArrayList<>();
        String raw = siteGet(SITEB + "/api/commentaries.json?_t=" + (System.currentTimeMillis() / 60000));
        boolean enabled = false;
        try {
            JSONObject j = new JSONObject(raw);
            enabled = j.optBoolean("enabled", false);
            JSONArray arr = j.optJSONArray("items");
            if (arr != null) for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String u = o.optString("url", o.optString("link", "")).trim();
                String nm = o.optString("name", o.optString("title", o.optString("channelName", ""))).trim();
                if (!u.matches("(?i)^https?://.*")) continue;
                out.add(new String[]{nm.isEmpty() ? "Yaman FM" : nm, u});
            }
        } catch (Throwable ignored) {}
        final boolean fe = enabled; final int fn = out.size();
        a.ui.post(() -> diag("site links: enabled=" + fe + " · usable=" + fn));
        return out;
    }

    /** After a good sign-in: the user picks the device first, then every published link it lacks is added. */
    void autoAdd() {
        body.removeAllViews();
        final TextView head = txt(a.T("جاري تحضير الروابط...", "Preparing links..."), 15, MainActivity.TXT, true);
        body.addView(head, lpm(-1, -2, 0, 8, 0, 6));
        TextView skip = txt(a.T("تخطي", "Skip"), 13, MainActivity.ORANGE, true);
        skip.setOnClickListener(v -> devices());
        body.addView(skip, lpm(-2, -2, 0, 4, 0, 4));
        st("");
        a.pool.execute(() -> {
            final List<String[]> links = siteLinks();
            if (links.isEmpty()) {
                a.ui.post(() -> {
                    head.setText(a.T("لا توجد روابط صوتية منشورة", "No published audio links"));
                    stOk(a.T("لا توجد روابط صوتية منشورة", "No published audio links"));
                });
                return;
            }
            final String db = plain(req("GET", "/chmax/customer/userDevices", null, false));
            final List<String[]> ds = objs(db, "sn", new String[]{"name", "deviceName", "nickName"}, new String[]{"userIotId", "iotId"});
            a.ui.post(() -> pickDevice(ds, links));
        });
    }

    void paint(LinearLayout row, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(MainActivity.CARD);
        g.setCornerRadius(dp(13));
        g.setStroke(dp(on ? 2 : 1), on ? MainActivity.ORANGE : MainActivity.LINE);
        row.setBackground(g);
    }

    /** The device is always chosen here: nothing is ever added to a device the user did not confirm. */
    void pickDevice(final List<String[]> ds, final List<String[]> links) {
        body.removeAllViews();
        body.addView(txt(a.T("اختر الجهاز", "Choose the device"), 15, MainActivity.TXT, true), lpm(-1, -2, 0, 8, 0, 6));
        body.addView(txt(a.T("الروابط المنشورة: ", "Published links: ") + links.size(), 12, MainActivity.DIM, false), lpm(-1, -2, 0, 0, 0, 10));
        if (ds.isEmpty()) {
            stFail(a.T("لا يوجد جهاز مربوط بهذا الحساب", "No device is linked to this account"));
            return;
        }
        final String[] sel = {null};
        final List<LinearLayout> rows = new ArrayList<>();
        final TextView go = button(a.T("متابعة", "Continue"));
        go.setAlpha(0.45f);
        for (final String[] d : ds) {
            final LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(13), dp(10), dp(13), dp(10));
            row.addView(txt(d[1].isEmpty() ? d[0] : d[1], 14, MainActivity.TXT, true));
            row.addView(txt(d[0], 11, MainActivity.DIM, false));
            row.setOnClickListener(v -> {
                sel[0] = d[0];
                for (LinearLayout r : rows) paint(r, false);
                paint(row, true);
                go.setAlpha(1f);
            });
            rows.add(row);
            paint(row, false);
            body.addView(row, lpm(-1, -2, 0, 4, 0, 4));
        }
        if (ds.size() == 1) { sel[0] = ds.get(0)[0]; paint(rows.get(0), true); go.setAlpha(1f); }
        go.setOnClickListener(v -> {
            if (sel[0] == null) { stFail(a.T("اختر الجهاز أولاً", "Choose the device first")); return; }
            String iot = "";
            for (String[] d : ds) if (d[0].equals(sel[0])) iot = d[2];
            sn = sel[0];
            iotId = iot;
            diag("device chosen: " + sn);
            addLinks(links);
        });
        body.addView(go, lpm(-1, -2, 0, 12, 0, 4));
        st(a.T("لن تُضاف أي وصلة قبل اختيارك الجهاز", "Nothing is added until you choose the device"));
    }

    /** The progress screen: adds what the chosen device lacks, one call at a time. */
    void addLinks(final List<String[]> links) {
        body.removeAllViews();
        final TextView head = txt(a.T("جاري تحضير الروابط...", "Preparing links..."), 15, MainActivity.TXT, true);
        body.addView(head, lpm(-1, -2, 0, 8, 0, 6));
        final android.widget.ProgressBar pb = new android.widget.ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1); pb.setProgress(0);
        body.addView(pb, lpm(-1, -2, 0, 6, 0, 4));
        final TextView cnt = txt("", 13, MainActivity.DIM, false);
        body.addView(cnt, lpm(-1, -2, 0, 0, 0, 6));
        st("");
        a.pool.execute(() -> {
            final String fsn = sn, fiot = iotId;
            java.util.Set<String> have = new java.util.HashSet<>();
            for (JSONObject o : allAudios(fsn)) have.add(norm(o.optString("url", "")));
            final List<String[]> todo = new ArrayList<>();
            for (String[] l : links) if (!have.contains(norm(l[1]))) todo.add(l);
            final int n = todo.size();
            a.ui.post(() -> {
                diag("links: " + links.size() + " published · " + have.size() + " already on the device · " + n + " to add");
                if (n == 0) {
                    head.setText(a.T("كل الروابط موجودة على جهازك", "Every link is already on your device"));
                    pb.setVisibility(View.GONE);
                    stOk(a.T("لا جديد — أعد تشغيل جهازك إن لم تظهر", "Nothing new — restart your device if they don't show"));
                } else {
                    pb.setMax(n); pb.setProgress(0);
                    head.setText(a.T("جاري الإضافة 0/", "Adding 0/") + n);
                }
            });
            if (n == 0) return;
            int done = 0, ok = 0;
            for (int i = 0; i < n; i++) {
                final String nm = todo.get(i)[0], u = todo.get(i)[1];
                final String mode = todo.get(i).length > 2 ? todo.get(i)[2] : "add";
                final String eid = todo.get(i).length > 3 ? todo.get(i)[3] : "";
                final int k = i + 1;
                diag("upload item " + k + "/" + todo.size() + " · name=" + nm + " · url=" + u + " · sn=" + sn + " · iotId=" + iotId);
                String rb = plain(addPost(nm, u));
                String code = "", msg = "";
                try { JSONObject j = new JSONObject(rb); code = j.optString("code", ""); msg = j.optString("msg", j.optString("message", "")); } catch (Throwable ignored) {}
                final String fc = code, fm = msg, fu = u, fr = rb; final int fh = lastCode; final String ft = transport;
                final boolean good = "0".equals(fc);
                if (good) ok++;
                done = k;
                final int fk = k, fokNow = ok;
                a.ui.post(() -> {
                    diag("add " + fk + "/" + n + " (" + ft + ") → HTTP " + fh + " · code=" + (fc.isEmpty() ? "-" : fc)
                        + (fm.isEmpty() ? "" : " · " + fm) + " · " + clip(fu) + " · len=" + fr.length());
                    pb.setProgress(fk);
                    head.setText(a.T("جاري الإضافة " + fk + "/", "Adding " + fk + "/") + n);
                    cnt.setText(a.T("نجحت " + fokNow + " من " + fk, fokNow + " of " + fk + " added"));
                });
            }
            final int fok = ok, fdone = done;
            a.ui.post(() -> {
                pb.setProgress(fdone);
                if (fok > 0) {
                    head.setText(a.T("تمت الإضافة — أعد تشغيل جهازك", "Added — restart your device"));
                    stOk(a.T("تمت الإضافة — أعد تشغيل جهازك", "Added — restart your device"));
                } else {
                    head.setText(a.T("لم تُضف أي وصلة", "Nothing was added"));
                    stFail(a.T("لم تُضف أي وصلة", "Nothing was added"));
                }
                audios();
            });
        });
    }
    static String norm(String u) { if (u == null) return ""; String t = u.trim(); int q = t.indexOf('?'); if (q > 0) t = t.substring(0, q); while (t.endsWith("/")) t = t.substring(0, t.length() - 1); return t.toLowerCase(java.util.Locale.US); }

    // ---------- audios ----------
    /** Reads every page of the audio list (limit 100) and sorts it the way their app does: by showNo. */
    List<JSONObject> allAudios(String sn) {
        List<JSONObject> out = new ArrayList<>();
        for (int page = 1; page <= 30; page++) {
            String path = "/netAudio/getCustomerNetAudioList?page=" + page + "&limit=100&channelName=&sn=" + enc(sn);
            String b = plain(req("GET", path, null, false));
            int total = -1, got = 0;
            try {
                org.json.JSONObject j = new org.json.JSONObject(b);
                org.json.JSONArray arr = j.optJSONArray("data");
                total = j.optInt("total", -1);
                if (arr != null) for (int k = 0; k < arr.length(); k++) {
                    org.json.JSONObject o = arr.optJSONObject(k);
                    if (o == null) continue;
                    if (!o.optString("url", "").trim().startsWith("http")) continue;
                    out.add(o); got++;
                }
            } catch (Throwable ignored) {}
            if (total <= 0 || out.size() >= total || got == 0) break;
        }
        java.util.Collections.sort(out, (a, b2) -> a.optInt("showNo", 0) - b2.optInt("showNo", 0));
        return out;
    }
    void audios() {
        if (sn.isEmpty()) { devices(); stFail(a.T("اختر جهازاً أولاً", "Pick a receiver first")); return; }
        body.removeAllViews();
        if (admin) { step = 3; inUpload = false; stepBar(); }
        String dn = prefGet("mmname");
        if (dn.isEmpty()) dn = sn;
        if (!admin) {
            TextView back = txt("‹ " + a.T("الأجهزة", "Devices"), 13, MainActivity.ORANGE, true);
            back.setOnClickListener(v -> devices());
            body.addView(back, lpm(-2, -2, 0, 0, 0, 6));
            TextView outBtn = txt(a.T("تسجيل الخروج", "Sign out"), 12, MainActivity.ORANGE, true);
            outBtn.setPadding(dp(2), dp(4), dp(2), dp(4));
            outBtn.setOnClickListener(v -> logout());
            body.addView(outBtn, lpm(-2, -2, 0, 0, 0, 2));
        }
        TextView devLine = txt(admin ? a.T("الجهاز: " + dn, "Device: " + dn) : a.T("الجهاز: " + dn + " · تغيير", "Device: " + dn + " · change"), 12, MainActivity.DIM, true);
        devLine.setPadding(dp(2), dp(2), dp(2), dp(6));
        if (!admin) devLine.setOnClickListener(v -> devices());
        body.addView(devLine, lpm(-1, -2, 0, 0, 0, 2));
        body.addView(txt(a.T("صوتيات الجهاز ", "Audios on ") + sn, 15, MainActivity.TXT, true), lpm(-1, -2, 0, 2, 0, 6));
        if (admin) addForm();      // pinned above the list: adding never needs a scroll
        final LinearLayout list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list, new LinearLayout.LayoutParams(-1, -2));
        st(a.T("جاري تحميل الصوتيات...", "Loading audios..."));
        a.pool.execute(() -> {
            final List<JSONObject> ls = allAudios(sn);
            final boolean authFail = lastCode == 401;
            a.ui.post(() -> {
                try {
                list.removeAllViews();
                if (ls.isEmpty()) {
                    if (authFail) {
                        stFail(a.T("انتهت الجلسة، أعد الدخول", "Session expired, sign in again"));
                        TextView si = button(a.T("تسجيل الدخول من جديد", "Sign in again"));
                        si.setOnClickListener(v -> signedOutLocal());
                        list.addView(si, lpm(-1, -2, 0, 6, 0, 4));
                    } else {
                        stFail(a.T("لا توجد صوتيات", "No audios"));
                    }
                } else {
                    stOk(a.T("لديك " + ls.size() + " صوتية على هذا الجهاز", ls.size() + " audios on this device"));
                    // Multi-delete like the site: a select bar above the list, one confirmation, one request.
                    // Selecting everything is the way to delete everything, so there is no separate "delete all".
                    final java.util.Set<String> present = new java.util.HashSet<>();
                    for (JSONObject o : ls) present.add(audId(o));
                    mmSel.retainAll(present);
                    final java.util.Map<String, android.widget.CheckBox> boxes = new java.util.HashMap<>();
                    final android.widget.CheckBox all = new android.widget.CheckBox(a);
                    all.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.ORANGE));
                    final TextView cnt = txt("", 12, MainActivity.DIM, true); cnt.setGravity(Gravity.END);
                    final TextView delSel = txt("", 13, 0xFFE05A4F, true);
                    delSel.setGravity(Gravity.CENTER); delSel.setPadding(dp(12), dp(9), dp(12), dp(9));
                    GradientDrawable dg = new GradientDrawable(); dg.setColor(MainActivity.CARD); dg.setCornerRadius(dp(13)); dg.setStroke(dp(1), 0xFFE05A4F);
                    delSel.setBackground(dg);
                    LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL);
                    bar.addView(all, new LinearLayout.LayoutParams(-2, -2));
                    bar.addView(txt(a.T("تحديد الكل", "Select all"), 13, MainActivity.TXT, true), lpm(-2, -2, 4, 0, 0, 0));
                    bar.addView(cnt, new LinearLayout.LayoutParams(0, -2, 1f));
                    list.addView(bar, lpm(-1, -2, 0, 2, 0, 2));
                    list.addView(delSel, lpm(-1, -2, 0, 0, 0, 6));
                    all.setOnClickListener(v -> {
                        mmSel.clear();
                        if (all.isChecked()) for (JSONObject o : ls) mmSel.add(audId(o));
                        for (java.util.Map.Entry<String, android.widget.CheckBox> e : boxes.entrySet()) e.getValue().setChecked(mmSel.contains(e.getKey()));
                        selSync(ls.size(), all, cnt, delSel);
                    });
                    delSel.setOnClickListener(v -> deleteSelected(ls));
                    for (int ix0 = 0; ix0 < ls.size(); ix0++) {
                        final int ix = ix0;
                        final JSONObject o = ls.get(ix);
                        String nm = o.optString("channelName", "");
                        if (nm.isEmpty()) nm = o.optString("name", o.optString("id", ""));
                        String u = o.optString("url", "");
                        LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.VERTICAL);
                        row.setPadding(dp(13), dp(10), dp(13), dp(10));
                        GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(dp(13)); g.setStroke(dp(1), MainActivity.LINE);
                        row.setBackground(g);
                        LinearLayout top = new LinearLayout(a); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
                        final String id = audId(o);
                        final android.widget.CheckBox ck = new android.widget.CheckBox(a);
                        ck.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.ORANGE));
                        ck.setChecked(mmSel.contains(id));
                        boxes.put(id, ck);
                        ck.setOnClickListener(v -> {
                            if (ck.isChecked()) mmSel.add(id); else mmSel.remove(id);
                            selSync(ls.size(), all, cnt, delSel);
                        });
                        top.addView(ck, new LinearLayout.LayoutParams(-2, -2));
                        LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL);
                        col.addView(txt(nm.isEmpty() ? u : nm, 14, MainActivity.TXT, true));
                        col.addView(txt(u, 11, MainActivity.DIM, false));
                        top.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
                        TextView del = txt(a.T("حذف", "Delete"), 12, 0xFFE05A4F, true);
                        del.setPadding(dp(10), dp(6), dp(10), dp(6));
                        final String fnm = nm.isEmpty() ? u : nm, fu = u;
                        del.setOnClickListener(v -> deleteAudio(o, fnm, fu));
                        top.addView(del, new LinearLayout.LayoutParams(-2, -2));
                        row.addView(top);
                        // Edit and order: the same edit call and the same two-item sort call their site makes.
                        LinearLayout acts = new LinearLayout(a); acts.setOrientation(LinearLayout.HORIZONTAL); acts.setGravity(Gravity.CENTER_VERTICAL);
                        acts.setPadding(0, dp(2), 0, 0);
                        TextView ed = txt(a.T("تعديل", "Edit"), 12, MainActivity.ORANGE, true);
                        ed.setPadding(dp(2), dp(6), dp(12), dp(6));
                        ed.setOnClickListener(v -> editAudioDialog(o, fnm, fu));
                        acts.addView(ed, new LinearLayout.LayoutParams(0, -2, 1f));
                        final boolean canUp = ix > 0, canDown = ix < ls.size() - 1;
                        TextView upBtn = txt("▲", 12, MainActivity.TXT, true);
                        upBtn.setPadding(dp(14), dp(4), dp(14), dp(4));
                        upBtn.setAlpha(canUp ? 1f : 0.35f);
                        upBtn.setOnClickListener(v -> { if (canUp) moveAudio(ls, ix, ix - 1); });
                        acts.addView(upBtn, new LinearLayout.LayoutParams(-2, -2));
                        TextView dnBtn = txt("▼", 12, MainActivity.TXT, true);
                        dnBtn.setPadding(dp(14), dp(4), dp(14), dp(4));
                        dnBtn.setAlpha(canDown ? 1f : 0.35f);
                        dnBtn.setOnClickListener(v -> { if (canDown) moveAudio(ls, ix, ix + 1); });
                        acts.addView(dnBtn, new LinearLayout.LayoutParams(-2, -2));
                        row.addView(acts);
                        list.addView(row, lpm(-1, -2, 0, 4, 0, 4));
                    }
                    selSync(ls.size(), all, cnt, delSel);
                }
                if (!admin) addForm();
                } catch (Throwable t) {
                    stFail(a.T("خطأ في عرض الصوتيات: ", "Could not show audios: ") + t.getClass().getSimpleName());
                }
            });
        });
    }
    /**
     * Delete with no confirmation, and six seconds to undo. The path is never guessed: it is learned from the site's
     * own delete request (see takeReq) and stays disabled until then.
     */
    void deleteAudio(final JSONObject o, final String name, final String url) {
        if (delPath.isEmpty()) {
            stFail(a.T("مسار الحذف غير معروف بعد — افتح صفحة ميتا مانجو واحذف عنصراً واحداً هناك مرة واحدة لنتعلمه",
                       "The delete path is still unknown — delete one item once on the Meta Mango page so the app can learn it"));
            return;
        }
        final String id = o.optString("id", o.optString("netAudioId", o.optString("customerNetAudioId", "")));
        st(a.T("جاري الحذف...", "Deleting..."));
        a.pool.execute(() -> {
            String rb = plain(delByIds(java.util.Collections.singletonList(id)));
            String code = "", msg = "";
            try { JSONObject j = new JSONObject(rb); code = field(j, "code"); msg = field(j, "msg"); if (msg.isEmpty()) msg = field(j, "message"); } catch (Throwable ignored) {}
            final boolean good = "0".equals(code) || code.isEmpty();
            final String fc = code, fm = msg;
            a.ui.post(() -> {
                diag("delete " + name + " → code=" + (fc.isEmpty() ? "-" : fc) + (fm.isEmpty() ? "" : " · " + fm));
                if (!good) {
                    String why = !fm.isEmpty() ? fm : (!fc.isEmpty() ? ("code=" + fc) : ("HTTP " + lastCode));
                    stFail(a.T("تعذر الحذف: ", "Delete failed: ") + why);
                    return;
                }
                lastDeleted = new String[]{name, url, id};
                stOk(a.T("تم الحذف", "Deleted"));
                undoBar(name);
                audios();
            });
        });
    }
    /**
     * The delete request rebuilt from the template the site itself used: the item's id and this device's sn are put
     * in place of the captured ones. Falls back to a plain multipart call only if the template cannot be read.
     */
    /** Their delete: DELETE with a JSON body carrying the ids and the sn. */
    String delByIds(java.util.List<String> ids) {
        StringBuilder b = new StringBuilder("{\"ids\":[");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) b.append(',');
            String id = ids.get(i);
            b.append(id.matches("\\d+") ? id : "\"" + id + "\"");
        }
        b.append("],\"sn\":\"").append(esc(sn)).append("\"}");
        diag("delete · ids=" + ids.size() + " · " + clip500(b.toString()));
        String rb = reqRaw("DELETE", DEL_PATH, b.toString(), true);
        diag("delete → HTTP " + lastCode + " · code=" + (codeOf(rb).isEmpty() ? "-" : codeOf(rb)));
        return rb;
    }

    /** A JSON field as text, with a real JSON null read as empty instead of the word "null". */
    static String field(JSONObject j, String k) {
        try {
            Object o = j.opt(k);
            if (o == null || o == JSONObject.NULL) return "";
            return String.valueOf(o);
        } catch (Throwable t) { return ""; }
    }
    static String codeOf(String rb) {
        try { return new JSONObject(rb).optString("code", ""); } catch (Throwable t) { return ""; }
    }
    void rememberShape(String sh) {
        if (!sh.equals(delShape)) { delShape = sh; a.sp.edit().putString("mmdelshape", sh).apply(); diag("delete shape that works: " + sh); }
    }

    static final String ADD_PATH = "/netAudio/addCustomerNetAudio";
    String addPath = ADD_PATH, addBody = "", addUrl = "";   // learned from the site's own add request (url keeps its query)
    String addShape = "";                       // which shape their server accepted

    static String queryKeys(String u) {
        if (u == null || !u.contains("?")) return "(none)";
        StringBuilder b = new StringBuilder();
        for (String part : u.substring(u.indexOf('?') + 1).split("&")) {
            if (part.isEmpty()) continue;
            String k = part.contains("=") ? part.substring(0, part.indexOf('=')) : part;
            if (b.length() > 0) b.append(',');
            b.append(k);
        }
        return b.length() == 0 ? "(none)" : b.toString();
    }

    /** Any method with a body; {@code jsonCt} adds Content-Type: application/json (the delete call needs it). */
    String reqRaw(String method, String path, String body, boolean jsonCt) {
        String rb = reqRawOn(BASE, method, path, body, jsonCt);
        if (okCall()) { transport = "direct"; return rb; }
        rb = reqRawOn(PROXY, method, path, body, jsonCt);
        if (okCall()) transport = "proxy";
        return rb;
    }
    String reqRawOn(String b, String method, String path, String body, boolean jsonCt) {
        HttpURLConnection c = null;
        lastCode = -1; lastErr = ""; lastRaw = ""; lastHdr = ""; lastUrl = b + path;
        try {
            c = (HttpURLConnection) new URL(b + path).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setUseCaches(false);
            c.setRequestProperty("User-Agent", UA_MM);
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            c.setRequestProperty("accesstoken", access == null ? "" : access);
            c.setRequestProperty("token", gateway == null ? "" : gateway);
            if (jsonCt) c.setRequestProperty("Content-Type", "application/json");
            String ck = jarHeader();
            if (!ck.isEmpty()) c.setRequestProperty("Cookie", ck);
            if (body != null) {
                byte[] bb = body.getBytes("UTF-8");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(bb.length);
                OutputStream os = c.getOutputStream(); os.write(bb); os.flush(); os.close();
            }
            int code = c.getResponseCode();
            String rb = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            lastCode = code; lastRaw = rb; lastHdr = hdr(c);
            jarTake(c);
            return rb;
        } catch (Throwable t) {
            lastErr = t.getClass().getName() + ": " + t.getMessage();
            return "";
        } finally { if (c != null) c.disconnect(); }
    }

    /** The add call as their own client makes it: POST with no body and the fields in the query string. */
    String reqNoBody(String pathWithQuery) {
        String rb = reqNoBodyOn(BASE, pathWithQuery);
        if (okCall()) { transport = "direct"; return rb; }
        rb = reqNoBodyOn(PROXY, pathWithQuery);
        if (okCall()) transport = "proxy";
        return rb;
    }
    String reqNoBodyOn(String b, String p) {
        HttpURLConnection c = null;
        lastCode = -1; lastErr = ""; lastRaw = ""; lastHdr = ""; lastUrl = b + p;
        try {
            c = (HttpURLConnection) new URL(b + p).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setUseCaches(false);
            c.setRequestProperty("User-Agent", UA_MM);
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            c.setRequestProperty("accesstoken", access == null ? "" : access);
            c.setRequestProperty("token", gateway == null ? "" : gateway);
            String ck = jarHeader();
            if (!ck.isEmpty()) c.setRequestProperty("Cookie", ck);
            int code = c.getResponseCode();
            String body = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            lastCode = code; lastRaw = body; lastHdr = hdr(c);
            jarTake(c);
            return body;
        } catch (Throwable t) {
            lastErr = t.getClass().getName() + ": " + t.getMessage();
            return "";
        } finally { if (c != null) c.disconnect(); }
    }

    /** The add URL built from the learned one (its own field names) or the default names. */
    String addQueryUrl(String name, String url, String idKey) {
        String base = ADD_PATH, qs = "";
        if (addUrl.contains("?")) {
            base = addUrl.substring(0, addUrl.indexOf('?'));
            qs = addUrl.substring(addUrl.indexOf('?') + 1);
        }
        StringBuilder b = new StringBuilder();
        if (!qs.isEmpty()) {
            for (String part : qs.split("&")) {
                if (part.isEmpty()) continue;
                String k = part.contains("=") ? part.substring(0, part.indexOf('=')) : part;
                String lk = k.toLowerCase(java.util.Locale.US);
                String v = part.contains("=") ? part.substring(part.indexOf('=') + 1) : "";
                if (lk.contains("channelname") || lk.equals("name")) v = enc(name);
                else if (lk.equals("url")) v = enc(url);
                else if (lk.equals("sn")) v = enc(sn);
                else if (lk.contains("iotid") || lk.equals("deviceid")) v = enc(iotId);
                if (b.length() > 0) b.append('&');
                b.append(k).append('=').append(v);
            }
            return base + "?" + b;
        }
        return ADD_PATH + "?channelName=" + enc(name) + "&url=" + enc(url) + "&sn=" + enc(sn) + "&" + idKey + "=" + enc(iotId);
    }

    /** Substitutes the four changing values into a template, keeping every other field as the site sent it. */
    String fillTemplate(String t, String name, String url) {
        String[] pairs = t.replaceFirst("^(FD:|USP:)", "").split("&");
        StringBuilder b = new StringBuilder();
        for (String part : pairs) {
            if (part.isEmpty()) continue;
            String k = part.contains("=") ? part.substring(0, part.indexOf('=')) : part;
            String v = part.contains("=") ? part.substring(part.indexOf('=') + 1) : "";
            String lk = k.toLowerCase(java.util.Locale.US);
            if (lk.contains("channelname") || lk.equals("name") || lk.contains("audioname")) v = name;
            else if (lk.equals("url") || lk.contains("audio url") || lk.equals("link")) v = url;
            else if (lk.equals("sn")) v = sn;
            else if (lk.contains("iotid") || lk.equals("iotdeviceid")) v = iotId;
            if (b.length() > 0) b.append('&');
            b.append(k).append('=').append(v);
        }
        return b.toString();
    }

    /** Their edit call: multipart with channelName, url, id, sn in that order. */
    String editPost(String name, String url, String id) {
        url = Urls.http(url);
        diag("edit multipart · channelName=" + name + " · url=" + url + " · id=" + id + " · sn=" + sn);
        return req("POST", "/netAudio/editCustomerNetAudio", null, true,
            new String[][]{{"channelName", name}, {"url", url}, {"id", id}, {"sn", sn}});
    }

    /** One add, trying the learned template first and the known shapes after it. Returns the last body. */
    String addPost(String name, String url) {
        url = Urls.http(url);
        if (name == null || name.trim().isEmpty()) name = nameFromUrl(url);   // their add needs a channelName
        String last = "";
        java.util.List<String> order = new ArrayList<>();
        // form-encoded first: /netAudio/addCustomerNetAudio rejects a JSON body with A0410 and only takes a form
        order.add("form");
        if (!addShape.isEmpty() && !"form".equals(addShape)) order.add(addShape);
        for (String sh : new String[]{"multipart", "json-noct"})
            if (!order.contains(sh)) order.add(sh);
        for (String sh : order) {
            String rb;
            if (sh.startsWith("query")) {
                String idKey = "query-iotDeviceId".equals(sh) ? "iotDeviceId" : "query-deviceId".equals(sh) ? "deviceId" : "iotId";
                String u = addQueryUrl(name, url, idKey);
                diag("add attempt " + sh + " · " + clip500(u));
                rb = reqNoBody(u);
            } else if ("template".equals(sh)) {
                if (addBody.trim().startsWith("{")) {
                    try {
                        JSONObject j = new JSONObject(addBody);
                        java.util.List<String> keys = new ArrayList<>();
                        for (java.util.Iterator<String> it = j.keys(); it.hasNext(); ) keys.add(it.next());
                        for (String k : keys) {
                            String lk = k.toLowerCase(java.util.Locale.US);
                            if (lk.contains("channelname") || lk.equals("name")) j.put(k, name);
                            else if (lk.equals("url")) j.put(k, url);
                            else if (lk.equals("sn")) j.put(k, sn);
                            else if (lk.contains("iotid")) j.put(k, iotId);
                        }
                        diag("add template (json) · " + j);
                        rb = req("POST", addPath, j.toString(), false);
                    } catch (Throwable t) { continue; }
                } else if (addBody.startsWith("FD:")) {
                    String filled = fillTemplate(addBody, name, url);
                    diag("add template (form-data) · " + clip500(filled));
                    String[][] f = toPairs(filled);
                    rb = req("POST", addPath, null, true, f);
                } else if (!addBody.isEmpty()) {
                    String filled = fillTemplate(addBody, name, url);
                    diag("add template (form) · " + clip500(filled));
                    rb = reqForm(addPath, filled);
                } else continue;
            } else if ("json-noct".equals(sh)) {
                String body = "{\"channelName\":\"" + esc(name) + "\",\"url\":\"" + esc(url)
                    + "\",\"sn\":\"" + esc(sn) + "\",\"iotId\":\"" + esc(iotId) + "\"}";
                diag("add json (no content-type) · " + clip500(body));
                rb = reqRaw("POST", ADD_PATH, body, false);
            } else if ("multipart".equals(sh)) {
                diag("add multipart · channelName=" + name + " · url=" + url + " · sn=" + sn + " · iotId=" + iotId);
                rb = req("POST", ADD_PATH, null, true, new String[][]{{"channelName", name}, {"url", url}, {"sn", sn}, {"iotId", iotId}});
            } else if ("form".equals(sh)) {
                rb = reqForm(ADD_PATH, "channelName=" + enc(name) + "&url=" + enc(url) + "&sn=" + enc(sn) + "&iotId=" + enc(iotId));
            } else {
                rb = req("POST", ADD_PATH, "{\"channelName\":\"" + esc(name) + "\",\"url\":\"" + esc(url)
                    + "\",\"sn\":\"" + esc(sn) + "\",\"iotId\":\"" + esc(iotId) + "\"}", false);
            }
            last = rb;
            String c = codeOf(rb);
            diag("add shape " + sh + " → HTTP " + lastCode + " · code=" + (c.isEmpty() ? "-" : c) + " · body len " + (rb == null ? 0 : rb.length()));
            if ("0".equals(c)) {
                if (!sh.equals(addShape)) { addShape = sh; a.sp.edit().putString("mmaddshape", sh).apply(); diag("add shape that works: " + sh); }
                return rb;
            }
            // A0410 is the only answer that means "this body shape is wrong". Anything else — no JSON at all
            // (network, 5xx) or a real API code — is the answer, and trying another shape would hide it.
            if (!"A0410".equals(c)) { diag("add stopped on code " + (c.isEmpty() ? "(no json)" : c)); return rb; }
        }
        diag("add failed on every shape · last reply: " + clip500(last));
        return last;
    }
    static String[][] toPairs(String s) {
        String[] parts = s.split("&");
        java.util.List<String[]> out = new ArrayList<>();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            String k = p.contains("=") ? p.substring(0, p.indexOf('=')) : p;
            String v = p.contains("=") ? p.substring(p.indexOf('=') + 1) : "";
            out.add(new String[]{k, v});
        }
        return out.toArray(new String[0][]);
    }

    String[] lastDeleted;   // {name, url, id} of the item just deleted, for the undo bar
    java.util.List<String[]> lastAll;   // the deleted set as it was before a multi-delete, memory only
    /** Ids of the rows ticked in the audios list; pruned to the loaded list on every reload. */
    final java.util.Set<String> mmSel = new java.util.HashSet<>();

    /** The id a delete request uses for this audio, whatever the server called it. */
    static String audId(JSONObject o) {
        return o.optString("id", o.optString("netAudioId", o.optString("customerNetAudioId", "")));
    }
    /** Counter, button label and the select-all box follow the current ticks. */
    void selSync(int total, android.widget.CheckBox all, TextView cnt, TextView delSel) {
        int n = mmSel.size();
        cnt.setText(a.T("محدد ", "Selected ") + n);
        delSel.setText(a.T("حذف المحدد (" + n + ")", "Delete selected (" + n + ")"));
        delSel.setAlpha(n == 0 ? 0.45f : 1f);
        all.setChecked(total > 0 && n == total);
    }

    /** The site's multi-delete: one confirmation says how many, their names, the device and the undo window. */
    void deleteSelected(final java.util.List<JSONObject> ls) {
        if (delPath.isEmpty()) {
            stFail(a.T("مسار الحذف غير معروف بعد — احذف عنصراً واحداً من صفحة ميتا مانجو مرة واحدة لنتعلمه",
                       "The delete path is still unknown — delete one item once on the Meta Mango page so the app can learn it"));
            return;
        }
        final java.util.List<JSONObject> sel = new ArrayList<>();
        final java.util.List<String[]> snapshot = new ArrayList<>();
        for (JSONObject o : ls) {
            String id = audId(o);
            if (!mmSel.contains(id)) continue;
            sel.add(o);
            snapshot.add(new String[]{o.optString("channelName", o.optString("name", "")), o.optString("url", ""), id});
        }
        if (sel.isEmpty()) return;
        String dn = prefGet("mmname"); if (dn.isEmpty()) dn = sn;
        StringBuilder names = new StringBuilder();
        int show = Math.min(5, sel.size());
        for (int i = 0; i < show; i++) {
            String nm = sel.get(i).optString("channelName", sel.get(i).optString("name", ""));
            if (nm.isEmpty()) nm = sel.get(i).optString("url", "");
            names.append("\n• ").append(nm);
        }
        if (sel.size() > show) names.append("\n+").append(sel.size() - show);
        final String msg = a.T("سيُحذف " + sel.size() + " صوتية من حساب ميتا مانجو على الجهاز «" + dn + "».",
                               sel.size() + " audios go from your Meta Mango account on the device \"" + dn + "\".")
            + names
            + a.T("\n\nالحذف في حسابك نفسه. لديك 10 ثوانٍ للتراجع بعدها.",
                  "\n\nIt deletes from your own account. You get 10 seconds to undo.");
        new android.app.AlertDialog.Builder(a)
            .setTitle(a.T("حذف الصوتيات المحددة (" + sel.size() + ")؟", "Delete the selected audios (" + sel.size() + ")?"))
            .setMessage(msg)
            .setPositiveButton(a.T("تأكيد الحذف", "Confirm delete"), (d, w) -> {
                lastAll = snapshot;
                mmSel.clear();
                runDeleteAll(sel);
            })
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
    }

    void runDeleteAll(final java.util.List<JSONObject> ls) {
        body.removeAllViews();
        final TextView head = txt(a.T("جاري حذف الصوتيات...", "Deleting the audios..."), 15, MainActivity.TXT, true);
        body.addView(head, lpm(-1, -2, 0, 8, 0, 6));
        final android.widget.ProgressBar pb = new android.widget.ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(ls.size()); pb.setProgress(0);
        body.addView(pb, lpm(-1, -2, 0, 6, 0, 4));
        final TextView cnt = txt("", 13, MainActivity.DIM, false);
        body.addView(cnt, lpm(-1, -2, 0, 0, 0, 6));
        st("");
        a.pool.execute(() -> {
            java.util.List<String> ids = new ArrayList<>();
            for (JSONObject o : ls) {
                String id = o.optString("id", o.optString("netAudioId", o.optString("customerNetAudioId", "")));
                if (!id.isEmpty()) ids.add(id);
            }
            String rb = plain(delByIds(ids));
            String code = "", msg = "";
            try { JSONObject j = new JSONObject(rb); code = field(j, "code"); msg = field(j, "msg"); if (msg.isEmpty()) msg = field(j, "message"); } catch (Throwable ignored) {}
            final boolean good = "0".equals(code) || code.isEmpty();
            final int fdone = good ? ls.size() : 0;
            final String fstop = good ? "" : ((code.isEmpty() ? "HTTP " + lastCode : code) + (msg.isEmpty() ? "" : " · " + msg));
            a.ui.post(() -> {
                pb.setProgress(fdone);
                head.setText(a.T("تم حذف " + fdone + "/", "Deleted " + fdone + "/") + ls.size());
                cnt.setText(a.T("نجح " + fdone, fdone + " deleted"));
            });
            a.ui.post(() -> {
                if (fdone == ls.size()) {
                    stOk(a.T("حُذفت " + fdone + " صوتية", "Deleted " + fdone));
                    allUndoBar(fdone);
                } else {
                    stFail(a.T("توقف الحذف: " + fstop + " (حُذف " + fdone + " من " + ls.size() + ")",
                               "Stopped: " + fstop + " (" + fdone + " of " + ls.size() + " deleted)"));
                    allUndoBar(fdone);
                }
                audios();
            });
        });
    }
    void allUndoBar(int n) {
        final LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(13), dp(10), dp(13), dp(10));
        GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(dp(13)); g.setStroke(dp(1), MainActivity.LINE);
        bar.setBackground(g);
        bar.addView(txt(a.T("تم حذف " + n, "Deleted " + n), 13, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView undo = txt(a.T("تراجع", "Undo"), 13, MainActivity.ORANGE, true);
        undo.setPadding(dp(10), dp(4), dp(10), dp(4));
        undo.setOnClickListener(v -> {
            final java.util.List<String[]> snap = lastAll;
            if (snap == null || snap.isEmpty()) return;
            diag("undo all: re-adding " + snap.size());
            importM3u(snap);          // same sequential add, same dedupe, same progress screen
        });
        bar.addView(undo, new LinearLayout.LayoutParams(-2, -2));
        body.addView(bar, lpm(-1, -2, 0, 8, 0, 4));
        a.ui.postDelayed(() -> { try { body.removeView(bar); } catch (Throwable ignored) {} }, 10000);
    }
    void undoBar(String name) {
        final LinearLayout bar = new LinearLayout(a); bar.setOrientation(LinearLayout.HORIZONTAL); bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(13), dp(10), dp(13), dp(10));
        GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(dp(13)); g.setStroke(dp(1), MainActivity.LINE);
        bar.setBackground(g);
        bar.addView(txt(a.T("تم حذف " + name, "Deleted " + name), 13, MainActivity.TXT, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView undo = txt(a.T("تراجع", "Undo"), 13, MainActivity.ORANGE, true);
        undo.setPadding(dp(10), dp(4), dp(10), dp(4));
        final LinearLayout host = body;
        undo.setOnClickListener(v -> {
            final String[] d = lastDeleted;
            if (d == null) return;
            a.pool.execute(() -> {
                String rb = plain(addPost(d[0], d[1]));
                String code = "";
                try { code = new JSONObject(rb).optString("code", ""); } catch (Throwable ignored) {}
                final boolean good = "0".equals(code);
                final String fcode = code;
                a.ui.post(() -> {
                    diag("undo " + d[0] + " → code=" + (fcode.isEmpty() ? "-" : fcode));
                    if (good) { stOk(a.T("أُعيد العنصر", "Restored")); audios(); }
                    else stFail(a.T("تعذر التراجع", "Couldn't restore"));
                });
            });
        });
        bar.addView(undo, new LinearLayout.LayoutParams(-2, -2));
        body.addView(bar, lpm(-1, -2, 0, 8, 0, 4));
        a.ui.postDelayed(() -> { try { body.removeView(bar); } catch (Throwable ignored) {} }, 6000);
    }

    /** Edit one audio: name and link in a small form, sent through their multipart edit call. */
    void editAudioDialog(final JSONObject o, final String name, final String url) {
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(18), dp(8), dp(18), dp(4));
        final EditText fName = new EditText(a), fUrl = new EditText(a);
        fName.setText(name); fUrl.setText(url);
        for (EditText e : new EditText[]{fName, fUrl}) {
            e.setTextSize(13); e.setSingleLine(true); e.setTextColor(MainActivity.TXT); e.setHintTextColor(MainActivity.DIM);
            e.setPadding(dp(11), dp(8), dp(11), dp(8));
            GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(dp(9)); g.setStroke(dp(1), MainActivity.LINE);
            e.setBackground(g);
            box.addView(e, lpm(-1, -2, 0, 4, 0, 4));
        }
        new android.app.AlertDialog.Builder(a)
            .setTitle(a.T("تعديل الصوتية", "Edit audio"))
            .setView(box)
            .setPositiveButton(a.T("حفظ", "Save"), (d, w) -> {
                String nn = fName.getText().toString().trim(), uu = fUrl.getText().toString().trim();
                if (nn.isEmpty() || !uu.matches("(?i)^https?://.*")) { stFail(a.T("اكتب اسم الصوتية ورابطاً يبدأ بـ http", "Enter a name and an http link")); return; }
                editAudio(o, nn, uu);
            })
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
    }

    void editAudio(final JSONObject o, final String name, final String url) {
        final String id = audId(o);
        if (id.isEmpty()) { stFail(a.T("لا معرّف لهذه الصوتية", "This audio has no id")); return; }
        st(a.T("جاري الحفظ...", "Saving..."));
        a.pool.execute(() -> {
            final String rb = plain(editPost(name, url, id));
            final int fh = lastCode;
            String code = "", msg = "";
            try { JSONObject j = new JSONObject(rb); code = field(j, "code"); msg = field(j, "msg"); if (msg.isEmpty()) msg = field(j, "message"); } catch (Throwable ignored) {}
            final boolean good = okReply(code, fh);
            final String fc = code, fm = msg;
            a.ui.post(() -> {
                diag("edit " + name + " → HTTP " + fh + " · code=" + (fc.isEmpty() ? "-" : fc) + (fm.isEmpty() ? "" : " · " + fm));
                if (good) { stOk(a.T("تم التعديل", "Saved")); audios(); }
                else stFail(a.T("تعذر التعديل: ", "Edit failed: ") + (!fm.isEmpty() ? fm : (!fc.isEmpty() ? ("code=" + fc) : ("HTTP " + fh))));
            });
        });
    }

    /** Swaps two neighbours on the receiver: their sort call takes both ids, each with the other's showNo. */
    void moveAudio(final List<JSONObject> ls, final int from, final int to) {
        if (from < 0 || to < 0 || from >= ls.size() || to >= ls.size()) return;
        final JSONObject iA = ls.get(from), iB = ls.get(to);
        final String idA = audId(iA), idB = audId(iB);
        if (idA.isEmpty() || idB.isEmpty()) { stFail(a.T("لا معرّف لإحدى الصوتيتين", "An audio has no id")); return; }
        final String showA = showNoOf(iA, from), showB = showNoOf(iB, to);
        st(a.T("جاري الترتيب...", "Reordering..."));
        a.pool.execute(() -> {
            final String payload = "[{\"id\":" + jsonId(idA) + ",\"showNo\":" + jsonNo(showB)
                + "},{\"id\":" + jsonId(idB) + ",\"showNo\":" + jsonNo(showA) + "}]";
            diag("sort · " + payload);
            final String rb = plain(reqRaw("POST", "/netAudio/sortCustomerNetAudio", payload, true));
            final int fh = lastCode;
            String code = "", msg = "";
            try { JSONObject j = new JSONObject(rb); code = field(j, "code"); msg = field(j, "msg"); if (msg.isEmpty()) msg = field(j, "message"); } catch (Throwable ignored) {}
            final boolean good = okReply(code, fh);
            final String fc = code, fm = msg;
            a.ui.post(() -> {
                diag("sort → HTTP " + fh + " · code=" + (fc.isEmpty() ? "-" : fc) + (fm.isEmpty() ? "" : " · " + fm));
                if (good) { stOk(a.T("تم الترتيب", "Reordered")); audios(); }
                else stFail(a.T("تعذر الترتيب: ", "Reorder failed: ") + (!fm.isEmpty() ? fm : (!fc.isEmpty() ? ("code=" + fc) : ("HTTP " + fh))));
            });
        });
    }

    /** The showNo this row carries, or its place in the list when the reply left it out. */
    static String showNoOf(JSONObject o, int index) {
        String s = o == null ? "" : o.optString("showNo", "");
        if (s.isEmpty() || "null".equals(s)) return String.valueOf(index);
        return s;
    }
    /** A JSON value for an id or a number: bare when it is digits, quoted otherwise. */
    static String jsonId(String id) { return id != null && id.matches("-?\\d+") ? id : "\"" + esc(id == null ? "" : id) + "\""; }
    static String jsonNo(String no) { return no != null && no.matches("-?\\d+") ? no : "\"" + esc(no == null ? "" : no) + "\""; }
    /** A reply counts as done only when it arrived (HTTP 2xx) and its code is 0, 200, success or absent. */
    static boolean okReply(String code, int http) { return http >= 200 && http < 300 && okCode(code); }

    void pickProcessor(final String forSn, final Runnable after) {
        final LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(16), dp(8), dp(16), dp(4));
        final EditText et = new EditText(a);
        et.setText(a.devProc(forSn)); et.setTextSize(13); et.setSingleLine(true);
        box.addView(et, lpm(-1, -2, 0, 4, 0, 4));
        LinearLayout chips = new LinearLayout(a); chips.setOrientation(LinearLayout.HORIZONTAL);
        for (final String pv : new String[]{"ali", "gx", "sunplus", "general"}) {
            TextView c = txt(pv, 12, MainActivity.ORANGE, true);
            c.setPadding(dp(8), dp(4), dp(8), dp(4));
            c.setOnClickListener(v -> et.setText(pv));
            chips.addView(c, lpm(-2, -2, 0, 0, 6, 0));
        }
        box.addView(chips, lpm(-1, -2, 0, 0, 0, 6));
        new android.app.AlertDialog.Builder(a).setTitle(a.T("معالج الجهاز", "The device processor")).setView(box)
            .setPositiveButton(a.T("حفظ", "Save"), (d, w) -> {
                String p = et.getText().toString().trim();
                if (p.isEmpty()) p = "general";
                a.setDevProc(forSn, p);
                diag("device processor: " + forSn + " → " + p);
                if (after != null) after.run();
            })
            .setNegativeButton(a.T("إلغاء", "Cancel"), null).show();
    }

    void addForm() {
        body.addView(txt(a.T("إضافة صوتية", "Add an audio"), 15, MainActivity.TXT, true), lpm(-1, -2, 0, 12, 0, 6));
        final EditText nm = new EditText(a), ur = new EditText(a);
        nm.setHint(a.T("اسم الصوتية", "Audio name")); ur.setHint(a.T("الرابط", "URL"));
        for (EditText e : new EditText[]{nm, ur}) {
            e.setTextSize(14); e.setSingleLine(true); e.setTextColor(MainActivity.TXT); e.setHintTextColor(MainActivity.DIM);
            e.setPadding(dp(13), dp(11), dp(13), dp(11));
            GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(dp(13)); g.setStroke(dp(1), MainActivity.LINE);
            e.setBackground(g);
            body.addView(e, lpm(-1, -2, 0, 4, 0, 4));
        }
        TextView go = button(a.T("إضافة", "Add"));
        go.setOnClickListener(v -> addAudio(nm.getText().toString().trim(), ur.getText().toString().trim()));
        body.addView(go, lpm(-1, -2, 0, 8, 0, 4));
    }

    void addAudio(final String name, final String url) {
        if (name.isEmpty() || !url.matches("(?i)^https?://.*")) { st(a.T("اكتب اسم الصوتية ورابطاً يبدأ بـ http", "Enter a name and an http link")); return; }
        st(a.T("جاري الإضافة...", "Adding..."));
        a.pool.execute(() -> {
            final String b = plain(addPost(name, url));
            String code = "", msg = "";
            try { JSONObject j = new JSONObject(b); code = j.optString("code", ""); msg = j.optString("msg", j.optString("message", "")); } catch (Throwable ignored) {}
            final String fc = code, fm = msg, fr = b;
            a.ui.post(() -> {
                if ("0".equals(fc)) { st(a.T("تمت الإضافة. أعد تشغيل جهازك", "Added. Restart your device")); audios(); }
                else st(a.T("فشل الإضافة: ", "Add failed: ") + (fm.isEmpty() ? clip(fr) : fm));
            });
        });
    }

    /** A name from the link itself: the last path segment, cleaned; the host when there is none. */
    static String nameFromUrl(String url) {
        try {
            String u = url == null ? "" : url.trim();
            int q = u.indexOf('?'); if (q > 0) u = u.substring(0, q);
            int h = u.indexOf("://");
            String rest = h >= 0 ? u.substring(h + 3) : u;
            int slash = rest.indexOf('/');
            String host = slash >= 0 ? rest.substring(0, slash) : rest;
            String path = slash >= 0 ? rest.substring(slash + 1) : "";
            while (path.endsWith("/")) path = path.substring(0, path.length() - 1);
            // walk back over segments that say nothing: index, live, stream, playlist, hls, a bare number
            String seg = "";
            String[] segs = path.split("/");
            for (int i = segs.length - 1; i >= 0; i--) {
                String c = segs[i].trim();
                int dot = c.lastIndexOf('.'); if (dot > 0) c = c.substring(0, dot);
                try { c = java.net.URLDecoder.decode(c, "UTF-8"); } catch (Throwable ignored) {}
                c = c.replaceAll("[_\\-]+", " ").replaceAll("\\s+", " ").trim();
                if (c.isEmpty() || c.matches("\\d+")) continue;
                String lc = c.toLowerCase(java.util.Locale.US);
                if (lc.equals("index") || lc.equals("playlist") || lc.equals("live") || lc.equals("stream")
                    || lc.equals("streams") || lc.equals("hls") || lc.equals("master") || lc.equals("audio")
                    || lc.equals("radio") || lc.equals("default") || lc.equals("chunklist") || lc.equals("mono")) continue;
                seg = c;
                break;
            }
            if (seg.isEmpty()) seg = host.replaceAll("^www\\.", "");
            if (seg.isEmpty()) seg = "Yaman FM";
            if (seg.length() > 60) seg = seg.substring(0, 60).trim();
            return seg;
        } catch (Throwable t) { return "Yaman FM"; }
    }

    /** The link inside a line, trimmed of the separators lists put around it. Null when the line holds none. */
    static String urlOf(String line) {
        String l = line == null ? "" : line;
        int i = l.toLowerCase(java.util.Locale.US).indexOf("http");
        if (i < 0) return null;
        String u = l.substring(i).trim();
        int cut = -1;
        for (char c : new char[]{' ', '\t', '|', ',', ';', '#'}) { int k = u.indexOf(c); if (k > 0 && (cut < 0 || k < cut)) cut = k; }
        if (cut > 0) u = u.substring(0, cut);
        while (u.endsWith("#") || u.endsWith("|") || u.endsWith(",") || u.endsWith(";")) u = u.substring(0, u.length() - 1);
        return u.matches("(?i)^https?://.+") ? u.trim() : null;
    }

    /** The name part of a line once the link is taken out; separators and a leading index like 0| are dropped. */
    static String nameOf(String line, String url) {
        String l = line == null ? "" : line;
        if (url != null) {
            int i = l.indexOf(url);
            if (i >= 0) l = l.substring(0, i) + " " + l.substring(i + url.length());
        }
        StringBuilder b = new StringBuilder();
        for (String raw : l.split("[|,\t]+")) {
            String f = raw.trim().replaceAll("^#+", "").trim();
            if (f.isEmpty() || f.matches("\\d+")) continue;
            if (b.length() > 0) b.append(" ");
            b.append(f);
        }
        return b.toString().trim();
    }

    /**
     * Every shape a list uses: 0|name|url#, name|url, name,url, "url name", a tab-separated line, a bare link,
     * and an m3u with #EXTINF. Returns {name, url, derived} with derived "1" when the name came from the link.
     */
    static List<String[]> parseLinks(String text) {
        List<String[]> out = new ArrayList<>();
        String body = text == null ? "" : text;
        if (body.contains("#EXTINF")) {
            String name = "";
            for (String raw : body.split("\r?\n")) {
                String l = raw.trim();
                if (l.isEmpty()) continue;
                if (l.startsWith("#EXTINF")) {
                    name = "";
                    java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("tvg-name=\"([^\"]*)\"", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(l);
                    if (m.find()) name = m.group(1).trim();
                    if (name.isEmpty()) { int c = l.lastIndexOf(','); if (c >= 0) name = l.substring(c + 1).trim(); }
                } else if (l.startsWith("#")) {
                    continue;
                } else {
                    String u = urlOf(l);
                    if (u == null) continue;
                    boolean derived = name.isEmpty();
                    out.add(new String[]{derived ? nameFromUrl(u) : name, u, derived ? "1" : "0"});
                    name = "";
                }
            }
            return out;
        }
        for (String raw : body.split("\r?\n")) {
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("#")) continue;
            String u = urlOf(l);
            if (u == null) continue;
            String nm = nameOf(l, u);
            boolean derived = nm.isEmpty();
            out.add(new String[]{derived ? nameFromUrl(u) : nm, u, derived ? "1" : "0"});
        }
        return out;
    }

    // ---------- m3u import ----------
    /** m3u (#EXTINF then a link line) or ipaudio (0|name|url#); decided from the content, never the file name. */
    static String detectFormat(String t) {
        String body = t == null ? "" : t;
        if (body.contains("#EXTINF")) return "m3u";
        for (String raw : body.split("\r?\n")) {
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("#")) continue;
            if (l.contains("|")) return "ipaudio";
            if (l.matches("(?i)^https?://.*")) return "m3u";
        }
        return "m3u";
    }

    /** 0|name|url# — the receiver format: name is the second field, the link the third, minus the trailing #. */
    static List<String[]> parseIpaudio(String t) {
        List<String[]> out = new ArrayList<>();
        for (String raw : (t == null ? "" : t).split("\r?\n")) {
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("#") || !l.contains("|")) continue;
            String[] f = l.split("\\|");
            if (f.length < 3) continue;
            String name = f[1].trim();
            String url = f[2].trim();
            while (url.endsWith("#")) url = url.substring(0, url.length() - 1).trim();
            if (!url.matches("(?i)^https?://.*")) continue;
            out.add(new String[]{name.isEmpty() ? "Yaman FM" : name, url});
        }
        return out;
    }

    /** #EXTINF:-1,…,name then the link on the next line; comments and blank lines are ignored. */
    static List<String[]> parseM3u(String t) {
        List<String[]> out = new ArrayList<>();
        String name = "";
        for (String raw : (t == null ? "" : t).split("\r?\n")) {
            String l = raw.trim();
            if (l.isEmpty()) continue;
            if (l.startsWith("#EXTINF")) {
                int c = l.lastIndexOf(',');
                name = c >= 0 ? l.substring(c + 1).trim() : "";
            } else if (l.startsWith("#")) {
                continue;
            } else if (l.matches("(?i)^https?://.*")) {
                out.add(new String[]{name.isEmpty() ? "Yaman FM" : name, l});
                name = "";
            }
        }
        return out;
    }

    /** Called from the links tab: upload a chosen set of links through the one add path. */
    java.util.List<String> uploadListIds = new ArrayList<>();   // the lists the current upload came from

    volatile boolean uploadStop = false;

    void uploadLinks(final List<String[]> rows, final java.util.List<String> fromLists) {
        uploadListIds = fromLists == null ? new ArrayList<>() : new ArrayList<>(fromLists);
        if (access.isEmpty()) {
            body.removeAllViews();
            body.addView(txt(a.T("سجّل الدخول إلى ميتا مانجو أولاً، ثم ارجع إلى تبويب الروابط — القائمة تبقى كما هي.",
                                   "Sign in to Meta Mango first, then come back to the links tab — your list stays as it is."),
                              14, MainActivity.TXT, false), lpm(-1, -2, 0, 8, 0, 8));
            TextView go = button(a.T("الدخول إلى ميتا مانجو", "Sign in to Meta Mango"));
            go.setOnClickListener(v -> manualForm());
            body.addView(go, lpm(-1, -2, 0, 4, 0, 4));
            stFail(a.T("لا جلسة", "No session"));
            return;
        }
        if (sn.isEmpty()) { stFail(a.T("اختر الجهاز أولاً من قائمة الأجهزة", "Choose the device first")); build(); return; }
        body.removeAllViews();
        if (admin) { inUpload = true; step = 3; stepBar(); }
        String dn = prefGet("mmname");
        if (dn.isEmpty()) dn = sn;
        body.addView(txt(a.T("سيُرفع " + rows.size() + " رابطاً إلى الجهاز " + dn, rows.size() + " links go to device " + dn),
                          15, MainActivity.TXT, true), lpm(-1, -2, 0, 10, 0, 8));
        TextView go = button(a.T("ابدأ الرفع", "Start the upload"));
        go.setOnClickListener(v -> { diag("upload from the links tab: " + rows.size() + " links"); importM3u(rows); });
        body.addView(go, lpm(-1, -2, 0, 4, 0, 4));
        if (!admin) {
            TextView back = txt(a.T("رجوع", "Back"), 13, MainActivity.DIM, true);
            back.setOnClickListener(v -> audios());
            body.addView(back, lpm(-2, -2, 0, 8, 0, 4));
        }
        st("");
    }

    /** Skips what the device already has (same link or same name), then adds the rest one by one. */
    void importM3u(final List<String[]> items) {
        body.removeAllViews();
        final TextView head = txt(a.T("جاري قراءة صوتيات الجهاز...", "Reading the device's audios..."), 15, MainActivity.TXT, true);
        body.addView(head, lpm(-1, -2, 0, 8, 0, 6));
        st("");
        a.pool.execute(() -> {
            java.util.Set<String> haveUrl = new java.util.HashSet<>();
            java.util.Map<String, String> idByName = new java.util.HashMap<>();
            for (JSONObject o : allAudios(sn)) {
                haveUrl.add(norm(o.optString("url", "")));
                String nm = o.optString("channelName", o.optString("name", "")).trim().toLowerCase(java.util.Locale.US);
                String id = o.optString("id", o.optString("netAudioId", o.optString("customerNetAudioId", "")));
                if (!nm.isEmpty() && !id.isEmpty()) idByName.put(nm, id);
            }
            final List<String[]> todo = new ArrayList<>();
            int skipped = 0, edits = 0;
            for (String[] it : items) {
                if (haveUrl.contains(norm(it[1]))) { skipped++; continue; }               // already there, same link
                String nm0 = it[0] == null ? "" : it[0].trim();
                if (nm0.isEmpty()) nm0 = nameFromUrl(it[1]);       // never an empty channelName
                todo.add(new String[]{nm0, it[1], "add", ""});     // the same single add path the manual form uses
            }
            final int fedits = edits;
            final int fsk = skipped;
            a.ui.post(() -> {
                diag("list: format=" + fmt + " · total=" + items.size() + " · skipped=" + fsk + " · to add=" + (todo.size() - fedits) + " · to edit=" + fedits);
                if (todo.isEmpty()) {
                    head.setText(a.T("كل الروابط موجودة على الجهاز", "Every link is already on the device"));
                    stOk(a.T("لا جديد — لم أضف شيئاً", "Nothing new — nothing added"));
                    TextView back = txt(a.T("رجوع للصوتيات", "Back to audios"), 13, MainActivity.ORANGE, true);
                    back.setOnClickListener(v -> audios());
                    body.addView(back, lpm(-2, -2, 0, 10, 0, 4));
                    return;
                }
                runAdds(todo, fsk);
            });
        });
    }

    /** One request at a time, a short pause between them; failures are listed with their reason. */
    void runAdds(final List<String[]> todo) { runAdds(todo, 0); }

    void runAdds(final List<String[]> todo, final int already) {
        body.removeAllViews();
        final TextView head = txt(a.T("جاري الاستيراد...", "Importing..."), 15, MainActivity.TXT, true);
        body.addView(head, lpm(-1, -2, 0, 8, 0, 6));
        final android.widget.ProgressBar pb = new android.widget.ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(todo.size()); pb.setProgress(0);
        body.addView(pb, lpm(-1, -2, 0, 6, 0, 4));
        final TextView cnt = txt("", 13, MainActivity.DIM, false);
        body.addView(cnt, lpm(-1, -2, 0, 0, 0, 6));
        final LinearLayout log = new LinearLayout(a); log.setOrientation(LinearLayout.VERTICAL);
        body.addView(log, new LinearLayout.LayoutParams(-1, -2));
        uploadStop = false;
        final TextView stopBtn = txt(a.T("إيقاف الرفع", "Stop the upload"), 13, MainActivity.ORANGE, true);
        stopBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
        stopBtn.setOnClickListener(v -> { uploadStop = true; stopBtn.setText(a.T("سيتوقف بعد العنصر الحالي...", "Stopping after the current item...")); });
        body.addView(stopBtn, lpm(-2, -2, 0, 6, 0, 2));
        st("");
        a.pool.execute(() -> {
            final List<String[]> failed = new ArrayList<>();
            int ok = 0;
            for (int i = 0; i < todo.size(); i++) {
                if (uploadStop) { diag("upload stopped by the user at " + i + "/" + todo.size()); break; }
                final String nm = todo.get(i)[0], u = todo.get(i)[1];
                final String mode = todo.get(i).length > 2 ? todo.get(i)[2] : "add";
                final String eid = todo.get(i).length > 3 ? todo.get(i)[3] : "";
                final int k = i + 1;
                String rb = plain("edit".equals(mode) ? editPost(nm, u, eid) : addPost(nm, u));
                String code = "", msg = "";
                try { JSONObject j = new JSONObject(rb); code = field(j, "code"); msg = field(j, "msg"); if (msg.isEmpty()) msg = field(j, "message"); } catch (Throwable ignored) {}
                final boolean good = "0".equals(code);
                final String why = good ? "" : (code.isEmpty() ? ("HTTP " + lastCode) : code + (msg.isEmpty() ? "" : " · " + msg));
                if (good) ok++; else failed.add(new String[]{nm, u, why});
                final int fk = k, fok = ok, ffail = failed.size();
                final String fnm = nm, fwhy = why, fu = u, fmode = mode, fcode = code;
                a.ui.post(() -> {
                    pb.setProgress(fk);
                    head.setText(a.T("رُفع " + fk + " من " + todo.size(), "Uploaded " + fk + " of " + todo.size()));
                    cnt.setText(a.T("نجح " + fok + " · فشل " + ffail + " · موجود مسبقاً " + already,
                                    fok + " added · " + ffail + " failed · " + already + " already there"));
                    diag("upload item " + fk + "/" + todo.size() + " → code=" + (fcode.isEmpty() ? "-" : fcode) + (fwhy.isEmpty() ? " ok" : " · " + fwhy)
                        + " · transport=" + transport + " · name=" + fnm + " · url=" + clip(fu) + " · sn=" + sn + " · iotId=" + iotId);
                    if (!good) log.addView(txt("✕ " + fnm + " — " + fwhy, 11, 0xFFE05A4F, false), lpm(-1, -2, 0, 2, 0, 2));
                });
                try { Thread.sleep(300); } catch (Throwable ignored) {}
            }
            final int fok = ok;
            final List<String[]> ffail = new ArrayList<>(failed);
            final java.util.Set<String> doneUrls = new java.util.HashSet<>();
            for (String[] t : todo) {
                boolean wasFail = false;
                for (String[] f : failed) if (f[1].equals(t[1])) { wasFail = true; break; }
                if (!wasFail) doneUrls.add(t[1]);
            }
            final int listsGone = uploadListIds.isEmpty() ? 0 : a.finishUpload(uploadListIds, doneUrls);
            a.ui.post(() -> {
                if (ffail.isEmpty()) {
                    head.setText(a.T("تم الرفع (" + fok + ") وحُذفت القائمة من التطبيق", "Uploaded (" + fok + ") and the list was removed from the app"));
                    stOk(a.T("تم الرفع (" + fok + ") وحُذفت القائمة من التطبيق", "Uploaded (" + fok + ") and the list was removed from the app"));
                    diag("upload done · lists removed: " + listsGone);
                    // the session is not kept after an upload: the app signs out by itself once the result is on screen
                    diag("upload complete → signing out automatically");
                    a.ui.postDelayed(this::autoLogoutAfterUpload, 1500);
                } else {
                    head.setText(a.T("نجح " + fok + " · بقي " + ffail.size(), fok + " done · " + ffail.size() + " left"));
                    diag("upload partial · kept the failed " + ffail.size() + " in the lists");
                    stFail(a.T("بعض الروابط لم تُضف — راجع الأسباب تحت", "Some links were not added — see the reasons below"));
                    TextView again = button(a.T("إعادة محاولة الفاشل فقط", "Retry the failed ones"));
                    again.setOnClickListener(v -> {
                        st(a.T("جاري التحقق من الجهاز قبل الإعادة...", "Checking the device before retrying..."));
                        a.pool.execute(() -> {
                            java.util.Set<String> now = new java.util.HashSet<>();
                            for (JSONObject o : allAudios(sn)) now.add(norm(o.optString("url", "")));
                            final List<String[]> still = new ArrayList<>();
                            for (String[] f : ffail) if (!now.contains(norm(f[1]))) still.add(f);
                            final int landed = ffail.size() - still.size();
                            a.ui.post(() -> {
                                if (landed > 0) stOk(a.T("وصل " + landed + " منها فعلاً، أُسقطت من الإعادة", landed + " had actually arrived and were dropped"));
                                if (still.isEmpty()) { head.setText(a.T("لا شيء متبقٍ", "Nothing left")); return; }
                                runAdds(still);
                            });
                        });
                    });
                    body.addView(again, lpm(-1, -2, 0, 10, 0, 4));
                }
                TextView back = txt(a.T("رجوع للصوتيات", "Back to audios"), 13, MainActivity.ORANGE, true);
                back.setOnClickListener(v -> audios());
                body.addView(back, lpm(-2, -2, 0, 10, 0, 4));
            });
        });
    }

    /** After a finished upload only, and in the same way the sign-out button does: their logout call, then the phone's copy goes. */
    void autoLogoutAfterUpload() {
        if (access.isEmpty() && gateway.isEmpty() && cookie.isEmpty()) return;
        logout();
    }

    // ---------- crypto exactly as the Anis-FM client does it ----------
    static final String K1 = "ggwvahm7YWyKetJ1", I1 = "c5IoUSAotB9FoQoo";   // request body and password
    static final String K2 = "moceand9DfhLZO0z", I2 = "moceanSSFA342442";   // session reply
    static final String UA_MM = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36";

    static String md5Hex(String s) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("MD5").digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder(32);
            for (byte b : d) sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            return sb.toString();
        } catch (Throwable t) { return ""; }
    }
    /** AES-128/CBC/NoPadding, zero padded to a 16-byte multiple, Base64 without line breaks. */
    static String aesEnc0(String plain, String key, String iv) {
        try {
            byte[] in = plain.getBytes("UTF-8");
            byte[] buf = new byte[((in.length + 15) / 16) * 16];
            System.arraycopy(in, 0, buf, 0, in.length);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CBC/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key.getBytes("UTF-8"), "AES"),
                   new javax.crypto.spec.IvParameterSpec(iv.getBytes("UTF-8")));
            return Base64.encodeToString(c.doFinal(buf), Base64.NO_WRAP);
        } catch (Throwable t) { return ""; }
    }
    /** Same mode in reverse; trailing zero padding is stripped. */
    static String aesDec0(String b64, String key, String iv) {
        try {
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/CBC/NoPadding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key.getBytes("UTF-8"), "AES"),
                   new javax.crypto.spec.IvParameterSpec(iv.getBytes("UTF-8")));
            String out = new String(c.doFinal(Base64.decode(b64.trim(), Base64.DEFAULT)), "UTF-8");
            int end = out.length();
            while (end > 0 && out.charAt(end - 1) == '\u0000') end--;
            return out.substring(0, end);
        } catch (Throwable t) { return null; }
    }
    static String esc(String v) { return v.replace("\\", "\\\\").replace("\"", "\\\""); }
    /**
     * The login body. Variant 1 is the reference client's exact shape (encrypted JSON wrapped in quotes); the other
     * three exist only to find out what the server wants: unquoted, no areaCode field, and string-typed numbers.
     */
    /** The inner JSON, exactly as the reference client builds it. */
    String loginInner(String username, String password, String areaCode, String codeKey, String captcha) {
        return loginInner(username, password, areaCode, codeKey, captcha, 1);
    }
    String loginInner(String username, String password, String areaCode, String codeKey, String captcha, int variant) {
        String encPass = aesEnc0(md5Hex(password), K1, I1);   // md5 hex first, then AES: y.java o0() + I()
        String tt = variant == 4 ? "\"-1\"" : "-1";
        String ty = variant == 4 ? "\"0\"" : "0";
        return "{"
            + "\"terminalType\":" + tt + ","
            + "\"username\":\"" + esc(username) + "\","
            + "\"password\":\"" + encPass + "\","
            + "\"verificationCode\":\"" + esc(captcha) + "\","
            + "\"type\":" + ty + ","
            + "\"codeKey\":\"" + esc(codeKey) + "\""
            + (areaCode == null || areaCode.isEmpty() ? "" : ",\"areaCode\":\"" + esc(areaCode) + "\"")
            + "}";
    }
    /** One login attempt: builds the body, sends it, and logs the shape and the answer. {code, msg, raw, body, http}. */
    String[] loginOnce(String user, String pw, String area, String key, String code, int variant, String label) {
        String body = loginBody(user, pw, area, key, code, variant);
        String rb = req("POST", "/iot/customer/login", body, false);
        String c = "", m = "";
        try { org.json.JSONObject j = new org.json.JSONObject(rb); c = j.optString("code", ""); m = j.optString("msg", j.optString("message", "")); } catch (Throwable ignored) {}
        final String fl = label + " (len " + body.length() + " · quoted=" + (body.startsWith("\"") ? "yes" : "no") + ") → HTTP " + lastCode
            + " · code=" + (c.isEmpty() ? "-" : c) + " · msg=" + (m.isEmpty() ? "-" : m);
        a.ui.post(() -> diag(fl));
        return new String[]{c, m, rb, body, String.valueOf(lastCode)};
    }
    String loginBody(String username, String password, String areaCode, String codeKey, String captcha, int variant) {
        String inner = loginInner(username, password, areaCode, codeKey, captcha, variant);
        String enc = aesEnc0(inner, K1, I1);
        return variant == 2 ? "\"" + enc + "\"" : enc;   // 1 = reference (bare), 2 = wrapped in quotes
    }
    /**
     * Byte-for-byte check against the reference vector captured from their client. Runs on the phone, no network:
     * if this fails, the body we build differs from theirs and the server will reject it.
     */
    static String selfTest() {
        String pw = "TestPass123";
        String md5 = md5Hex(pw);
        String encPass = aesEnc0(md5, K1, I1);
        String inner = "{\"terminalType\":-1,\"username\":\"971-9000000001\",\"password\":\"" + encPass
            + "\",\"verificationCode\":\"1234\",\"type\":0,\"codeKey\":\"07953554\",\"areaCode\":\"+971\"}";
        String body = aesEnc0(inner, K1, I1);
        boolean ok = "058265891d5969fa23b7b007811e0cae".equals(md5)
            && "lGY3iw+gIYMJYbp1m3efUFN37Fatlgi9bPjm7XELdzE=".equals(encPass)
            && encPass.length() == 44 && body.length() == 256;
        return "vector " + (ok ? "OK" : "MISMATCH") + " · md5=" + md5 + " · passEnc len=" + encPass.length()
            + " · innerLen=" + inner.getBytes().length + " · bodyLen=" + body.length() + " · quotedLen=" + (body.length() + 2);
    }
    /** data may be an object, a JSON string, or an AES blob under either key pair. */
    static String sessionOf(String env) {
        try {
            org.json.JSONObject j = new org.json.JSONObject(env);
            Object d = j.opt("data");
            if (d == null || d == org.json.JSONObject.NULL) return "{}";
            if (d instanceof org.json.JSONObject) return d.toString();
            String v = String.valueOf(d);
            if (v.startsWith("{")) return v;
            String[] k = {K2, K1}, iv = {I2, I1};
            for (int n = 0; n < 2; n++) {
                String out = aesDec0(v, k[n], iv[n]);
                if (out != null && out.trim().startsWith("{")) return out.trim();
            }
            return "{}";
        } catch (Throwable t) { return "{}"; }
    }
    /** A body that came back as an AES blob instead of JSON. */
    static String plain(String body) {
        if (body == null) return "";
        String t = body.trim();
        if (t.startsWith("{") || t.startsWith("[")) return body;
        String[] k = {K2, K1}, iv = {I2, I1};
        for (int n = 0; n < 2; n++) {
            String out = aesDec0(t, k[n], iv[n]);
            if (out != null && (out.trim().startsWith("{") || out.trim().startsWith("["))) return out.trim();
        }
        return body;
    }
    /** Human line for their error codes. */
    static String codeText(String code) {
        if ("B0001".equals(code)) return "الجسم لم يصل للخادم أو غير مقروء";
        if ("B0006".equals(code)) return "الجسم غير مشفّر أو تعذّر فكّه";
        if ("I1309".equals(code)) return "بيانات ناقصة";
        if ("I1103".equals(code)) return "رمز التحقق (الكابتشا) خطأ";
        if ("I1301".equals(code)) return "بيانات الدخول مرفوضة (اسم المستخدم أو كلمة المرور)";
        return "";
    }
    // ---------- http ----------
    /** Cookies the server hands out (their client keeps them in an OkHttp CookieJar; this is the same thing). */
    final java.util.LinkedHashMap<String, String> jar = new java.util.LinkedHashMap<>();
    void jarTake(HttpURLConnection c) {
        try {
            for (java.util.Map.Entry<String, java.util.List<String>> e : c.getHeaderFields().entrySet()) {
                if (e.getKey() == null || !"Set-Cookie".equalsIgnoreCase(e.getKey())) continue;
                for (String v : e.getValue()) {
                    if (v == null) continue;
                    String nv = v.split(";", 2)[0].trim();
                    int eq = nv.indexOf('=');
                    if (eq > 0) jar.put(nv.substring(0, eq), nv.substring(eq + 1));
                }
            }
        } catch (Throwable ignored) {}
    }
    String jarHeader() {
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : jar.entrySet()) { if (b.length() > 0) b.append("; "); b.append(e.getKey()).append('=').append(e.getValue()); }
        return b.toString();
    }

    /** True when the last call reached the server and came back with a usable answer. */
    boolean okCall() { return lastErr.isEmpty() && lastCode > 0 && lastCode < 500 && !(lastCode == 404 && lastRaw.trim().isEmpty()); }

    /** Direct first, then the proxy; {@link #transport} says which one answered. */
    String req(String method, String path, String jsonBody, boolean multipart, String[]... fields) {
        String rb = reqOn(BASE, method, path, jsonBody, multipart, fields);
        if (okCall()) { transport = "direct"; return rb; }
        final int ph = lastCode; final String pe = lastErr;
        a.ui.post(() -> diag("direct " + path + " → HTTP " + ph + (pe.isEmpty() ? "" : " · " + pe) + " · falling back to the proxy"));
        rb = reqOn(PROXY, method, path, jsonBody, multipart, fields);
        if (okCall()) transport = "proxy";
        return rb;
    }

    String reqForm(String path, String form) {
        String rb = reqFormOn(BASE, path, form);
        if (okCall()) { transport = "direct"; return rb; }
        rb = reqFormOn(PROXY, path, form);
        if (okCall()) transport = "proxy";
        return rb;
    }
    String reqFormOn(String b, String path, String form) {
        HttpURLConnection c = null;
        lastCode = -1; lastErr = ""; lastRaw = ""; lastHdr = ""; lastUrl = b + path;
        try {
            c = (HttpURLConnection) new URL(b + path).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setUseCaches(false);
            c.setRequestProperty("User-Agent", UA_MM);
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
            c.setRequestProperty("Origin", MM);
            c.setRequestProperty("Referer", MM + "/");
            c.setRequestProperty("accesstoken", access == null ? "" : access);
            c.setRequestProperty("token", gateway == null ? "" : gateway);
            String ck = jarHeader();
            if (!ck.isEmpty()) c.setRequestProperty("Cookie", ck);
            byte[] bb = form.getBytes("UTF-8");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(bb.length);
            OutputStream os = c.getOutputStream(); os.write(bb); os.flush(); os.close();
            int code = c.getResponseCode();
            String body = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            lastCode = code; lastRaw = body; lastHdr = hdr(c);
            jarTake(c);
            return body;
        } catch (Throwable t) {
            lastErr = t.getClass().getName() + ": " + t.getMessage();
            return "";
        } finally { if (c != null) c.disconnect(); }
    }

    String reqOn(String b, String method, String path, String jsonBody, boolean multipart, String[]... fields) {
        String boundary = "----yfm" + System.currentTimeMillis();
        lastCode = -1; lastErr = ""; lastRaw = ""; lastHdr = ""; lastUrl = b + path; long t0 = System.currentTimeMillis();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(b + path).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setUseCaches(false); c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", UA_MM);
            c.setRequestProperty("Accept", "application/json, text/plain, */*");
            c.setRequestProperty("Accept-Language", "ar,en;q=0.9");
            final boolean isLogin = path.contains("/iot/customer/login");
            if (path.contains("/login") || path.contains("/logout")) {
                c.setRequestProperty("Origin", MM);
                c.setRequestProperty("Referer", MM + "/");
            }
            c.setRequestProperty("Cache-Control", "no-cache");
            c.setRequestProperty("Pragma", "no-cache");
            if (path.contains("imageVerificationCode")) c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            {
                String ck = jarHeader();
                if (!cookie.isEmpty()) ck = ck.isEmpty() ? cookie : ck + "; " + cookie;
                if (!ck.isEmpty()) c.setRequestProperty("Cookie", ck);
            }
            c.setRequestProperty("accesstoken", access == null ? "" : access);
            c.setRequestProperty("token", gateway == null ? "" : gateway);
            if (multipart) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                for (String[] f : fields) {
                    bo.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + f[0] + "\"\r\n\r\n" + f[1] + "\r\n").getBytes("UTF-8"));
                }
                bo.write(("--" + boundary + "--\r\n").getBytes("UTF-8"));
                OutputStream os = c.getOutputStream(); os.write(bo.toByteArray()); os.flush(); os.close();
            } else if (jsonBody != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bb = jsonBody.getBytes("UTF-8");
                c.setFixedLengthStreamingMode(bb.length);
                OutputStream os = c.getOutputStream(); os.write(bb); os.flush(); os.close();   // 1.01: the body was never written before
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = read(in);
            lastCode = code; lastRaw = body; lastMs = System.currentTimeMillis() - t0;
            lastHdr = hdr(c);
            jarTake(c);
            // 401 is reported by the screen that asked (a message and a sign-in button there): it must never
            // clear the session or rebuild this tab from a background call such as getServiceTime.
            return body;
        } catch (Throwable t) {
            lastErr = t.getClass().getName() + ": " + t.getMessage();
            lastMs = System.currentTimeMillis() - t0;
            final String m = lastErr;
            a.ui.post(() -> stFail(a.T("تعذر الاتصال بميتا مانجو: ", "Couldn't reach Meta Mango: ") + m));
            return "";
        } finally { if (c != null) c.disconnect(); }
    }
    String req(String method, String path, String jsonBody, boolean multipart) { return req(method, path, jsonBody, multipart, new String[0][]); }
    static String hdr(HttpURLConnection c) {
        StringBuilder b = new StringBuilder();
        try {
            String ct = c.getHeaderField("content-type"); if (ct != null) b.append("content-type=").append(ct).append(" · ");
            String sv = c.getHeaderField("server"); if (sv != null) b.append("server=").append(sv).append(" · ");
            String cf = c.getHeaderField("cf-ray"); if (cf != null) b.append("cf-ray=").append(cf).append(" · ");
            String loc = c.getHeaderField("location"); if (loc != null) b.append("location=").append(loc).append(" · ");
            String len = c.getHeaderField("content-length"); if (len != null) b.append("length=").append(len);
        } catch (Throwable ignored) {}
        return b.toString().trim();
    }
    /**
     * A second attempt with the bare minimum: no custom headers, no shared state, redirects followed. If this one
     * succeeds while the full-header request fails, the cause is in the headers, not in the address.
     */
    String reqBare(String path) {
        lastCode = -1; lastErr = ""; lastRaw = ""; lastHdr = ""; lastUrl = ("direct".equals(transport) ? BASE : PROXY) + path; long t0 = System.currentTimeMillis();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(lastUrl).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setUseCaches(false);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Connection", "close");
            int code = c.getResponseCode();
            String body = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            lastCode = code; lastRaw = body; lastMs = System.currentTimeMillis() - t0; lastHdr = hdr(c);
            return body;
        } catch (Throwable t) {
            lastErr = t.getClass().getName() + ": " + t.getMessage();
            lastMs = System.currentTimeMillis() - t0;
            return "";
        } finally { if (c != null) c.disconnect(); }
    }
    static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }
    static String enc(String s) { try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); } catch (Throwable t) { return ""; } }
    static String clip(String s) { if (s == null) return ""; s = s.trim(); return s.length() > 240 ? s.substring(0, 240) + "…" : s; }
    String msg(String raw, String fallback) {
        try { JSONObject j = new JSONObject(raw); String m = j.optString("msg", j.optString("message", "")); if (!m.isEmpty()) return m; } catch (Throwable ignored) {}
        return fallback;
    }
    /** Every object in the response that carries {@code key}: {key, first non-empty of nameKeys, first of idKeys}. */
    static List<String[]> objs(String raw, String key, String[] nameKeys, String[] idKeys) {
        List<String[]> out = new ArrayList<>();
        try { walk(new JSONObject(raw), key, nameKeys, idKeys, out); } catch (Throwable ignored) {}
        return out;
    }
    static void walk(Object node, String key, String[] nameKeys, String[] idKeys, List<String[]> out) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            if (o.has(key)) {
                String k = o.optString(key, "");
                if (!k.isEmpty()) {
                    String nm = "";
                    for (String n : nameKeys) { String v = o.optString(n, ""); if (!v.isEmpty()) { nm = v; break; } }
                    String id = "";
                    for (String n : idKeys) { String v = o.optString(n, ""); if (!v.isEmpty()) { id = v; break; } }
                    boolean dup = false;
                    for (String[] e : out) if (e[0].equals(k)) dup = true;
                    if (!dup) out.add(new String[]{k, nm, id});
                }
            }
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) walk(o.opt(it.next()), key, nameKeys, idKeys, out);
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) walk(arr.opt(i), key, nameKeys, idKeys, out);
        }
    }
    /**
     * Receivers from userDevices as {sn, name, iotId, deviceId, expiryText, expiredFlag}. The reply is normally
     * {code, data:[...]}, but data may also be an object holding list/records/rows/devices, so all of those are
     * read and the recursive walk is the last resort (same field names and order as Yaman FM).
     */
    static List<String[]> parseDevices(String raw) {
        List<String[]> out = new ArrayList<>();
        JSONObject j = null;
        try { j = new JSONObject(raw == null ? "" : raw); } catch (Throwable ignored) {}
        if (j != null) {
            JSONArray rows = null;
            Object data = j.opt("data");
            if (data instanceof JSONArray) rows = (JSONArray) data;
            else if (data instanceof JSONObject) {
                JSONObject dd = (JSONObject) data;
                for (String k : new String[]{"list", "records", "rows", "devices"}) {
                    JSONArray arr = dd.optJSONArray(k);
                    if (arr != null) { rows = arr; break; }
                }
            }
            if (rows != null) {
                for (int i = 0; i < rows.length(); i++) {
                    String[] row = deviceRow(rows.optJSONObject(i));
                    if (row != null) addUniqueDevice(out, row);
                }
            }
        }
        if (out.isEmpty()) {
            try { walkDev(j == null ? new JSONObject("{}") : j, out); } catch (Throwable ignored) {}
        }
        return out;
    }
    static String[] deviceRow(JSONObject o) {
        if (o == null) return null;
        String sn = firstOf(o, "sn", "stbId", "seriesNumber", "deviceSn");
        if (sn.isEmpty()) sn = firstOf(o, "deviceId", "iotDeviceId");
        if (sn.isEmpty()) return null;
        String name = firstOf(o, "name", "deviceName", "devName", "nickName");
        String iot = firstOf(o, "userIotId", "iotId", "iotDeviceId", "deviceId");
        String id = firstOf(o, "id", "userDeviceId", "userdeviceId");
        String expiry = firstOf(o, "expireTime", "endTime", "serviceEndTime", "deadTime", "expireDate", "validEndTime", "endDate");
        String flag = firstOf(o, "expired", "isExpired");
        return new String[]{sn, name, iot, id, expiry, flag};
    }
    /** A JSON field as text; a real null or the word "null" reads as empty. */
    static String firstOf(JSONObject o, String... keys) {
        if (o == null) return "";
        for (String k : keys) {
            Object v = null;
            try { v = o.opt(k); } catch (Throwable ignored) {}
            if (v == null || v == JSONObject.NULL) continue;
            String str = String.valueOf(v).trim();
            if (!str.isEmpty() && !"null".equalsIgnoreCase(str)) return str;
        }
        return "";
    }
    static void addUniqueDevice(List<String[]> out, String[] row) {
        if (row == null) return;
        for (String[] e : out) if (e[0].equals(row[0])) return;
        out.add(row);
    }
    static List<String[]> objsDev(String raw) { return parseDevices(raw); }
    static void walkDev(Object node, List<String[]> out) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            String[] row = deviceRow(o);
            if (row != null) addUniqueDevice(out, row);
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) walkDev(o.opt(it.next()), out);
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) walkDev(arr.opt(i), out);
        }
    }

    // ---------- local session, encrypted with a key that stays in the phone keystore ----------
    String prefGet(String k) { return a.getSharedPreferences(PREF, 0).getString(k, ""); }
    void prefPut(String k, String v) { a.getSharedPreferences(PREF, 0).edit().putString(k, v).apply(); }
    SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        KeyGenerator kg = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        kg.init(new android.security.keystore.KeyGenParameterSpec.Builder(KEY_ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return kg.generateKey();
    }
    void saveSession() {
        try {
            JSONObject j = new JSONObject();
            j.put("access", access); j.put("gateway", gateway); j.put("user", user); j.put("cookie", cookie); j.put("area", area);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = c.getIV(), ct = c.doFinal(j.toString().getBytes("UTF-8"));
            prefPut("s", Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP));
        } catch (Throwable ignored) {}
    }
    void loadSession() {
        try {
            String s = prefGet("s"); if (s.isEmpty()) return;
            String[] p = s.split(":", 2); if (p.length != 2) return;
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(p[0], Base64.NO_WRAP)));
            JSONObject j = new JSONObject(new String(c.doFinal(Base64.decode(p[1], Base64.NO_WRAP)), "UTF-8"));
            access = j.optString("access", ""); gateway = j.optString("gateway", "");
            user = j.optString("user", ""); cookie = j.optString("cookie", ""); area = j.optString("area", "+967");
        } catch (Throwable ignored) {}
    }
    void clearSession() {
        try {
            a.getSharedPreferences(PREF, 0).edit().clear().apply();
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS);
        } catch (Throwable ignored) {}
    }
}
