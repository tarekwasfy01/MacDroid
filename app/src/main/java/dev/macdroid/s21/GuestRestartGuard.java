// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

/** Limits rapid automatic guest restarts while preserving explicit manual starts. */
final class GuestRestartGuard {
    private static final long WINDOW_MS = 60_000;
    private static final long[] RESTARTS = new long[3];
    private static int count;

    static synchronized boolean allow(long now) {
        int recent = 0;
        for (int i = 0; i < count; i++) {
            if (now >= RESTARTS[i] && now - RESTARTS[i] < WINDOW_MS)
                RESTARTS[recent++] = RESTARTS[i];
        }
        count = recent;
        if (count == RESTARTS.length) return false;
        RESTARTS[count++] = now;
        return true;
    }
}
