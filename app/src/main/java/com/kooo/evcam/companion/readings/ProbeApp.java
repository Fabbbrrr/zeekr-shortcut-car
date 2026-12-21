package com.kooo.evcam.companion.readings;

import android.app.Application;
import android.content.Context;

/**
 * Hands the application context to {@link CarSensors} when the process starts, so the speed-limit drive service can read
 * the car without passing a context across the class gate (DECISIONS S57). Does nothing else: no read, no thread.
 *
 * <p><b>Ported change.</b> In Zker Hub Link this class <i>is</i> the application: the manifest names it as
 * {@code android:name}. This project already has one — {@code com.kooo.evcam.ZeekrShortcutApp} — and a
 * manifest carries only one, so this class is no longer declared and {@link #attachTo} is what the host
 * calls instead. {@link CarSensors#attach} stays package-private on purpose: the rule that the rest of
 * the app cannot reach into the readings package still holds, and this class is the one door.</p>
 */
public final class ProbeApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        attachTo(this);
    }

    /**
     * The same hand-off, for a host that has an application class of its own.
     * Called once from {@code ZeekrShortcutApp.onCreate}. Does nothing else: no read, no thread.
     */
    public static void attachTo(Context context) {
        CarSensors.attach(context.getApplicationContext());
    }
}
