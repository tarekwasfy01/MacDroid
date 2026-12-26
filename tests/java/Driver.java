// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 Tarek Wasfy
package dev.idroid.panel;

import java.io.*;
import java.util.concurrent.*;
import java.nio.file.*;

public final class Driver {
    public static void main(String[] args) throws Exception {
        File files = new File(args[0]);
        BuildEngine engine = new BuildEngine(files,new File(files,"absent"),true);
        String action = args[1], id = args[2];
        if (action.equals("commit")) {
            engine.commit(id,args[3],args[4]);
            System.out.print(id);
        } else if (action.equals("concurrency")) {
            ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                CountDownLatch started = new CountDownLatch(1);
                OutputStream monitor = new ByteArrayOutputStream() {
                    public synchronized void write(byte[] b,int off,int len) {
                        super.write(b,off,len);
                        if (toString().contains("CompileSwift")) started.countDown();
                    }
                };
                Future<Integer> slow = pool.submit(() -> engine.run("build",id,"iphoneos","Slow","Debug","",monitor));
                if (!started.await(10,TimeUnit.SECONDS)) throw new AssertionError("slow build missing");
                Future<Integer> queued = pool.submit(() -> engine.run("build",args[3],"macosx","Demo","Debug","",System.out));
                for (int i=0;i<50 && engine.state(args[3]).equals("idle");i++) Thread.sleep(10);
                if (!engine.state(args[3]).equals("queued")) throw new AssertionError("queue missing");
                if (!engine.cancel(id) || slow.get()!=130 || queued.get()!=0) throw new AssertionError("cancel or queue failed");
                System.out.println("PASS: cancellation and queue progression");
            } finally { pool.shutdownNow(); }
        } else if (action.equals("output-check")) {
            BuildEngine.XcodeOutput output = new BuildEngine.XcodeOutput();
            for (String part : new String[]{"ikernel: abort_with_", "payload\n", "** BUILD SUC", "CEEDED **\n",
                    "Failed to start fs event ", "stream\nmissing Metal Tool", "chain\nFailed fetching catalog for assetType (com.apple.MobileAsset.", "MetalToolchain)"}) {
                byte[] bytes = part.getBytes("UTF-8");
                output.accept(bytes,bytes.length);
            }
            if (!output.aborted || !output.succeeded || !output.fsEventsFailed || !output.metalMissing || !output.metalCatalogFailed)
                throw new AssertionError("Split diagnostics missing");
            System.out.println("PASS: split Xcode success and abort diagnostics");
        } else if (action.equals("gates")) {
            BuildEngine real = new BuildEngine(files,new File(files,"absent"),false);
            try {
                real.run("probe","","","","","",System.out);
                throw new AssertionError("Missing macOS accepted");
            } catch (IOException expected) {
                if (!expected.getMessage().equals("macOS guest missing")) throw expected;
            }
            if (real.job(id).exists()) throw new AssertionError("Simulation leaked into real workspace");
            System.out.println("PASS: simulated job isolation and real guest gate");
        } else if (action.equals("clean-all-gate")) {
            ExecutorService pool = Executors.newSingleThreadExecutor();
            try {
                CountDownLatch started = new CountDownLatch(1);
                OutputStream monitor = new ByteArrayOutputStream() {
                    public synchronized void write(byte[] b,int off,int len) {
                        super.write(b,off,len);
                        if (toString().contains("CompileSwift")) started.countDown();
                    }
                };
                Future<Integer> running = pool.submit(() -> engine.run("build",id,"iphoneos","Slow","Debug","",monitor));
                if (!started.await(10,TimeUnit.SECONDS)) throw new AssertionError("slow build missing");
                try {
                    engine.cleanAll();
                    throw new AssertionError("clean-all accepted an active build");
                } catch (IOException expected) {
                    if (!expected.getMessage().contains("active jobs")) throw expected;
                }
                if (!engine.cancel(id) || running.get()!=130) throw new AssertionError("active build was not cancelled");
                System.out.println("PASS: clean-all refuses active jobs");
            } finally { pool.shutdownNow(); }
        } else {
            System.exit(engine.run(action,id,args[3],args[4],args[5],args[6],System.out));
        }
    }
}
