package pp.ua.yaman.fm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;

/**
 * Hidden admin panel: the radio site's /admin/ page inside a WebView.
 * No visible entry point anywhere in the app; it opens only from the secret gesture
 * (seven taps on the logo inside the About screen). The panel has its own password
 * gate, so no password is ever stored by the app: the session cookie lives in the
 * WebView cookie store only.
 */
public class AdminPanel extends Activity {
    static final String HOME = "https://yamanfm.pp.ua/admin/";
    static final int PICK_FILE = 71;

    WebView wv;
    ProgressBar bar;
    ValueCallback<Uri[]> fileCb;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(MainActivity.BG);
        root.setLayoutDirection(MainActivity.DIR);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // top bar: back + title
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(13), dp(8), dp(13), dp(8));
        TextView back = tv(MainActivity.DIR == View.LAYOUT_DIRECTION_RTL ? "→" : "←", 18, MainActivity.TXT, true);
        back.setGravity(Gravity.CENTER); box(back, MainActivity.CARD, MainActivity.LINE, 21);
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(43), dp(43)));
        TextView title = tv(MainActivity.T("لوحة التحكم", "Control panel"), 18, MainActivity.TXT, true);
        title.setGravity(Gravity.CENTER);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView reload = tv("⟳", 18, MainActivity.TXT, true);
        reload.setGravity(Gravity.CENTER); box(reload, MainActivity.CARD, MainActivity.LINE, 21);
        reload.setOnClickListener(v -> wv.reload());
        top.addView(reload, new LinearLayout.LayoutParams(dp(43), dp(43)));
        col.addView(top, new LinearLayout.LayoutParams(-1, -2));

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100); bar.setProgress(0); bar.setVisibility(View.GONE);
        col.addView(bar, new LinearLayout.LayoutParams(-1, dp(3)));

        wv = new WebView(this);
        wv.setBackgroundColor(MainActivity.BG);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(wv, true);

        wv.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl() == null ? "" : r.getUrl().toString();
                if (isDownload(u)) { save(u); return true; }
                return false;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String u) {
                if (isDownload(u)) { save(u); return true; }
                return false;
            }
            @Override public void onPageFinished(WebView v, String u) { bar.setVisibility(View.GONE); }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) {
                bar.setVisibility(p < 100 ? View.VISIBLE : View.GONE);
                bar.setProgress(p);
            }
            @Override public boolean onJsAlert(WebView v, String u, String msg, final JsResult r) {
                new AlertDialog.Builder(AdminPanel.this, android.R.style.Theme_Material_Dialog_Alert)
                        .setMessage(msg).setCancelable(false)
                        .setPositiveButton(MainActivity.T("حسناً", "OK"), (d, w) -> r.confirm()).show();
                return true;
            }
            @Override public boolean onJsConfirm(WebView v, String u, String msg, final JsResult r) {
                new AlertDialog.Builder(AdminPanel.this, android.R.style.Theme_Material_Dialog_Alert)
                        .setMessage(msg).setCancelable(false)
                        .setPositiveButton(MainActivity.T("موافق", "OK"), (d, w) -> r.confirm())
                        .setNegativeButton(MainActivity.T("إلغاء", "Cancel"), (d, w) -> r.cancel()).show();
                return true;
            }
            @Override public boolean onJsPrompt(WebView v, String u, String msg, String def, final JsPromptResult r) {
                final EditText et = new EditText(AdminPanel.this);
                et.setText(def == null ? "" : def);
                et.setTextColor(Color.WHITE);
                new AlertDialog.Builder(AdminPanel.this, android.R.style.Theme_Material_Dialog_Alert)
                        .setMessage(msg).setView(et).setCancelable(false)
                        .setPositiveButton(MainActivity.T("موافق", "OK"), (d, w) -> r.confirm(et.getText().toString()))
                        .setNegativeButton(MainActivity.T("إلغاء", "Cancel"), (d, w) -> r.cancel()).show();
                return true;
            }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                fileCb = cb;
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(i, PICK_FILE);
                    return true;
                } catch (Exception e) { fileCb = null; return false; }
            }
        });

        wv.setDownloadListener(new DownloadListener() {
            @Override public void onDownloadStart(String url, String ua, String cd, String mime, long len) { save(url); }
        });

        col.addView(wv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        wv.loadUrl(HOME);
    }

    static boolean isDownload(String u) {
        if (u == null) return false;
        return u.contains("/api/admin/export") || u.contains("/api/admin/backup") || u.contains("/api/admin/tv-backup");
    }

    /** Fetch the file with the WebView's own session cookie, then save it where the user can find it. */
    void save(final String url) {
        Toast.makeText(this, MainActivity.T("جارٍ تنزيل الملف...", "Downloading..."), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                String cookie = CookieManager.getInstance().getCookie(url);
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(30000);
                c.setRequestProperty("x-admin", "1");
                c.setRequestProperty("Referer", HOME);
                c.setRequestProperty("User-Agent", wv.getSettings().getUserAgentString());
                if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
                int st = c.getResponseCode();
                if (st != 200) { done(false, MainActivity.T("تعذر التنزيل (", "Download failed (") + st + ")"); return; }
                String name = fileName(c.getHeaderField("Content-Disposition"), url);
                String mime = name.endsWith(".json") ? "application/json" : "application/octet-stream";
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                    v.put(MediaStore.Downloads.MIME_TYPE, mime);
                    v.put(MediaStore.Downloads.IS_PENDING, 1);
                    Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    if (u == null) { done(false, MainActivity.T("تعذر حفظ الملف", "Could not save the file")); return; }
                    try (InputStream in = c.getInputStream(); OutputStream out = getContentResolver().openOutputStream(u)) {
                        if (out == null) throw new Exception("no stream");
                        copy(in, out);
                    }
                    v.clear(); v.put(MediaStore.Downloads.IS_PENDING, 0);
                    getContentResolver().update(u, v, null, null);
                    done(true, MainActivity.T("حُفظ في التنزيلات: ", "Saved to Downloads: ") + name);
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (dir == null) dir = getFilesDir();
                    File f = new File(dir, name);
                    try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) { copy(in, out); }
                    done(true, MainActivity.T("حُفظ الملف: ", "Saved: ") + f.getAbsolutePath());
                }
            } catch (Exception e) {
                done(false, MainActivity.T("تعذر التنزيل، حاول مرة أخرى", "Download failed, try again"));
            } finally { if (c != null) c.disconnect(); }
        }).start();
    }

    static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        out.flush();
    }

    static String fileName(String cd, String url) {
        String name = "";
        if (cd != null) {
            int i = cd.toLowerCase().indexOf("filename*=");
            if (i >= 0) {
                String rest = cd.substring(i + 10);
                int semi = rest.indexOf(';'); if (semi > 0) rest = rest.substring(0, semi);
                rest = rest.trim();
                int q = rest.indexOf("''");
                if (q >= 0) rest = rest.substring(q + 2);
                try { name = URLDecoder.decode(rest, "UTF-8"); } catch (Exception ignored) { name = rest; }
            } else {
                i = cd.toLowerCase().indexOf("filename=");
                if (i >= 0) {
                    name = cd.substring(i + 9).trim();
                    int semi = name.indexOf(';'); if (semi > 0) name = name.substring(0, semi);
                    name = name.replace("\"", "").trim();
                }
            }
        }
        if (name.isEmpty()) {
            String p = url == null ? "" : url;
            int qm = p.indexOf('?'); if (qm >= 0) p = p.substring(0, qm);
            int sl = p.lastIndexOf('/');
            name = sl >= 0 ? p.substring(sl + 1) : p;
        }
        name = name.replaceAll("[\\\\/:*?\"<>|]+", "-").trim();
        if (name.isEmpty()) name = "yaman-admin";
        if (!name.contains(".")) name = name + ".json";
        return name;
    }

    void done(final boolean ok, final String msg) {
        runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show());
    }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        if (req == PICK_FILE) {
            if (fileCb != null) fileCb.onReceiveValue(res == RESULT_OK && d != null && d.getData() != null ? new Uri[]{d.getData()} : null);
            fileCb = null;
            return;
        }
        super.onActivityResult(req, res, d);
    }

    @Override public void onBackPressed() {
        if (wv != null && wv.canGoBack()) wv.goBack(); else super.onBackPressed();
    }

    @Override protected void onPause() {
        super.onPause();
        try { CookieManager.getInstance().flush(); } catch (Exception ignored) {}
        if (wv != null) wv.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (wv != null) wv.onResume();
    }

    @Override protected void onDestroy() {
        try { CookieManager.getInstance().flush(); } catch (Exception ignored) {}
        if (wv != null) { wv.loadUrl("about:blank"); wv.destroy(); }
        super.onDestroy();
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    TextView tv(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    void box(View v, int bg, int stroke, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg); g.setCornerRadius(dp(r)); g.setStroke(dp(1), stroke);
        v.setBackground(g);
    }

    LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w < 0 ? w : dp(w), h < 0 ? h : dp(h)); }

    LinearLayout.LayoutParams lpm(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w < 0 ? w : dp(w), h < 0 ? h : dp(h));
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }
}
