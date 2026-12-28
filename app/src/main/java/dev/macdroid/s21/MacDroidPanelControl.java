// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

/** Sends the worker launcher through the running macOS desktop's keyboard. */
public final class MacDroidPanelControl {
    private static volatile PanelLink link;
    private MacDroidPanelControl() { }

    static void connected(PanelLink panel) { if (!panel.iosGuest()) link=panel; }
    static void disconnected(PanelLink panel) { if (link==panel) link=null; }
    static boolean available() { return link!=null && !link.stopped(); }

    static void awaitDesktop() throws Exception {
        if (!available()) BuildProvider.showGuestDesktop();
        long deadline=android.os.SystemClock.elapsedRealtime()+120000;
        while (!available() && android.os.SystemClock.elapsedRealtime()<deadline) Thread.sleep(500);
        if (!available()) throw new java.io.IOException("The macOS desktop is unavailable. Unlock the guest desktop.");
    }

    private static void shortcut(PanelLink panel,int modifier,int key) throws InterruptedException {
        panel.hidKey(7,modifier,true);
        try {
            Thread.sleep(100);
            panel.keyPair(7,key,true,key,false);
            Thread.sleep(100);
        } finally { panel.hidKey(7,modifier,false); }
    }

    private static PanelLink waitForPanel() throws Exception {
        long deadline=android.os.SystemClock.elapsedRealtime()+30000;
        while (android.os.SystemClock.elapsedRealtime()<deadline) {
            PanelLink current=link;
            if (current!=null && !current.stopped()) return current;
            Thread.sleep(250);
        }
        throw new IllegalStateException("macOS desktop connection did not recover");
    }

    static synchronized void launchWorker(String script) throws Exception {
        PanelLink panel=waitForPanel();
        // Spotlight opens Terminal in the existing desktop session. Commands sent
        // to the separate Android loader do not inherit that session's Mach ports.
        shortcut(panel,0xe3,0x2c);
        Thread.sleep(1200);
        panel=waitForPanel();
        if (!panel.macText("Terminal\n")) throw new IllegalStateException("Could not open Terminal on the macOS desktop");
        Thread.sleep(4500);
        panel=waitForPanel();
        // Terminal may already be running the build worker in another window.
        shortcut(panel,0xe3,0x11);
        Thread.sleep(1800);
        panel=waitForPanel();
        if (!panel.macText("exec /bin/sh "+script+"\n"))
            throw new IllegalStateException("Could not start the worker in Terminal");
    }
}
