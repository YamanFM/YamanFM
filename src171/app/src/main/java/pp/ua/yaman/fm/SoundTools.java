package pp.ua.yaman.fm;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.audiofx.Equalizer;

/** Audio tools ported from the Anis FM listening tools: an equalizer with speech-clarity, warm and presence presets. */
final class SoundTools {
    static final String[] PRESETS_AR = {"عادي", "وضوح الكلام", "صوت دافئ", "معادل"};
    static final String[] PRESETS_EN = {"Normal", "Speech clarity", "Warm sound", "Equalizer"};
    private static Equalizer eq;

    static int current(Context c) {
        try { return c.getSharedPreferences("yfm", Context.MODE_PRIVATE).getInt("eq_preset", 0); } catch (Throwable t) { return 0; }
    }

    static void select(Context c, int preset) {
        try { c.getSharedPreferences("yfm", Context.MODE_PRIVATE).edit().putInt("eq_preset", preset).apply(); } catch (Throwable t) {}
        apply(PlayerService.audioSessionId(), preset);
    }

    static void apply(int sessionId, int preset) {
        try { if (eq != null) { eq.setEnabled(false); eq.release(); } } catch (Throwable t) {}
        eq = null;
        if (preset <= 0 || sessionId == 0) return;
        try {
            eq = new Equalizer(0, sessionId);
            short bands = eq.getNumberOfBands();
            short[] range = eq.getBandLevelRange();
            short lo = range[0], hi = range[1];
            for (short b = 0; b < bands; b++) {
                int f = eq.getCenterFreq(b) / 1000; // Hz
                float v;
                if (preset == 1) {           // speech clarity: cut rumble, lift voices
                    if (f < 400) v = -0.5f; else if (f <= 4000) v = 0.8f; else v = 0.4f;
                } else if (preset == 2) {    // warm: fuller low end
                    if (f < 250) v = 0.7f; else if (f < 2000) v = 0.1f; else v = -0.3f;
                } else {                     // presence / stadium
                    if (f < 500) v = -0.2f; else if (f <= 3000) v = 1f; else v = 0.2f;
                }
                short lvl = (short) (v > 0 ? hi * v : lo * (-v));
                eq.setBandLevel(b, lvl);
            }
            eq.setEnabled(true);
        } catch (Throwable t) { eq = null; }
    }
}
