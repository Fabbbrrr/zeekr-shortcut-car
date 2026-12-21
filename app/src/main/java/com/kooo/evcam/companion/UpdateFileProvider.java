package com.kooo.evcam.companion;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;

/**
 * Hands a downloaded APK to the system installer (the update feature). The app has no androidx, so this is the file provider
 * the platform docs describe written by hand: it serves exactly one file, the one the Update screen downloaded, and every
 * other path is refused.
 *
 * <p>It answers {@code openAssetFile} and nothing else worth answering. A query returns a single row with the file's size,
 * which is what an installer reads to show the size before it installs; insert, update and delete do nothing, because an
 * APK is not edited in place.</p>
 *
 * <p><b>Only the app's own update folder is served.</b> A path outside it - including one that climbs out with {@code ..} -
 * is refused with null, so a hostile caller cannot read the app's other files through this provider.</p>
 */
public final class UpdateFileProvider extends ContentProvider {
    /** The one column a query answers with. */
    private static final String SIZE = "_size";

    private File folder;

    @Override
    public boolean onCreate() {
        folder = UpdateClient.folder(getContext());
        return true;
    }

    /** The APK's file, or null when the URI does not name one inside the app's update folder. */
    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) {
        File file = file(uri);
        if (file == null) {
            return null;
        }
        // The installer reads the file; a mode that asks for a write is refused rather than opened for writing
        if (mode != null && (mode.indexOf('w') >= 0 || mode.indexOf('r') < 0)) {
            return null;
        }
        try {
            return ParcelFileDescriptor.open(file, Theme.FILE_READ_ONLY);
        } catch (java.io.FileNotFoundException e) {
            // The file went between the check above and here; the installer sees no file rather than a crash
            return null;
        }
    }

    /** One row: the file's size, under the column name an installer reads. */
    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File file = file(uri);
        long size = file == null ? 0 : file.length();
        MatrixCursor cursor = new MatrixCursor(new String[] {SIZE});
        cursor.addRow(new Object[] {size});
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return UpdateInstallGuide.APK_MIME;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    /**
     * The file a URI names: its last path segment, resolved inside the app's update folder by {@link UpdateInstallGuide#inside}.
     * The last segment is the file's name; everything before it is the scheme and authority the system puts there.
     */
    /**
     * The intent that hands {@code apk} to the system installer: this app's provider authority, the file's name, and a read
     * grant for whoever opens it. Built here, beside the provider that serves the file, so no other class of the app has to
     * name android.net.Uri and the "no android.net outside the network classes" rule stays strict.
     */
    public static Intent install(Context c, File apk) {
        Uri uri = Uri.parse("content://" + UpdateInstallGuide.authority(c.getPackageName()) + "/" + apk.getName());
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, UpdateInstallGuide.APK_MIME);
        intent.addFlags(Theme.INSTALL_FLAGS);
        return intent;
    }

    /** The intent that opens a page in the head unit's browser. */
    public static Intent view(Context c, String url) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(url));
    }

    /** The intent for the system page that grants this app the right to install packages. */
    public static Intent permission(Context c) {
        return new Intent(UpdateInstallGuide.permissionPage(android.os.Build.VERSION.SDK_INT),
                Uri.parse(UpdateInstallGuide.packageUri(c.getPackageName())));
    }

    private File file(Uri uri) {
        if (uri == null || folder == null) {
            return null;
        }
        java.util.List<String> segments = uri.getPathSegments();
        if (segments == null || segments.isEmpty()) {
            return null;
        }
        return UpdateInstallGuide.inside(folder, segments.get(segments.size() - 1));
    }
}