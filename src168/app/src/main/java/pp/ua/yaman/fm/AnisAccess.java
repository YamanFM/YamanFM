package pp.ua.yaman.fm;

/** Minimal access holder (no Anis link sync in Yaman FM). */
final class AnisAccess {
    interface Grant {
        String playback(int channel);
        String shareable(int channel);
        Integer totalListeners();
    }
    static final class Session {
        Grant grant() { return null; }
    }
}
