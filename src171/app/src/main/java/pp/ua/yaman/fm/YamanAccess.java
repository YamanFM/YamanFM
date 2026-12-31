package pp.ua.yaman.fm;

/** Minimal access holder (no Fox/Anis link sync in Yaman FM). */
final class YamanAccess {
    interface Grant {
        String playback(int channel);
        String shareable(int channel);
        Integer totalListeners();
    }
    static final class Session {
        Grant grant() { return null; }
    }
}
