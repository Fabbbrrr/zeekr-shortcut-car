package com.kooo.evcam.companion;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import java.io.File;

/**
 * Starts the app when the car starts. Registered in the manifest for the start-up broadcasts an Android build may send;
 * every one that arrives is written to {@link BootLog} first, and the drive is started only when the owner has turned
 * "Start when the car starts" on.
 *
 * <p><b>Why the record comes first.</b> The head unit's App Lab is reported not to deliver {@code BOOT_COMPLETED} at all.
 * Until someone measures it on the unit in the car, that is a fact about the platform and not about this app, so the
 * receiver writes down what it receives and the Update screen shows it. On a unit that delivers the broadcast the switch
 * works; on one that does not, the screen says nothing has arrived instead of the app claiming a start it never got.</p>
 *
 * <p><b>Why a plain service start.</b> {@link AppStart#startDrive} uses {@code startService} and swallows the
 * {@code IllegalStateException} Android throws when a background start is refused. A foreground start would have to be
 * answered with {@code startForeground} inside five seconds, and {@code DriveService} does not always get there - it ends
 * itself when the overlay permission is missing. A start that is refused at boot is a missed start; a crash at boot is worse.</p>
 */
public final class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "ZkerBoot";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (action == null) {
            return;
        }
        // The measurement comes before anything that can fail: this line is the answer to "did the broadcast arrive?"
        File dir = UpdateClient.folder(context);
        BootLog.record(dir, action, System.currentTimeMillis());
        Log.i(TAG, "start-up broadcast: " + action);
        AppPrefs prefs = new AppPrefs(context);
        if (!prefs.autoStart()) {
            Log.i(TAG, "start when the car starts is off; nothing is started");
            return;
        }
        if (!AppStart.startDrive(context, DriveService.ACTION_START)) {
            Log.w(TAG, "Android refused the drive start at boot");
        }
    }
}