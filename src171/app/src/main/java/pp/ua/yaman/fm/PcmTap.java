package pp.ua.yaman.fm;

import androidx.media3.common.audio.AudioProcessor.AudioFormat;
import androidx.media3.common.audio.BaseAudioProcessor;
import java.nio.ByteBuffer;
import java.util.ArrayList;

/** Captures the player's own PCM (no mic) and builds the stadium-noise energy envelope (crowd band only). */
final class PcmTap extends BaseAudioProcessor {
    static volatile ArrayList<Long> ts = new ArrayList<>();
    static volatile ArrayList<Float> en = new ArrayList<>();
    static volatile boolean active = false;

    private int rate = 44100, ch = 2;
    private final SyncMeter.Biquad lo = new SyncMeter.Biquad(180, 1.2, 48000);
    private final SyncMeter.Biquad hi = new SyncMeter.Biquad(5000, 1.2, 48000);
    private double acc = 0; private int n = 0;

    @Override protected AudioFormat onConfigure(AudioFormat in) {
        rate = in.sampleRate; ch = in.channelCount;
        lo.setRate(rate); hi.setRate(rate);
        return in;
    }

    @Override public void queueInput(ByteBuffer input) {
        int size = input.remaining();
        if (size <= 0) return;
        ByteBuffer copy = input.duplicate();
        ByteBuffer out = replaceOutputBuffer(size);
        out.put(input);
        out.flip();
        if (!active) return;
        int frameLen = Math.max(1, rate * ch / 50); // 20 ms of samples
        while (copy.remaining() >= 2) {
            short s = copy.getShort();
            double v = s / 32768.0;
            double a = lo.process(v), b = hi.process(v);
            acc += a * a + b * b;
            if (++n >= frameLen) {
                long now = android.os.SystemClock.uptimeMillis();
                synchronized (PcmTap.class) { ts.add(now); en.add((float) (acc / n)); }
                acc = 0; n = 0;
            }
        }
    }
}
