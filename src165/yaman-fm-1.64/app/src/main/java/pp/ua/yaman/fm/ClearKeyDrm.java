package pp.ua.yaman.fm;

import android.os.Looper;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.DrmInitData;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager;
import androidx.media3.exoplayer.drm.DrmSession;
import androidx.media3.exoplayer.drm.DrmSessionEventListener;
import androidx.media3.exoplayer.drm.DrmSessionManager;
import androidx.media3.exoplayer.drm.FrameworkMediaDrm;
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * ClearKey (W3C EME) for DASH channels that carry "keys": ["kid:key", ...] (hex) in tv.json.
 *
 * <p>Most of those manifests declare only Widevine/PlayReady ContentProtection (and some, like
 * StarzPlay, omit cenc:default_KID too), so Media3's DefaultDrmSessionManager(CLEARKEY_UUID) would
 * fail with MissingSchemeDataException. This wrapper replaces Format.drmInitData with a W3C Common
 * PSSH (version 1) carrying our KIDs before delegating, and answers key requests locally with the
 * ClearKey JSON licence (LocalMediaDrmCallback). The Android ClearKey CDM does the decryption.
 */
@UnstableApi
final class ClearKeyDrm implements DrmSessionManager {

    private final DefaultDrmSessionManager delegate;
    private final DrmInitData clearKeyInit;

    private ClearKeyDrm(DefaultDrmSessionManager delegate, DrmInitData clearKeyInit) {
        this.delegate = delegate;
        this.clearKeyInit = clearKeyInit;
    }

    /** True when this device's MediaDrm has the ClearKey CDM. */
    static boolean supported() {
        try {
            return android.media.MediaDrm.isCryptoSchemeSupported(C.CLEARKEY_UUID);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Builds a manager from "kid:key" pairs (hex, separated by comma, semicolon or space), or null
     * when the entry has no usable keys or the device has no ClearKey CDM.
     */
    @Nullable
    static ClearKeyDrm create(String keys) {
        try {
            if (keys == null || keys.trim().isEmpty()) return null;
            if (!supported()) return null;
            List<byte[]> kids = new ArrayList<>();
            StringBuilder json = new StringBuilder("{\"keys\":[");
            int n = 0;
            for (String part : keys.split("[,;\\s]+")) {
                String s = part.trim();
                if (s.isEmpty()) continue;
                int c = s.indexOf(':');
                if (c <= 0) continue;
                byte[] kid = hex(s.substring(0, c));
                byte[] key = hex(s.substring(c + 1));
                if (kid == null || kid.length != 16 || key == null || key.length != 16) continue;
                kids.add(kid);
                if (n > 0) json.append(',');
                json.append("{\"kty\":\"oct\",\"k\":\"").append(b64u(key)).append("\",\"kid\":\"").append(b64u(kid)).append("\"}");
                n++;
            }
            if (n == 0) return null;
            json.append("],\"type\":\"temporary\"}");
            byte[] pssh = commonPssh(kids);
            DrmInitData init = new DrmInitData("cenc",
                    Collections.singletonList(new DrmInitData.SchemeData(C.COMMON_PSSH_UUID, MimeTypes.VIDEO_MP4, pssh)));
            DefaultDrmSessionManager dm = new DefaultDrmSessionManager.Builder()
                    .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                    .setMultiSession(false)
                    .setPlayClearSamplesWithoutKeys(true)
                    .build(new LocalMediaDrmCallback(json.toString().getBytes(StandardCharsets.UTF_8)));
            return new ClearKeyDrm(dm, init);
        } catch (Throwable t) {
            return null;
        }
    }

    private Format withInit(Format f) {
        try {
            if (f == null) return null;
            return f.buildUpon().setDrmInitData(clearKeyInit).build();
        } catch (Throwable t) {
            return f;
        }
    }

    @Override public void prepare() { delegate.prepare(); }
    @Override public void release() { delegate.release(); }
    @Override public void setPlayer(Looper playbackLooper, PlayerId playerId) { delegate.setPlayer(playbackLooper, playerId); }

    @Override public DrmSessionReference preacquireSession(@Nullable DrmSessionEventListener.EventDispatcher eventDispatcher, Format format) {
        return delegate.preacquireSession(eventDispatcher, withInit(format));
    }

    @Nullable @Override public DrmSession acquireSession(@Nullable DrmSessionEventListener.EventDispatcher eventDispatcher, Format format) {
        return delegate.acquireSession(eventDispatcher, withInit(format));
    }

    @Override public int getCryptoType(Format format) {
        try {
            int t = delegate.getCryptoType(withInit(format));
            return t == C.CRYPTO_TYPE_UNSUPPORTED ? C.CRYPTO_TYPE_FRAMEWORK : t;
        } catch (Throwable e) {
            return format != null && format.drmInitData != null ? C.CRYPTO_TYPE_FRAMEWORK : C.CRYPTO_TYPE_NONE;
        }
    }

    private static byte[] hex(String s) {
        if (s == null) return null;
        String h = s.trim().toLowerCase(Locale.US);
        if (h.length() % 2 != 0) return null;
        byte[] out = new byte[h.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(h.charAt(i * 2), 16);
            int lo = Character.digit(h.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    private static String b64u(byte[] b) {
        return android.util.Base64.encodeToString(b,
                android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING | android.util.Base64.NO_WRAP);
    }

    /** W3C Common PSSH box (version 1) for the given 16-byte KIDs — the same shape ExoPlayer's DASH parser builds from cenc:default_KID. */
    private static byte[] commonPssh(List<byte[]> kids) {
        int size = 4 + 4 + 4 + 16 + 4 + (16 * kids.size()) + 4;
        ByteBuffer b = ByteBuffer.allocate(size);
        b.putInt(size);
        b.put((byte) 'p'); b.put((byte) 's'); b.put((byte) 's'); b.put((byte) 'h');
        b.putInt(0x01000000);   // version 1, flags 0
        b.putLong(C.COMMON_PSSH_UUID.getMostSignificantBits());
        b.putLong(C.COMMON_PSSH_UUID.getLeastSignificantBits());
        b.putInt(kids.size());
        for (byte[] k : kids) b.put(k);
        b.putInt(0);            // no extra data
        return b.array();
    }
}
