// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.*;
import java.util.*;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;

final class DemoTools {
    private static final String LABEL = "[SIMULATION] ";
    static int invoke(BuildEngine.Task task,File root,List<String> args, OutputStream out,
                      ByteArrayOutputStream capture) throws Exception {
        String message;
        if (args.contains("-version")) {
            message = "Xcode 27.2 (fixture)\n";
        } else if (args.contains("-showsdks")) {
            message = "iphoneos27.2 macosx27.2 appletvos27.2 watchos27.2 xros27.2\n";
        } else if (args.contains("-list")) {
            message = "Schemes: Demo, Fail, Slow\n";
        } else if (args.contains("-resolvePackageDependencies")) {
            message = "Simulated dependency resolution\n";
        } else if (args.contains("-exportArchive")) {
            String export=args.get(args.indexOf("-exportPath")+1);
            File dir=BuildEngine.safe(root,export.substring(1));
            Files.createDirectories(dir.toPath());
            Files.write(new File(dir,"SIMULATION.ipa").toPath(),
                    "SIMULATION ONLY: this is not a valid or signed IPA.\n".getBytes(StandardCharsets.UTF_8));
            message="Simulated local archive export complete\n"+String.join(" ",args)+"\n";
        } else {
            String scheme = args.get(args.indexOf("-scheme")+1);
            if ("Fail".equals(scheme)) {
                out.write((LABEL+"Demo.swift:1: error: simulated compiler error\n").getBytes(StandardCharsets.UTF_8));
                return 65;
            }
            for (String stage : Arrays.asList("CompileSwift","CompileC","CompileAssetCatalog","Metal","Link")) {
                if (task.cancelled) return 130;
                out.write((LABEL+stage+" "+scheme+"\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                Thread.sleep("Slow".equals(scheme) ? 300 : 10);
            }
            if (task.cancelled) return 130;
            String bundle = args.get(args.indexOf("-resultBundlePath")+1);
            File dir = BuildEngine.safe(root,bundle.substring(1)).getParentFile();
            if (args.contains("-archivePath")) {
                String archive=args.get(args.indexOf("-archivePath")+1);
                File archiveDir=BuildEngine.safe(root,archive.substring(1));
                Files.createDirectories(archiveDir.toPath());
                Files.write(new File(archiveDir,"SIMULATION.txt").toPath(),
                        "SIMULATION ONLY: no Xcode archive was created.\n".getBytes(StandardCharsets.UTF_8));
            }
            String report = LABEL+String.join(" ",args)+"\n";
            Files.write(new File(dir,"SIMULATION.txt").toPath(),report.getBytes(StandardCharsets.UTF_8));
            message = "Test run complete\n";
        }
        byte[] response = (LABEL+message).getBytes(StandardCharsets.UTF_8);
        out.write(response);
        if (capture != null) capture.write(response);
        return 0;
    }
}
