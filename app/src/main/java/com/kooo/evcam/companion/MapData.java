/*
 * Zeekr Shortcut - https://github.com/dts88/zeekr-shortcut-car
 * Copyright (C) 2026 dts88
 * Portions Copyright (C) 2026 Fab (Fabbbrrr) - https://github.com/Fabbbrrr
 * SPDX-License-Identifier: GPL-3.0-only
 * Additional terms under GPL-3.0 section 7 apply to dts88's code; see NOTICE.md.
 *
 * Ported from Zker Hub Link (https://github.com/tcmean/zker-hub-link), where this is MapFile.
 * The only change is the resource lookup: Zker Hub Link has no Gradle build and resolves the raw
 * resource by name at runtime, this project compiles resources, so the id is R.raw.limits.
 *
 * <p>The background reader ({@code mapbg.bin}) reads the same way. The source's MapGeometry and
 * MapBackground pull six constants out of its 5,077-line Theme; Theme comes across whole, so those
 * six resolve without a shim.</p>
 */

package com.kooo.evcam.companion;

import android.content.Context;

import com.kooo.evcam.R;

import java.io.IOException;
import java.io.InputStream;

/**
 * Reads the offline map files out of the app's own resources.
 *
 * <p>Both readers return null instead of throwing: a missing or damaged file means the feature that
 * needs it is unavailable, and the caller has nothing to do but carry on without it. A damaged file
 * is not a crash worth having.</p>
 */
public final class MapData {

    private MapData() {
    }

    /** The parsed speed-limit map, or null when the resource is missing or damaged. */
    public static OsmLimits loadLimits(Context context) {
        return load(context, R.raw.limits, OsmLimits::load);
    }

    /**
     * The country background for {@code geometry}, or null when the resource is missing, damaged or
     * does not fit the geometry it is handed. Same rule as the limits: a missing file means the
     * feature is unavailable, and a damaged file is not a crash worth having.
     */
    public static MapBackground loadBackground(Context context, MapGeometry geometry) {
        if (geometry == null) {
            return null;
        }
        return load(context, R.raw.mapbg, in -> MapBackground.load(in, geometry));
    }

    /** Opens one raw resource and hands it to {@code reader}, closing it either way. */
    private static <T> T load(Context context, int id, Reader<T> reader) {
        if (context == null || id == 0) {
            return null;
        }
        InputStream in = null;
        T value = null;
        try {
            in = context.getResources().openRawResource(id);
            value = reader.read(in);
        } catch (IOException | RuntimeException e) {
            value = null;
        } finally {
            close(in);
        }
        return value;
    }

    private interface Reader<T> {
        T read(InputStream in) throws IOException;
    }

    private static void close(InputStream in) {
        if (in == null) {
            return;
        }
        try {
            in.close();
        } catch (IOException e) {
            // nothing left to do
        }
    }
}
