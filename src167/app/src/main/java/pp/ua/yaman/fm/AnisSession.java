package pp.ua.yaman.fm;

import android.content.Context;

final class AnisSession {
    private static final AnisSession I = new AnisSession();
    final AnisAccess.Session access = new AnisAccess.Session();
    static AnisSession get(Context c) { return I; }
}
