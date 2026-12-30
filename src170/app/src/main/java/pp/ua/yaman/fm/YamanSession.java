package pp.ua.yaman.fm;

import android.content.Context;

final class YamanSession {
    private static final YamanSession I = new YamanSession();
    final YamanAccess.Session access = new YamanAccess.Session();
    static YamanSession get(Context c) { return I; }
}
