package pp.ua.yaman.fm;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Keeps the last crash on the phone so it can be read from inside the app.
 * No logcat, no cable: the stack trace goes to a file and the admin screen shows it.
 */
public final class CrashLog {
    static final String LAST = "crash-last.txt", PREV = "crash-prev.txt";

    private CrashLog() {}

    static void install(final Context ctx) {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, t) -> {
            try { save(ctx, thread, t); } catch (Throwable ignored) {}
            if (prev != null) prev.uncaughtException(thread, t);
        });
    }

    static void save(Context ctx, Thread thread, Throwable t) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        pw.println("Yaman FM · " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
        try { pw.println("version " + ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName); } catch (Throwable ignored) {}
        pw.println("android " + Build.VERSION.RELEASE + " · " + Build.MANUFACTURER + " " + Build.MODEL);
        pw.println("thread " + (thread == null ? "?" : thread.getName()));
        pw.println();
        t.printStackTrace(pw);
        pw.flush();
        File dir = ctx.getFilesDir();
        File last = new File(dir, LAST);
        if (last.exists()) last.renameTo(new File(dir, PREV));
        try (FileOutputStream o = new FileOutputStream(last)) { o.write(sw.toString().getBytes("UTF-8")); } catch (Throwable ignored) {}
    }

    static String read(Context ctx, String name) {
        try {
            File f = new File(ctx.getFilesDir(), name);
            if (!f.exists()) return "";
            byte[] b = new byte[(int) f.length()];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { int n = in.read(b); return n <= 0 ? "" : new String(b, 0, n, "UTF-8"); }
        } catch (Throwable t) { return ""; }
    }

    static void clear(Context ctx) {
        try { new File(ctx.getFilesDir(), LAST).delete(); new File(ctx.getFilesDir(), PREV).delete(); } catch (Throwable ignored) {}
    }
}
