package com.kooo.evcam.companion;

import java.util.ArrayList;
import java.util.List;

/**
 * The update check's reading of a GitHub releases document (stage A5: the app part goes online for this and for the
 * TomTom limits only). {@link UpdateClient} fetches the document; everything here is plain Java, so the tests run it on
 * a JVM with no Android and no network.
 *
 * <p><b>Why the list and not {@code /releases/latest}.</b> That endpoint answers only for full releases and skips every
 * pre-release, so an app that publishes betas would be told "no update" forever. The list is read instead and the
 * acceptable releases are picked here.</p>
 *
 * <p><b>What is parsed.</b> The document is a JSON array of release objects and only five keys are read: {@code
 * tag_name}, {@code draft}, {@code prerelease} and, inside {@code assets}, {@code name}, {@code size} and {@code
 * browser_download_url}. A key inside a nested object (the author, for instance) is never taken for one of these: the
 * scanner tracks string state and bracket depth, so only a key at the top level of the object being read counts.</p>
 *
 * <p><b>What counts as a build.</b> A release is offered only when it has an asset named the way {@code app/build.sh}
 * names its output ({@code zker-hub-link-<version>-<build>.apk}), that is not a {@code -dirty} or {@code -debug} build,
 * and whose size GitHub reports between 1 byte and {@link #MAX_BYTES}. A release with no such asset is skipped rather
 * than offered as a source archive.</p>
 */
final class Releases {
    /** The repository the check reads. Change these two lines to follow another fork; nothing else names it. */
    static final String OWNER = "Fabbbrrr";
    static final String REPO = "zker-hub-link";

    /** The list endpoint. Twenty releases is far more than the app could ever step through one at a time. */
    static final String LIST_URL = "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases?per_page=20";

    /** The page a person opens in a browser when the download path is refused. */
    static final String PAGE_URL = "https://github.com/" + OWNER + "/" + REPO + "/releases";

    /** The file name {@code app/build.sh} writes, less its version: {@code zker-hub-link-1.1.0-1100000.apk}. */
    static final String ASSET_PREFIX = "zker-hub-link-";

    /** A build past this is refused rather than downloaded. The app itself is 4.5 MB, so this is room to grow. */
    static final long MAX_BYTES = 64L * 1024 * 1024;

    /** One release the check will consider. */
    static final class Release {
        final String version;
        final boolean pre;
        final String asset;
        final long bytes;
        final String url;
        /** Where the release publishes the APK's SHA-256, or null when it publishes none. The download is checked without it. */
        final String digestUrl;
        /** What the release's own notes say it changed, as GitHub wrote it; empty when the release says nothing. */
        final String notes;

        Release(String version, boolean pre, String asset, long bytes, String url, String digestUrl, String notes) {
            this.version = version;
            this.pre = pre;
            this.asset = asset;
            this.bytes = bytes;
            this.url = url;
            this.digestUrl = digestUrl;
            this.notes = notes == null ? "" : notes;
        }
    }

    private Releases() {
    }

    /**
     * The newest release holding a build newer than {@code installed}, or null when there is none. GitHub orders the
     * list by creation date, not by version, so every acceptable release is compared and the highest wins.
     *
     * @param installed a version like {@code 1.0.0}; anything this compares as not smaller is treated as installed
     * @param includePre offer pre-releases too
     */
    static Release pick(String json, String installed, boolean includePre) {
        Release best = null;
        for (Release r : parse(json)) {
            if (r.pre && !includePre) {
                continue;
            }
            if (older(r.version, installed)) {
                continue;
            }
            if (best == null || Changelog.compare(r.version, best.version) > 0) {
                best = r;
            }
        }
        return best;
    }

    /**
     * True when {@code version} is not newer than {@code installed}. An installed version the changelog cannot read is
     * not a reason to offer nothing: it counts as older than every release found, so the owner is never stuck.
     */
    private static boolean older(String version, String installed) {
        try {
            return Changelog.compare(version, installed) <= 0;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Every release of the document that holds a usable build, in the order GitHub listed them. */
    static List<Release> parse(String json) {
        List<Release> out = new ArrayList<>();
        if (json == null) {
            return out;
        }
        int open = json.indexOf('[');
        if (open < 0) {
            return out;
        }
        for (String element : slice(json, elements(json, open))) {
            String tag = string(element, "tag_name");
            if (tag == null || bool(element, "draft")) {
                continue;
            }
            String version = version(tag);
            if (version == null) {
                continue;
            }
            // The asset ranges are relative to the release's own text, so the assets array is read from that text too
            int assets = array(element, "assets");
            if (assets < 0) {
                continue;
            }
            for (String asset : slice(element, elements(element, assets))) {
                String name = string(asset, "name");
                if (name == null || !usable(name, version)) {
                    continue;
                }
                long bytes = number(asset, "size");
                String url = string(asset, "browser_download_url");
                if (bytes <= 0 || bytes > MAX_BYTES || url == null) {
                    continue;
                }
                List<int[]> assetRanges = elements(element, assets);
                out.add(new Release(version, bool(element, "prerelease"), name, bytes, url,
                        checksum(element, assetRanges, name), string(element, "body")));
                break;
            }
        }
        return out;
    }

    /** True when {@code name} is the release build of {@code version}: the name build.sh writes, not a debug one. */
    static boolean usable(String name, String version) {
        return name != null && version != null && name.startsWith(ASSET_PREFIX + version + "-") && name.endsWith(".apk")
                && !name.contains("-dirty") && !name.contains("-debug");
    }

    /**
     * The download URL of the {@code <apk>.sha256} file published beside {@code name}, or null when the release carries
     * none. A release may publish a digest or not; the download is checked by size and by ZIP signature either way.
     *
     * @param ranges the elements of the release's assets array, as ranges into the release's own text
     */
    private static String checksum(String element, List<int[]> ranges, String name) {
        for (String asset : slice(element, ranges)) {
            if ((name + ".sha256").equals(string(asset, "name"))) {
                String url = string(asset, "browser_download_url");
                if (url != null) {
                    return url;
                }
            }
        }
        return null;
    }

    /** The version of a tag, or null when it is not a plain {@code x.y.z}: a leading v is GitHub's convention, not part of it. */
    static String version(String tag) {
        if (tag == null) {
            return null;
        }
        String v = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
        return plain(v) ? v : null;
    }

    /** True for exactly three dot-separated numbers of one or more digits, and nothing else. */
    private static boolean plain(String v) {
        int parts = 0;
        int digits = 0;
        for (int i = 0; i <= v.length(); i++) {
            char c = i < v.length() ? v.charAt(i) : '.';
            if (c >= '0' && c <= '9') {
                digits++;
                continue;
            }
            if (c != '.' || digits == 0) {
                return false;
            }
            parts++;
            digits = 0;
        }
        return parts == 3;
    }

    // ------------------------------------------------------------------ the scanner

    /** The text of the ranges {@code ranges} takes from {@code s}. */
    private static List<String> slice(String s, List<int[]> ranges) {
        List<String> out = new ArrayList<>();
        for (int[] r : ranges) {
            out.add(s.substring(r[0], r[1]));
        }
        return out;
    }

    /**
     * The elements of the JSON array that opens at {@code open}, as [start, end) ranges. Strings and nesting are
     * tracked, so a comma inside a string or an object never ends an element.
     */
    private static List<int[]> elements(String s, int open) {
        List<int[]> out = new ArrayList<>();
        int depth = 0;
        boolean string = false;
        int start = -1;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (string) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    string = false;
                }
                continue;
            }
            if (c == '"') {
                string = true;
                if (depth == 1 && start < 0) {
                    start = i;
                }
            } else if (c == '{' || c == '[') {
                if (depth == 1 && start < 0) {
                    start = i;
                }
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
                if (depth == 0) {
                    // The array ended. An element that closed without a comma after it is still an element.
                    if (start >= 0) {
                        out.add(new int[] {start, i + 1});
                    }
                    return out;
                }
                // Back inside the array: start keeps pointing at the element that just closed, and the comma below ends it
            } else if (c == ',') {
                if (depth == 1 && start >= 0) {
                    out.add(new int[] {start, i});
                    start = -1;
                }
            } else if (depth == 1 && start < 0 && c > ' ') {
                start = i;
            }
        }
        // A document that stops early: the last element is whole as far as it goes, so it is read, and the rest is not
        if (depth == 1 && start >= 0) {
            out.add(new int[] {start, s.length()});
        }
        return out;
    }

    /** The value of {@code key} at the top level of one JSON object: its string with escapes resolved, or null. */
    private static String string(String obj, String key) {
        Range r = value(obj, key);
        if (r == null || r.text == null || r.text.length() < 2 || r.text.charAt(0) != '"') {
            return null;
        }
        return unescape(r.text.substring(1, r.text.length() - 1));
    }

    /** The boolean value of {@code key} at the top level of one JSON object; false when it is absent or not a boolean. */
    private static boolean bool(String obj, String key) {
        Range r = value(obj, key);
        return r != null && "true".equals(r.text);
    }

    /** The number value of {@code key} at the top level of one JSON object; 0 when it is absent or not a number. */
    private static long number(String obj, String key) {
        Range r = value(obj, key);
        if (r == null || r.text == null) {
            return 0;
        }
        try {
            return Long.parseLong(r.text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The index of the array that is the value of {@code key} at the top level of one JSON object; -1 when there is none. */
    private static int array(String obj, String key) {
        Range r = value(obj, key);
        return r == null || r.text == null || r.text.isEmpty() || r.text.charAt(0) != '[' ? -1 : r.start;
    }

    private static final class Range {
        final int start;
        final String text;

        Range(int start, String text) {
            this.start = start;
            this.text = text;
        }
    }

    /**
     * The value of a top-level key of one JSON object as it stands in {@code obj}: where it starts, and its exact text
     * with the quotes of a string left on. Only a key at depth 0 counts, so a nested object's key of the same name is
     * passed over.
     */
    private static Range value(String obj, String key) {
        // -1, not 0: obj is one whole object, braces included, so its own keys are the ones at depth 0
        int depth = -1;
        int i = 0;
        int n = obj.length();
        while (i < n) {
            char c = obj.charAt(i);
            if (c == '"') {
                int close = quoted(obj, i);
                if (close < 0) {
                    return null;
                }
                String name = obj.substring(i + 1, close);
                if (depth != 0) {
                    i = close + 1;
                    continue;
                }
                i = close + 1;
                if (!name.equals(key)) {
                    continue;
                }
                while (i < n && (obj.charAt(i) == ':' || obj.charAt(i) == ' ' || obj.charAt(i) == '\t'
                        || obj.charAt(i) == '\n' || obj.charAt(i) == '\r')) {
                    i++;
                }
                if (i >= n) {
                    return null;
                }
                char v = obj.charAt(i);
                if (v == '"') {
                    int end = quoted(obj, i);
                    return end < 0 ? null : new Range(i, obj.substring(i, end + 1));
                }
                if (v == '[' || v == '{') {
                    int end = matching(obj, i);
                    return end < 0 ? null : new Range(i, obj.substring(i, end + 1));
                }
                int end = i;
                while (end < n && obj.charAt(end) != ',' && obj.charAt(end) != '}' && obj.charAt(end) != ']') {
                    end++;
                }
                return new Range(i, obj.substring(i, end));
            }
            if (c == '{' || c == '[') {
                depth++;
            } else if (c == '}' || c == ']') {
                depth--;
                if (depth < -1) {
                    return null;
                }
            }
            i++;
        }
        return null;
    }

    /** The index of the quote that closes the string opening at {@code open}, or -1. Backslashes escape the next char. */
    private static int quoted(String s, int open) {
        for (int i = open + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '"') {
                return i;
            }
        }
        return -1;
    }

    /** The index of the bracket that closes the array or object opening at {@code open}, or -1. */
    private static int matching(String s, int open) {
        int depth = 0;
        boolean string = false;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (string) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    string = false;
                }
                continue;
            }
            if (c == '"') {
                string = true;
            } else if (c == '[' || c == '{') {
                depth++;
            } else if (c == ']' || c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    /** JSON escapes resolved. Only the ones a tag, a file name or a URL can carry. */
    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) {
            return s;
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                out.append(c);
                continue;
            }
            char e = s.charAt(++i);
            switch (e) {
                case 'n':
                    out.append('\n');
                    break;
                case 'r':
                    out.append('\r');
                    break;
                case 't':
                    out.append('\t');
                    break;
                case 'b':
                    out.append('\b');
                    break;
                case 'f':
                    out.append('\f');
                    break;
                case 'u':
                    // A malformed escape is data, not a crash: the four characters are shown as they were written
                    if (i + 4 < s.length()) {
                        String four = s.substring(i + 1, i + 5);
                        int code = -1;
                        try {
                            code = Integer.parseInt(four, 16);
                        } catch (NumberFormatException bad) {
                            code = -1;
                        }
                        if (code >= 0) {
                            out.append((char) code);
                            i += 4;
                        } else {
                            out.append(four);
                        }
                    }
                    break;
                default:
                    out.append(e);
                    break;
            }
        }
        return out.toString();
    }
}