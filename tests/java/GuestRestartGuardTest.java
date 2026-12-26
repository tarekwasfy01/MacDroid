// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

public final class GuestRestartGuardTest {
    public static void main(String[] args) {
        if (!GuestRestartGuard.allow(1000) || !GuestRestartGuard.allow(2000) ||
            !GuestRestartGuard.allow(3000) || GuestRestartGuard.allow(4000) ||
            !GuestRestartGuard.allow(62000)) throw new AssertionError("Restart guard failed");
        System.out.println("PASS: rapid guest restart guard");
    }
}
