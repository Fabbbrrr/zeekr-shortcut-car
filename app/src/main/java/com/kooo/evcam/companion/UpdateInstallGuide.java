package com.kooo.evcam.companion;

import java.util.Locale;

/**
 * What the Update screen says about an update, and what it does when the installer will not open. Plain Java, so the tests
 * run it on a JVM with no Android: the screen only draws what comes back here.
 *
 * <p><b>The one platform fact this exists for.</b> On the head unit's App Lab, {@code canRequestPackageInstalls()} answers
 * false even when the system installer opens fine - an APK downloaded in a browser installs the same way. So the screen does
 * not ask that question first and does not refuse to offer an install because of its answer: it hands the file to the
 * installer and only asks for the "install unknown apps" permission if the installer refuses (zeekrshortcut's own note;
 * asking first is what once left its in-app update stuck forever).</p>
 *
 * <p>The permission page itself is a normal-settings page, and on some head units it does not open either. When it cannot be
 * opened the owner is told to install from the gallery page in a browser, which always works, rather than being left with a
 * button that does nothing.</p>
 */
final class UpdateInstallGuide {
    /** The system page that grants one app the right to install packages. */
    static final String UNKNOWN_APP_SITES = "android.settings.MANAGE_UNKNOWN_APP_SITES";

    /** The system page for one app, used where the page above does not exist. */
    static final String APP_DETAILS = "android.settings.APPLICATION_DETAILS_SETTINGS";

    /** What an APK is called, as the installer expects it. */
    static final String APK_MIME = "application/vnd.android.package-archive";

    /**
     * Where the authority of the app's own file provider comes from: the package name, plus this.
     *
     * <p><b>Ported change.</b> In Zker Hub Link this is ".fileprovider", because that app has one file
     * provider and it is the whole of its authority space. This project already owns
     * ".fileprovider" — the host's androidx FileProvider serves the cameras' photos and clips with it
     * (AndroidManifest.xml, {@code @xml/file_paths}) — and two providers may not share an authority.
     * So the ported provider is declared as ".companion.fileprovider" and this suffix has to match it,
     * or the installer is handed a URI that the host's provider answers from the wrong folder.</p>
     */
    static final String PROVIDER_SUFFIX = ".companion.fileprovider";

    /** What the screen says before it downloads. */
    static String status(String installed, Releases.Release release, boolean digestKnown) {
        if (release == null) {
            // Before a check the app knows only its own version: it must not claim to know what is published
            return "Version " + installed + " is installed. Check for updates to see whether a newer build is published.";
        }
        StringBuilder out = new StringBuilder("Version " + installed + " is installed. Version " + release.version);
        out.append(release.pre ? " (pre-release) " : " ");
        out.append("is available: ").append(UpdateClient.mb(release.bytes));
        out.append(digestKnown ? ", checked against the SHA-256 the release publishes." : ", checked by size.");
        return out.toString();
    }

    /**
     * A download that arrived short of what the release publishes. The two counts are given exactly, not in megabytes:
     * rounded to one decimal place a difference of 4 KB reads as "4.5 MB but GitHub said 4.5 MB", which tells the owner
     * nothing at all.
     */
    static String incomplete(long got, long published) {
        return "The download stopped short: " + java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(got)
                + " bytes arrived and the release publishes "
                + java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(published) + ". It is incomplete.";
    }

    /**
     * A failure whose own message says nothing a person can use - a bare host name, a bare status code - turned into one
     * line that does. A message that already reads as a sentence is passed through untouched.
     */
    static String opaque(String message) {
        String m = message == null ? "" : message.trim();
        if (m.isEmpty()) {
            return "The head unit could not be reached. Check its connection and try again.";
        }
        if (m.indexOf(' ') >= 0) {
            return m;
        }
        return "The head unit could not be reached (" + m + "). Check its connection and try again.";
    }

    /** How many lines of a release's notes are shown; a car screen is not a document reader. */
    static final int NOTES_LINES = 3;

    /** How long the shown notes may get before they are cut; a long note is the release page's business, not this screen's. */
    static final int NOTES_CHARS = 220;

    /**
     * What the release says it changed, as a few short lines of plain text, or an empty string when the release says
     * nothing. Markdown is taken off rather than rendered: the marker of a bullet and the emphasis around a word mean
     * nothing on this screen and only take up room.
     */
    static String notes(Releases.Release release) {
        if (release == null || release.notes == null || release.notes.isEmpty()) {
            return "";
        }
        java.util.List<String> lines = new java.util.ArrayList<String>();
        for (String line : release.notes.split("\r?\n")) {
            String cut = plain(line);
            if (!cut.isEmpty()) {
                lines.add(cut);
                if (lines.size() == NOTES_LINES) {
                    break;
                }
            }
        }
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            if (out.length() > 0) {
                out.append(" / ");
            }
            out.append(line);
        }
        String text = out.toString();
        if (text.length() <= NOTES_CHARS) {
            return text;
        }
        // Cut at a space so the last word is not halved, and say that there is more
        int space = text.lastIndexOf(' ', NOTES_CHARS);
        return (space > 40 ? text.substring(0, space) : text.substring(0, NOTES_CHARS)) + "...";
    }

    /** One line of a note without its markup: no bullet, no heading, no emphasis, no leading or trailing space. */
    private static String plain(String line) {
        String out = line;
        while (true) {
            String trimmed = out.trim();
            if (trimmed.length() > 1 && (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ "))) {
                out = trimmed.substring(2);
                continue;
            }
            if (trimmed.startsWith("#")) {
                int i = 0;
                while (i < trimmed.length() && trimmed.charAt(i) == '#') {
                    i++;
                }
                out = i < trimmed.length() ? trimmed.substring(i) : "";
                continue;
            }
            out = trimmed.replace("**", "").replace("__", "").replace("`", "");
            return out.trim();
        }
    }


    /** What the screen says while the file comes down, from the bytes that have arrived and the total (0 when unknown). */
    static String downloading(long bytes, long total) {
        if (total <= 0) {
            return "Downloading " + UpdateClient.mb(bytes) + " so far.";
        }
        int percent = (int) Math.min(100L, bytes * 100 / total);
        return "Downloading " + percent + "% (" + UpdateClient.mb(bytes) + " of " + UpdateClient.mb(total) + ").";
    }

    /**
     * What the screen shows when handing the file to the installer failed. A {@code SecurityException} means the permission
     * is genuinely missing and the page below can grant it; anything else means the head unit has no installer to open, and
     * the only way left is a browser.
     */
    static String failed(Throwable error, boolean security) {
        if (security) {
            return "The installer needs permission to install apps from this one. Open the page below, turn it on for "
                    + "\"Zker Hub Link\", and come back.";
        }
        String reason = error == null || error.getMessage() == null ? "" : " (" + error.getMessage() + ")";
        return "The installer would not open" + reason + ". Open the release page in a browser and install the APK from there.";
    }

    /** True when {@code error} is the installer saying the permission is missing, as opposed to there being no installer. */
    static boolean isSecurity(Throwable error) {
        return error instanceof SecurityException;
    }

    /** The intent action for the page that grants the install permission, for the Android version in hand. */
    static String permissionPage(int sdkInt) {
        return sdkInt >= 26 ? UNKNOWN_APP_SITES : APP_DETAILS;
    }

    /** The {@code package:} URI that page opens on: the app's own, never another app's. */
    static String packageUri(String packageName) {
        return "package:" + packageName;
    }

    /** The authority the file provider is known by: the package name plus a fixed suffix, as the installer expects. */
    static String authority(String packageName) {
        return packageName + PROVIDER_SUFFIX;
    }

    /** The words for a build number the screen shows beside the version, so a debug build is never passed off as a release. */
    static String buildLabel(String label, boolean debug) {
        return debug ? label + " (debug)" : label;
    }

    /** The size line for a release the screen has not downloaded yet. */
    static String sizeLine(Releases.Release release) {
        return release == null ? "" : String.format(Locale.US, "%s, %s", release.asset, UpdateClient.mb(release.bytes));
    }

    /** A backslash inside a name: a Windows path separator, which must not appear. */
    /** The backslash, written as its code: a Windows path separator must not appear in a name this serves. */
    private static final int BACKSLASH = 92;

    /**
     * The file {@code name} names inside {@code folder}, or null. The rule the file provider serves by: a name that climbs
     * out of the folder with {@code ..}, carries a separator of its own, or names no file gives null, so a caller holding a
     * URI cannot read another of the app's files through it.
     */
    static java.io.File inside(java.io.File folder, String name) {
        if (folder == null || name == null || name.isEmpty()) {
            return null;
        }
        if (name.indexOf('/') >= 0 || name.indexOf(BACKSLASH) >= 0 || name.indexOf(':') >= 0 || name.startsWith(".")) {
            return null;
        }
        java.io.File file = new java.io.File(folder, name);
        java.io.File resolvedFolder = folder.getAbsoluteFile();
        java.io.File resolved = file.getAbsoluteFile();
        if (!resolved.getPath().startsWith(resolvedFolder.getPath() + java.io.File.separator)) {
            return null;
        }
        return resolved.isFile() ? resolved : null;
    }

    private UpdateInstallGuide() {
    }
}