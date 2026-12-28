// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

/** macOS runtime owner; its Android process is independent from iOS. */
public final class MacGuestRuntimeService extends IosGuestRuntimeService {
    @Override protected Device runtimeDevice() { return Device.MAC; }
}
