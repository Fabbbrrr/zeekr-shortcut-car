package com.kooo.evcam.portedtests;

import com.kooo.evcam.companion.readings.ProbeTests;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runs the source project's plain-JVM suite (app/test/com/zkerhub/link) as JUnit 4 cases.
 *
 * <p>The source suite is not JUnit: each class is a plain class whose {@code runAll(Path)} throws on the first failed
 * check, and {@code ProbeTests} registers every check of the suite in one ordered table. This facade takes that table,
 * one JUnit case per registered check, and names the owning source class in the case name and in the failure message,
 * so a failure says which source test class failed and which check inside it.</p>
 *
 * <p>Most source checks read the app's own source text and resources through the {@code probeDir} argument. The source
 * project's layout is {@code app/src/com/zkerhub/link/app/*.java} with {@code app/res} and {@code app/AndroidManifest.xml}.
 * This module's layout is Gradle's: {@code app/src/main/java/com/kooo/evcam/companion/**} and {@code app/src/main/res}.
 * The facade therefore stages a read-only mirror of the app module in a temp directory: the ported sources, verbatim,
 * at the source project's paths ({@code src/com/zkerhub/link/app/}, {@code src/com/zkerhub/link/readings/}, the test
 * sources at {@code test/com/zkerhub/link/}), plus copies of this module's real {@code res/} and {@code AndroidManifest.xml}
 * and the suite's own text fixtures. The staged text is derived, never hand-written: a source pin that fails against it
 * is a real difference between the ported source and what the source test pins.</p>
 *
 * <p>What the mirror does not carry, and no check here can invent: the source repo's {@code tools/} node encoders
 * ({@code ../tools/osm-limits/build.mjs}, {@code ../tools/speed-cameras/cameras.mjs}), its {@code branding/} PNG, its
 * {@code test/} allowlists and golden fixtures, and its {@code build/classes}. Checks that need those are listed in
 * {@link #EXCLUDED} with the reason and are not run.</p>
 */
@RunWith(Parameterized.class)
public class PortedSuiteTest {

    /** The owning source class of a check that lives in ProbeTests itself. */
    private static final String PROBE = "readings.ProbeTests";

    /**
     * Source checks that cannot run in this module. Key: {@code owner} for a whole class, or {@code owner :: label}
     * ({@code :: label} prefix match) for one check inside a class. Value: why, one line. An entry that matches no
     * registered case fails the run, so a stale exclusion cannot hide a check.
     */
    private static final Map<String, String> EXCLUDED = new LinkedHashMap<>();

    static {
        String manifest = "asserts the source app's AndroidManifest.xml and resources: 10 permissions (this module's manifest has 29), "
                + "the source's five activities, its Zker Hub Link label and ZkerTheme";
        String classes = "needs probeDir/build/classes: classes compiled under the source package names com/zkerhub/link/{app,readings}";
        String node = "needs the source repo's node encoder tools/osm-limits/build.mjs, which is not in this repo";
        // whole classes
        EXCLUDED.put("readings.SignSpeedTests", manifest + " (sub-check: expected 10 permissions, got 29)");
        EXCLUDED.put("readings.EveryValueTests", manifest + " (sub-check: expected 10 permissions, got 29)");
        EXCLUDED.put("app.PowerControlsTests", manifest + " (sub-checks: Settings declaration, 10 permissions vs 29)");
        EXCLUDED.put("app.SettingsTests", manifest + " (sub-checks: zker_canvas colour resource, Settings singleTop declaration)");
        EXCLUDED.put("app.GearToneTests", manifest + " (sub-check: 10 permissions vs 29)");
        EXCLUDED.put("app.NotifyTests", manifest + " (sub-check: the manifest's receiver is not the source's boot receiver)");
        EXCLUDED.put("app.RailFreeTests", manifest + " (sub-check: 10 permissions vs 29)");
        EXCLUDED.put("app.QuickTests", manifest + " (sub-check: 10 permissions vs 29)");
        EXCLUDED.put("app.QuickHubTests", manifest + " (sub-check: 10 permissions vs 29)");
        EXCLUDED.put("app.DriverScreenTests", manifest + " (sub-check: ten permissions)");
        EXCLUDED.put("app.HubTests", manifest + " (sub-check: the manifest's activity list is the source's six)");
        EXCLUDED.put("app.SprintOverlayTests", manifest + " (sub-checks: 10 permissions vs 29, manifest activities)");
        EXCLUDED.put("app.SprintHudTests", manifest + " (sub-check: 10 permissions vs 29)");
        EXCLUDED.put("app.SprintNoticeTests", manifest + " (sub-check: 10 permissions vs 29)");
        EXCLUDED.put("app.ChargeScreenTests", manifest + " (sub-check: ChargeActivity's manifest declaration and uiMode)");
        EXCLUDED.put("app.DoubleBlinkTests", manifest + " (sub-check: 10 permissions vs 29)");
        EXCLUDED.put("app.OsmTests", node + "; 23 of its 30 sub-cases fail on the missing script");
        EXCLUDED.put("app.CorrectionsTests", node + "; 12 of its 53 sub-cases fail on the missing script");
        EXCLUDED.put("app.MapEngineTests", node + "; 35 of its sub-cases fail on the missing script");
        EXCLUDED.put("app.MapUiTests", "reads ../tools/osm-limits/build-background.mjs (not in this repo) and counts android.jar 'Stub!' throws, "
                + "which unitTests.isReturnDefaultValues = true suppresses");
        EXCLUDED.put("app.PowerColourTests", "1 of its 36 sub-cases counts View.invalidate() throwing android.jar 'Stub!'; "
                + "unitTests.isReturnDefaultValues = true makes the stub return silently (0 throws, expected 1)");
        EXCLUDED.put("app.SignalLookTests", "pins Theme.HUD_SIGNAL_BLINK_HALF_MS = 333 ms; the port set it to 365 ms in commit 94078a9b "
                + "(this car's measured ~730 ms blink), so the source's pin no longer holds");
        EXCLUDED.put("app.ReleaseTests", "reads probeDir/version.properties and the source app's changelog version; this module has no "
                + "version.properties and its versionName is the host app's");
        EXCLUDED.put("app.LayoutFitTests", "sub-check CP44 reads probeDir/version.properties, which this module does not have");
        EXCLUDED.put("app.AboutCreditsTests", "reads probeDir/../NOTICE, the source repo's notice file; this repo has NOTICE.md for the host app");
        EXCLUDED.put("app.ChargeChartTests", "sub-check CP42 reads src/com/zkerhub/link/app/ChargePlotView.java by a relative path from the "
                + "working directory (the Gradle module dir here), not through probeDir");
        // single checks inside ProbeTests and OneLookTests
        EXCLUDED.put(PROBE + " :: manifest: minimal permissions",
                manifest + "; also reads app/build.sh, which this module does not have");
        EXCLUDED.put(PROBE + " :: map broadcasts: receiver source rules", manifest + " (the source's one receiver is the boot receiver)");
        EXCLUDED.put(PROBE + " :: class gate: the real classes pass the allowlist", classes
                + "; ClassGate also checks the source package name and the allowlist's source class names");
        EXCLUDED.put(PROBE + " :: class gate: every planted breach fails", classes
                + "; the plants in test/gate-plants.txt compile against the source package names");
        EXCLUDED.put(PROBE + " :: app rules: class-file colour", classes);
        EXCLUDED.put(PROBE + " :: app rules: every class-file check fails on a planted breach", classes
                + " (the compiled plants are read from probeDir/build/classes paths)");
        EXCLUDED.put(PROBE + " :: app rules: UI class list and Anim's Theme timings", classes);
        EXCLUDED.put("readings.OneLookTests :: one look: class files hold no colour outside the look file", classes);
        EXCLUDED.put("readings.OneLookTests :: one look: the theme follows the car", manifest + " (sub-check: MainActivity uses ZkerTheme)");
    }

    private final ProbeTests.Case item;

    public PortedSuiteTest(Named named) {
        this.item = named.c;
    }

    @Parameterized.Parameters(name = "{0}")
    public static Collection<Object[]> sourceCases() throws Exception {
        Path stage = stage();
        List<Object[]> out = new ArrayList<>();
        Map<String, String> skipped = new LinkedHashMap<>();
        int total = 0;
        for (ProbeTests.Case c : ProbeTests.cases(stage)) {
            total++;
            String key = exclusionKey(c);
            if (key != null) {
                skipped.put(key + " - " + c.owner + " / " + c.label, EXCLUDED.get(key));
                continue;
            }
            out.add(new Object[] {new Named(c)});
        }
        Set<String> stale = new LinkedHashSet<>(EXCLUDED.keySet());
        for (String s : skipped.keySet()) {
            stale.remove(s.substring(0, s.indexOf(" - ")));
        }
        if (!stale.isEmpty()) {
            throw new AssertionError("exclusion entries that match no registered source check: " + stale);
        }
        System.out.println("PortedSuiteTest: " + total + " source checks registered, " + skipped.size() + " excluded, " + out.size() + " run");
        for (Map.Entry<String, String> e : skipped.entrySet()) {
            System.out.println("EXCLUDED " + e.getKey() + " : " + e.getValue());
        }
        return out;
    }

    @Test
    public void sourceCheck() throws Exception {
        Throwable t = ProbeTests.runCase(item);
        if (t != null) {
            throw new AssertionError("source test class " + item.owner + " failed at check \"" + item.label + "\": " + t, t);
        }
    }

    /** The EXCLUDED key that covers a case, or null when it runs. */
    static String exclusionKey(ProbeTests.Case c) {
        if (EXCLUDED.containsKey(c.owner)) {
            return c.owner;
        }
        String prefix = c.owner + " :: ";
        for (String key : EXCLUDED.keySet()) {
            if (key.startsWith(prefix) && c.label.startsWith(key.substring(prefix.length()))) {
                return key;
            }
        }
        return null;
    }

    /** Case name shown by Gradle: the owning source class, then the source check label. */
    static final class Named {
        private final ProbeTests.Case c;

        Named(ProbeTests.Case c) {
            this.c = c;
        }

        @Override
        public String toString() {
            return c.owner + " - " + c.label;
        }
    }

    /** The app module directory, found from the test working directory or anywhere above it. */
    static Path moduleDir() {
        String[] candidates = {"", "app/", "app"};
        for (String c : candidates) {
            Path p = Paths.get(c).resolve("src/main/java/com/kooo/evcam/companion");
            if (Files.isDirectory(p)) {
                return Paths.get(c).toAbsolutePath().normalize();
            }
        }
        Path dir = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        for (int up = 0; up < 6 && dir != null; up++, dir = dir.getParent()) {
            Path p = dir.resolve("app/src/main/java/com/kooo/evcam/companion");
            if (Files.isDirectory(p)) {
                return dir.resolve("app");
            }
            if (Files.isDirectory(dir.resolve("src/main/java/com/kooo/evcam/companion"))) {
                return dir;
            }
        }
        throw new AssertionError("app module not found from " + System.getProperty("user.dir"));
    }

    /**
     * Stages the mirror {@link PortedSuiteTest} documents: the ported sources verbatim under the source project's layout,
     * the ported test sources under its {@code test/} layout, this module's real {@code res/} and
     * {@code AndroidManifest.xml}, and the suite's own text fixtures from the test resources.
     */
    static Path stage() throws IOException {
        Path app = moduleDir();
        Path stage = Files.createTempDirectory("ported-probe-");
        Path src = stage.resolve("src");
        Path companion = app.resolve("src/main/java/com/kooo/evcam/companion");
        mapTree(companion, src.resolve("com/zkerhub/link/app"));
        mapTree(companion.resolve("readings"), src.resolve("com/zkerhub/link/readings"));
        copyTree(app.resolve("src/main/java/io/nayuki/qrcodegen"), src.resolve("io/nayuki/qrcodegen"));
        // the ported test sources themselves, for the few checks that read the suite's own text
        Path tests = app.resolve("src/test/java/com/kooo/evcam/portedtests");
        copyTree(tests.resolve("app"), stage.resolve("test/com/zkerhub/link/app"));
        copyTree(tests.resolve("readings"), stage.resolve("test/com/zkerhub/link/readings"));
        Files.copy(app.resolve("src/main/AndroidManifest.xml"), stage.resolve("AndroidManifest.xml"));
        copyTree(app.resolve("src/main/res"), stage.resolve("res"));
        copyFixtures(stage.resolve("test"));
        return stage;
    }

    /** The source suite's own text fixtures, copied from this module's test resources into the staged {@code test/}. */
    private static final String[] FIXTURES = {"app-allowlist.txt", "f52c129-plans.txt", "gate-plants.txt", "power-parts.txt",
        "power-vis-plans.txt", "private-names-8dec.txt", "probe-allowlist.txt", "qr-allowlist.txt", "write-like-8dec.txt"};

    private static void copyFixtures(Path to) throws IOException {
        Files.createDirectories(to);
        for (String name : FIXTURES) {
            try (java.io.InputStream in = PortedSuiteTest.class.getResourceAsStream("/portedtests/fixtures/" + name)) {
                if (in == null) {
                    throw new IOException("fixture missing from the test resources: " + name);
                }
                Files.copy(in, to.resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** Copies the ported {@code .java} files to the source layout path; the text stays exactly as the port produced it. */
    private static void mapTree(Path from, Path to) throws IOException {
        if (!Files.isDirectory(from)) {
            return;
        }
        List<Path> files = new ArrayList<>();
        try (java.util.stream.Stream<Path> s = Files.list(from)) {
            s.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        Files.createDirectories(to);
        for (Path f : files) {
            Files.copy(f, to.resolve(f.getFileName().toString()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void copyTree(final Path from, final Path to) throws IOException {
        if (!Files.exists(from)) {
            return;
        }
        Files.walkFileTree(from, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(to.resolve(from.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path dst = to.resolve(from.relativize(file).toString());
                Files.createDirectories(dst.getParent());
                Files.copy(file, dst, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
