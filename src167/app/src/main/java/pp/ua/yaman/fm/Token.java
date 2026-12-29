package pp.ua.yaman.fm;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Listener token: the small key icon above the mute button and its dialog.
 * Two ways to get the token: email (code check) or the Telegram bot (plain link; the bot replies with the token and the user pastes it).
 * Service: https://tokens.yamanfm.pp.ua (POST JSON, errors {"error":"Arabic text","code":"..."}). The token is saved in the app's preferences ("tok").
 */
public class Token {
    static final String BASE = "https://tokens.yamanfm.pp.ua";
    static String T(String ar, String en) { return MainActivity.T(ar, en); }

    /** The key icon, drawn like the mute button (same circle, same proportions). Orange when a token is saved. */
    static class KeyView extends View {
        final MainActivity a;
        KeyView(MainActivity a) { super(a); this.a = a; }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), k = w / 34f; boolean has = !a.sp.getString("tok", "").isEmpty();
            Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG); pt.setColor(MainActivity.CARD); cv.drawCircle(w / 2, h / 2, w / 2 - k, pt);
            pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(k); pt.setColor(MainActivity.LINE); cv.drawCircle(w / 2, h / 2, w / 2 - k, pt);
            pt.setColor(has ? MainActivity.ORANGE : MainActivity.TXT); pt.setStrokeWidth(1.8f * k); pt.setStrokeCap(Paint.Cap.ROUND);
            float cx = w / 2 - 4 * k, cy = h / 2;
            cv.drawCircle(cx, cy, 3.6f * k, pt);
            cv.drawLine(cx + 3.6f * k, cy, w / 2 + 9 * k, cy, pt);
            cv.drawLine(w / 2 + 5.5f * k, cy, w / 2 + 5.5f * k, cy + 3.5f * k, pt);
            cv.drawLine(w / 2 + 9 * k, cy, w / 2 + 9 * k, cy + 3.5f * k, pt);
        }
    }

    interface CB { void done(int status, JSONObject j); }

    /** POST JSON on a worker thread, result on the UI thread. status 0 = no connection. */
    static void post(final MainActivity a, final String path, final JSONObject body, final CB cb) {
        new Thread(() -> {
            int st = 0; JSONObject j = new JSONObject(); HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(BASE + path).openConnection();
                c.setConnectTimeout(12000); c.setReadTimeout(20000); c.setRequestMethod("POST"); c.setDoOutput(true); c.setUseCaches(false);
                c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Accept", "application/json"); c.setRequestProperty("User-Agent", "YamanFMApp/2.0 (Android)");
                OutputStream os = c.getOutputStream(); os.write(body.toString().getBytes("UTF-8")); os.close();
                st = c.getResponseCode();
                InputStream in = st >= 400 ? c.getErrorStream() : c.getInputStream();
                if (in != null) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[4096]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); in.close(); try { j = new JSONObject(new String(o.toByteArray(), "UTF-8")); } catch (Exception ignored) {} }
            } catch (Exception e) { st = 0; }
            finally { if (c != null) try { c.disconnect(); } catch (Exception ignored) {} }
            final int fs = st; final JSONObject fj = j;
            a.ui.post(() -> { try { cb.done(fs, fj); } catch (Exception ignored) {} });
        }).start();
    }

    static String errText(int st, JSONObject j) {
        String e = j.optString("error", "");
        if (st == 0) return T("تعذر الاتصال، تأكد من الإنترنت وحاول مرة أخرى.", "No connection. Check the internet and try again.");
        if (!e.isEmpty()) return e;
        return T("حدث خطأ، حاول لاحقاً.", "Something went wrong, try again later.");
    }

    // ---------------- dialog ----------------
    static AlertDialog dlg; static boolean alive;
    static LinearLayout host;

    static void open(final MainActivity a) {
        final LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(a.dp(21), a.dp(21), a.dp(21), a.dp(21));
        root.setLayoutDirection(MainActivity.DIR); a.box(root, MainActivity.BG, MainActivity.LINE, 13);
        host = root;
        dlg = new AlertDialog.Builder(a).setView(root).create();
        alive = true;
        dlg.setOnDismissListener(d -> { alive = false; dlg = null; });
        dlg.show();
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if (!a.sp.getString("tok", "").isEmpty()) showToken(a, a.sp.getString("tok", "")); else showMenu(a);
    }

    static void head(MainActivity a, String title, String sub) {
        host.removeAllViews();
        TextView t = a.tv(title, 18, MainActivity.TXT, true); t.setGravity(Gravity.CENTER); host.addView(t, a.lpm(-1, -2, 0, 0, 0, 5));
        if (sub != null) { TextView s = a.tv(sub, 11, MainActivity.DIM, false); s.setGravity(Gravity.CENTER); host.addView(s, a.lpm(-1, -2, 0, 0, 0, 13)); }
    }
    static TextView button(MainActivity a, String s, boolean primary, View.OnClickListener l) {
        TextView b = a.tv(s, 14, primary ? Color.WHITE : MainActivity.TXT, true); b.setGravity(Gravity.CENTER); b.setMinHeight(a.dp(43)); b.setPadding(a.dp(13), a.dp(8), a.dp(13), a.dp(8));
        a.box(b, primary ? MainActivity.ORANGE : MainActivity.CARD, primary ? MainActivity.ORANGE : MainActivity.LINE, 13); b.setOnClickListener(l); return b;
    }
    static TextView link(MainActivity a, String s, View.OnClickListener l) {
        TextView b = a.tv(s, 14, MainActivity.DIM, false); b.setGravity(Gravity.CENTER); b.setPadding(a.dp(8), a.dp(13), a.dp(8), a.dp(5)); b.setOnClickListener(l); return b;
    }
    static TextView msg(MainActivity a, int color) { TextView e = a.tv("", 14, color, true); e.setGravity(Gravity.CENTER); e.setVisibility(View.GONE); return e; }
    static void say(TextView e, String s, int color) { e.setTextColor(color); e.setText(s); e.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE); }
    static EditText input(MainActivity a, String hint, int type, int max) {
        EditText et = new EditText(a); et.setSingleLine(true); et.setTextColor(MainActivity.TXT); et.setHintTextColor(MainActivity.DIM); et.setHint(hint); et.setTextSize(14);
        et.setInputType(type); et.setTextDirection(View.TEXT_DIRECTION_LTR); et.setGravity(Gravity.CENTER); et.setPadding(a.dp(13), a.dp(13), a.dp(13), a.dp(13));
        et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)}); a.box(et, MainActivity.CARD, MainActivity.LINE, 13); return et;
    }

    static void showMenu(final MainActivity a) {
        head(a, T("الحصول على التوكن", "Get your token"), T("توكنك الشخصي للاستماع. اختر الطريقة:", "Your personal listening token. Choose how:"));
        host.addView(button(a, T("عبر البريد الإلكتروني", "By email"), true, v -> showEmail(a, "")), a.lpm(-1, -2, 0, 0, 0, 8));
        host.addView(button(a, T("عبر بوت تيليجرام", "By Telegram bot"), false, v -> startTelegram(a)), a.lpm(-1, -2, 0, 0, 0, 8));
        host.addView(button(a, T("لدي توكن — إضافته", "I already have a token"), false, v -> showPaste(a)), a.lpm(-1, -2, 0, 0, 0, 0));
        host.addView(link(a, T("إغلاق", "Close"), v -> { if (dlg != null) dlg.dismiss(); }));
    }

    // ---- paste a token you already have ----
    /** Trim and strip spaces / invisible marks that come with a copy from Telegram. */
    static String clean(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\s\\u00A0\\u200B\\u200C\\u200D\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]+", "");
    }

    static void showPaste(final MainActivity a) {
        head(a, T("إضافة توكن", "Add a token"), T("الصق التوكن الذي حصلت عليه من تيليجرام أو البريد.", "Paste the token you got from Telegram or email."));
        final EditText et = input(a, T("الصق التوكن هنا", "Paste the token here"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 64);
        et.setTextSize(18); et.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        host.addView(et, a.lpm(-1, -2, 0, 0, 0, 8));
        final TextView err = msg(a, 0xFFE5736A); host.addView(err, a.lpm(-1, -2, 0, 0, 0, 8));
        final TextView go = button(a, T("تحقق واحفظ", "Check and save"), true, null); host.addView(go, a.lpm(-1, -2, 0, 0, 0, 8));
        final TextView pst = link(a, T("لصق من الحافظة", "Paste from clipboard"), null); host.addView(pst, a.lpm(-1, -2, 0, 0, 0, 0));
        host.addView(link(a, T("رجوع", "Back"), v -> showMenu(a)));
        pst.setOnClickListener(v -> {
            try {
                ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData cd = cm.getPrimaryClip();
                if (cd != null && cd.getItemCount() > 0) {
                    CharSequence t = cd.getItemAt(0).coerceToText(a);
                    if (t != null) { et.setText(t.toString().trim()); et.setSelection(et.getText().length()); say(err, "", 0); }
                }
            } catch (Exception e) {}
        });
        go.setOnClickListener(v -> {
            String raw = clean(et.getText().toString());
            if (raw.isEmpty()) { say(err, T("الصق التوكن أولاً", "Paste the token first"), 0xFFE5736A); return; }
            go.setEnabled(false); say(err, T("جارٍ التحقق...", "Checking..."), MainActivity.DIM);
            checkToken(a, raw, 0, go, err);
        });
    }

    /** Check the token with the service (/api/token/check). Tries it as typed, then upper case, since a token may be case-sensitive. */
    static void checkToken(final MainActivity a, final String raw, final int i, final TextView go, final TextView err) {
        java.util.List<String> cands = new java.util.ArrayList<>();
        cands.add(raw);
        String up = raw.toUpperCase(java.util.Locale.ROOT);
        if (!up.equals(raw)) cands.add(up);
        if (i >= cands.size()) {
            go.setEnabled(true);
            say(err, T("التوكن غير صحيح. تأكد أنك نسخته كاملاً.", "That token is not valid. Make sure you copied all of it."), 0xFFE5736A);
            return;
        }
        final String cand = cands.get(i);
        try { JSONObject b = new JSONObject(); b.put("token", cand);
            post(a, "/api/token/check", b, (st, j) -> {
                if (!alive) return;
                if (st == 200 && j.optBoolean("ok")) { a.sp.edit().putString("tok", cand).apply(); showToken(a, cand); return; }
                if (st == 200) { checkToken(a, raw, i + 1, go, err); return; }
                go.setEnabled(true); say(err, errText(st, j), 0xFFE5736A);
            });
        } catch (Exception e) { go.setEnabled(true); }
    }

    // ---- email ----
    static int resendLeft = 0;
    static void showEmail(final MainActivity a, String prefill) {
        head(a, T("التوكن عبر البريد", "Token by email"), T("اكتب بريدك وسنرسل لك كود تحقق من 6 أرقام.", "Enter your email and we will send a 6-digit code."));
        final EditText em = input(a, "name@example.com", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 120); em.setText(prefill);
        host.addView(em, a.lpm(-1, -2, 0, 0, 0, 8));
        final TextView err = msg(a, 0xFFE5736A); host.addView(err, a.lpm(-1, -2, 0, 0, 0, 8));
        final TextView go = button(a, T("إرسال الكود", "Send code"), true, null); host.addView(go, a.lpm(-1, -2, 0, 0, 0, 0));
        host.addView(link(a, T("رجوع", "Back"), v -> showMenu(a)));
        go.setOnClickListener(v -> {
            final String e = em.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            if (!e.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) { say(err, T("اكتب بريداً صحيحاً", "Enter a valid email"), 0xFFE5736A); return; }
            go.setEnabled(false); say(err, T("جارٍ الإرسال...", "Sending..."), MainActivity.DIM);
            try { JSONObject b = new JSONObject(); b.put("email", e);
                post(a, "/api/app/email/request", b, (st, j) -> {
                    if (!alive) return; go.setEnabled(true);
                    if (st == 200 && j.optBoolean("ok")) { resendLeft = j.optInt("resend_after", 60); showCode(a, e, j.optInt("expires_in", 600)); }
                    else if (st == 429 && j.optInt("retry_after", 0) > 0 && "wait".equals(j.optString("code"))) { resendLeft = j.optInt("retry_after"); say(err, errText(st, j), 0xFFE5736A); }
                    else say(err, errText(st, j), 0xFFE5736A);
                });
            } catch (Exception ex) { go.setEnabled(true); }
        });
    }

    static void showCode(final MainActivity a, final String email, int expires) {
        head(a, T("أدخل كود التحقق", "Enter the code"), T("أرسلنا كوداً إلى ", "We sent a code to ") + email + T("، صالح ", ", valid for ") + (expires / 60) + T(" دقائق.", " minutes."));
        final EditText code = input(a, "000000", InputType.TYPE_CLASS_NUMBER, 6); code.setTextSize(18); code.setLetterSpacing(0.3f);
        host.addView(code, a.lpm(-1, -2, 0, 0, 0, 8));
        final TextView err = msg(a, 0xFFE5736A); host.addView(err, a.lpm(-1, -2, 0, 0, 0, 8));
        final TextView go = button(a, T("تأكيد", "Verify"), true, null); host.addView(go, a.lpm(-1, -2, 0, 0, 0, 0));
        final TextView resend = link(a, "", null); host.addView(resend);
        host.addView(link(a, T("تغيير البريد", "Change email"), v -> showEmail(a, email)));
        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (!alive) return;
            if (resendLeft > 0) { resend.setText(T("إعادة الإرسال بعد ", "Resend in ") + resendLeft + T(" ثانية", " s")); resend.setOnClickListener(null); resendLeft--; a.ui.postDelayed(tick[0], 1000); }
            else { resend.setText(T("إعادة إرسال الكود", "Resend the code")); resend.setTextColor(MainActivity.ORANGE);
                resend.setOnClickListener(v -> { resend.setOnClickListener(null);
                    try { JSONObject b = new JSONObject(); b.put("email", email);
                        post(a, "/api/app/email/request", b, (st, j) -> { if (!alive) return;
                            if (st == 200 && j.optBoolean("ok")) { resendLeft = j.optInt("resend_after", 60); say(err, T("تم إرسال كود جديد", "A new code was sent"), MainActivity.DIM); resend.setTextColor(MainActivity.DIM); tick[0].run(); }
                            else { if (st == 429 && j.optInt("retry_after", 0) > 0) resendLeft = j.optInt("retry_after"); say(err, errText(st, j), 0xFFE5736A); resend.setTextColor(MainActivity.DIM); tick[0].run(); } });
                    } catch (Exception ex) {} }); }
        };
        tick[0].run();
        go.setOnClickListener(v -> {
            String c = code.getText().toString().trim();
            if (!c.matches("\\d{6}")) { say(err, T("اكتب الكود المكون من 6 أرقام", "Enter the 6-digit code"), 0xFFE5736A); return; }
            go.setEnabled(false); say(err, T("جارٍ التحقق...", "Verifying..."), MainActivity.DIM);
            try { JSONObject b = new JSONObject(); b.put("email", email); b.put("code", c);
                post(a, "/api/app/email/verify", b, (st, j) -> {
                    if (!alive) return; go.setEnabled(true);
                    String tk = j.optString("token", "");
                    if (st == 200 && j.optBoolean("ok") && !tk.isEmpty()) { a.sp.edit().putString("tok", tk).apply(); showToken(a, tk); }
                    else say(err, errText(st, j), 0xFFE5736A);
                });
            } catch (Exception ex) { go.setEnabled(true); }
        });
    }

    // ---- telegram ----
    /** Plain bot link: the menu option opens the bot at once, the bot answers /start with the token, and the user pastes it via "I already have a token" in the menu. */
    static final String BOT_URL = "https://t.me/YamanFM_Token_bot";
    static String tgLink = BOT_URL;

    /** Open the bot directly: no intermediate screen and no instructions. A failure screen appears only if nothing can open the link. */
    static void startTelegram(final MainActivity a) {
        tgLink = BOT_URL;
        if (!openBot(a)) showBotFallback(a);
    }
    static boolean openBot(final MainActivity a) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(tgLink))); return true; }
        catch (Exception e) { return false; }
    }
    static void copyLink(final MainActivity a) {
        try { ((ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("link", tgLink));
            android.widget.Toast.makeText(a, T("تم نسخ الرابط", "Link copied"), android.widget.Toast.LENGTH_SHORT).show(); } catch (Exception e) {}
    }
    static void showBotFallback(final MainActivity a) {
        head(a, T("التوكن عبر تيليجرام", "Token by Telegram"),
                T("تعذر فتح تيليجرام على هذا الجهاز. انسخ الرابط وافتحه من المتصفح أو من جهاز آخر.",
                  "Could not open Telegram on this device. Copy the link and open it in a browser or on another device."));
        host.addView(button(a, T("نسخ رابط البوت", "Copy the bot link"), true, v -> copyLink(a)), a.lpm(-1, -2, 0, 0, 0, 8));
        host.addView(link(a, T("رجوع", "Back"), v -> showMenu(a)));
    }
    /** Kept because MainActivity.onResume calls it; there is no polling. */
    static void onAppResume() {}

    // ---- token on screen ----
    static void showToken(final MainActivity a, final String tk) {
        a.privRows = null; a.privDone = false; a.loadPrivate();
        head(a, T("توكنك", "Your token"), T("احتفظ به ولا تشاركه مع أحد.", "Keep it and do not share it."));
        TextView t = a.tv(tk, 14, MainActivity.ORANGE, true); t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD); t.setGravity(Gravity.CENTER); t.setTextDirection(View.TEXT_DIRECTION_LTR); t.setTextIsSelectable(true);
        t.setPadding(a.dp(13), a.dp(13), a.dp(13), a.dp(13)); a.box(t, MainActivity.CARD, MainActivity.LINE, 13); host.addView(t, a.lpm(-1, -2, 0, 0, 0, 13));
        host.addView(button(a, T("نسخ التوكن", "Copy token"), true, v -> { try { ((ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("token", tk)); android.widget.Toast.makeText(a, T("تم النسخ", "Copied"), android.widget.Toast.LENGTH_SHORT).show(); } catch (Exception e) {} }), a.lpm(-1, -2, 0, 0, 0, 0));
        host.addView(link(a, T("الحصول على توكن جديد", "Get a different token"), v -> showMenu(a)));
        host.addView(link(a, T("إغلاق", "Close"), v -> { if (dlg != null) dlg.dismiss(); }));
        if (a.tokenBtn != null) a.tokenBtn.invalidate();
    }
}
