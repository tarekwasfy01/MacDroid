// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

public final class GuestDiagnosticsTest {
    public static void main(String[] args) throws Exception {
        File root=Files.createTempDirectory("macdroid-diagnostics-test-").toFile();
        try {
            byte[] source="probe".getBytes(StandardCharsets.UTF_8);
            byte[] runner="runner".getBytes(StandardCharsets.UTF_8);
            String path=GuestDiagnostics.install(root,source,runner);
            if (!path.equals(GuestDiagnostics.install(root,source,runner)))
                throw new AssertionError("Installation must be idempotent");
            File script=new File(root,path);
            if (!script.isFile()) throw new AssertionError("Missing runner");
            Files.write(script.toPath(),new byte[]{1});
            try {
                GuestDiagnostics.install(root,source,runner);
                throw new AssertionError("Modified helper must be rejected");
            } catch (IOException expected) { }
            System.out.println("PASS: versioned guest diagnostic installation");
        } finally { BuildEngine.remove(root); }
    }
}
