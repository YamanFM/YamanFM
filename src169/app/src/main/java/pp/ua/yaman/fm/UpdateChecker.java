package pp.ua.yaman.fm;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * In-app update for Yaman FM, modeled on Yaman FM's UpdateChecker.
 *
 * The newest release is read from (in order, first valid answer wins):
 *   1. raw latest.json of the public updates repository aymana1993-dev/yamanFM-updates
 *      {"versionCode":161,"versionName":"1.61","apk":"https://.../YamanFM-1.61.apk","size":123,"sha256":"...","notes":"..."}
 *   2. GitHub API releases/latest of aymana1993-dev/yamanFM-updates
 *   3. raw latest.json / releases/latest of aymana1993-dev/YamanFM (used if that repository is public)
 *   4. the site manifest https://yamanfm.pp.ua/app/updates.json (legacy fallback)
 *
 * Plain HttpURLConnection only: no library, no Play services.
 * Download is verified by size, SHA-256 and the signing certificate of the installed app.
 */
final class UpdateChecker {

    static final String RAW_LATEST = "https://raw.githubusercontent.com/aymana1993-dev/yamanFM-updates/main/latest.json";
    static final String API_LATEST = "https://api.github.com/repos/aymana1993-dev/yamanFM-updates/releases/latest";
    static final String RAW_SOURCE_LATEST = "https://raw.githubusercontent.com/aymana1993-dev/YamanFM/main/latest.json";
    static final String API_SOURCE_LATEST = "https://api.github.com/repos/aymana1993-dev/YamanFM/releases/latest";
    static final String SITE_LATEST = "https://yamanfm.pp.ua/app/updates.json";
    static final long CHECK_TTL_MS = 12L * 60 * 60 * 1000; // one silent check every 12 hours
    static final String UA = "YamanFM-Android-Updater";
    static final String PREFS = "yfm";

    private UpdateChecker() {}

    static final class Info {
        int versionCode;
        String versionName = "";
        String apkUrl = "";
        String notes = "";
        String sha256 = "";
        long size;
    }

    interface Progress { void onProgress(int percent, long done, long total); }

    // ------------------------------------------------------------ stored state

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean due(Context c) {
        long at = prefs(c).getLong("update_last_check", 0);
        return at <= 0 || System.currentTimeMillis() - at >= CHECK_TTL_MS;
    }

    static void markChecked(Context c) {
        prefs(c).edit().putLong("update_last_check", System.currentTimeMillis()).apply();
    }

    /** versionCode of the installed app (BuildConfig is not generated in this project). */
    static int currentVersionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    static String currentVersionName(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------ reading

    /** Newest version from the update sources; throws when none answers. */
    static Info fetchLatest() throws Exception {
        Exception first = null;
        Info info;
        try {
            info = parseLatestJson(get(RAW_LATEST, 32000));
            if (valid(info)) return info;
        } catch (Exception e) { first = e; }
        try {
            info = parseReleaseJson(get(API_LATEST, 200000));
            if (valid(info)) return info;
        } catch (Exception e) { if (first == null) first = e; }
        try {
            info = parseLatestJson(get(RAW_SOURCE_LATEST, 32000));
            if (valid(info)) return info;
        } catch (Exception e) { if (first == null) first = e; }
        try {
            info = parseReleaseJson(get(API_SOURCE_LATEST, 200000));
            if (valid(info)) return info;
        } catch (Exception e) { if (first == null) first = e; }
        try {
            info = parseSiteJson(get(SITE_LATEST + "?t=" + System.currentTimeMillis() / 3600000L, 32000));
            if (valid(info)) return info;
        } catch (Exception e) { if (first == null) first = e; }
        throw first != null ? first : new Exception("update info unavailable");
    }

    private static boolean valid(Info i) {
        return i != null && i.versionCode > 0 && !i.apkUrl.isEmpty();
    }

    private static String get(String url, int maxBytes) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) >= 0) {
                    total += n;
                    if (total > maxBytes) throw new Exception("response too large");
                    out.write(buf, 0, n);
                }
                return out.toString("UTF-8");
            }
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** latest.json written by the updates repository. */
    static Info parseLatestJson(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        Info info = new Info();
        info.versionName = cleanVersion(o.optString("versionName", o.optString("version", "")));
        info.versionCode = o.optInt("versionCode", versionCodeFromName(info.versionName));
        info.apkUrl = firstNonEmpty(o.optString("apk", ""), o.optString("apkUrl", ""), o.optString("url", ""));
        info.sha256 = o.optString("sha256", "").trim().toLowerCase(Locale.US);
        info.notes = o.optString("notes", o.optString("changelog", ""));
        info.size = o.optLong("size", 0);
        return info;
    }

    /** GET /repos/.../releases/latest: tag_name + first .apk asset. */
    static Info parseReleaseJson(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        Info info = new Info();
        info.versionName = cleanVersion(o.optString("tag_name", o.optString("name", "")));
        info.versionCode = o.optInt("versionCode", versionCodeFromName(info.versionName));
        info.notes = o.optString("body", "");
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) {
            for (int k = 0; k < assets.length(); k++) {
                JSONObject a = assets.optJSONObject(k);
                if (a == null) continue;
                String name = a.optString("name", "");
                String url = a.optString("browser_download_url", "");
                if (name.toLowerCase(Locale.US).endsWith(".apk") && !url.isEmpty()) {
                    info.apkUrl = url;
                    info.size = a.optLong("size", 0);
                    break;
                }
            }
        }
        return info;
    }

    /** The site's old manifest: {"code":161,"name":"1.61","notes":"...","apk_url":"https://..."}. */
    static Info parseSiteJson(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        Info info = new Info();
        info.versionCode = o.optInt("code", o.optInt("versionCode", 0));
        info.versionName = cleanVersion(o.optString("name", o.optString("versionName", "")));
        if (info.versionName.isEmpty() && info.versionCode > 0) info.versionName = String.valueOf(info.versionCode);
        info.apkUrl = firstNonEmpty(o.optString("apk_url", ""), o.optString("apk", ""), o.optString("url", ""));
        info.notes = o.optString("notes", "");
        info.sha256 = o.optString("sha256", "").trim().toLowerCase(Locale.US);
        info.size = o.optLong("size", 0);
        return info;
    }

    static String cleanVersion(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        Matcher m = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?").matcher(s);
        return m.find() ? m.group(0) : s;
    }

    /** Yaman FM numbering: 1.60 <-> 160, 1.61 <-> 161 (versionCode = 100 + minor). */
    static int versionCodeFromName(String name) {
        if (name == null) return 0;
        Matcher m = Pattern.compile("(\\d+)\\.(\\d+)").matcher(name);
        if (!m.find()) return 0;
        try {
            int major = Integer.parseInt(m.group(1));
            int minor = Integer.parseInt(m.group(2));
            return major == 1 ? 100 + minor : major * 100 + minor;
        } catch (Exception e) {
            return 0;
        }
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) if (v != null && !v.trim().isEmpty()) return v.trim();
        return "";
    }

    // ------------------------------------------------------------ download

    /** Downloads the APK into cacheDir/updates, checks size, SHA-256 and signature, returns the file. */
    static File download(Context c, Info info, Progress progress) throws Exception {
        if (info.apkUrl == null || !info.apkUrl.startsWith("https://")) throw new Exception("insecure update link");
        File dir = new File(c.getCacheDir(), "updates");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("cannot create cache folder");
        String safe = info.versionName.replaceAll("[^0-9A-Za-z._-]", "_");
        if (safe.isEmpty()) safe = String.valueOf(info.versionCode);
        File out = new File(dir, "YamanFM-" + safe + ".apk");
        File part = new File(dir, "YamanFM-" + safe + ".apk.part");
        if (part.exists()) part.delete();

        HttpURLConnection conn = null;
        try {
            URL url = new URL(info.apkUrl);
            for (int hop = 0; hop < 6; hop++) {
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(30000);
                conn.setUseCaches(false);
                conn.setRequestProperty("User-Agent", UA);
                conn.setRequestProperty("Accept", "application/octet-stream");
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    conn = null;
                    if (loc == null || loc.isEmpty()) throw new Exception("bad redirect");
                    url = new URL(url, loc);
                    if (!"https".equalsIgnoreCase(url.getProtocol())) throw new Exception("insecure redirect");
                    continue;
                }
                if (code != 200) throw new Exception("HTTP " + code);
                break;
            }
            if (conn == null) throw new Exception("too many redirects");

            long total = info.size > 0 ? info.size : conn.getContentLengthLong();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long done = 0;
            int lastPercent = -1;
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream fos = new FileOutputStream(part)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    fos.write(buf, 0, n);
                    digest.update(buf, 0, n);
                    done += n;
                    if (progress != null) {
                        int pct = total > 0 ? (int) Math.min(100, done * 100 / total) : -1;
                        if (pct != lastPercent && (pct < 0 || pct - lastPercent >= 2 || pct == 100)) {
                            lastPercent = pct;
                            progress.onProgress(pct, done, total);
                        }
                    }
                }
                fos.flush();
            }
            if (info.size > 0 && done != info.size) throw new Exception("size mismatch");
            if (info.sha256 != null && info.sha256.length() == 64) {
                String got = hex(digest.digest());
                if (!got.equalsIgnoreCase(info.sha256)) throw new Exception("sha256 mismatch");
            }
            if (out.exists()) out.delete();
            if (!part.renameTo(out)) throw new Exception("cannot save the update file");
            if (!verifySignature(c, out)) {
                out.delete();
                throw new Exception("signature mismatch");
            }
            pruneDir(dir, out);
            return out;
        } catch (Exception e) {
            if (part.exists()) part.delete();
            throw e;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** The downloaded APK must be our package, signed with the same certificate as the installed app. */
    static boolean verifySignature(Context c, File apk) {
        try {
            PackageManager pm = c.getPackageManager();
            int flags = Build.VERSION.SDK_INT >= 28
                    ? PackageManager.GET_SIGNING_CERTIFICATES
                    : PackageManager.GET_SIGNATURES;
            PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
            if (archive == null || !c.getPackageName().equals(archive.packageName)) return false;
            Set<String> archiveCerts = certDigests(archive);
            PackageInfo installed = pm.getPackageInfo(c.getPackageName(), flags);
            Set<String> installedCerts = certDigests(installed);
            for (String s : archiveCerts) if (installedCerts.contains(s)) return true;
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private static Set<String> certDigests(PackageInfo pi) throws Exception {
        Set<String> out = new HashSet<>();
        if (pi == null) return out;
        Signature[] sigs = null;
        if (Build.VERSION.SDK_INT >= 28) {
            SigningInfo si = pi.signingInfo;
            if (si != null) sigs = si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
        } else {
            sigs = pi.signatures;
        }
        if (sigs == null) return out;
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (Signature s : sigs) if (s != null) out.add(hex(md.digest(s.toByteArray())));
        return out;
    }

    /** Removes older downloaded APKs/parts so the updates cache never piles up. */
    private static void pruneDir(File dir, File keep) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f == null || !f.isFile() || f.equals(keep)) continue;
            String n = f.getName().toLowerCase(Locale.US);
            if (n.endsWith(".apk") || n.endsWith(".part")) f.delete();
        }
    }

    private static String hex(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) sb.append(String.format(Locale.US, "%02x", b & 0xff));
        return sb.toString();
    }

    // ------------------------------------------------------------ install

    /** True when Android 8+ still blocks this app from opening the package installer. */
    static boolean needsInstallPermission(Context c) {
        return Build.VERSION.SDK_INT >= 26 && !c.getPackageManager().canRequestPackageInstalls();
    }

    static Intent installPermissionIntent(Context c) {
        return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + c.getPackageName()));
    }

    /** Opens the Android installer for the downloaded APK using the app's FileProvider (pp.ua.yaman.fm.files). */
    static void install(Activity a, File apk) {
        Uri uri = FileProvider.getUriForFile(a, a.getPackageName() + ".files", apk);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        i.setClipData(ClipData.newRawUri("yamanfm-update", uri));
        a.startActivity(i);
    }
}
