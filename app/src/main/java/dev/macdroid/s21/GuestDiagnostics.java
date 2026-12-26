// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.Arrays;
import java.util.Locale;

/** Install only the bundled, versioned diagnostic files in the guest workspace. */
final class GuestDiagnostics {
    static synchronized String install(File root, byte[] source, byte[] runner) throws Exception {
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        sha.update(source);
        byte[] digest=sha.digest(runner);
        StringBuilder hash=new StringBuilder();
        for (byte b : digest) hash.append(String.format(Locale.ROOT,"%02x",b & 255));
        String relative="Users/darwin/MacDroid/Diagnostics/fsevents-"+hash.substring(0,16);
        File parent=BuildEngine.safe(root,"Users/darwin/MacDroid/Diagnostics");
        Files.createDirectories(parent.toPath());
        File target=BuildEngine.safe(root,relative);
        if (target.exists()) {
            if (!Files.isDirectory(target.toPath(),LinkOption.NOFOLLOW_LINKS) ||
                    !matches(new File(target,"fsevents.c"),source) ||
                    !matches(new File(target,"check.sh"),runner))
                throw new IOException("Existing diagnostic helper differs from the bundled version");
            return "/"+relative+"/check.sh";
        }
        File staging=Files.createTempDirectory(parent.toPath(),".fsevents-").toFile();
        try {
            Files.write(new File(staging,"fsevents.c").toPath(),source,StandardOpenOption.CREATE_NEW);
            File script=new File(staging,"check.sh");
            Files.write(script.toPath(),runner,StandardOpenOption.CREATE_NEW);
            if (!script.setExecutable(true,true)) throw new IOException("Cannot make diagnostic runner executable");
            Files.move(staging.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);
        } finally {
            if (staging.exists()) BuildEngine.remove(staging);
        }
        return "/"+relative+"/check.sh";
    }

    private static boolean matches(File file, byte[] expected) throws IOException {
        return Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS) &&
                file.length()==expected.length && Arrays.equals(Files.readAllBytes(file.toPath()),expected);
    }
}
