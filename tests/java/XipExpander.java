// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.File;
import java.io.IOException;

/** Host simulation stand-in for the Android-only XIP installer. */
final class XipExpander {
    static String installArchive(BuildEngine engine, File archive, String id) throws IOException {
        throw new IOException("XIP installation is unavailable in the host simulation");
    }
}
