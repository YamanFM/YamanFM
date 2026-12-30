package pp.ua.yaman.fm;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Local storage for the two playback grants. Transport and provider policy are unchanged. */
final class PlaybackTokenStore {
    private static final String STORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "FoxFM.playback.token.v1";
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    // JVM fixtures have no Android KeyStore. Tests inject only a generated, ephemeral key.
    static SecretKey testKey;

    private PlaybackTokenStore() {}

    private static synchronized SecretKey key(boolean create) throws Exception {
        if (testKey != null) return testKey;
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        java.security.Key existing = store.getKey(KEY_ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;
        if (!create) throw new java.security.KeyStoreException("Playback key unavailable");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    private static String encryptedName(String name) { return name + "_secured_v1"; }

    static String read(SharedPreferences prefs, String name) {
        String blob = prefs.getString(encryptedName(name), null);
        if (blob != null) {
            byte[] clear = null;
            try {
                byte[] packed = Base64.decode(blob, Base64.NO_WRAP);
                if (packed.length <= IV_BYTES + TAG_BITS / 8) return null;
                Cipher cipher = Cipher.getInstance(CIPHER);
                cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(TAG_BITS, packed, 0, IV_BYTES));
                cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
                clear = cipher.doFinal(packed, IV_BYTES, packed.length - IV_BYTES);
                return new String(clear, StandardCharsets.UTF_8);
            } catch (Exception e) {
                android.util.Log.w("FoxTokens", "Saved grant unavailable; enter it again");
                return null;
            } finally { if (clear != null) Arrays.fill(clear, (byte) 0); }
        }
        String legacy = prefs.getString(name, null);
        if (legacy != null && !legacy.isEmpty()) {
            // Only discard the old value in the same successful write as its encrypted replacement.
            char[] previous = legacy.toCharArray();
            try { save(prefs, name, previous); }
            finally { Arrays.fill(previous, '\0'); }
        }
        return legacy;
    }

    static boolean save(SharedPreferences prefs, String name, char[] token) {
        if (token == null) return prefs.edit().remove(name).remove(encryptedName(name)).commit();
        byte[] clear = null;
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            byte[] iv = cipher.getIV();
            if (iv == null || iv.length != IV_BYTES) return false;
            cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
            clear = new String(token).getBytes(StandardCharsets.UTF_8);
            byte[] ciphertext = cipher.doFinal(clear);
            byte[] packed = Arrays.copyOf(iv, iv.length + ciphertext.length);
            System.arraycopy(ciphertext, 0, packed, iv.length, ciphertext.length);
            return prefs.edit().remove(name).putString(encryptedName(name), Base64.encodeToString(packed, Base64.NO_WRAP)).commit();
        } catch (Exception e) {
            android.util.Log.w("FoxTokens", "Could not save playback grant securely");
            return false;
        } finally { if (clear != null) Arrays.fill(clear, (byte) 0); }
    }
}
