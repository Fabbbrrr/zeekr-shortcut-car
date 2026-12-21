package com.kooo.evcam.companion;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * What start-up broadcasts this head unit has actually delivered ({@link BootReceiver} writes, the Update screen reads).
 *
 * <p><b>Why this exists.</b> The head unit's App Lab is reported not to deliver {@code BOOT_COMPLETED} at all - three
 * reboots, nothing received - so "start when the car starts" cannot be claimed from the manifest alone. Rather than guess,
 * the receiver writes down every broadcast that reaches it, and the screen shows what was seen. On a unit that does deliver
 * them, the line reads "BOOT_COMPLETED at 09:14:32"; on one that does not, it says so plainly instead of pretending.</p>
 *
 * <p>The record is the app's own file in its own files directory: the last {@link #KEEP} events, oldest first, one per
 * line. Plain text, so it can be read with {@code adb shell run-as}. Nothing here touches the network.</p>
 */
final class BootLog {
    static final String FILE = "boot-events.txt";

    /** How many events are kept: enough to see a pattern across reboots, few enough to stay small. */
    static final int KEEP = 8;

    private BootLog() {
    }

    /** One broadcast that arrived: its action and when, in milliseconds since the epoch. */
    static final class Event {
        final String action;
        final long millis;

        Event(String action, long millis) {
            this.action = action;
            this.millis = millis;
        }
    }

    /** The file the record lives in. */
    static File file(File dir) {
        return new File(dir, FILE);
    }

    /**
     * Writes one event and trims the record to the last {@link #KEEP}. A record that cannot be read is replaced rather than
     * grown, and a write that fails is ignored: the screen works without it, and a full disk must not stop the receiver.
     */
    static void record(File dir, String action, long millis) {
        if (action == null || action.isEmpty()) {
            return;
        }
        List<Event> all = read(dir);
        all.add(new Event(action, millis));
        while (all.size() > KEEP) {
            all.remove(0);
        }
        StringBuilder out = new StringBuilder();
        for (Event e : all) {
            out.append(e.action).append(' ').append(e.millis).append('\n');
        }
        FileOutputStream fos = null;
        try {
            dir.mkdirs();
            fos = new FileOutputStream(file(dir));
            fos.write(out.toString().getBytes(java.nio.charset.Charset.forName("UTF-8")));
        } catch (IOException ignored) {
            // A record that cannot be written changes nothing but the line on the screen
        } finally {
            if (fos != null) {
                try {
                    fos.close();
                } catch (IOException ignored) {
                    // Nothing to do about a close that fails
                }
            }
        }
    }

    /** Every event kept, oldest first. An unreadable or missing record gives an empty list, never an exception. */
    static List<Event> read(File dir) {
        List<Event> out = new ArrayList<>();
        BufferedReader reader = null;
        try {
            File f = file(dir);
            if (!f.isFile()) {
                return out;
            }
            reader = new BufferedReader(new InputStreamReader(new FileInputStream(f), java.nio.charset.Charset.forName("UTF-8")));
            String line;
            while ((line = reader.readLine()) != null) {
                Event e = parse(line);
                if (e != null) {
                    out.add(e);
                }
            }
        } catch (IOException ignored) {
            // A damaged record is read as far as it goes; what could not be read is dropped
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException ignored) {
                    // Nothing to do about a close that fails
                }
            }
        }
        return out;
    }

    /** The newest event, or null when nothing has arrived. */
    static Event last(File dir) {
        List<Event> all = read(dir);
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    /** One line of the record as it stands in the file: {@code action millis}, and nothing else is an event. */
    static Event parse(String line) {
        if (line == null) {
            return null;
        }
        String text = line.trim();
        int space = text.lastIndexOf(' ');
        if (space <= 0 || space == text.length() - 1) {
            return null;
        }
        try {
            return new Event(text.substring(0, space), Long.parseLong(text.substring(space + 1)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The line the Update screen shows: what was seen and when, or the honest "never" when nothing has arrived. */
    static String describe(File dir, long nowMillis) {
        Event e = last(dir);
        if (e == null) {
            return "No start-up broadcast has reached the app on this head unit. The switch is kept, and will be used "
                    + "if one arrives.";
        }
        return "Last start-up broadcast: " + e.action + " at " + clock(e.millis) + ".";
    }

    /** A time of day as {@code HH:MM:SS}, from milliseconds since the epoch, in the device's own time zone. */
    static String clock(long millis) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(millis);
        return pad(c.get(java.util.Calendar.HOUR_OF_DAY)) + ":" + pad(c.get(java.util.Calendar.MINUTE)) + ":"
                + pad(c.get(java.util.Calendar.SECOND));
    }

    /** Two digits, so a time of day never reads 9:04:05. */
    static String pad(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }
}