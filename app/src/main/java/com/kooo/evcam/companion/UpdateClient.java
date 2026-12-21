package com.kooo.evcam.companion;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * The one class of the app that goes online (the other is {@code TomTomClient}, for the speed limits). It reads the GitHub
 * releases document, downloads the release's APK into the app's own files directory, and checks what came back.
 *
 * <p><b>Nothing happens until the owner asks.</b> There is no periodic check and no check on start-up: the network is only
 * touched from the Update screen, by a tap. That keeps the app's claim honest - it is offline by default, and the two
 * moments it is not are the tap and the download that follows it.</p>
 *
 * <p><b>What is checked before the installer sees the file.</b> The byte count GitHub reports for the asset, the digest of
 * the file as it landed, and the ZIP signature an APK opens with. A file that fails any of the three is deleted, not left
 * behind, so the next tap starts again from nothing rather than from a half-written build. A release without a published
 * {@code .sha256} next to its APK is checked by size and signature only, and the screen says so instead of claiming a
 * digest that was never verified.</p>
 *
 * <p>Every failure is an {@link IOException} whose message names what to do next, because the screen shows it as it is.</p>
 */
final class UpdateClient {
    /** Long enough for a head unit's network, short enough that a dead one does not hold the screen. */
    static final int CONNECT_MS = 15000;
    static final int READ_MS = 120000;

    /** What the server must say. A 403 from the API is a rate limit, not a bug, and says so. */
    private static final String AGENT = "ZkerHubLink/" + AppBuild.LABEL;

    /** How many bytes are read at a time. */
    private static final int CHUNK = 16 * 1024;

    /** The four characters a hex digest is built from; a digest is compared as text, never as bytes. */
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    /** Bytes arrived so far, and the total when the server gave one (0 when it did not). */
    interface Progress {
        void arrived(long bytes, long total);
    }

    private UpdateClient() {
    }

    /** The releases document, read now. */
    static String releases() throws IOException {
        return get(Releases.LIST_URL);
    }

    /** One GET, its body returned as text. A status that is not 200 becomes an {@link IOException} that says what it was. */
    static String get(String url) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(CONNECT_MS);
            connection.setReadTimeout(READ_MS);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", AGENT);
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException(status == 403
                        ? "GitHub said 403. That is its rate limit for this network, not a fault of the app. Try again in an hour."
                        : "GitHub answered " + status + " for the release list.");
            }
            return read(connection.getInputStream());
        } catch (java.net.SocketTimeoutException e) {
            throw new IOException("The head unit did not answer in time. Check its connection and try again.");
        } catch (java.net.UnknownHostException e) {
            throw new IOException("No network. The head unit is offline, or it cannot reach github.com.");
        } finally {
            disconnect(connection);
        }
    }

    /**
     * Downloads {@code release} into {@code dir}, as {@code dir/<asset name>}, through a {@code .part} file that is renamed
     * only once the checks pass. Returns the finished file.
     *
     * @param digest the digest the release publishes for this asset, or null when it publishes none
     */
    static File download(Releases.Release release, File dir, String digest, Progress progress) throws IOException {
        File target = new File(dir, release.asset);
        File part = new File(dir, release.asset + ".part");
        delete(part);
        delete(target);
        dir.mkdirs();
        MessageDigest sha = null;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("This Android has no SHA-256, so the download cannot be checked.");
        }
        HttpURLConnection connection = null;
        long bytes = 0;
        long reportedAt = 0;
        // A download that ends anywhere but here leaves nothing behind: whatever the failure was, the half-written file
        // goes, so the next tap starts from nothing rather than from a file that looks finished
        boolean whole = false;
        try {
            connection = (HttpURLConnection) new URL(release.url).openConnection();
            connection.setConnectTimeout(CONNECT_MS);
            connection.setReadTimeout(READ_MS);
            connection.setRequestProperty("User-Agent", AGENT);
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("GitHub answered " + status + " for the download.");
            }
            long reported = connection.getContentLengthLong();
            OutputStream out = new FileOutputStream(part);
            try {
                InputStream in = connection.getInputStream();
                byte[] buf = new byte[CHUNK];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    bytes += n;
                    if (progress != null && (bytes == n || bytes - reportedAt >= REPORT_EVERY)) {
                        reportedAt = bytes;
                        progress.arrived(bytes, reported > 0 ? reported : release.bytes);
                    }
                }
                out.flush();
                whole = true;
            } finally {
                close(out);
                close(connection.getInputStream());
            }
        } catch (java.net.SocketTimeoutException e) {
            throw new IOException("The download stopped. Check the connection and try again.");
        } catch (java.io.IOException e) {
            // A missing host reaches here as a bare host name, which tells the owner nothing
            throw new IOException(UpdateInstallGuide.opaque(e.getMessage()));
        } finally {
            if (!whole) {
                delete(part);
            }
            disconnect(connection);
        }
        // What came back is checked before anything else: a short file, a wrong digest and a file that is not an APK
        // are all deleted, so the next tap starts from nothing.
        if (release.bytes > 0 && bytes != release.bytes) {
            delete(part);
            throw new IOException(UpdateInstallGuide.incomplete(bytes, release.bytes));
        }
        String got = hex(sha.digest());
        String published = digest == null ? null : digest.trim().toLowerCase(Locale.US);
        if (published != null && !published.startsWith(got)) {
            delete(part);
            throw new IOException("The file's SHA-256 does not match the one the release publishes. It is not the build GitHub describes.");
        }
        if (!isApk(part)) {
            delete(part);
            throw new IOException("The downloaded file is not an Android package. Its name is " + release.asset + ".");
        }
        if (!part.renameTo(target)) {
            delete(part);
            throw new IOException("The download could not be finished in the app's own storage.");
        }
        return target;
    }

    /** Progress is reported at most every this many bytes, so a fast link does not flood the screen. */
    private static final long REPORT_EVERY = 256 * 1024;

    /** The digest a release publishes for {@code release}, read now; null when it publishes none or it cannot be read. */
    static String digestOf(Releases.Release release) {
        if (release.digestUrl == null) {
            return null;
        }
        try {
            String text = get(release.digestUrl).trim();
            int space = text.indexOf(' ');
            return space > 0 ? text.substring(0, space).trim() : text;
        } catch (IOException e) {
            return null;
        }
    }

    /** True when the file opens as a ZIP, which is what an APK is: {@code PK} followed by a space, and enough bytes to hold it. */
    static boolean isApk(File f) {
        if (f == null || !f.isFile() || f.length() < 22) {
            return false;
        }
        try {
            InputStream in = new java.io.FileInputStream(f);
            try {
                return in.read() == 'P' && in.read() == 'K' && in.read() == 3 && in.read() == 4;
            } finally {
                close(in);
            }
        } catch (IOException e) {
            return false;
        }
    }

    /** The SHA-256 of a file, as lower-case hex; null when it cannot be read. */
    static String sha256(File f) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            InputStream in = new java.io.FileInputStream(f);
            try {
                byte[] buf = new byte[CHUNK];
                int n;
                while ((n = in.read(buf)) > 0) {
                    sha.update(buf, 0, n);
                }
            } finally {
                close(in);
            }
            return hex(sha.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            return null;
        }
    }

    /** Where downloads go: the app's own files directory, in a folder of its own, so nothing else's files are touched. */
    static File folder(android.content.Context c) {
        File dir = new File(c.getFilesDir(), "update");
        dir.mkdirs();
        return dir;
    }

    /**
     * Removes the APKs and half-written downloads in {@code dir}, so an old build never sits in the app's storage. The
     * start-up record ({@link BootLog#FILE}) is kept: it is the only evidence of what this head unit delivers, and an update
     * has no business erasing it.
     */
    static void dropApks(File dir) {
        File[] files = dir == null ? null : dir.listFiles();
        if (files == null) {
            return;
        }
        for (File f : files) {
            String name = f.getName();
            if (name.endsWith(".apk") || name.endsWith(".part")) {
                delete(f);
            }
        }
    }

    /** The size as a person reads it. */
    static String mb(long bytes) {
        return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
    }

    private static void delete(File f) {
        if (f != null && f.exists() && !f.delete()) {
            f.deleteOnExit();
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(HEX[(b >> 4) & 0xF]).append(HEX[b & 0xF]);
        }
        return out.toString();
    }

    /** Ends a connection. A connection is not a Closeable, so this is where its failure is swallowed. */
    private static void disconnect(HttpURLConnection connection) {
        if (connection != null) {
            connection.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try {
            byte[] buf = new byte[CHUNK];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        } finally {
            close(in);
        }
        return new String(out.toByteArray(), java.nio.charset.Charset.forName("UTF-8"));
    }

    /** Closes a stream or a connection; neither's failure matters here, and a null is nothing to close. */
    private static void close(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
                // A close that fails on a read-only stream or an already-dead connection changes nothing
            }
        }
    }
}