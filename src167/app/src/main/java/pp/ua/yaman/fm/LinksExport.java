package pp.ua.yaman.fm;

import java.util.ArrayList;
import java.util.List;

/** Stub after removing Fox/Anis link sync from Yaman FM. */
final class LinksExport {
    enum Content { FOX, ANIS, BOTH }
    static final int PROC_ALL = 0, PROC_ALI = 1;

    static final class Entry {
        final String name, url;
        Entry(String name, String url) { this.name = name; this.url = url; }
    }

    static List<Entry> entries(Content content, YamanAccess.Grant fox, AnisAccess.Grant anis, int proc) {
        return new ArrayList<>();
    }
}
