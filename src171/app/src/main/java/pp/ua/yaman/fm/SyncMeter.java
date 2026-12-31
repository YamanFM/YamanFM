package pp.ua.yaman.fm;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import java.util.ArrayList;

/** Measures how far the phone sound lags behind the TV: stadium band energy of the mic vs the player's PCM. */
final class SyncMeter {
    static final int SR = 16000, FRAME_MS = 20;

    /** RBJ band-pass biquad. */
    static final class Biquad {
        private double b0, b1, b2, a1, a2, x1, x2, y1, y2;
        private final double f0, q;
        Biquad(double f0, double q, int rate) { this.f0 = f0; this.q = q; setRate(rate); }
        void setRate(int rate) {
            double w0 = 2 * Math.PI * f0 / rate, al = Math.sin(w0) / (2 * q), a0 = 1 + al;
            b0 = al / a0; b1 = 0; b2 = -al / a0; a1 = -2 * Math.cos(w0) / a0; a2 = (1 - al) / a0;
            x1 = x2 = y1 = y2 = 0;
        }
        double process(double x) {
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x; y2 = y1; y1 = y; return y;
        }
    }

    interface Callback { void onResult(int delayMs, boolean ok); }

    static volatile boolean running = false;

    static void measure(final Callback cb) {
        if (running) return;
        running = true;
        synchronized (PcmTap.class) { PcmTap.ts = new ArrayList<>(); PcmTap.en = new ArrayList<>(); }
        PcmTap.active = true;
        new Thread(() -> {
            ArrayList<Long> mts = new ArrayList<>(); ArrayList<Float> men = new ArrayList<>();
            AudioRecord rec = null;
            try {
                int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                rec = new AudioRecord(MediaRecorder.AudioSource.MIC, SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, SR));
                rec.startRecording();
                Biquad lo = new Biquad(180, 1.2, SR), hi = new Biquad(5000, 1.2, SR);
                short[] buf = new short[SR / 50];
                long end = android.os.SystemClock.uptimeMillis() + 30000;
                double acc = 0; int n = 0;
                while (android.os.SystemClock.uptimeMillis() < end && running) {
                    int r = rec.read(buf, 0, buf.length);
                    if (r <= 0) continue;
                    for (int i = 0; i < r; i++) {
                        double v = buf[i] / 32768.0;
                        double a = lo.process(v), b = hi.process(v);
                        acc += a * a + b * b;
                    }
                    n += r;
                    long now = android.os.SystemClock.uptimeMillis();
                    mts.add(now); men.add((float) (acc / Math.max(1, n)));
                    acc = 0; n = 0;
                }
            } catch (Throwable t) { }
            finally { try { if (rec != null) { rec.stop(); rec.release(); } } catch (Throwable ignored) {} }
            PcmTap.active = false;
            running = false;
            int delay = compute(mts, men);
            cb.onResult(delay, delay >= 0);
        }, "sync-meter").start();
    }

    static void stop() { running = false; }

    /** Aligns the two timestamped envelopes and returns mic - player lag in ms (best correlation). */
    static int compute(ArrayList<Long> mts, ArrayList<Float> men) {
        ArrayList<Long> pts; ArrayList<Float> pen;
        synchronized (PcmTap.class) { pts = new ArrayList<>(PcmTap.ts); pen = new ArrayList<>(PcmTap.en); }
        if (mts.size() < 50 || pts.size() < 50) return -1;
        long start = Math.max(mts.get(0), pts.get(0)), end = Math.min(mts.get(mts.size() - 1), pts.get(pts.size() - 1));
        if (end - start < 6000) return -1;
        int n = (int) ((end - start) / FRAME_MS);
        double[] m = bucket(mts, men, start, n), p = bucket(pts, pen, start, n);
        normalize(m); normalize(p);
        int best = -1; double bestScore = -1e9;
        for (int lag = -n / 2; lag <= n / 2; lag++) {
            double s = 0; int c = 0;
            for (int i = 0; i < n; i++) {
                int j = i - lag;
                if (j < 0 || j >= n) continue;
                s += m[i] * p[j]; c++;
            }
            if (c < n / 3) continue;
            double sc = s / c;
            if (sc > bestScore) { bestScore = sc; best = lag; }
        }
        return best < 0 ? -1 : best * FRAME_MS;
    }

    private static double[] bucket(ArrayList<Long> ts, ArrayList<Float> en, long start, int n) {
        double[] out = new double[n];
        for (int i = 0; i < ts.size() && i < en.size(); i++) {
            int k = (int) ((ts.get(i) - start) / FRAME_MS);
            if (k >= 0 && k < n) out[k] = Math.max(out[k], en.get(i));
        }
        return out;
    }

    private static void normalize(double[] a) {
        double m = 0; for (double v : a) m += v; m /= Math.max(1, a.length);
        double s = 0; for (double v : a) s += (v - m) * (v - m);
        s = Math.sqrt(s / Math.max(1, a.length)); if (s < 1e-9) s = 1;
        for (int i = 0; i < a.length; i++) a[i] = (a[i] - m) / s;
    }
}
