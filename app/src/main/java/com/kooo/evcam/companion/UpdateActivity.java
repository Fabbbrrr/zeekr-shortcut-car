package com.kooo.evcam.companion;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.util.Log;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;

/**
 * The Update screen: check for a newer build on GitHub, download it, and hand it to the system installer; and the switch
 * that starts the app when the car starts.
 *
 * <p><b>The app is offline until a tap.</b> Nothing here runs on start-up or on a timer: the release list is read and the
 * APK downloaded only when the owner presses a button. That is the whole of what stage A5's offline claim gives up, and the
 * card says so on the screen rather than only in the README.</p>
 *
 * <p><b>The install is offered, not gated.</b> On the head unit's App Lab {@code canRequestPackageInstalls()} answers false
 * even when the installer opens, so the screen does not ask it first (see {@link UpdateInstallGuide}). The file is handed to
 * the installer through {@link UpdateFileProvider} and the permission is asked for only when the installer refuses.</p>
 *
 * <p><b>Threading.</b> The release list and the download run on a thread of their own, as the corrections map does; every
 * view update is posted back with {@code runOnUiThread} and dropped once the screen is gone.</p>
 */
public final class UpdateActivity extends Activity {
    private static final String TAG = "ZkerUpdate";

    private AppPrefs prefs;
    private ScrollView scroll;
    private TextView status;
    private TextView bootNote;
    private TextView notesNote;
    private TextView checkButton;
    private TextView installButton;
    private SwitchView preSwitch;
    /** The release the last check found; null when there is none or none has been looked for. */
    private Releases.Release release;
    /** Whether that release publishes a checksum, so the screen can say what was checked rather than guess. */
    private boolean digestKnown;
    /** True while a check or a download runs, so a second tap cannot start a second one. */
    private boolean busy;
    /** False once the screen is gone, so a thread's last word is dropped instead of touching a dead view. */
    private boolean closed;
    private String statusText = "";

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = new AppPrefs(this);
        applyTheme();
        build();
        refresh();
    }

    /** The app's one rule: every screen counts its start, resumes the drive and clears a Stop on sleep. */
    @Override
    protected void onResume() {
        super.onResume();
        AppStart.resumed(this, null);
        refresh();
    }

    @Override
    protected void onStart() {
        super.onStart();
        AppStart.started();
    }

    @Override
    protected void onStop() {
        AppStart.stopped(this);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        closed = true;
        super.onDestroy();
    }

    private void applyTheme() {
        Options o = prefs.options();
        boolean night = Theme.nightFor(o.theme, getResources().getConfiguration().uiMode);
        Theme.apply(night, o.opacity);
    }

    // ------------------------------------------------------------------ the screen

    private void build() {
        scroll = Ui.fadedScroll(this);
        LinearLayout page = Ui.column(this);
        // The page's own padding, as every other screen has it: the app's cards are never flush to the glass
        int pad = Ui.dp(this, Theme.PAGE_PAD_DP);
        page.setPadding(pad, pad, pad, pad);
        page.addView(head(), new LinearLayout.LayoutParams(-1, Theme.WINDOW_WRAP));
        LinearLayout thisApp = Ui.card(this);
        thisApp.addView(Ui.title(this, "This app"));
        thisApp.addView(Ui.text(this, "Zker Hub Link " + UpdateInstallGuide.buildLabel(AppBuild.LABEL, AppBuild.DEBUG), true, false),
                Ui.bodyBelow(this));
        status = Ui.text(this, "", false, true);
        thisApp.addView(status, Ui.below(this, -1));
        page.addView(thisApp, Ui.bodyBelow(this));

        LinearLayout update = Ui.card(this);
        update.addView(Ui.title(this, "Update from GitHub"));
        checkButton = Ui.button(this, "Check for updates", true, new Runnable() {
            @Override
            public void run() {
                check();
            }
        });
        update.addView(checkButton, Ui.below(this, -1));
        installButton = Ui.button(this, "Download and install", false, new Runnable() {
            @Override
            public void run() {
                install();
            }
        });
        Ui.enable(installButton, false);
        update.addView(installButton, Ui.below(this, -1));
        update.addView(Ui.button(this, "Open the release page", false, new Runnable() {
            @Override
            public void run() {
                open(Releases.PAGE_URL);
            }
        }), Ui.below(this, -1));
        notesNote = Ui.text(this, "", false, false);
        update.addView(notesNote, Ui.below(this, -1));
        preSwitch = new SwitchView(this);
        preSwitch.set(prefs.updatePre());
        update.addView(Ui.switchRow(this, "Offer pre-releases", preSwitch, new Runnable() {
            @Override
            public void run() {
                prefs.setUpdatePre(!prefs.updatePre());
                preSwitch.set(prefs.updatePre());
                // A switch that changes what is offered makes the last answer stale, so the answer is dropped and
                // the screen says to look again. It does not look by itself: the switch is not an invitation to
                // spend the car's data on a question the owner may only be trying out.
                release = null;
                digestKnown = false;
                statusText = "Offering pre-releases is now " + (prefs.updatePre() ? "on" : "off")
                        + ". Press Check for updates to look again.";
                Ui.enable(installButton, false);
                refresh();
            }
        }), Ui.below(this, -1));
        update.addView(Ui.text(this, "The app reads the release list from GitHub and downloads the APK when you ask. "
                + "Nothing is checked on its own, and no other traffic leaves the app.", false, true), Ui.below(this, -1));
        page.addView(update, Ui.bodyBelow(this));

        LinearLayout start = Ui.card(this);
        start.addView(Ui.title(this, "Start when the car starts"));
        bootNote = Ui.text(this, "", false, true);
        start.addView(bootNote, Ui.below(this, -1));
        bootSwitch = new SwitchView(this);
        bootSwitch.set(prefs.autoStart());
        start.addView(Ui.switchRow(this, "Start the drive when the car starts", bootSwitch, new Runnable() {
            @Override
            public void run() {
                prefs.setAutoStart(!prefs.autoStart());
                refresh();
            }
        }), Ui.below(this, -1));
        start.addView(Ui.text(this, "This head unit is reported not to deliver the start-up broadcast at all. The switch is "
                + "kept either way, and the line above says whether a broadcast has ever arrived here.", false, true),
                Ui.below(this, -1));
        page.addView(start, Ui.bodyBelow(this));

        LinearLayout about = Ui.card(this);
        about.addView(Ui.title(this, "What goes online"));
        about.addView(Ui.text(this, "Only two things in this app use the network: this screen, and the speed limits from "
                + "TomTom. Both are yours to trigger. The car's own readings never leave the car.", false, true),
                Ui.bodyBelow(this));
        page.addView(about, Ui.bodyBelow(this));

        scroll.addView(page, new ScrollView.LayoutParams(-1, Theme.WINDOW_WRAP));
        setContentView(scroll);
    }

    /** The header, built the way the charging screen's is: a Back button and a title beside it. */
    private View head() {
        LinearLayout row = Ui.row(this);
        row.addView(Ui.button(this, "‹ Back", false, new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }));
        TextView title = Ui.title(this, "Update");
        title.setPadding(Ui.dpk(this, Theme.TARGET_GAP_DP), 0, 0, 0);
        row.addView(title);
        return row;
    }

    /** The start-up switch of its own card, drawn from the stored value on every refresh. */
    private SwitchView bootSwitch;

    private void refresh() {
        Ui.say(status, statusText.isEmpty() ? UpdateInstallGuide.status(AppBuild.LABEL, release, digestKnown) : statusText);
        // Both buttons follow the one busy flag: a check that failed must leave the way to try again open
        Ui.enable(checkButton, !busy);
        Ui.enable(installButton, release != null && !busy);
        Ui.say(notesNote, release == null ? "" : UpdateInstallGuide.notes(release));
        bootSwitch.set(prefs.autoStart());
        Ui.say(bootNote, BootLog.describe(UpdateClient.folder(this), System.currentTimeMillis()));
    }

    // ------------------------------------------------------------------ checking and installing

    /** Reads the release list on a thread of its own and shows what it found, or why it could not. */
    private void check() {
        if (busy) {
            return;
        }
        busy = true;
        Ui.enable(checkButton, false);
        statusText = "Asking GitHub for the release list...";
        refresh();
        work(new Runnable() {
            @Override
            public void run() {
                Releases.Release found = null;
                String failure = null;
                boolean pre = prefs.updatePre();
                try {
                    found = Releases.pick(UpdateClient.releases(), AppBuild.LABEL, pre);
                } catch (Exception e) {
                    failure = message(e);
                }
                final Releases.Release pick = found;
                final String why = failure;
                post(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        release = pick;
                        digestKnown = pick != null && pick.digestUrl != null;
                        statusText = why != null ? why
                                : pick == null ? "No build newer than " + AppBuild.LABEL + " is published."
                                : UpdateInstallGuide.status(AppBuild.LABEL, pick, digestKnown);
                        refresh();
                    }
                });
            }
        });
    }

    /** Downloads the release's APK and hands it to the installer, on a thread of its own. */
    private void install() {
        final Releases.Release pick = release;
        if (busy || pick == null) {
            return;
        }
        busy = true;
        Ui.enable(installButton, false);
        final File dir = UpdateClient.folder(this);
        work(new Runnable() {
            @Override
            public void run() {
                File apk = null;
                String failure = null;
                try {
                    UpdateClient.dropApks(dir);
                    final String digest = UpdateClient.digestOf(pick);
                    apk = UpdateClient.download(pick, dir, digest, new UpdateClient.Progress() {
                        @Override
                        public void arrived(final long bytes, final long total) {
                            post(new Runnable() {
                                @Override
                                public void run() {
                                    statusText = UpdateInstallGuide.downloading(bytes, total);
                                    Ui.say(status, statusText);
                                }
                            });
                        }
                    });
                } catch (Exception e) {
                    failure = message(e);
                }
                final File file = apk;
                final String why = failure;
                post(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        if (why != null) {
                            statusText = why;
                            refresh();
                            return;
                        }
                        statusText = "Downloaded. Opening the installer...";
                        // Android asks once, per app, for the right to install what did not come from the store. The
                        // refusal arrives as a dialog inside the installer rather than as a failure here, so it cannot
                        // be caught: the owner is told what to expect instead of being left to guess.
                        if (!getPackageManager().canRequestPackageInstalls()) {
                            statusText = "Downloaded. Opening the installer. Android may ask once to let this app "
                                    + "install what it downloads: choose Settings, allow it, then come back and press "
                                    + "Download and install again.";
                        }
                        refresh();
                        handOver(file);
                    }
                });
            }
        });
    }

    /** Hands the downloaded file to the system installer, and asks for the permission only if it is refused. */
    private void handOver(File apk) {
        if (apk == null || !apk.isFile() || apk.length() == 0) {
            statusText = "The downloaded file is not there. Check again and download it once more.";
            refresh();
            return;
        }
        try {
            startActivity(UpdateFileProvider.install(this, apk));
        } catch (Exception e) {
            Log.w(TAG, "the installer would not open", e);
            statusText = UpdateInstallGuide.failed(e, UpdateInstallGuide.isSecurity(e));
            refresh();
            if (UpdateInstallGuide.isSecurity(e)) {
                permission();
            }
        }
    }

    /** The system page that grants this app the right to install packages; opened only when the installer refused. */
    private void permission() {
        try {
            startActivity(UpdateFileProvider.permission(this));
        } catch (RuntimeException e) {
            statusText = "That settings page would not open either. Install the APK from the release page in a browser.";
            refresh();
        }
    }

    /** Opens a page in the head unit's browser. */
    private void open(String url) {
        try {
            startActivity(UpdateFileProvider.view(this, url));
        } catch (RuntimeException e) {
            statusText = "No browser opened " + url + ".";
            refresh();
        }
    }

    // ------------------------------------------------------------------ threads

    /** Runs work off the main thread, as the corrections screen's map load does. */
    private void work(final Runnable body) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    body.run();
                } catch (RuntimeException e) {
                    Log.w(TAG, "update work failed", e);
                    final String why = message(e);
                    post(new Runnable() {
                        @Override
                        public void run() {
                            busy = false;
                            statusText = why;
                            refresh();
                        }
                    });
                }
            }
        }, "zkerhub-update");
        t.start();
    }

    /** Puts a view update back on the main thread, and drops it when the screen is already gone. */
    private void post(final Runnable body) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!closed) {
                    body.run();
                }
            }
        });
    }

    /** A failure as one line a person can act on: the message when there is one, the class when there is not. */
    private static String message(Throwable e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? "The update failed: " + e.getClass().getSimpleName() : m;
    }
}