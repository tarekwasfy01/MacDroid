// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

/** Platform boundary stub for the isolated build-engine tests. */
final class MacDroidPanelControl {
    static void awaitDesktop() { }
    static boolean available() { return false; }
    static void launchWorker(String script) throws Exception { }
}
