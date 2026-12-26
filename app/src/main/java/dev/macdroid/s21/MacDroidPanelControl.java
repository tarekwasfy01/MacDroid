// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

/** Sends the worker launcher through the running macOS desktop's keyboard. */
public final class MacDroidPanelControl {
    private static volatile PanelLink link;
    private MacDroidPanelControl() { }

    static void connected(PanelLink panel) { link=panel; }
    static void disconnected(PanelLink panel) { if (link==panel) link=null; }
    static boolean available() { return link!=null && !link.stopped(); }

    private static void shortcut(PanelLink panel,int modifier,int key) throws InterruptedException {
        panel.hidKey(7,modifier,true);
        try {
            Thread.sleep(100);
            panel.keyPair(7,key,true,key,false);
            Thread.sleep(100);
        } finally { panel.hidKey(7,modifier,false); }
    }

    static synchronized void launchWorker(String script) throws Exception {
        PanelLink panel=link;
        if (panel==null || panel.stopped()) throw new IllegalStateException("macOS desktop is unavailable");
        // Spotlight opens Terminal in the existing desktop session. Commands sent
        // to the separate Android loader do not inherit that session's Mach ports.
        shortcut(panel,0xe3,0x2c);
        Thread.sleep(1200);
        if (!panel.macText("Terminal\n")) throw new IllegalStateException("Could not open Terminal on the macOS desktop");
        Thread.sleep(4500);
        if (link!=panel || !panel.macText("exec /bin/sh "+script+"\n"))
            throw new IllegalStateException("Could not start the worker in Terminal");
    }
}
