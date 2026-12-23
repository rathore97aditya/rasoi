package app.rasoi.core;

import java.util.ArrayList;
import java.util.List;

/** The "What's new" list that tools/changelog.sh writes from git history when a release is built. */
public final class Changelog {
    private Changelog() { }

    public static final class Release {
        public final String version, day;
        public final List<String> changes = new ArrayList<String>();

        Release(String version, String day) {
            this.version = version;
            this.day = day;
        }
    }

    /** Lines of "# version yyyy-mm-dd", each followed by its "- change" lines; newest first. */
    public static List<Release> read(String text) {
        List<Release> out = new ArrayList<Release>();
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.startsWith("# ")) {
                String[] head = line.substring(2).split(" ");
                out.add(new Release(head[0], head.length > 1 ? head[1] : ""));
            } else if (line.startsWith("- ") && !out.isEmpty()) {
                out.get(out.size() - 1).changes.add(line.substring(2));
            }
        }
        return out;
    }
}
