package pp.ua.yaman.fm;

import android.content.Context;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;

/** On-device Media3 entry point. Keep each playback surface's independent policy. */
final class AppPlayback {
    private AppPlayback() {}

    static ExoPlayer.Builder builder(Context context) {
        return new ExoPlayer.Builder(context);
    }

    static DefaultLoadControl radioLoadControl() {
        // Restore the established one-second startup target. The delay proxy transport is unchanged.
        return new DefaultLoadControl.Builder()
            .setBufferDurationsMs(10_000, 30_000, 1_000, 3_000)
            .build();
    }
}
