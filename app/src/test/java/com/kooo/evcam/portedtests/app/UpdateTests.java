package com.kooo.evcam.companion;

import java.util.List;

/**
 * Plain-JVM tests for the update check's reading of a GitHub releases document ({@link Releases}). No network and no
 * Android: the documents are written here as the API returns them, with the awkward parts left in - a draft, a
 * pre-release, a release that carries only source archives, a debug build, a body full of braces and escapes, and a
 * nested object that carries keys of its own.
 */
public final class UpdateTests {
    private static int passed;
    private static final List<String> failures = new java.util.ArrayList<>();

    interface Body {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        runAll(java.nio.file.Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize());
        System.out.println(passed + " passed, " + failures.size() + " failed");
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    public static void runAll(java.nio.file.Path probeDir) throws Exception {
        run("a real document: the newest build wins over a draft, a pre-release and a source-only release", UpdateTests::realDocument);
        run("the list order is not trusted: the highest version is picked whichever position it holds", UpdateTests::order);
        run("pre-releases are offered only when they are asked for; an equal or older version is never offered", UpdateTests::preAndOlder);
        run("the asset name is build.sh's: another version's, a -debug and a -dirty build are not it", UpdateTests::assetName);
        run("a tag is a version only when it is three numbers, with or without GitHub's v", UpdateTests::tags);
        run("escapes, braces and nested keys of the same name are read as data, not as structure", UpdateTests::awkward);
        run("a size of 0, a missing size or one over the cap is refused; so is a document that stops early", UpdateTests::sizes);
        run("nothing usable gives null, and the words for the owner are the fork's", UpdateTests::nothingAndWords);
        run("the screen's words: what is installed, what is coming, what failed and why", UpdateTests::words);
        run("the file the provider serves: one name inside the folder, and nothing that climbs out", UpdateTests::inside);
        run("the start-up record: it is written, read, trimmed to eight and honest when empty", UpdateTests::bootLog);
        run("the release's own notes are read as data and shown as three short plain lines", UpdateTests::notes);
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " of " + (passed + failures.size()) + " update cases failed: " + failures);
        }
    }

    // ------------------------------------------------------------------ cases

    /** One document as the API answers it: 1.1.0 final, a 1.2.0 pre-release, a 1.0.9 draft and a source-only 1.1.5. */
    private static void realDocument() {
        String json = "[" + release("v1.2.0", true, false, asset("zker-hub-link-1.2.0-1200000.apk", 4700000, "https://x/1200000.apk"))
                + "," + release("v1.1.0", false, false, asset("zker-hub-link-1.1.0-1100000.apk", 4686879, "https://x/1100000.apk"))
                + "," + release("v1.0.9", false, true, asset("zker-hub-link-1.0.9-1000900.apk", 4600000, "https://x/1000900.apk"))
                + "," + release("v1.1.5", false, false, asset("zker-hub-link-1.1.5.tar.gz", 900000, "https://x/115.tgz"))
                + "]";
        List<Releases.Release> all = Releases.parse(json);
        eq(2, all.size());   // the draft is skipped and the source-only release has no apk
        Releases.Release r = Releases.pick(json, "1.0.0", false);
        check(r != null, "an update was found");
        eq("1.1.0", r.version);
        eq("zker-hub-link-1.1.0-1100000.apk", r.asset);
        eq(4686879L, r.bytes);
        eq("https://x/1100000.apk", r.url);
        check(!r.pre, "1.1.0 is not a pre-release");
    }

    /** GitHub orders by creation date. The highest version is picked whichever position it holds. */
    private static void order() {
        String json = "[" + release("v1.5.0", false, false, asset("zker-hub-link-1.5.0-1500000.apk", 1000, "https://x/a"))
                + "," + release("v2.1.0", false, false, asset("zker-hub-link-2.1.0-2100000.apk", 1000, "https://x/b"))
                + "," + release("v1.9.0", false, false, asset("zker-hub-link-1.9.0-1900000.apk", 1000, "https://x/c")) + "]";
        eq("2.1.0", Releases.pick(json, "1.0.0", false).version);   // the middle one wins, not the first
        eq("2.1.0", Releases.pick(json, "1.9.0", false).version);
        eq("2.1.0", Releases.pick(json, "2.0.5", false).version);   // 2.1.0 is above 2.0.5
        check(Releases.pick(json, "2.1.0", false) == null, "equal is not newer");
        // An installed version the changelog cannot read is no reason to offer nothing: every release counts as newer
        eq("2.1.0", Releases.pick(json, "unknown", false).version);
        eq("2.1.0", Releases.pick(json, "", false).version);
        eq("2.1.0", Releases.pick(json, null, false).version);
    }

    /** The pre-release switch, and the rule that an equal version is not an update. */
    private static void preAndOlder() {
        String json = "[" + release("v1.2.0", true, false, asset("zker-hub-link-1.2.0-1200000.apk", 1000, "https://x/p"))
                + "," + release("v1.1.0", false, false, asset("zker-hub-link-1.1.0-1100000.apk", 1000, "https://x/f")) + "]";
        eq("1.1.0", Releases.pick(json, "1.0.0", false).version);
        Releases.Release pre = Releases.pick(json, "1.0.0", true);
        eq("1.2.0", pre.version);
        check(pre.pre, "the pre-release is marked");
        check(Releases.pick(json, "1.1.0", false) == null, "nothing final is above 1.1.0 while only a pre-release is");
        check(Releases.pick(json, "1.2.0", true) == null, "the pre-release is not newer than itself");
        check(Releases.pick(json, "1.2.0", false) == null, "nothing final is above 1.2.0");
        check(Releases.pick(json, "9.0.0", true) == null, "a newer installed version offers nothing");
    }

    /** The name rule: the version in the name must be the release's, and neither a debug nor a dirty build is a release. */
    private static void assetName() {
        check(Releases.usable("zker-hub-link-1.1.0-1100000.apk", "1.1.0"), "the release build of its own version");
        check(!Releases.usable("zker-hub-link-1.2.0-1200000.apk", "1.1.0"), "another version's build");
        check(!Releases.usable("zker-hub-link-1.1.0-1100000-debug.apk", "1.1.0"), "a debug build");
        check(!Releases.usable("zker-hub-link-1.1.0-1100000-dirty.apk", "1.1.0"), "a dirty build");
        check(!Releases.usable("zker-hub-link-1.1.0-1100000.zip", "1.1.0"), "not an apk");
        check(!Releases.usable("zker-hub-link-1.10.0-1100000.apk", "1.1.0"), "1.10 is not 1.1");
        check(!Releases.usable("other-zker-hub-link-1.1.0-1100000.apk", "1.1.0"), "a prefix of its own");
        check(!Releases.usable(null, "1.1.0") && !Releases.usable("x", null), "nothing to compare");
    }

    /** A tag is a version when it is three numbers, with or without the v. Anything else is not. */
    private static void tags() {
        eq("1.1.0", Releases.version("v1.1.0"));
        eq("1.1.0", Releases.version("V1.1.0"));
        eq("1.10.0", Releases.version("1.10.0"));
        check(Releases.version("1.1") == null, "two numbers");
        check(Releases.version("1.1.0.1") == null, "four numbers");
        check(Releases.version("v1.1.0-beta1") == null, "a suffix");
        check(Releases.version("release-1.1.0") == null, "a word in front");
        check(Releases.version("") == null && Releases.version(null) == null, "nothing");
        check(Releases.version("v.") == null && Releases.version("v1..0") == null && Releases.version("v1.1.") == null, "empty parts");
    }

    /** A body full of braces and escaped quotes, and nested objects with keys of their own, must not be read as structure. */
    private static void awkward() {
        // The body comes first and carries a fake tag_name, a fake size and a fake url inside escaped quotes;
        // the author comes last and carries a fake name, size, url, prerelease and an empty assets array
        String json = "[{\"body\":\"fixed {the \\\"tag_name\\\":\\\"v9.9.9\\\"} and a } comma, and \\\"size\\\":77\","
                + "\"tag_name\":\"v1.1.0\",\"prerelease\":false,\"draft\":false,"
                + "\"assets\":[{\"id\":7,\"name\":\"zker-hub-link-1.1.0-1100000.apk\",\"size\":4686879,"
                + "\"browser_download_url\":\"https://x/1100000.apk?a=b&c=d\\\"e\"}],"
                + "\"author\":{\"login\":\"octocat\",\"name\":\"not-the-asset\",\"size\":99,"
                + "\"browser_download_url\":\"https://x/wrong\",\"prerelease\":true,\"assets\":[]}}]";
        List<Releases.Release> all = Releases.parse(json);
        eq(1, all.size());
        Releases.Release r = all.get(0);
        eq("1.1.0", r.version);
        check(!r.pre, "the release's own prerelease is false, not the author's true");
        eq(4686879L, r.bytes);
        eq("https://x/1100000.apk?a=b&c=d\"e", r.url);
        eq("zker-hub-link-1.1.0-1100000.apk", r.asset);
        eq(1, Releases.parse(json).size());
    }

    /** Sizes and half documents. */
    private static void sizes() {
        eq(0, Releases.parse(null).size());
        eq(0, Releases.parse("no array here").size());
        eq(0, Releases.parse("[{\"tag_name\":\"v1.1.0\",\"assets\":[" + asset("zker-hub-link-1.1.0-1100000.apk", 0, "https://x/a") + "]}]").size());
        eq(0, Releases.parse("[{\"tag_name\":\"v1.1.0\",\"assets\":["
                + asset("zker-hub-link-1.1.0-1100000.apk", Releases.MAX_BYTES + 1, "https://x/a") + "]}]").size());
        eq(1, Releases.parse("[{\"tag_name\":\"v1.1.0\",\"assets\":["
                + asset("zker-hub-link-1.1.0-1100000.apk", Releases.MAX_BYTES, "https://x/a") + "]}]").size());
        eq(0, Releases.parse("[{\"tag_name\":\"v1.1.0\",\"prerelease\":false,\"assets\":[{"
                + "\"id\":1,\"name\":\"zker-hub-link-1.1.0-1100000.apk\",\"size\":1000}]}]").size());   // no download url
        // a document that stops in the middle: what was closed is read, the rest is not, and nothing throws
        eq(1, Releases.parse("[{\"tag_name\":\"v1.1.0\",\"prerelease\":false,\"assets\":["
                + asset("zker-hub-link-1.1.0-1100000.apk", 1000, "https://x/a") + "]}").size());
        eq(0, Releases.parse("[{\"tag_name\":\"v1.1.0\",\"assets\":[").size());
        check(Releases.pick("[{\"tag_name\":\"v1.1.0\",\"assets\":[" , "1.0.0", true) == null, "a cut document offers nothing");
    }

    /** Nothing usable, and the words the owner sees. */
    private static void nothingAndWords() {
        eq(0, Releases.parse("[]").size());
        check(Releases.pick("[]", "1.0.0", true) == null, "an empty list offers nothing");
        check(Releases.LIST_URL.startsWith("https://api.github.com/repos/" + Releases.OWNER + "/" + Releases.REPO + "/"),
                "the list URL names the repository: " + Releases.LIST_URL);
        check(Releases.LIST_URL.startsWith("https://"), "the list is https only");
        check(Releases.PAGE_URL.startsWith("https://github.com/" + Releases.OWNER + "/" + Releases.REPO),
                "the page URL names the same repository: " + Releases.PAGE_URL);
        check(Releases.ASSET_PREFIX.equals("zker-hub-link-"), "the asset prefix is the build's file name");
        eq(64L * 1024 * 1024, Releases.MAX_BYTES);
    }

    /** The words the Update screen shows, and the guidance it follows when the installer refuses. */
    private static void words() {
        String installed = UpdateInstallGuide.status("1.1.0", null, false);
        check(installed.contains("1.1.0"), "the installed version is named");
        check(installed.contains("Check for updates"), "before a check the app claims nothing about what is published");
        check(!installed.contains("newest"), "it does not claim to know what is published");
        Releases.Release r = new Releases.Release("1.2.0", false, "zker-hub-link-1.2.0-1200000.apk", 4700000,
                "https://x/a", "https://x/a.sha256", "");
        String found = UpdateInstallGuide.status("1.1.0", r, true);
        check(found.contains("1.1.0") && found.contains("1.2.0"), "both versions are named");
        check(found.contains("SHA-256"), "a checked download says so");
        check(UpdateInstallGuide.status("1.1.0", r, false).contains("checked by size"), "an unchecked one says so too");
        Releases.Release pre = new Releases.Release("1.2.0", true, "a.apk", 1000, "https://x/a", null, null);
        check(UpdateInstallGuide.status("1.1.0", pre, false).contains("pre-release"), "a pre-release is marked as one");

        check(UpdateInstallGuide.downloading(0, 0).contains("0.0 MB"), "an unknown total still shows bytes");
        check(!UpdateInstallGuide.downloading(0, 0).contains("%"), "and no percentage can be worked out");
        check(UpdateInstallGuide.downloading(2350000, 4700000).contains("50%"), "half of the file is 50%");
        check(UpdateInstallGuide.downloading(4700000, 4700000).contains("100%"), "the whole file is 100%");
        check(!UpdateInstallGuide.downloading(9000000, 4700000).contains("191%"), "more than the file never reads over 100%");
        check(UpdateInstallGuide.downloading(1, 3).contains("33%"), "a third rounds down, never up");

        check(UpdateInstallGuide.isSecurity(new SecurityException("x")), "a SecurityException is the missing permission");
        check(!UpdateInstallGuide.isSecurity(new IllegalStateException("x")), "anything else is not");
        check(!UpdateInstallGuide.isSecurity(null), "no failure at all is not");
        String security = UpdateInstallGuide.failed(new SecurityException("no"), true);
        check(security.contains("permission"), "the missing permission is named");
        String noInstaller = UpdateInstallGuide.failed(new IllegalStateException("no installer"), false);
        check(noInstaller.contains("no installer"), "the reason is passed on: " + noInstaller);
        check(noInstaller.contains("browser"), "and the way round is offered");
        check(UpdateInstallGuide.failed(null, false).contains("browser"), "with no failure to report the way round is offered");

        eq("android.settings.MANAGE_UNKNOWN_APP_SITES", UpdateInstallGuide.permissionPage(35));
        eq("android.settings.MANAGE_UNKNOWN_APP_SITES", UpdateInstallGuide.permissionPage(26));
        eq("android.settings.APPLICATION_DETAILS_SETTINGS", UpdateInstallGuide.permissionPage(25));
        eq("package:com.zkerhub.link", UpdateInstallGuide.packageUri("com.zkerhub.link"));
        eq("com.zkerhub.link.companion.fileprovider", UpdateInstallGuide.authority("com.zkerhub.link"));
        eq("application/vnd.android.package-archive", UpdateInstallGuide.APK_MIME);
        // The two platform constants the app keeps as literals in Theme, checked against the platform they stand for
        eq(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_ACTIVITY_NEW_TASK,
                Theme.INSTALL_FLAGS);
        eq(android.os.ParcelFileDescriptor.MODE_READ_ONLY, Theme.FILE_READ_ONLY);
        eq("1.1.0", UpdateInstallGuide.buildLabel("1.1.0", false));
        check(UpdateInstallGuide.buildLabel("1.1.0", true).contains("debug"), "a debug build says so");
        check(UpdateInstallGuide.sizeLine(r).contains("4.5 MB"), "the size line names the file and its size");
        eq("", UpdateInstallGuide.sizeLine(null));
    }

    /** The file the provider serves: one name inside the folder, and nothing that climbs out of it. */
    private static void inside() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("zker-update");
        java.io.File folder = dir.toFile();
        java.io.File apk = new java.io.File(folder, "zker-hub-link-1.1.0-1010000.apk");
        java.io.File other = new java.io.File(folder, "speed_limit.xml");
        java.io.FileOutputStream a = new java.io.FileOutputStream(apk);
        a.close();
        java.io.FileOutputStream o = new java.io.FileOutputStream(other);
        o.close();
        eq(apk, UpdateInstallGuide.inside(folder, "zker-hub-link-1.1.0-1010000.apk"));
        check(UpdateInstallGuide.inside(folder, "..") == null, "the folder's own parent");
        check(UpdateInstallGuide.inside(folder, "../speed_limit.xml") == null, "one climb out");
        check(UpdateInstallGuide.inside(folder, "../../etc/hosts") == null, "two climbs out");
        check(UpdateInstallGuide.inside(folder, "/etc/hosts") == null, "an absolute path");
        check(UpdateInstallGuide.inside(folder, "a/b.apk") == null, "a separator inside the name");
        check(UpdateInstallGuide.inside(folder, "a" + String.valueOf((char) 92) + "b.apk") == null, "a Windows separator");
        check(UpdateInstallGuide.inside(folder, "C:x") == null, "a drive letter");
        check(UpdateInstallGuide.inside(folder, "nope.apk") == null, "a name that names no file");
        check(UpdateInstallGuide.inside(folder, "") == null && UpdateInstallGuide.inside(folder, null) == null, "nothing at all");
        check(UpdateInstallGuide.inside(null, "x") == null, "no folder");
        // The rule is the folder, not the extension: a file of the app's own inside it is served
        eq(other, UpdateInstallGuide.inside(folder, "speed_limit.xml"));
        // A folder is not a file
        check(UpdateInstallGuide.inside(folder, folder.getName()) == null, "the folder itself");
    }

    /** The start-up record: written, read, trimmed, and honest when there is nothing in it. */
    private static void bootLog() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("zker-boot");
        java.io.File folder = dir.toFile();
        check(BootLog.last(folder) == null, "nothing has arrived yet");
        check(BootLog.describe(folder, 0).contains("No start-up broadcast"), "and the screen says so");
        BootLog.record(folder, "android.intent.action.BOOT_COMPLETED", 1700000000000L);
        eq(1, BootLog.read(folder).size());
        eq("android.intent.action.BOOT_COMPLETED", BootLog.last(folder).action);
        check(BootLog.describe(folder, 0).contains("BOOT_COMPLETED"), "the screen names what arrived");
        // A record over the limit keeps the newest eight, oldest first
        for (int i = 0; i < 12; i++) {
            BootLog.record(folder, "action" + i, 1700000000000L + i);
        }
        eq(8, BootLog.read(folder).size());
        eq("action11", BootLog.last(folder).action);
        eq("action4", BootLog.read(folder).get(0).action);
        // Damaged lines are dropped, not fatal
        java.io.FileWriter w = new java.io.FileWriter(BootLog.file(folder), true);
        w.write("no time here\n");
        w.write("\n");
        w.write("   \n");
        w.close();
        // The eight good events are still there and the three damaged lines added nothing
        eq(8, BootLog.read(folder).size());
        eq("action11", BootLog.last(folder).action);
        // No record at all, and a record of nothing
        check(BootLog.last(new java.io.File(folder.getPath() + java.io.File.separator + "missing")) == null, "no record");
        BootLog.record(folder, null, 1);
        BootLog.record(folder, "", 1);
        eq(8, BootLog.read(folder).size());
        // The clock reads as a time of day
        eq(8, BootLog.clock(0).length());
        check(BootLog.clock(0).contains(":"), "a time of day has colons");
        check(!BootLog.clock(0).startsWith(" "), "and no leading space");
        eq("00", BootLog.pad(0));
        eq("09", BootLog.pad(9));
        eq("13", BootLog.pad(13));
    }

    /** The release's notes are shown as short plain lines, taken off their markup, and a long note is cut. */
    private static void notes() {
        Releases.Release none = Releases.pick("[" + noted("v1.1.1", "") + "]", "1.1.0", false);
        check(none != null, "a release with no notes is still offered");
        eq("", UpdateInstallGuide.notes(none));
        eq("", UpdateInstallGuide.notes(null));
        // Markup comes off: a heading, bullets in two styles, emphasis and blank lines
        Releases.Release r = Releases.pick("[" + noted("v1.1.1",
                "# What changed\\n\\n- **Fixes** the update button\\n*   Adds a start-up switch\\n\\n\\n\\n") + "]", "1.1.0", false);
        eq("What changed / Fixes the update button / Adds a start-up switch", UpdateInstallGuide.notes(r));
        // Only three lines are shown, however many the note holds
        eq("one / two / three", UpdateInstallGuide.notes(Releases.pick("["
                + noted("v1.1.1", "one\\ntwo\\nthree\\nfour\\nfive") + "]", "1.1.0", false)));
        // A note with nothing but empty lines shows nothing
        eq("", UpdateInstallGuide.notes(Releases.pick("[" + noted("v1.1.1", "\\n  \\n\\n") + "]", "1.1.0", false)));
        // A long note is cut at a space and says there is more; a note of one long word is cut anyway
        StringBuilder longNote = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            longNote.append("word").append(i).append(" ");
        }
        String cut = UpdateInstallGuide.notes(Releases.pick("[" + noted("v1.1.1", longNote.toString()) + "]", "1.1.0", false));
        check(cut.endsWith("..."), "a cut note says there is more: " + cut);
        check(cut.length() <= UpdateInstallGuide.NOTES_CHARS + 3, "the cut is bounded: " + cut.length());
        String word = UpdateInstallGuide.notes(Releases.pick("[" + noted("v1.1.1", repeat('x', 500)) + "]", "1.1.0", false));
        eq(UpdateInstallGuide.NOTES_CHARS + 3, word.length());
        // The notes are the release's own: a "body" inside the asset, one level down, is not
        String asset = with(asset("zker-hub-link-1.1.1-1010100.apk", 1234, "https://x/y.apk"), "body", "\"not this\"");
        Releases.Release nested = Releases.pick("[" + with(release("v1.1.1", false, false, asset),
                "body", "\"the release's own line\"") + "]", "1.1.0", false);
        eq("the release's own line", UpdateInstallGuide.notes(nested));
        // The failure messages name what actually differed, in numbers a person can compare
        String short_ = UpdateInstallGuide.incomplete(4703266, 4707362);
        check(short_.contains("4,703,266") && short_.contains("4,707,362"), "both counts are exact: " + short_);
        check(short_.contains("incomplete"), "and it says the file is incomplete");
        check(!UpdateInstallGuide.incomplete(4703266, 4703270).contains("4.5 MB"), "a small difference is not rounded away");
        eq("The head unit could not be reached. Check its connection and try again.", UpdateInstallGuide.opaque(null));
        eq("The head unit could not be reached. Check its connection and try again.", UpdateInstallGuide.opaque("   "));
        eq("The head unit could not be reached (no.such.host.zkl). Check its connection and try again.",
                UpdateInstallGuide.opaque(" no.such.host.zkl "));
        eq("GitHub answered 404 for the release list.", UpdateInstallGuide.opaque("GitHub answered 404 for the release list."));
        // A truncated document still yields what it has, notes and all
        String document = "[" + noted("v1.1.1", "the first line");
        Releases.Release truncated = Releases.pick(document.substring(0, 30), "1.1.0", false);
        check(truncated == null || UpdateInstallGuide.notes(truncated).length() <= UpdateInstallGuide.NOTES_CHARS + 3,
                "a truncated document shows no more than three lines");
    }

    /** 500 of one character: a note with no space to cut at. */
    private static String repeat(char c, int n) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < n; i++) {
            out.append(c);
        }
        return out.toString();
    }

    /** The object {@code json}, with {@code key} and its {@code value} inserted straight after its opening brace. */
    private static String with(String json, String key, String value) {
        return json.substring(0, 1) + "\"" + key + "\":" + value + "," + json.substring(1);
    }

    /** A release carrying a note as well as its build. */
    private static String noted(String tag, String body) {
        return with(release(tag, false, false, asset("zker-hub-link-1.1.1-1010100.apk", 1234, "https://x/y.apk")),
                "body", "\"" + body + "\"");
    }

    private static String release(String tag, boolean pre, boolean draft, String asset) {
        return "{\"url\":\"https://api.github.com/releases/1\",\"tag_name\":\"" + tag + "\",\"name\":\"" + tag + "\","
                + "\"draft\":" + draft + ",\"prerelease\":" + pre + ","
                + "\"published_at\":\"2026-12-21T10:00:00Z\",\"assets\":[" + asset + "]}";
    }

    private static String asset(String name, long size, String url) {
        return "{\"id\":1,\"node_id\":\"RA_x\",\"name\":\"" + name + "\",\"label\":null,\"uploader\":{\"login\":\"tcmean\"},"
                + "\"content_type\":\"application/vnd.android.package-archive\",\"size\":" + size
                + ",\"download_count\":0,\"created_at\":\"2026-12-21T10:00:00Z\","
                + "\"browser_download_url\":\"" + url + "\"}";
    }

    private static void run(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("ok   update " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("FAIL update " + name + ": " + t);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void eq(Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }
}