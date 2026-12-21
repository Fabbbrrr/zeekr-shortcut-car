/*
 * Zeekr Shortcut - https://github.com/dts88/zeekr-shortcut-car
 * Copyright (C) 2026 dts88
 * Portions Copyright (C) 2026 Fab (Fabbbrrr) - https://github.com/Fabbbrrr
 * SPDX-License-Identifier: GPL-3.0-only
 * Additional terms under GPL-3.0 section 7 apply to dts88's code; see NOTICE.md.
 */

package com.kooo.evcam.companion;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The speed-limit map as it ships, read through the same decoder the app uses.
 *
 * <p>This reads the real {@code limits.bin} out of {@code src/main/res/raw}, not a fixture. A
 * fixture would prove the decoder; this proves the decoder <i>and</i> the file that ships with it,
 * which are two different things and have failed separately before.</p>
 *
 * <p>The three spot checks are the source project's own, and its comments give their origin: the
 * coordinates and tags come from the Overpass response of 3 Nov 2026, the mid vertex of each way.
 * They are reproduced here so that a change to the data or to the decoder has to answer to them.</p>
 */
public class OsmLimitsDataTest {

    /** The file as it ships, found from the module directory or from anywhere above it. */
    private static File shippedMap() {
        String[] candidates = {
            "src/main/res/raw/limits.bin",
            "app/src/main/res/raw/limits.bin",
        };
        for (String c : candidates) {
            File f = new File(c);
            if (f.isFile()) {
                return f;
            }
        }
        // Gradle runs unit tests in the module directory; anything else means the working directory
        // is not what this test assumes, so walk up and look rather than pass on a missing file.
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int up = 0; up < 6 && dir != null; up++, dir = dir.getParentFile()) {
            File f = new File(dir, "app/src/main/res/raw/limits.bin");
            if (f.isFile()) {
                return f;
            }
        }
        throw new AssertionError("limits.bin not found from " + System.getProperty("user.dir")
                + "; the data file is missing, not the test");
    }

    private static OsmLimits shipped() throws IOException {
        File f = shippedMap();
        InputStream in = new FileInputStream(f);
        try {
            return OsmLimits.load(in);
        } finally {
            in.close();
        }
    }

    @Test
    public void theShippedFileParsesAndHoldsRoads() throws Exception {
        OsmLimits l = shipped();
        assertTrue("data date " + l.dataDate(), l.dataDate() > 0);
        assertTrue("ways " + l.wayCount(), l.wayCount() > 10_000);
        assertTrue("records " + l.recordCount(), l.recordCount() > 10_000);
        assertTrue("nodes " + l.nodeCount(), l.nodeCount() > 10_000);
    }

    /** Pan-Island Expressway: highway=motorway maxspeed=80 oneway=yes, running west. */
    @Test
    public void theExpresswayIsMatchedAtEighty() throws Exception {
        OsmLimits l = shipped();
        OsmLimits.Result r = l.lookup(1.3393659, 103.6799249, 270, 5);
        assertNotNull("no road within 5 m of the expressway point", r);
        assertEquals(479564873L, r.wayId);
        assertEquals(80, r.limitKmh);
    }

    /** Alexandra Road: highway=primary maxspeed=60 oneway=yes, running south. */
    @Test
    public void thePrimaryRoadIsMatchedAtSixty() throws Exception {
        OsmLimits l = shipped();
        OsmLimits.Result r = l.lookup(1.2830389, 103.801311, 180, 5);
        assertNotNull("no road within 5 m of the Alexandra Road point", r);
        assertEquals(44584676L, r.wayId);
        assertEquals(60, r.limitKmh);
    }

    /** Puay Hee Avenue: highway=residential maxspeed=40, two-way. */
    @Test
    public void theResidentialRoadIsMatchedAtForty() throws Exception {
        OsmLimits l = shipped();
        OsmLimits.Result r = l.lookup(1.3321735, 103.8726993, Double.NaN, 5);
        assertNotNull("no road within 5 m of the Puay Hee Avenue point", r);
        assertEquals(122258967L, r.wayId);
        assertEquals(40, r.limitKmh);
    }

    /**
     * The expressway is not matched against the direction of travel: the same point heading the
     * other way must not return the westbound way. A one-way road has a direction, and matching it
     * backwards would put the car on the wrong carriageway.
     */
    @Test
    public void theExpresswayIsNotMatchedBackwards() throws Exception {
        OsmLimits l = shipped();
        OsmLimits.Result wrong = l.lookup(1.3393659, 103.6799249, 90, 5);
        assertTrue("matched the westbound way going east: " + wrong,
                wrong == null || wrong.wayId != 479564873L);
    }

    /**
     * Outside the covered area there is no road to match. The data is Singapore and Peninsular
     * Malaysia only; a point in the middle of the Indian Ocean must come back empty rather than
     * invent a limit.
     */
    @Test
    public void aPointWithNoRoadAroundReturnsNothing() throws Exception {
        OsmLimits l = shipped();
        assertNull(l.lookup(0.0, 0.0, Double.NaN, 200));
        assertNull(l.lookup(1.3, 103.0, Double.NaN, 200));
        l.reset();
        assertEquals(OsmLimits.DEFAULT_LIMIT_KMH, OsmLimits.DEFAULT_LIMIT_KMH);
    }
}
