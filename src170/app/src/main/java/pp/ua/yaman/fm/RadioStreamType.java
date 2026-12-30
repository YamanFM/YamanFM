package pp.ua.yaman.fm;

import android.net.Uri;
import androidx.media3.common.MimeTypes;
import java.util.Locale;

final class RadioStreamType {
    private RadioStreamType() {}

    static String mime(String url) {
        Uri parsed = Uri.parse(url);
        String path = parsed.getPath();
        path = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (path.endsWith(".m3u8")) return MimeTypes.APPLICATION_M3U8;
        if (path.endsWith(".mpd")) return MimeTypes.APPLICATION_MPD;
        // The extensionless public Wahi entry redirects to audio/mpeg (Dec 14 catalog check).
        if ("stream.zeno.fm".equalsIgnoreCase(parsed.getHost()) && path.equals("/laiyy6xuarqvv")) return MimeTypes.AUDIO_MPEG;
        return null; // Preserve Media3 detection on unknown or unverified catalog entries.
    }
}
